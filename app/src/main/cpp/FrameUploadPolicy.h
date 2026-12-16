#pragma once
#include <cstdint>

// Only presentation copies are optional. Never skip an NDS frame.
struct FrameUploadPolicy {
    int64_t next = 0;
    bool upload(bool hidden, bool fast, int64_t nowNs) {
        if (hidden) return false;
        if (!fast) {
            next = 0;
            return true;
        }
        constexpr int64_t period = 1000000000LL / 60;
        if (nowNs < next) return false;
        next = (nowNs - next >= period ? nowNs : next) + period;
        return true;
    }
};
