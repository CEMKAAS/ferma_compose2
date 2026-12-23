#include <jni.h>
#include <llama.h>
#include <algorithm>
#include <atomic>
#include <memory>
#include <mutex>
#include <unordered_map>
#include <vector>
#include <string>
#include <stdexcept>

namespace {
struct Session {
    std::mutex mutex;
    std::atomic<bool> cancelled{false};
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model{nullptr, llama_model_free};
    std::unique_ptr<llama_context, decltype(&llama_free)> context{nullptr, llama_free};
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler{nullptr, llama_sampler_free};
    int remaining = 0;
    int capacity = 0;
    bool qwen35 = false;
    bool active = false;
};
std::mutex registryMutex;
std::mutex loadMutex;
std::unordered_map<jlong, std::shared_ptr<Session>> sessions;
jlong nextHandle = 1;
std::once_flag initialized;
std::shared_ptr<Session> find(jlong handle) {
    std::lock_guard<std::mutex> lock(registryMutex);
    auto it = sessions.find(handle);
    if (it == sessions.end()) throw std::runtime_error("HANDLE: invalid or closed handle");
    return it->second;
}
std::string bytes(JNIEnv* env, jbyteArray input, size_t limit) {
    if (!input) throw std::runtime_error("INPUT: null bytes");
    auto size = env->GetArrayLength(input);
    if (size < 1 || static_cast<size_t>(size) > limit) throw std::runtime_error("INPUT: byte length");
    std::string result(size, '\0');
    env->GetByteArrayRegion(input, 0, size, reinterpret_cast<jbyte*>(result.data()));
    if (env->ExceptionCheck()) throw std::runtime_error("JNI: byte copy failed");
    if (result.find('\0') != std::string::npos) throw std::runtime_error("INPUT: embedded NUL");
    return result;
}
void error(JNIEnv* env, const std::exception& e) {
    if (env->ExceptionCheck()) return;
    jclass type = env->FindClass("java/lang/IllegalStateException");
    if (!type || env->ExceptionCheck()) return;
    // Exception messages may originate in native libraries; ThrowNew expects MUTF-8.
    // Preserve the ASCII error code without passing arbitrary UTF-8 across JNI.
    char message[512] = {};
    const char* source = e.what();
    for (size_t i = 0; i + 1 < sizeof(message) && source[i]; ++i) {
        const auto c = static_cast<unsigned char>(source[i]);
        message[i] = c < 0x80 ? static_cast<char>(c) : '?';
    }
    env->ThrowNew(type, message);
    env->DeleteLocalRef(type);
}
bool abortInference(void* data) { return static_cast<Session*>(data)->cancelled.load(); }

std::string formatPrompt(const std::string& text, bool qwen35) {
    if (qwen35) {
        // Текстовая ветка chat_template.jinja: один user, enable_thinking=false.
        if (text.find("<|") != std::string::npos || text.find("<think>") != std::string::npos ||
            text.find("</think>") != std::string::npos)
            throw std::runtime_error("TEMPLATE: embedded control marker");
        const char* whitespace = " \t\r\n\v\f";
        const auto first = text.find_first_not_of(whitespace);
        if (first == std::string::npos) throw std::runtime_error("INPUT: empty prompt");
        return "<|im_start|>user\n" + text.substr(first, text.find_last_not_of(whitespace) - first + 1)
            + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }
    llama_chat_message messages[] = {{"system", "Отвечай кратко по-русски. /no_think"}, {"user", text.c_str()}};
    std::vector<char> formatted(text.size()+4096);
    int count = llama_chat_apply_template("chatml", messages, 2, true, formatted.data(), formatted.size());
    if (count < 0 || count >= static_cast<int>(formatted.size())) throw std::runtime_error("TEMPLATE: overflow");
    return std::string(formatted.data(),count) + "<think>\n\n</think>\n\n";
}

std::vector<llama_token> tokenize(const Session& s, const std::string& text, int limit) {
    const auto prompt = formatPrompt(text, s.qwen35);
    const auto* vocab = llama_model_get_vocab(s.model.get());
    const int n = -llama_tokenize(vocab,prompt.data(),prompt.size(),nullptr,0,!s.qwen35,true);
    const int reserve = limit + (s.qwen35 ? 128 : 0);
    if (n < 1 || n > s.capacity - reserve) throw std::runtime_error("LIMIT: context budget");
    std::vector<llama_token> tokens(n);
    if (llama_tokenize(vocab,prompt.data(),prompt.size(),tokens.data(),n,!s.qwen35,true) != n)
        throw std::runtime_error("TOKENIZE: failed");
    return tokens;
}
}

extern "C" JNIEXPORT jlong JNICALL Java_com_zaroslikov_assistant_llm_NativeBridge_open(JNIEnv* env, jobject, jbyteArray path, jint context, jint threads) {
    try {
        std::lock_guard<std::mutex> loading(loadMutex);
        { std::lock_guard<std::mutex> registry(registryMutex);
          if (!sessions.empty()) throw std::runtime_error("BUSY: one loaded model permitted"); }
        if (context < 256 || context > 4096 || threads < 1 || threads > 4) throw std::runtime_error("INPUT: context/threads range");
        auto name = bytes(env, path, 4096);
        std::call_once(initialized, [] { llama_backend_init(); });
        auto s = std::make_shared<Session>();
        auto mp = llama_model_default_params(); mp.n_gpu_layers = 0;
        s->model.reset(llama_model_load_from_file(name.c_str(), mp));
        if (!s->model) throw std::runtime_error("MODEL: invalid or unsupported GGUF");
        char architecture[64] = {};
        llama_model_meta_val_str(s->model.get(), "general.architecture", architecture, sizeof(architecture));
        s->qwen35 = std::string(architecture) == "qwen35";
        if (!s->qwen35 && std::string(architecture) != "qwen3") throw std::runtime_error("MODEL: expected qwen3 or qwen35");
        auto cp = llama_context_default_params(); cp.n_ctx = context; cp.n_batch = context;
        cp.n_threads = threads; cp.n_threads_batch = threads;
        cp.abort_callback = abortInference; cp.abort_callback_data = s.get();
        s->context.reset(llama_init_from_model(s->model.get(), cp));
        if (!s->context) throw std::runtime_error("CONTEXT: allocation failed");
        s->capacity = std::min<int>(context, llama_n_ctx(s->context.get()));
        std::lock_guard<std::mutex> lock(registryMutex);
        if (!sessions.empty()) throw std::runtime_error("BUSY: one loaded model permitted");
        auto id = nextHandle++; sessions.emplace(id, s); return id;
    } catch (const std::exception& e) { error(env,e); return 0; }
}
extern "C" JNIEXPORT jintArray JNICALL Java_com_zaroslikov_assistant_llm_NativeBridge_promptTokens(JNIEnv* env, jobject, jlong handle, jbyteArray user) {
    try {
        auto s = find(handle); std::lock_guard<std::mutex> lock(s->mutex);
        const auto tokens = tokenize(*s, bytes(env,user,65536), 1);
        auto ids = env->NewIntArray(tokens.size());
        if (ids) env->SetIntArrayRegion(ids, 0, tokens.size(), tokens.data());
        return ids;
    } catch (const std::exception& e) { error(env,e); return nullptr; }
}
extern "C" JNIEXPORT jint JNICALL Java_com_zaroslikov_assistant_llm_NativeBridge_begin(JNIEnv* env, jobject, jlong handle, jbyteArray user, jint limit, jboolean json, jint choices) {
    try {
        auto s = find(handle); std::lock_guard<std::mutex> lock(s->mutex);
        if (limit < 1 || limit > 768 || s->active) throw std::runtime_error("BUSY: invalid limit or active turn");
        if (s->cancelled) throw std::runtime_error("CANCELLED: turn cancelled");
        if (choices && (!s->qwen35 || json || choices < 2 || choices > 26))
            throw std::runtime_error("INPUT: invalid choice profile");
        auto tokens = tokenize(*s, bytes(env,user,65536), limit);
        const int n = static_cast<int>(tokens.size());
        const auto* vocab = llama_model_get_vocab(s->model.get());
        llama_memory_clear(llama_get_memory(s->context.get()),true);
        s->sampler.reset(llama_sampler_chain_init(llama_sampler_chain_default_params()));
        if (!s->sampler) throw std::runtime_error("SAMPLER: allocation failed");
        if (choices) {
            std::string rule = "root ::= [A-";
            rule += static_cast<char>('A' + choices - 1);
            rule += "]\n";
            auto* g = llama_sampler_init_grammar(vocab,rule.c_str(),"root");
            if (!g) throw std::runtime_error("GRAMMAR: invalid choice");
            llama_sampler_chain_add(s->sampler.get(),g);
        } else if (json) {
            const char* grammar = "root ::= \"{\\\"answer\\\":\\\"\" char* \"\\\"}\"\nchar ::= [^\"\\\\\\x00-\\x1F] | \"\\\\\" ([\"\\\\/bfnrt] | \"u\" [0-9a-fA-F]{4})\n";
            auto* g = llama_sampler_init_grammar(vocab,grammar,"root");
            if (!g) throw std::runtime_error("GRAMMAR: initialization failed");
            llama_sampler_chain_add(s->sampler.get(),g);
        }
        llama_sampler_chain_add(s->sampler.get(),llama_sampler_init_greedy());
        if (llama_decode(s->context.get(),llama_batch_get_one(tokens.data(),n))) throw std::runtime_error("INFERENCE: prefill failed or cancelled");
        s->remaining = limit; s->active = true; return n;
    } catch (const std::exception& e) { error(env,e); return 0; }
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_zaroslikov_assistant_llm_NativeBridge_next(JNIEnv* env, jobject, jlong handle) {
    try {
        auto s = find(handle); std::lock_guard<std::mutex> lock(s->mutex);
        if (s->cancelled) throw std::runtime_error("CANCELLED: generation stopped");
        if (!s->active) throw std::runtime_error("STATE: no active turn");
        if (s->remaining-- <= 0) throw std::runtime_error("LIMIT: output truncated");
        auto token = llama_sampler_sample(s->sampler.get(),s->context.get(),-1);
        const auto* vocab = llama_model_get_vocab(s->model.get());
        if (llama_vocab_is_eog(vocab,token)) { s->active = false; return nullptr; }
        std::vector<char> piece(256);
        int n = llama_token_to_piece(vocab,token,piece.data(),piece.size(),0,false);
        if (n < 0) { piece.resize(-n); n = llama_token_to_piece(vocab,token,piece.data(),piece.size(),0,false); }
        if (n < 0 || n > 65536) throw std::runtime_error("UTF8: invalid token piece");
        if (llama_decode(s->context.get(),llama_batch_get_one(&token,1))) throw std::runtime_error("INFERENCE: decode failed or cancelled");
        auto output = env->NewByteArray(n);
        if (output) env->SetByteArrayRegion(output,0,n,reinterpret_cast<const jbyte*>(piece.data()));
        return output;
    } catch (const std::exception& e) { error(env,e); return nullptr; }
}
extern "C" JNIEXPORT void JNICALL Java_com_zaroslikov_assistant_llm_NativeBridge_cancel(JNIEnv* env,jobject,jlong h) {
    try { find(h)->cancelled = true; } catch(const std::exception& e) { error(env,e); }
}
extern "C" JNIEXPORT void JNICALL Java_com_zaroslikov_assistant_llm_NativeBridge_reset(JNIEnv* env,jobject,jlong h) {
    try { auto s=find(h); std::lock_guard<std::mutex> lock(s->mutex); s->active=false; s->sampler.reset(); s->cancelled=false; } catch(const std::exception& e) { error(env,e); }
}
extern "C" JNIEXPORT void JNICALL Java_com_zaroslikov_assistant_llm_NativeBridge_close(JNIEnv* env,jobject,jlong h) {
    try {
        auto s=find(h); s->cancelled=true;
        std::lock_guard<std::mutex> lock(s->mutex);
        std::lock_guard<std::mutex> registry(registryMutex); sessions.erase(h);
    } catch(const std::exception& e) { error(env,e); }
}
