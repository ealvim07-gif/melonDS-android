set -eu
d=$(mktemp -d)
gcc -Ithird_party/enet/include -DHAS_FCNTL=1 -DHAS_POLL=1 -DHAS_GETADDRINFO=1 -DHAS_GETNAMEINFO=1 -DHAS_INET_PTON=1 -DHAS_INET_NTOP=1 -DHAS_MSGHDR_FLAGS=1 -DHAS_SOCKLEN_T=1 -fPIC -shared third_party/enet/{callbacks,compress,host,list,packet,peer,protocol,unix}.c -o "$d/libtestenet.so"
g++ -std=c++17 -ffunction-sections -fdata-sections -Wl,--gc-sections -pthread -Iinclude -Ithird_party/enet/include -Ithird_party/melonds_wifi "$1" src/wifi/{wifi_session,wifi_platform}.cpp third_party/melonds_wifi/LAN.cpp "$d/libtestenet.so" -o "$d/pair"
timeout 30 "$d/pair"
