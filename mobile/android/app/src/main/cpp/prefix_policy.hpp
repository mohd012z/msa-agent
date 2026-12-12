#pragma once
#include <cstddef>
#include <vector>
namespace msa {
// The final prompt token must be decoded again to obtain current logits.
template<class Token>
std::size_t reusable_prefix(const std::vector<Token>& cached,const std::vector<Token>& prompt,bool allowed) {
    if(!allowed || prompt.empty()) return 0;
    std::size_t n=0;
    while(n<cached.size() && n+1<prompt.size() && cached[n]==prompt[n]) ++n;
    return n;
}
}
