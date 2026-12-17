#pragma once
#include "SessionMeter.h"

namespace SessionMeter {
// Cumulative distribution of runFrame work only. Last bucket is >100 ms.
struct alignas(64) WorkHistogram {
    Counter bins[101]{};
    void clear() { for (auto& v : bins) v.store(0, std::memory_order_relaxed); }
    void add(int64_t ns) {
        if (ns <= 0) return;
        const auto bucket = (ns-1)/1000000;
        bins[bucket < 100 ? bucket : 100].fetch_add(1, std::memory_order_relaxed);
    }
    int p95() const {
        int64_t values[101], total = 0;
        for (int i=0;i<=100;i++) {
            values[i] = bins[i].load(std::memory_order_relaxed);
            total += values[i];
        }
        if (!total) return 0;
        int64_t rank = total - total/20;
        for (int i=0;i<=100;i++) if ((rank-=values[i])<=0) return i+1;
        return 0;
    }
};
inline WorkHistogram histogram[2];
}
