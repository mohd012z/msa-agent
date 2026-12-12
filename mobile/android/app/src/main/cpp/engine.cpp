#include <jni.h>
#include "llama.h"
#include "chat.h"
#include "common.h"
#include "prefix_policy.hpp"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
using Clock=std::chrono::steady_clock;
std::mutex engine_lock;
std::once_flag initialized;
std::atomic<bool> cancelled{false};
std::atomic<int64_t> deadline{0};
int64_t now_ms(){return std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now().time_since_epoch()).count();}
bool aborted(void*){return cancelled.load() || (deadline.load()>0 && now_ms()>=deadline.load());}
bool progress(float,void*){return !aborted(nullptr);}
void check(bool ok,const char* code){if(!ok)throw std::runtime_error(code);}
void ready(){check(!aborted(nullptr),"CANCELLED_OR_TIMEOUT");}
void raise(JNIEnv* env,const char* code){if(!env->ExceptionCheck()){jclass cls=env->FindClass("java/lang/IllegalStateException");if(cls)env->ThrowNew(cls,code);}}
std::unique_ptr<llama_model,decltype(&llama_model_free)> model(nullptr,llama_model_free);
std::unique_ptr<llama_context,decltype(&llama_free)> ctx(nullptr,llama_free);
common_chat_templates_ptr templates;
std::vector<llama_token> cached;
void unload(){cached.clear();templates.reset();ctx.reset();model.reset();}
void invalidate_memory(){cached.clear();if(ctx&&llama_get_memory(ctx.get()))llama_memory_clear(llama_get_memory(ctx.get()),true);}
std::string bytes(JNIEnv* env,jbyteArray arr,int limit){
    check(arr!=nullptr,"MISSING_INPUT");auto n=env->GetArrayLength(arr);check(n>0&&n<=limit,"INPUT_LIMIT");
    std::string s(size_t(n),'\0');env->GetByteArrayRegion(arr,0,n,reinterpret_cast<jbyte*>(s.data()));check(!env->ExceptionCheck()&&s.find('\0')==std::string::npos,"INVALID_INPUT");return s;
}
void append32(std::string &out,uint32_t x){for(int i=24;i>=0;i-=8)out.push_back(char((x>>i)&255));}
}
extern "C" JNIEXPORT void JNICALL Java_com_ifxhelper_msa_NativeEngine_begin(JNIEnv*,jclass){cancelled.store(false);deadline.store(now_ms()+300000);}
extern "C" JNIEXPORT void JNICALL Java_com_ifxhelper_msa_NativeEngine_cancel(JNIEnv*,jclass){cancelled.store(true);}
extern "C" JNIEXPORT void JNICALL Java_com_ifxhelper_msa_NativeEngine_unload(JNIEnv*,jclass){std::lock_guard<std::mutex> lock(engine_lock);unload();}
extern "C" JNIEXPORT void JNICALL Java_com_ifxhelper_msa_NativeEngine_load(JNIEnv* env,jclass,jbyteArray path,jint threads,jint context){
    std::lock_guard<std::mutex> lock(engine_lock);
    try{
        ready();check(threads>=1&&threads<=8&&context==4096,"BAD_CONFIG");auto p=bytes(env,path,4096);
        std::call_once(initialized,[]{llama_backend_init();});unload();
        auto mp=llama_model_default_params();mp.n_gpu_layers=0;mp.progress_callback=progress;mp.progress_callback_user_data=nullptr;
        model.reset(llama_model_load_from_file(p.c_str(),mp));check(bool(model),"MODEL_LOAD_FAILED");ready();
        check(llama_model_has_decoder(model.get())&&!llama_model_has_encoder(model.get()),"UNSUPPORTED_MODEL");
        check(llama_model_chat_template(model.get(),nullptr)!=nullptr,"TEMPLATE_MISSING");
        templates=common_chat_templates_init(model.get(),"");check(bool(templates)&&common_chat_templates_was_explicit(templates.get()),"TEMPLATE_UNSUPPORTED");
        auto cp=llama_context_default_params();cp.n_ctx=context;cp.n_batch=128;cp.n_ubatch=64;cp.n_seq_max=1;cp.n_threads=threads;cp.n_threads_batch=threads;cp.abort_callback=aborted;cp.abort_callback_data=nullptr;
        ctx.reset(llama_init_from_model(model.get(),cp));check(bool(ctx),"CONTEXT_FAILED");ready();
    }catch(...){unload();raise(env,aborted(nullptr)?"CANCELLED_OR_TIMEOUT":"MODEL_OR_CONTEXT_FAILED");}
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_ifxhelper_msa_NativeEngine_generate(JNIEnv* env,jclass,jobjectArray messages,jint max_tokens,jboolean probe){
    std::lock_guard<std::mutex> lock(engine_lock);
    try{
        ready();check(ctx&&model&&templates,"MODEL_NOT_LOADED");check(messages!=nullptr&&max_tokens>=1&&max_tokens<=384,"BAD_REQUEST");
        auto count=env->GetArrayLength(messages);check(count>=2&&count<=10&&count%2==0,"BAD_MESSAGES");
        common_chat_templates_inputs inputs;inputs.use_jinja=true;inputs.enable_thinking=false;inputs.add_generation_prompt=true;
        size_t total=0;
        for(int i=0;i<count;++i){auto item=static_cast<jbyteArray>(env->GetObjectArrayElement(messages,i));auto value=bytes(env,item,12000);env->DeleteLocalRef(item);total+=value.size();check(total<=24000,"INPUT_LIMIT");common_chat_msg msg;msg.role=i==0?"system":i%2?"user":"assistant";msg.content=std::move(value);inputs.messages.push_back(std::move(msg));}
        auto formatted=common_chat_templates_apply(templates.get(),inputs);auto prompt=formatted.prompt.str();check(!prompt.empty()&&prompt.size()<=65536,"TEMPLATE_FAILED");
        // Same whole-prompt tokenization approach as the upstream text server; no tool execution.
        auto tokens=common_tokenize(ctx.get(),prompt,true,true);
        auto context=std::min<uint32_t>(4096,llama_n_ctx(ctx.get()));
        check(!tokens.empty()&&tokens.size()+size_t(max_tokens)+1<=context,"CONTEXT_LIMIT");ready();
        auto memory=llama_get_memory(ctx.get());check(memory!=nullptr,"MEMORY_UNAVAILABLE");
        // Reuse only full-attention, non-recurrent models. Hybrid and SWA models
        // require separate correctness tests before partial memory removal.
        bool eligible=!probe&&!llama_model_is_recurrent(model.get())&&!llama_model_is_hybrid(model.get())&&llama_model_n_layer_swa(model.get())==0;
        size_t reuse=msa::reusable_prefix(cached,tokens,eligible);
        if(reuse==0||!llama_memory_seq_rm(memory,0,static_cast<llama_pos>(reuse),-1)){
            invalidate_memory();reuse=0;
        }
        cached.resize(reuse);
        std::unique_ptr<llama_batch_ext,decltype(&llama_batch_ext_free)> batch(llama_batch_ext_init(ctx.get()),llama_batch_ext_free);check(bool(batch),"BATCH_FAILED");
        auto decode=[&](const llama_token* data,int n,int pos,bool last){ready();llama_batch_ext_clear(batch.get());for(int i=0;i<n;++i){int idx=llama_batch_ext_add_token(batch.get(),0,data[i]);llama_pos p=pos+i;check(idx>=0&&llama_batch_ext_set_pos(batch.get(),idx,&p)&&llama_batch_ext_set_output_logits(batch.get(),idx,last&&i==n-1),"BATCH_FAILED");}check(llama_process(ctx.get(),LLAMA_PROCESS_TYPE_DECODE,batch.get())==0,"DECODE_FAILED");ready();};
        for(int pos=static_cast<int>(reuse);pos<int(tokens.size());){int n=std::min(64,int(tokens.size())-pos);decode(tokens.data()+pos,n,pos,pos+n==int(tokens.size()));pos+=n;}
        if(eligible)cached=tokens;
        std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_init_greedy(),llama_sampler_free);check(bool(sampler),"SAMPLER_FAILED");
        // Greedy baseline is intentionally deterministic; quality must be measured, not assumed.
        const auto* vocab=llama_model_get_vocab(model.get());check(vocab!=nullptr,"VOCAB_FAILED");
        std::string output;int generated=0,finish=1;
        for(int i=0;i<max_tokens;++i){ready();auto token=llama_sampler_sample(sampler.get(),ctx.get(),-1);if(llama_vocab_is_eog(vocab,token)){finish=0;break;}
            output+=common_token_to_piece(vocab,token,false);++generated;check(output.size()<=65536,"OUTPUT_LIMIT");
            bool stop=false;size_t end=output.size();for(auto& s:formatted.additional_stops){if(!s.empty()){auto at=output.find(s);if(at!=std::string::npos){end=std::min(end,at);stop=true;}}}
            if(stop){output.resize(end);finish=0;cached.clear();break;}if(i+1<max_tokens){decode(&token,1,int(tokens.size())+i,true);if(eligible)cached.push_back(token);}
        }
        ready();std::string packet;append32(packet,uint32_t(tokens.size()));append32(packet,uint32_t(generated));append32(packet,uint32_t(finish));packet+=output;
        auto result=env->NewByteArray(static_cast<jsize>(packet.size()));check(result!=nullptr,"RESULT_ALLOCATION_FAILED");env->SetByteArrayRegion(result,0,static_cast<jsize>(packet.size()),reinterpret_cast<const jbyte*>(packet.data()));return result;
    }catch(const std::runtime_error& e){invalidate_memory();const std::string code=e.what();raise(env,code=="CONTEXT_LIMIT"?"CONTEXT_LIMIT":aborted(nullptr)?"CANCELLED_OR_TIMEOUT":"INFERENCE_FAILED");return nullptr;}
    catch(...){invalidate_memory();raise(env,"INFERENCE_FAILED");return nullptr;}
}
