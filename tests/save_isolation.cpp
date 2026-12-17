#include "SessionMeter.h"
#include <cerrno>
#include <cassert>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <thread>
#include "SaveManager.h"

namespace melonDS::Platform {
#include "PlatformSync.inc"
void Log(LogLevel, const char*, ...) {}
struct Thread { std::thread worker; };
Thread* Thread_Create(std::function<void()> fn) { return new Thread{std::thread(fn)}; }
void Thread_Wait(Thread* t) { t->worker.join(); }
void Thread_Free(Thread* t) { delete t; }
void Sleep(u64 us) { usleep(us); }
FileHandle* OpenFile(const std::string& path, FileMode mode) {
    return reinterpret_cast<FileHandle*>(fopen(path.c_str(), mode == FileMode::Write ? "wb" : "rb"));
}
bool CloseFile(FileHandle* f) { return fclose(reinterpret_cast<FILE*>(f)) == 0; }
u64 FileWrite(const void* data, u64 n, u64 count, FileHandle* f) {
    return fwrite(data, n, count, reinterpret_cast<FILE*>(f));
}
u64 FileRead(void* data, u64 n, u64 count, FileHandle* f) {
    return fread(data, n, count, reinterpret_cast<FILE*>(f));
}
u64 FileLength(FileHandle* f) {
    auto file = reinterpret_cast<FILE*>(f);
    fseek(file, 0, SEEK_END);
    auto size = ftell(file);
    rewind(file);
    return size;
}
}
int main() {
    char path[]="/tmp/melonds-save-XXXXXX";
    assert(mkdtemp(path));
    const auto dir = std::filesystem::path(path);
    const auto one = dir/"primary.sav", two = dir/"secondary.sav";
    u8 a[]={'A'}, b[]={'B'};
    {
        SaveManager first(one.string(),true,0), second(two.string(),true);
        first.RequestFlush(a,1,0,1);
        assert(first.FlushAndVerify(a,1));
        assert(!first.FlushAndVerify(b,1));
        second.RequestFlush(b,1,0,1);
        second.CheckFlush();
    }
    assert(std::ifstream(one).get()=='A' && std::ifstream(two).get()=='B');
    {
        SaveManager second(two.string(),true);
        second.RequestFlush(a,1,0,1);
        second.CheckFlush();
        // Block creation of the staging file with a nonempty directory.
        auto tmp = two.string()+".tmp";
        std::filesystem::create_directory(tmp);
        std::ofstream(tmp+"/block") << "x";
        second.FlushSecondaryBuffer();
        assert(second.NeedsFlush() && std::ifstream(two).get()=='B');
        std::filesystem::remove_all(tmp);
        second.FlushSecondaryBuffer();
        assert(!second.NeedsFlush() && std::ifstream(two).get()=='A');
    }
    for (int i=0;i<20;++i) {
        SaveManager primary(one.string(),true,0);
        SaveManager secondary(two.string(),true,1);
        std::thread peer([&]{ secondary.RequestFlush(b,1,0,1); assert(secondary.FlushAndVerify(b,1)); });
        primary.RequestFlush(a,1,0,1);
        assert(primary.FlushAndVerify(a,1));
        peer.join();
        assert(!std::filesystem::exists(one.string()+".tmp"));
        assert(!std::filesystem::exists(two.string()+".tmp"));
    }
    std::filesystem::remove_all(dir);
}
