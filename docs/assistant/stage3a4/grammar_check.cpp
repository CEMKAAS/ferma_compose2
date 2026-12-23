#include "llama-grammar.h"
#include <algorithm>
#include <fstream>
#include <iostream>

int main() {
    std::ifstream file("answer.gbnf", std::ios::binary);
    const std::string source((std::istreambuf_iterator<char>(file)), {});
    using Grammar = std::unique_ptr<llama_grammar, decltype(&llama_grammar_free_impl)>;
    Grammar root(llama_grammar_init_impl(nullptr, source.c_str(), "root", false, nullptr, 0, nullptr, 0),
                 llama_grammar_free_impl);
    if (!root) return 2;
    std::string line;
    while (std::getline(std::cin, line)) {
        Grammar test(llama_grammar_clone_impl(*root), llama_grammar_free_impl);
        auto decoded = llama_grammar_decode_utf8(line, {0, 0});
        auto & stacks = llama_grammar_get_stacks(test.get());
        // Последний ноль служит терминатором декодера.
        for (size_t i = 0; i + 1 < decoded.first.size() && !stacks.empty(); ++i)
            llama_grammar_accept(test.get(), decoded.first[i]);
        const bool complete = decoded.second.n_remain == 0 &&
            std::any_of(stacks.begin(), stacks.end(), [](const auto & stack) { return stack.empty(); });
        std::cout << (complete ? "accept" : "reject") << '\n';
    }
}
