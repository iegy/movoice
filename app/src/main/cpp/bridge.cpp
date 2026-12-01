#include <jni.h>
#include "audiocpp.h"
#include <string>
#include <vector>
#include <fstream>
#include <memory>
#include <stdexcept>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <sys/stat.h>

static std::string str(JNIEnv* e, jbyteArray a) {
    if (!a) return {};
    std::string s(e->GetArrayLength(a), '\0');
    if (!s.empty()) e->GetByteArrayRegion(a,0,s.size(),reinterpret_cast<jbyte*>(s.data()));
    return s;
}
static void check(audiocpp_status s) {
    if (s != AUDIOCPP_OK) throw std::runtime_error(audiocpp_last_error());
}
static void put16(std::ostream& o, uint16_t v) { o.put(v & 255); o.put(v >> 8); }
static void put32(std::ostream& o, uint32_t v) { put16(o,v & 65535); put16(o,v >> 16); }
static uint16_t le16(const unsigned char* p) { return uint16_t(p[0]) | (uint16_t(p[1])<<8); }
static uint32_t le32(const unsigned char* p) { return uint32_t(le16(p)) | (uint32_t(le16(p+2))<<16); }
struct Ref { std::vector<float> samples; int rate=0, channels=0; };
static Ref read_ref(const std::string& path) {
    std::ifstream f(path,std::ios::binary|std::ios::ate);
    auto n=f.tellg();
    if(n<44 || n>32*1024*1024) throw std::runtime_error("Reference must be a PCM16 WAV under 32 MB");
    std::vector<unsigned char> b(static_cast<size_t>(n)); f.seekg(0); f.read(reinterpret_cast<char*>(b.data()),n);
    if(!f || memcmp(b.data(),"RIFF",4)||memcmp(b.data()+8,"WAVE",4)) throw std::runtime_error("Invalid WAV");
    Ref r; size_t off=12, data=0, count=0; bool format=false;
    while(off+8<=b.size()) {
        const auto* p=b.data()+off; size_t len=le32(p+4); off+=8;
        if(len>b.size()-off) throw std::runtime_error("Truncated WAV");
        if(!memcmp(p,"fmt ",4)&&len>=16) {
            r.channels=le16(b.data()+off+2); r.rate=le32(b.data()+off+4);
            format=le16(b.data()+off)==1 && le16(b.data()+off+14)==16;
        } else if(!memcmp(p,"data",4)) { data=off; count=len; }
        off+=len+(len%2);
    }
    if(!format||r.channels<1||r.channels>2||r.rate<8000||r.rate>48000||!data||!count||count%(2*r.channels)||count/(2*r.channels)>size_t(r.rate)*30)
        throw std::runtime_error("Use mono/stereo PCM16 WAV, 8–48 kHz, maximum 30 seconds");
    r.samples.reserve(count/2);
    for(size_t i=0;i<count;i+=2) r.samples.push_back(static_cast<int16_t>(le16(b.data()+data+i))/32768.f);
    return r;
}
static void write_wav(const std::string& path,const float* samples,size_t frames,int rate,int channels) {
    if(!samples||!frames||rate<8000||rate>192000||channels<1||channels>2||frames>100000000) throw std::runtime_error("Invalid output");
    uint32_t bytes=uint32_t(frames*channels*2);
    std::ofstream o(path,std::ios::binary|std::ios::trunc);
    o.write("RIFF",4);put32(o,36+bytes);o.write("WAVEfmt ",8);put32(o,16);put16(o,1);put16(o,channels);put32(o,rate);put32(o,rate*channels*2);put16(o,channels*2);put16(o,16);o.write("data",4);put32(o,bytes);
    for(size_t i=0;i<frames*channels;i++){float x=std::isfinite(samples[i])?samples[i]:0.f;put16(o,static_cast<uint16_t>(static_cast<int16_t>(std::lrint(std::clamp(x,-1.f,1.f)*32767.f))));}
    o.close(); if(!o) throw std::runtime_error("WAV write failed");
}
// Single warm session, serialized across Activity instances. Rebuild when the model
// is replaced or the backend/thread count changes. Free in reverse ownership order.
struct WarmSession {
    std::unique_ptr<audiocpp_registry,decltype(&audiocpp_registry_free)> reg{nullptr,audiocpp_registry_free};
    std::unique_ptr<audiocpp_model,decltype(&audiocpp_model_free)> model{nullptr,audiocpp_model_free};
    std::unique_ptr<audiocpp_session,decltype(&audiocpp_session_free)> session{nullptr,audiocpp_session_free};
    std::string path, backend;
    ino_t inode=0; dev_t device=0; off_t size=0; int threads=0;
    void clear(){session.reset();model.reset();reg.reset();path.clear();}
    void ensure(const std::string& p,const std::string& b,int n){
        struct stat info{};
        if(stat(p.c_str(),&info)!=0) throw std::runtime_error("Model not found");
        if(session && p==path && b==backend && n==threads && info.st_ino==inode && info.st_dev==device && info.st_size==size) return;
        clear();
        try {
            audiocpp_registry* rp=nullptr; auto rc=audiocpp_registry_create(nullptr,&rp);reg.reset(rp);check(rc);
            audiocpp_model* mp=nullptr; audiocpp_model_config mc={"omnivoice",nullptr,nullptr,nullptr};
            rc=audiocpp_model_load(reg.get(),p.c_str(),&mc,nullptr,&mp);model.reset(mp);check(rc);
            audiocpp_backend_config bc={b.c_str(),0,n};
            audiocpp_session* sp=nullptr;
            rc=audiocpp_session_create(model.get(),"tts","offline",&bc,nullptr,&sp);session.reset(sp);check(rc);
            path=p;backend=b;threads=n;inode=info.st_ino;device=info.st_dev;size=info.st_size;
        } catch(...) {clear();throw;}
    }
};
static std::mutex sessionMutex;
static WarmSession warm;
extern "C" JNIEXPORT void JNICALL Java_net_iegy_movoice_MainActivity_releaseEngine(JNIEnv*,jclass){
    std::lock_guard<std::mutex> lock(sessionMutex);warm.clear();
}
extern "C" JNIEXPORT jboolean JNICALL Java_net_iegy_movoice_MainActivity_hasVulkan(JNIEnv*,jclass){
#ifdef MOVOICE_HAS_VULKAN
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}
extern "C" JNIEXPORT jstring JNICALL Java_net_iegy_movoice_MainActivity_generate(JNIEnv* e,jclass,jbyteArray model,jbyteArray text,jbyteArray ref,jbyteArray transcript,jbyteArray style,jbyteArray out,jint steps,jfloat speed,jint threads,jboolean useVulkan) {
    std::lock_guard<std::mutex> lock(sessionMutex);
    try {
        const auto m=str(e,model), t=str(e,text), r=str(e,ref), tr=str(e,transcript), st=str(e,style), o=str(e,out);
        if(steps<4||steps>48||threads<1||threads>8||speed<0.5f||speed>1.5f) throw std::runtime_error("Invalid generation settings");
#ifndef MOVOICE_HAS_VULKAN
        if(useVulkan) throw std::runtime_error("Vulkan is unavailable in this build");
#endif
        warm.ensure(m,useVulkan?"vulkan":"cpu",threads);
        std::unique_ptr<audiocpp_request,decltype(&audiocpp_request_free)> req(audiocpp_request_create(),audiocpp_request_free);
        if(!req) throw std::runtime_error("Request allocation failed");
        check(audiocpp_request_set_text(req.get(),t.c_str(),"arz"));
        check(audiocpp_request_set_option(req.get(),"num_inference_steps",std::to_string(steps).c_str()));
        check(audiocpp_request_set_option(req.get(),"speed",std::to_string(speed).c_str()));
        if(!r.empty()){
            auto a=read_ref(r);
            check(audiocpp_request_set_voice_audio(req.get(),a.samples.data(),a.samples.size()/a.channels,a.rate,a.channels));
            check(audiocpp_request_set_option(req.get(),"reference_text",tr.c_str()));
        } else if(!st.empty()) check(audiocpp_request_set_option(req.get(),"instruct",st.c_str()));
        audiocpp_result* ap=nullptr; check(audiocpp_session_run(warm.session.get(),req.get(),&ap));
        std::unique_ptr<audiocpp_result,decltype(&audiocpp_result_free)> result(ap,audiocpp_result_free);
        const float* samples=nullptr; size_t frames=0; int rate=0, channels=0;
        check(audiocpp_result_audio(result.get(),&samples,&frames,&rate,&channels));
        write_wav(o,samples,frames,rate,channels);
        return nullptr;
    }catch(const std::exception& ex){std::string error=ex.what();warm.clear();return e->NewStringUTF(error.c_str());}
    catch(...){warm.clear();return e->NewStringUTF("Native inference failed");}
}
