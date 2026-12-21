#pragma once
#include <cstdint>

// Only presentation copies are optional. Never skip an NDS frame.
struct FrameUploadPolicy {
    int64_t next = 0;
    int64_t work = 0;
    int remaining = 0;
    bool wasHidden = true;
    int previousProfile = -1, previousManual = -2;
    bool previousFast = false, pressure = false;

    void observe(int64_t ns) {
        if (ns > 0 && ns < 150000000)
            work = work ? (work * 7 + ns) / 8 : ns;
    }
    bool show(bool hidden, bool fast, int profile, int manual, int64_t now) {
        if (hidden) { wasHidden = true; remaining = 0; next = 0; return false; }
        if (wasHidden || previousProfile != profile || previousManual != manual || previousFast != fast) { wasHidden = false; remaining = 0; next = 0; }
        previousProfile = profile; previousManual = manual; previousFast = fast;
        pressure = work > (pressure ? 13500000 : 16000000);
        if (manual < 0 && fast) {
            // A wall-clock cap alone skips nothing when emulation falls below
            // presentation rate. Bound visible work in the two speed profiles.
            const bool optimize = profile == 1 || profile == 2;
            if (optimize && remaining > 0) { --remaining; return false; }
            if (!upload(false,true,now,profile == 1 ? 30 : (profile == 2 ? 45 : 60))) return false;
            remaining = optimize && pressure ? 1 : 0;
            return true;
        }
        next = 0;
        int gap = manual;
        if (manual < 0) {
            gap = profile == 3 ? 1 : 0;
            if (profile == 1 || profile == 2)
                gap = work > 26000000 ? 2 : work > 16000000 ? 1 : 0;
        }
        if (remaining > 0 && gap > 0) { --remaining; return false; }
        remaining = gap;
        return true;
    }
    bool upload(bool hidden, bool fast, int64_t nowNs, int rate = 60) {
        if (hidden) return false;
        if (!fast) {
            next = 0;
            return true;
        }
        const int64_t period = 1000000000LL / rate;
        if (nowNs < next) return false;
        next = (nowNs - next >= period ? nowNs : next) + period;
        return true;
    }
};
