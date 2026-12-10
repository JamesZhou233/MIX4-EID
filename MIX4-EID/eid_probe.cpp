// AOSP device build; needs matching Qualcomm proprietary HIDL headers and libs.
#include <vendor/qti/hardware/radio/lpa/1.1/IUimLpa.h>
#include <vendor/qti/hardware/radio/lpa/1.0/IUimLpaResponse.h>
#include <vendor/qti/hardware/radio/lpa/1.1/IUimLpaIndication.h>
#include <hidl/HidlTransportSupport.h>
#include <chrono>
#include <condition_variable>
#include <mutex>
#include <cstdio>
#include <cstring>
using namespace android;
using namespace android::hardware;
namespace V0=vendor::qti::hardware::radio::lpa::V1_0;
namespace V1=vendor::qti::hardware::radio::lpa::V1_1;
struct Reply final : V0::IUimLpaResponse {
 std::mutex mu; std::condition_variable cv; bool done=false; int token;
 explicit Reply(int t):token(t){}
 Return<void> UimLpaHttpTxnCompletedResponse(int32_t,int32_t) override {return Void();}
 Return<void> UimLpaUserResponse(int32_t t,const V0::UimLpaUserResp& r) override {
   if(t!=token || static_cast<int>(r.event)!=8) return Void();
   std::lock_guard<std::mutex> lock(mu);
   printf("token=%d event=%d result=%d eid_bytes=%zu\n",t,(int)r.event,(int)r.result,r.eid.size());
   // Do not disclose full EID by default; show last 4 bytes only.
   if(r.eid.size()) {printf("EID tail (hex): "); for(size_t i=r.eid.size()>4?r.eid.size()-4:0;i<r.eid.size();++i) printf("%02x",(unsigned)r.eid[i]); puts("");}
   done=true;cv.notify_all();return Void();
 }
};
struct Ind final : V1::IUimLpaIndication {
 Return<void> UimLpaAddProfileProgressIndication(const V0::UimLpaAddProfileProgressInd&) override {return Void();}
 Return<void> UimLpaHttpTxnIndication(const V0::UimLpaHttpTransactionInd&) override {return Void();}
 Return<void> UimLpaAddProfileProgressIndication_1_1(const V1::UimLpaAddProfileProgressIndV1_1&) override {return Void();}
};
int main(int argc,char**argv){
 if(argc!=3 || (strcmp(argv[1],"--inspect") && strcmp(argv[1],"--eid-accept-callback-risk")) || (strcmp(argv[2],"0") && strcmp(argv[2],"1"))){
  fprintf(stderr,"Usage: eid_probe --inspect|--eid-accept-callback-risk 0|1\n");return 2;
 }
 configureRpcThreadpool(2,false);
 const char* name=argv[2][0]=='0'?"UimLpa0":"UimLpa1";
 auto hal=V1::IUimLpa::tryGetService(name);
 if(!hal){fprintf(stderr,"%s not accessible; HAL/SELinux/transport unavailable\n",name);return 3;}
 printf("%s resolved\n",name);
 if(!strcmp(argv[1],"--inspect")) {auto p=hal->ping(); printf("ping transport=%s\n",p.isOk()?"OK":"FAIL");return p.isOk()?0:4;}
 // setCallback can replace a pre-existing client, even though no profile is written.
 // Do not run with active LPA clients. No reset, download, switch or clear callbacks.
 int token=7200+(argv[2][0]-'0');
 sp<Reply> reply=new Reply(token); sp<Ind> ind=new Ind;
 auto cb=hal->setCallback(reply,ind);
 if(!cb.isOk()){fprintf(stderr,"callback transport failed\n");return 5;}
 V0::UimLpaUserReq req{}; req.event=static_cast<decltype(req.event)>(8);
 auto sent=hal->UimLpaUserRequest(token,req);
 if(!sent.isOk()){fprintf(stderr,"request transport failed\n");return 6;}
 std::unique_lock<std::mutex> lock(reply->mu);
 if(!reply->cv.wait_for(lock,std::chrono::seconds(20),[&]{return reply->done;})){
  fprintf(stderr,"EID response timeout (not proof of absent hardware)\n");return 7;
 }
 return 0;
}
