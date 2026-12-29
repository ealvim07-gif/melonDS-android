// SPDX-License-Identifier: GPL-3.0-or-later
#include "WifiAP.h"
#include "Wifi.h"
#include "Reborn.h"
#include <cassert>
#include <cstdio>
using namespace reborn;
using namespace melonDS;
static int server(unsigned port,int kind){
    int fd=socket(AF_INET,kind,0);assert(fd>=0);
    sockaddr_in sa{};sa.sin_family=AF_INET;sa.sin_addr.s_addr=htonl(INADDR_LOOPBACK);sa.sin_port=htons(port);
    int on=1;setsockopt(fd,SOL_SOCKET,SO_REUSEADDR,&on,sizeof on);
    timeval timeout{2,0};setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof timeout);
    assert(bind(fd,(sockaddr*)&sa,sizeof sa)==0);
    return fd;
}
int main(){
    alarm(10);
    Link link;
    seedless_wifi_callbacks_t callbacks{};
    callbacks.cancel=[](void*){};
    Wifi wifi(callbacks);
    WifiAP ap(&wifi,&link);
    ap.Reset();
    assert(!link.busy());
    B buf[2048]{},tx[2048]{};
    tx[9]=6;tx[12]=0x40;
    memcpy(tx+28,WifiAP::APMac,6);
    for(int i=0;i<256;i++)ap.MSTimer();
    assert(ap.RecvPacket(buf)>0 && buf[12]==0x80);
    assert(!link.busy());
    assert(ap.SendPacket(tx,44)>0);
    assert(link.busy());
    assert(!link.busy(now()+2600));
    int got=ap.RecvPacket(buf);
    const char name[]="Reborn";
    assert(got>20 && buf[12]==0x50 && std::search(buf,buf+got,name,name+6)!=buf+got);
    tx[12]=0xb0;ap.SendPacket(tx,44);assert(ap.RecvPacket(buf)>0 && buf[12]==0xb0);
    tx[12]=0;ap.SendPacket(tx,44);assert(ap.RecvPacket(buf)>0 && buf[12]==0x10);
    puts("Beacon, probe, authentication and association OK");
    B b[1500]{};w16(b+12,0x800);auto ip=b+14;ip[0]=0x45;ip[9]=17;
    auto udp=ip+20;auto boot=udp+8;w16(ip+2,328);w16(udp,68);w16(udp+2,67);w16(udp+4,308);
    boot[0]=1;boot[1]=1;boot[2]=6;w32(boot+236,0x63825363);boot[240]=53;boot[241]=1;boot[242]=1;boot[243]=255;
    tx[12]=8;tx[13]=1;tx[36]=tx[37]=0xaa;tx[38]=3;
    memcpy(tx+42,b+12,330);ap.SendPacket(tx,376);
    assert(ap.RecvPacket(buf)>0 && buf[44+28+242]==2);
    boot[242]=3;link.input(b,342);assert(link.receive(buf)==342&&buf[284]==5);
    w16(b+12,0x806);w16(b+20,1);w32(b+38,0x0a400001);link.input(b,42);
    assert(link.receive(buf)==42&&r16(buf+20)==2);
    puts("DHCP over AP, lease and ARP OK");
    auto waitFrame=[&](){
        for(int i=0;i<300;i++){int n=link.receive(buf);if(n)return n;usleep(1000);}return 0;
    };
    int dns=server(15353,SOCK_DGRAM);
    w16(b+12,0x800);w16(ip+6,0);w16(ip+2,40);w32(ip+12,0x0a400002);w32(ip+16,0x0a400001);
    w16(udp,52000);w16(udp+2,53);w16(udp+4,20);w16(boot,123);
    link.input(b,54);
    sockaddr_in src{};socklen_t len=sizeof src;
    assert(recvfrom(dns,buf,sizeof buf,0,(sockaddr*)&src,&len)==12 && r16(buf)==123);
    buf[2]=128;assert(sendto(dns,buf,12,0,(sockaddr*)&src,len)==12);
    assert(waitFrame()==54 && r16(buf+34)==53 && r16(buf+36)==52000 && buf[44]==128);
    close(dns);puts("Local DNS round trip OK");
    for(int port:{80,443,29900}){
        int fd=server(port==80?18080:port==443?18443:port,SOCK_STREAM);assert(listen(fd,1)==0);
        ip[9]=6;B*t=ip+20;memset(t,0,80);w16(t,50000);w16(t+2,port);w32(t+4,10);t[12]=0x50;t[13]=2;
        w16(ip+2,40);link.input(b,54);
        assert(waitFrame()==54 && buf[47]==18 && r32(buf+42)==11);
        int client=accept(fd,nullptr,nullptr);assert(client>=0);
        w32(t+4,11);w32(t+8,r32(buf+38)+1);t[13]=24;
        memcpy(t+20,"test",4);w16(ip+2,44);link.input(b,58);
        assert(waitFrame()==54 && r32(buf+42)==15);
        assert(recv(client,buf,4,0)==4 && !memcmp(buf,"test",4));
        assert(send(client,"reply",5,0)==5);
        assert(waitFrame()==59 && !memcmp(buf+54,"reply",5));
        link.reset();assert(!link.busy());close(client);close(fd);
    }
    puts("Local TCP transport 80/443/29900 OK");
}