#include "seedlessds/multiplayer.h"
#include <arpa/inet.h>
#include <sys/wait.h>
#include <unistd.h>
#include <cstdio>
#include <cstring>
#include <cassert>

#include "LAN.h"
extern "C" void seedless_mp_bind_wm(void*);
extern "C" int lab_pair_guard();
int main(){
    int ready[2],joined[2];
    assert(pipe(joined)==0);
    assert(pipe(ready)==0);
    auto pid=fork();
    assert(pid>=0);
    const int role=pid?1:2;
    char token='1';
    if (!pid) assert(read(ready[0],&token,1)==1);
    const uint8_t mac[6]={2,0,0,0,0,(uint8_t)role};
    char why[192]={}, state[4096]={};
    const auto owner=inet_addr("127.0.0.1");
    const auto local=pid?owner:inet_addr("127.0.0.2");
    // Invalid device index proves this path only needs the loopback address.
    int rc=seedless_mp_start_direct_report(role,pid?"Principal":"Phantom",local,owner,999999,mac,2,why,sizeof why);
    if(pid) assert(write(ready[1],&token,1)==1);
    if(rc){fprintf(stderr,"P%d: %d %s\n",role,rc,why);return 1;}

    bool paired=false;
    for(int i=0;i<200;++i){
        usleep(25000);
        seedless_mp_snapshot(state,sizeof state);
        if(strstr(state,"\"Principal\"") && strstr(state,"\"Phantom\"")){paired=true;break;}
    }
    fprintf(stderr,"P%d: %s\n",role,state);
    assert(paired);
    seedless_mp_bind_wm(state);
    assert(seedless_mp_game_started(0));
    using namespace melonDS::Platform;
    const unsigned mask=pid?2:1;
    for(int i=0;i<200 && !(MP_WMInfo(state).Peers&mask);++i) usleep(10000);
    for(int i=0;i<300 && lab_pair_guard()!=0;++i) usleep(10000);
    // Synchronize before starting, so neither side can trip the other's guard early.
    assert(lab_pair_guard()==0);
    if(pid) {
        assert(read(joined[0],&token,1)==1);
        assert(write(ready[1],&token,1)==1);
    } else {
        assert(write(joined[1],&token,1)==1);
        assert(read(ready[0],&token,1)==1);
    }
    const int sizes[]={8,32,192,512,1024,1400,2048};
    for(int j=0;j<500;++j){
        unsigned char data[2048];
        int size=sizes[j%7];
        for(int k=0;k<size;++k) data[k]=(unsigned char)(role+17*j+k);
        if((j%60)==role) usleep(70000);
        assert(MP_WMSend(mask,data,size,state)==mask);
        assert(lab_pair_guard()==1);
        melonDS::WMServicePacket packet{};
        int result=0;
        for(int i=0;i<1000 && !(result=MP_WMReceive(packet,state));++i) usleep(2000);
        assert(result>0 && packet.Length==size && lab_pair_guard()==1);
        for(int k=0;k<size;++k) assert(packet.Data[k]==(unsigned char)(3-role+17*j+k));
    }
    fprintf(stderr,"P%d: 500 wireless packets verified\n",role);
    usleep(500000);
    assert(lab_pair_guard()==1);
    usleep(2200000);
    assert(lab_pair_guard()==0);
    usleep(200000);
    seedless_mp_game_stopped();
    assert(seedless_mp_stop()==0);
    assert(lab_pair_guard()==0);
    if(pid){int status=0;assert(waitpid(pid,&status,0)==pid && status==0);}
    return paired?0:2;
}
