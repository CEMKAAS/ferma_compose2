// Isolated dry-run measurement adapter. Keep generation aligned with bridge.cpp.
#include <llama.h>
#include <nlohmann/json.hpp>
#include <chrono>
#include <fstream>
#include <iostream>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
#endif

using json = nlohmann::ordered_json;
using Clock = std::chrono::steady_clock;
static constexpr int budget = 384;
static constexpr int timeout_ms = 180000;
static double ms(Clock::duration value) { return std::chrono::duration<double, std::milli>(value).count(); }
struct Deadline { Clock::time_point at; bool expired = false; };
static bool abort_inference(void * data) {
    auto & deadline = *static_cast<Deadline *>(data);
    deadline.expired = Clock::now() >= deadline.at;
    return deadline.expired;
}

int main(int argc, char ** argv) {
#ifdef _WIN32
    _setmode(_fileno(stdin), _O_BINARY);
    _setmode(_fileno(stdout), _O_BINARY);
#endif
    if (argc < 2 || argc > 4) {
        std::cerr << "Usage: ferma-stage3a MODEL [INPUT_JSONL [OUTPUT_JSONL]]\n";
        return 2;
    }
    try {
        llama_backend_init();
        const auto load_start = Clock::now();
        auto mp = llama_model_default_params(); mp.n_gpu_layers = 0;
        std::unique_ptr<llama_model, decltype(&llama_model_free)> model(llama_model_load_from_file(argv[1], mp), llama_model_free);
        if (!model) throw std::runtime_error("MODEL: invalid or unsupported GGUF");
        char architecture[64] = {};
        llama_model_meta_val_str(model.get(), "general.architecture", architecture, sizeof(architecture));
        if (std::string(architecture) != "qwen3") throw std::runtime_error("MODEL: expected Qwen3 architecture");
        Deadline deadline{Clock::time_point::max()};
        auto cp = llama_context_default_params(); cp.n_ctx = 2048; cp.n_batch = 2048;
        cp.n_threads = 2; cp.n_threads_batch = 2;
        cp.abort_callback = abort_inference; cp.abort_callback_data = &deadline;
        std::unique_ptr<llama_context, decltype(&llama_free)> context(llama_init_from_model(model.get(), cp), llama_free);
        if (!context) throw std::runtime_error("CONTEXT: allocation failed");
        const double load_ms = ms(Clock::now() - load_start);
        const auto * vocab = llama_model_get_vocab(model.get());
        std::ifstream input_file;
        std::ofstream output_file;
        if (argc >= 3) { input_file.open(argv[2], std::ios::binary); if (!input_file) throw std::runtime_error("Cannot open input"); }
        if (argc >= 4) { output_file.open(argv[3], std::ios::binary); if (!output_file) throw std::runtime_error("Cannot open output"); }
        std::istream & input = argc >= 3 ? static_cast<std::istream &>(input_file) : std::cin;
        std::ostream & output = argc >= 4 ? static_cast<std::ostream &>(output_file) : std::cout;
        std::string line;
        while (std::getline(input, line)) {
            if (line.empty()) continue;
            json row = {{"id", nullptr}, {"raw_output", ""}, {"input_tokens", nullptr}, {"output_tokens", 0},
                {"ttft_ms", nullptr}, {"last_token_ms", nullptr}, {"first_visible_chunk_ms", nullptr},
                {"generation_ms", nullptr}, {"tokens_per_second", nullptr}, {"error", nullptr}, {"model_load_ms", load_ms}};
            std::string raw;
            int produced = 0;
            double first = 0, last = 0;
            const auto start = Clock::now();
            deadline = {start + std::chrono::milliseconds(timeout_ms), false};
            try {
                const auto request = json::parse(line);
                row["id"] = request.at("id");
                const auto text = request.at("prompt").get<std::string>();
                if (text.empty() || text.size() > 65536 || text.find('\0') != std::string::npos) throw std::runtime_error("INPUT: byte length or embedded NUL");
                llama_chat_message messages[] = {{"system", "Отвечай кратко по-русски. /no_think"}, {"user", text.c_str()}};
                std::vector<char> formatted(text.size() + 4096);
                const int count = llama_chat_apply_template("chatml", messages, 2, true, formatted.data(), formatted.size());
                if (count < 0 || count >= static_cast<int>(formatted.size())) throw std::runtime_error("TEMPLATE: overflow");
                std::string prompt(formatted.data(), count); prompt += "<think>\n\n</think>\n\n";
                int n = -llama_tokenize(vocab, prompt.data(), prompt.size(), nullptr, 0, true, true);
                if (n > 0) row["input_tokens"] = n;
                if (n < 1 || n + budget > static_cast<int>(llama_n_ctx(context.get()))) throw std::runtime_error("LIMIT: context budget");
                std::vector<llama_token> tokens(n);
                n = llama_tokenize(vocab, prompt.data(), prompt.size(), tokens.data(), tokens.size(), true, true);
                if (n < 1) throw std::runtime_error("TOKENIZE: failed");
                row["input_tokens"] = n;
                llama_memory_clear(llama_get_memory(context.get()), true);
                std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
                if (!sampler) throw std::runtime_error("SAMPLER: allocation failed");
                llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());
                if (llama_decode(context.get(), llama_batch_get_one(tokens.data(), n))) throw std::runtime_error(deadline.expired ? "TIMEOUT: prefill" : "INFERENCE: prefill failed");
                int remaining = budget;
                while (true) {
                    if (Clock::now() >= deadline.at) throw std::runtime_error("TIMEOUT: generation");
                    if (remaining-- <= 0) throw std::runtime_error("LIMIT: output truncated");
                    auto token = llama_sampler_sample(sampler.get(), context.get(), -1);
                    if (llama_vocab_is_eog(vocab, token)) break;
                    std::vector<char> piece(256);
                    int length = llama_token_to_piece(vocab, token, piece.data(), piece.size(), 0, false);
                    if (length < 0) { piece.resize(-length); length = llama_token_to_piece(vocab, token, piece.data(), piece.size(), 0, false); }
                    if (length < 0 || length > 65536) throw std::runtime_error("UTF8: invalid token piece");
                    if (llama_decode(context.get(), llama_batch_get_one(&token, 1))) throw std::runtime_error(deadline.expired ? "TIMEOUT: decode" : "INFERENCE: decode failed");
                    last = ms(Clock::now() - start);
                    if (produced++ == 0) first = last;
                    if (raw.size() + length > 65536) throw std::runtime_error("OUTPUT: exceeds 64 KiB");
                    raw.append(piece.data(), length);
                    // Match the JNI completed-prefix rule; token bytes can split UTF-8.
                    if (row["first_visible_chunk_ms"].is_null()) {
                        try { if (!json(raw).dump().empty() && !raw.empty()) row["first_visible_chunk_ms"] = last; }
                        catch (const json::type_error &) { /* Wait for the next UTF-8 piece. */ }
                    }
                }
                // Strict UTF-8 check before serializing the complete raw result.
                json(raw).dump();
            } catch (const std::exception & error) {
                row["error"] = error.what();
            }
            row["generation_ms"] = ms(Clock::now() - start);
            row["output_tokens"] = produced;
            if (produced > 0) { row["ttft_ms"] = first; row["last_token_ms"] = last; }
            if (produced > 1 && last > first) row["tokens_per_second"] = (produced - 1) * 1000.0 / (last - first);
            row["raw_output"] = raw;
            // Replacement applies only to an invalid final UTF-8 fragment on an error;
            // mark that condition explicitly, retain exact bytes as integer array.
            try { output << row.dump() << '\n'; }
            catch (const json::type_error &) {
                row["raw_output_bytes"] = std::vector<unsigned char>(raw.begin(), raw.end());
                row["raw_output"] = nullptr;
                row["utf8_error"] = "UTF8: incomplete or invalid output; see raw_output_bytes";
                if (row["error"].is_null()) row["error"] = row["utf8_error"];
                output << row.dump() << '\n';
            }
            output.flush();
            if (!output) throw std::runtime_error("Output write failed");
        }
    } catch (const std::exception & error) {
        std::cerr << error.what() << '\n';
        return 1;
    }
    return 0;
}
