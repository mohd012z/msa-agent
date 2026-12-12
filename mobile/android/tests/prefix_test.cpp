#include "prefix_policy.hpp"
#include <cassert>
#include <iostream>
#include <vector>
int main(){
 using msa::reusable_prefix;
 using V=std::vector<int>;
 int n=0;
 auto check=[&](const char* label,bool b){assert(b);++n;std::cout<<"PASS "<<label<<'\n';};
 check("empty prompt",reusable_prefix(V{1,2},V{},true)==0);
 check("empty cache",reusable_prefix(V{},V{1,2},true)==0);
 check("mismatch",reusable_prefix(V{1,2},V{3,4},true)==0);
 check("matching prefix",reusable_prefix(V{1,2,3},V{1,2,4,5},true)==2);
 check("identical redecodes final token",reusable_prefix(V{1,2,3},V{1,2,3},true)==2);
 check("shorter redecodes final token",reusable_prefix(V{1,2,3,4},V{1,2},true)==1);
 check("one token",reusable_prefix(V{1,2},V{1},true)==0);
 check("hybrid/recurrent/probe disabled",reusable_prefix(V{1,2},V{1,2,3},false)==0);
 std::cout<<n<<" prefix policy checks passed\n";
}
