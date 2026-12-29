#include "seedlessds/multiplayer.h"
#include <arpa/inet.h>
#include <sys/wait.h>
#include <unistd.h>
#include <cstdio>
#include <cstring>
#include <cassert>

int main(){
    int ready[2];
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
    usleep(200000);
    seedless_mp_stop();
    if(pid){int status=0;assert(waitpid(pid,&status,0)==pid && status==0);}
    return paired?0:2;
}
