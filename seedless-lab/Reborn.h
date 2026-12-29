// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once
#include <array>
#include <atomic>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <deque>
#include <vector>
#include <unistd.h>
#include <sys/socket.h>
#include <netinet/in.h>
#include <poll.h>
#include <errno.h>
#include <chrono>
namespace reborn {
using B=uint8_t;
using Bytes=std::vector<B>;
static unsigned r16(const B*p){return (unsigned(p[0])<<8)|p[1];}
static uint32_t r32(const B*p){return (r16(p)<<16)|r16(p+2);}
static void w16(B*p,unsigned n){p[0]=n>>8;p[1]=n;}
static void w32(B*p,uint32_t n){w16(p,n>>16);w16(p+2,n);}
static unsigned checksum(const B*p,int n,unsigned sum=0){
    while(n>1){sum+=r16(p);p+=2;n-=2;}
    if(n)sum+=*p<<8;
    while(sum>>16)sum=(sum&65535)+(sum>>16);
    return (~sum)&65535;
}
static uint64_t now(){return std::chrono::duration_cast<std::chrono::milliseconds>(
    std::chrono::steady_clock::now().time_since_epoch()).count();}
struct Flow{
    int fd=-1;
    unsigned client=0,port=0;
    uint32_t seq=0,ack=0,ip=0,remote=0;
    bool connecting=false,ready=false,fin=false,closed=false;
    uint64_t last=0,sent=0;
    Bytes pending;
    void reset(){if(fd>=0)::close(fd);*this=Flow{};}
};
class Link{
    std::atomic<uint64_t> lastTraffic{0};
    static constexpr uint32_t host=0x0A400001, guest=0x0A400002;
    const B hw[6]={2,0,0,0x64,0,1};
    B mac[6]={};
    std::deque<Bytes> q;
    Flow flows[8];
    int dns=-1;
    unsigned dnsPort=0;
    uint32_t dnsIp=0,dnsSrc=0;
    uint64_t lastPoll=0;
    unsigned id=0;
    static sockaddr_in local(unsigned port){
        sockaddr_in sa{};sa.sin_family=AF_INET;sa.sin_addr.s_addr=htonl(INADDR_LOOPBACK);
        sa.sin_port=htons(port);return sa;
    }
    void emit(Bytes b){if(q.size()<48 && b.size()<=1514)q.push_back(std::move(b));}
    Bytes frame(uint32_t src,uint32_t dst,unsigned proto,size_t len){
        Bytes b(34+len);
        B*p=b.data();
        if(dst==0xffffffff)memset(p,255,6);else memcpy(p,mac,6);
        memcpy(p+6,hw,6);w16(p+12,0x800);
        p+=14;p[0]=0x45;w16(p+2,20+len);w16(p+4,++id);p[8]=64;p[9]=proto;
        w32(p+12,src);w32(p+16,dst);w16(p+10,checksum(p,20));return b;
    }
    void udp(uint32_t src,uint32_t dst,unsigned a,unsigned b,const B*data,size_t n){
        auto out=frame(src,dst,17,8+n);auto p=out.data()+34;
        w16(p,a);w16(p+2,b);w16(p+4,n+8);memcpy(p+8,data,n);emit(std::move(out));
    }
    void dhcp(const B*d,int n){
        if(n<240||d[0]!=1||r32(d+236)!=0x63825363)return;
        int type=0;
        for(int i=240;i<n;){
            unsigned op=d[i++];if(op==255)break;if(!op)continue;
            if(i>=n)return;
            int len=d[i++];if(i+len>n)return;
            if(op==53 && len==1)type=d[i];
            i+=len;
        }
        if(type!=1&&type!=3)return;
        B b[300]={};memcpy(b,d,8);b[0]=2;w32(b+16,guest);w32(b+20,host);
        memcpy(b+28,d+28,16);w32(b+236,0x63825363);
        b[240]=53;b[241]=1;b[242]=type==1?2:5;
        int i=243;
        auto option=[&](int k,uint32_t v){b[i++]=k;b[i++]=4;w32(b+i,v);i+=4;};
        option(54,host);option(51,86400);option(1,0xffffff00);option(3,host);option(6,host);
        b[i]=255;udp(host,0xffffffff,67,68,b,sizeof b);
    }
    void reply(Flow& f,unsigned flags,const B*data=nullptr,int len=0){
        auto out=frame(f.remote,f.ip,6,20+len);B*p=out.data()+34;
        w16(p,f.port);w16(p+2,f.client);w32(p+4,f.seq);w32(p+8,f.ack);
        p[12]=0x50;p[13]=flags;w16(p+14,16384);
        if(len)memcpy(p+20,data,len);
        unsigned pseudo=26+len+r16(p-8)+r16(p-6)+r16(p-4)+r16(p-2);
        w16(p+16,checksum(p,20+len,pseudo));
        if(len || (flags&3)){
            f.pending=out;f.sent=now();f.seq+=len+((flags&3)?1:0);
        }
        emit(std::move(out));
    }
    void tcp(const B*p,int n,uint32_t src,uint32_t dst){
        if(n<20)return;
        unsigned port=r16(p+2),c=r16(p),flags=p[13],header=(p[12]>>4)*4;
        if(header<20||header>unsigned(n))return;
        unsigned localPort=port==80?18080:port==443?18443:port;
        if(port!=80&&port!=443&&port!=29900&&port!=29901&&port!=28910)return;
        Flow* selected=nullptr;
        for(auto&f:flows)if(f.fd>=0&&f.client==c&&f.port==port&&f.remote==dst&&f.ip==src)selected=&f;
        if(flags&4){if(selected)selected->reset();return;}
        if(flags&2){
            if(selected){
                if(!selected->pending.empty())emit(selected->pending);
                return;
            }
            for(auto&f:flows)if(f.fd<0){selected=&f;break;}
            if(!selected)return;
            auto&f=*selected;
            f.fd=socket(AF_INET,SOCK_STREAM|SOCK_NONBLOCK|SOCK_CLOEXEC,0);
            if(f.fd<0)return;
            f.client=c;f.port=port;f.ip=src;f.remote=dst;
            f.seq=uint32_t(now())+c;f.ack=r32(p+4)+1;f.last=now();
            auto addr=local(localPort);
            int rc=connect(f.fd,(sockaddr*)&addr,sizeof addr);
            if(rc<0&&errno!=EINPROGRESS){reply(f,20);f.reset();return;}
            f.connecting=true;return;
        }
        if(!selected||selected->connecting)return;
        auto&f=*selected;f.last=now();
        if((flags&16)&&r32(p+8)==f.seq){f.pending.clear();f.ready=true;}
        int bytes=n-header;
        if(bytes||flags&1){
            if(r32(p+4)!=f.ack){reply(f,16);return;}
            if(bytes){
                auto wrote=send(f.fd,p+header,bytes,MSG_NOSIGNAL);
                if(wrote>0)f.ack+=wrote;
                if(wrote!=bytes){reply(f,16);return;}
            }
            if(flags&1){++f.ack;shutdown(f.fd,SHUT_WR);f.closed=true;}
            reply(f,16);
        }
        if(f.closed&&f.fin&&f.pending.empty())f.reset();
    }
    void pump(){
        uint64_t t=now();if(t==lastPoll)return;lastPoll=t;
        B buf[1400];
        if(dns>=0){
            auto n=recv(dns,buf,sizeof buf,0);
            if(n>0)udp(dnsSrc,dnsIp,53,dnsPort,buf,n);
        }
        for(auto&f:flows){
            if(f.fd<0)continue;
            if(t-f.last>60000){f.reset();continue;}
            if(f.connecting){
                pollfd d{f.fd,POLLOUT,0};if(poll(&d,1,0)<=0)continue;
                int err=0;socklen_t l=sizeof err;
                if(getsockopt(f.fd,SOL_SOCKET,SO_ERROR,&err,&l)||err){reply(f,20);f.reset();continue;}
                f.connecting=false;reply(f,18);continue;
            }
            if(!f.pending.empty()){
                if(t-f.sent>450){emit(f.pending);f.sent=t;}
                continue;
            }
            if(!f.ready||f.fin)continue;
            auto n=recv(f.fd,buf,1024,0);
            if(n>0){f.last=t;reply(f,24,buf,n);}
            else if(!n){reply(f,17);f.fin=true;}
            else if(errno!=EAGAIN&&errno!=EWOULDBLOCK&&errno!=EINTR){reply(f,20);f.reset();}
        }
    }
public:
    void activity(){lastTraffic.store(now(),std::memory_order_relaxed);}
    bool busy(uint64_t at=now()) const{
        const auto stamp=lastTraffic.load(std::memory_order_relaxed);
        return stamp && (at<=stamp || at-stamp<2500);
    }
    ~Link(){reset();}
    void reset(){
        for(auto&f:flows)f.reset();
        if(dns>=0)::close(dns);
        dns=-1;q.clear();lastTraffic.store(0,std::memory_order_relaxed);
    }
    void input(const B*b,int n){
        if(n<14||n>1514)return;
        activity();
        memcpy(mac,b+6,6);
        if(r16(b+12)==0x806&&n>=42&&r16(b+20)==1&&r32(b+38)==host){
            Bytes out(b,b+42);B*p=out.data();memcpy(p,mac,6);memcpy(p+6,hw,6);
            w16(p+20,2);memcpy(p+22,hw,6);w32(p+28,host);memcpy(p+32,b+22,10);emit(std::move(out));return;
        }
        if(n<34||r16(b+12)!=0x800)return;
        auto ip=b+14;int head=(ip[0]&15)*4,total=r16(ip+2);
        if((ip[0]>>4)!=4||head<20||total<head||total>n-14||(r16(ip+6)&0x3fff))return;
        auto p=ip+head;int size=total-head;
        auto src=r32(ip+12),dst=r32(ip+16);
        if(ip[9]==6&&dst==host){tcp(p,size,src,dst);return;}
        if(ip[9]!=17||size<8||r16(p+4)>unsigned(size)||r16(p+4)<8)return;
        int len=r16(p+4)-8;
        if(r16(p+2)==67)dhcp(p+8,len);
        if(r16(p+2)==53&&len>=12&&dst==host){
            if(dns<0){
                dns=socket(AF_INET,SOCK_DGRAM|SOCK_NONBLOCK|SOCK_CLOEXEC,0);
                auto addr=local(15353);
                if(dns<0||connect(dns,(sockaddr*)&addr,sizeof addr)){if(dns>=0)::close(dns);dns=-1;return;}
            }
            dnsPort=r16(p);dnsSrc=dst;dnsIp=src;send(dns,p+8,len,MSG_NOSIGNAL);
        }
    }
    int receive(B*out){
        if(q.empty())pump();
        if(q.empty())return 0;
        activity();
        int n=q.front().size();memcpy(out,q.front().data(),n);q.pop_front();return n;
    }
};
}
