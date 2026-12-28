#pragma once
#include <cstdint>
#include <atomic>
namespace Turbo28 {
enum : unsigned { Light=1, Hints=2, Quiet=4, Adreno=8, Monitor=16, Rows=32 };
inline std::atomic<unsigned> options{0};
inline std::atomic<int> cpu[2]{{-1},{-1}};
inline std::atomic<int64_t> coreSamples[2][9]{};
inline void sampleCore(int id,int n) {
    cpu[id].store(n,std::memory_order_relaxed);
    if(n>=0) coreSamples[id][n<8?n:8].fetch_add(1,std::memory_order_relaxed);
}
inline bool on(unsigned bit) { return (options.load(std::memory_order_relaxed)&bit)!=0; }
inline constexpr bool highSpeed(int fps) { return fps<=0 || fps>=480; }
inline bool groupedRows(int fps, bool software, bool paired) {
    return highSpeed(fps) && software && !paired && on(Rows);
}
inline bool mute(int fps) { return on(Quiet) && (fps>60 || fps<=0); }

// Sum actual work for a short fixed-size block. No sleeping or CPU pinning.
struct HintBlock {
    int rate=60, width=1, count=0;
    int64_t sum=0;
    void reset() { count=0; sum=0; }
    template<class Session>
    void send(Session* session,int fps,int64_t ns) {
        if (!session) { reset(); rate=60; width=1; return; }
        int n = on(Hints) ? (highSpeed(fps) ? 4 : (fps>=240 ? 2 : 1)) : 1;
        if (rate!=fps || width!=n) {
            reset(); rate=fps; width=n;
            session->updateTargetWorkDuration(fps>0 ? (1000000000LL*n)/fps : 1000000LL*n);
        }
        if (ns<=0) return;
        sum+=ns;
        if (++count==width) {
            session->reportActualWorkDuration(sum);
            reset();
        }
    }
};
}
