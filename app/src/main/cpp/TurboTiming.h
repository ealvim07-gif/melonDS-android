#pragma once
#include <algorithm>
#include <cstdint>
#include <cerrno>
#include <time.h>

// One clock per emulation worker. Carry only sub-frame wake-up error.
struct TurboTiming {
    int64_t deadline = 0;
    int hz = 0;
    void reset() { deadline = 0; hz = 0; }
    int64_t plan(int target, uint32_t lines, int64_t start, int64_t end) {
        if (target <= 60 || !lines || end < start) { reset(); return 0; }
        const int64_t step = std::clamp<int64_t>(
            int64_t(lines)*1000000000LL/(int64_t(target)*263), 1000000, 16666667);
        if (hz != target || !deadline || start < deadline-step || start-deadline >= step)
            deadline = start;
        hz = target;
        deadline += step;
        if (deadline <= end) {
            // Never sleep when work exceeds the budget, or chase lost time.
            deadline = end;
            return 0;
        }
        return deadline;
    }
    static void waitUntil(int64_t due) {
        const timespec wake{static_cast<time_t>(due/1000000000LL),static_cast<long>(due%1000000000LL)};
        while (clock_nanosleep(CLOCK_MONOTONIC,TIMER_ABSTIME,&wake,nullptr)==EINTR) {}
    }
};

// Only regulate display copies. The core still advances every scanline.
struct TurboDisplay {
    int mode=0, lastProfile=-1, ceiling=60;
    int64_t epoch=0, sum=0;
    unsigned count=0, missed=0, healthy=0;
    void reset() { *this = TurboDisplay{}; }
    int rate(int target, int profile, int64_t now) {
        const int top = profile==1 || profile==3 ? 30 : profile==2 ? 45 : 60;
        if (target!=mode || profile!=lastProfile || !epoch || now-epoch>1000000000LL) {
            reset(); mode=target; lastProfile=profile; ceiling=top; epoch=now;
        }
        if (now-epoch>=250000000 && count) {
            const int64_t budget=1000000000LL/(target>60?target:120);
            const int64_t mean=sum/count;
            // In Maximum, trade six display updates for more CPU/GPU time
            // only when we cannot sustain the DS 8x budget.
            if (profile==1 && target>=480) {
                if (mean > 2089800) { ceiling=24; healthy=0; }
                else if (mean < 1900000) {
                    if (++healthy>=6) { ceiling=30; healthy=0; }
                } else healthy=0;
            } else if (missed*4>=count || mean*100>budget*92) {
                ceiling=std::max(30,ceiling-15); healthy=0;
            } else if (mean*100<budget*70 && missed*10<count) {
                if (++healthy>=6) { ceiling=std::min(top,ceiling+15); healthy=0; }
            } else healthy=0;
            count=missed=0; sum=0; epoch=now;
        }
        return ceiling;
    }
    void observe(int64_t work) {
        if (work<=0 || !epoch) return;
        const int64_t budget=1000000000LL/(mode>60?mode:120);
        sum+=std::min<int64_t>(work,(lastProfile==1 && mode>=480) ? 8359200LL : budget*2);
        ++count;
        if (work>budget) ++missed;
    }
};

struct TurboRewind {
    int64_t last=0;
    bool accept(bool due, bool fast, int seconds, int64_t now) {
        if (!due) return false;
        if (fast && last && now>=last && now-last < int64_t(std::max(1,seconds))*1000000000LL) return false;
        last=now;
        return true;
    }
};
