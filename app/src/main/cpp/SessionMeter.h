#pragma once
#include <atomic>
#include <chrono>
#include <cstdint>
#include <thread>
#include <condition_variable>
#include <mutex>
#include <time.h>

namespace SessionMeter {
using Counter = std::atomic<int64_t>;
struct Player {
    Counter semaphoreNs{}, mutexNs{}, hidden{}, threaded{}, uploads{}, rewindDraws{};
    Counter gpuNs{}, gpuSamples{}, repeats{};
    Counter omitted{}, wireless{}, pacing{}, compiles{}, invalidations{}, fastMem{-1}, block{-1};
    Counter samples{}, parts[14]{};
    Counter displayLimit{}, overBudget{}, stalls{}, rewindDeferred{}, lateWake{};
    Counter frames{}, presented{}, cycles{}, cpu{}, render{}, wait{}, last{};
    Counter drops{}, timeouts{}, acks{}, egl{}, jni{}, writes{}, errors{};
    std::atomic<int> jit{-1}, renderer{-1}, loaded{0};
    void reset() {
        semaphoreNs=0; mutexNs=0; hidden=0; threaded=0; uploads=0; rewindDraws=0;
        gpuNs=0; gpuSamples=0; repeats=0;
        omitted=0; wireless=0; pacing=0; compiles=0; invalidations=0; fastMem=-1; block=-1;
        samples=0;
        for (auto& part : parts) part=0;
        displayLimit=0; overBudget=0; stalls=0; rewindDeferred=0; lateWake=0;
        frames=0; presented=0; cycles=0; cpu=0; render=0; wait=0; last=0;
        drops=0; timeouts=0; acks=0; egl=0; jni=0; writes=0; errors=0;
        jit=-1; renderer=-1; loaded=0;
    }
};
inline Player player[2];
// Only the worker executing this instance owns the attribution for a frame.
inline thread_local Player* measuring = nullptr;
inline int64_t ns(clockid_t clock=CLOCK_MONOTONIC) {
    timespec t{};
    clock_gettime(clock,&t);
    return int64_t(t.tv_sec)*1000000000+t.tv_nsec;
}
inline std::atomic<int> profile{0}, skip{-1}, requested{60};
inline std::atomic_bool paired{false}, guarded{false};
inline std::atomic<int> factor[2]{};
// Protected by the existing pacing mutex. Require progress on BOTH workers
// before retrying a coordinated speed. Repeated failures back off to 24s at 60 Hz.
inline std::mutex progress;
inline unsigned consecutive[2]{}, healthy[2]{}, retryFrames = 180;
inline int64_t previous[2]{}, previousDrops[2]{};
inline void resetHealthLocked() {
    guarded = false;
    retryFrames = 180;
    for (int i=0; i<2; ++i) {
        consecutive[i] = healthy[i] = 0;
        previous[i] = player[i].timeouts.load();
        previousDrops[i] = player[i].drops.load();
    }
}
inline void rearm() {
    std::lock_guard<std::mutex> lock(progress);
    resetHealthLocked();
}
inline void checkHealthLocked(int id) {
    const auto count = player[id].timeouts.load();
    const auto drops = player[id].drops.load();
    const bool timedOut = count > previous[id];
    const bool lost = drops > previousDrops[id];
    previous[id] = count;
    previousDrops[id] = drops;
    if (guarded.load()) {
        if (timedOut || lost) {
            healthy[0] = healthy[1] = 0;
        } else {
            if (healthy[id] < retryFrames) ++healthy[id];
            if (healthy[0] >= retryFrames && healthy[1] >= retryFrames) {
                if (retryFrames < 1440) retryFrames *= 2;
                guarded = false;
            }
        }
    } else if (!timedOut) {
        consecutive[id] = 0;
    } else if (++consecutive[id] >= 3) {
        consecutive[0] = consecutive[1] = healthy[0] = healthy[1] = 0;
        guarded = true;
    }
}
inline void checkHealth(int id) {
    std::lock_guard<std::mutex> lock(progress);
    checkHealthLocked(id);
}
inline Counter benchmarkUntil{};
inline std::condition_variable advanced;
inline Counter baseline[2]{};
// Each peer frame may release the other worker once while waiting for a
// packet. Multiple polls within that same frame cannot mint more credit.
inline bool receiving[2]{}, assisted[2]{};
struct RadioReceive {
    const int id;
    explicit RadioReceive(int i) : id(i) {
        std::lock_guard<std::mutex> lock(progress);
        receiving[id]=true;
        if (!assisted[id]) advanced.notify_all();
    }
    ~RadioReceive() {
        std::lock_guard<std::mutex> lock(progress);
        receiving[id]=false;
    }
    RadioReceive(const RadioReceive&)=delete;
    RadioReceive& operator=(const RadioReceive&)=delete;
};
inline bool canAdvanceLocked(int id, int64_t lead) {
    if (!paired.load() || lead <= 2*560190) return true;
    const int peer=1-id;
    if (!receiving[peer] || assisted[peer]) return false;
    assisted[peer]=true;
    return true;
}
inline void pair(bool ready) {
    std::lock_guard<std::mutex> lock(progress);
    if (ready && !paired.load()) {
        resetHealthLocked();
        assisted[0]=assisted[1]=false;
        for(int i=0;i<2;++i) baseline[i]=player[i].cycles.load();
    }
    paired=ready;
    advanced.notify_all();
}
// Bound catch-up without holding the radio gate or blocking a peer indefinitely.
inline void pace(int id) {
    if(!paired.load()) return;
    const auto start=ns();
    const int other=1-id;
    auto lead=[&] {
        return player[id].cycles.load()-baseline[id].load()-
              (player[other].cycles.load()-baseline[other].load());
    };
    std::unique_lock<std::mutex> lock(progress);
    if (!paired.load()) return;
    checkHealthLocked(id);
    assisted[id]=false;
    advanced.notify_all();
    if (canAdvanceLocked(id,lead())) return;
    advanced.wait_for(lock, std::chrono::milliseconds(16), [&] {
        return canAdvanceLocked(id,lead());
    });
    auto elapsed=ns()-start;
    player[id].wait+=elapsed;
    player[id].pacing+=elapsed;
}
}
