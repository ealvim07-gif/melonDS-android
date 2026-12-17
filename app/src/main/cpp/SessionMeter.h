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
    Counter frames{}, presented{}, cycles{}, cpu{}, render{}, wait{}, last{};
    Counter drops{}, timeouts{}, acks{}, egl{}, jni{}, writes{}, errors{};
    std::atomic<int> jit{-1}, renderer{-1}, loaded{0};
    void reset() {
        semaphoreNs=0; mutexNs=0; hidden=0; threaded=0; uploads=0; rewindDraws=0;
        gpuNs=0; gpuSamples=0; repeats=0;
        omitted=0; wireless=0; pacing=0; compiles=0; invalidations=0; fastMem=-1; block=-1;
        samples=0;
        for (auto& part : parts) part=0;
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
inline std::atomic<unsigned> generation{0};
inline void rearm() {
    guarded = false;
    ++generation;
}
// One owner per emulation thread. Isolated timeouts are normal on the radio.
inline void checkHealth(int id) {
    static thread_local unsigned epoch = 0, consecutive = 0;
    static thread_local int64_t previous = 0;
    const auto current = generation.load();
    const auto timeouts = player[id].timeouts.load();
    if (epoch != current || timeouts <= previous) consecutive = 0;
    else if (++consecutive >= 3) guarded = true;
    previous = timeouts;
    epoch = current;
}
inline Counter benchmarkUntil{};
inline std::condition_variable advanced;
inline std::mutex progress;
inline Counter baseline[2]{};
inline void pair(bool ready) {
    std::lock_guard<std::mutex> lock(progress);
    if (ready && !paired.load()) {
        rearm();
        for(int i=0;i<2;++i) baseline[i]=player[i].cycles.load();
    }
    paired=ready;
    advanced.notify_all();
}
// Bound catch-up without holding the radio gate or blocking a peer indefinitely.
inline void pace(int id) {
    if(!paired.load()) return;
    checkHealth(id);
    const auto start=ns();
    const int other=1-id;
    auto lead=[&] {
        return player[id].cycles.load()-baseline[id].load()-
              (player[other].cycles.load()-baseline[other].load());
    };
    std::unique_lock<std::mutex> lock(progress);
    advanced.notify_one();
    if (lead() <= 2*560190) return;
    advanced.wait_for(lock, std::chrono::milliseconds(16), [&] {
        return !paired.load() || lead() <= 2*560190;
    });
    auto elapsed=ns()-start;
    player[id].wait+=elapsed;
    player[id].pacing+=elapsed;
}
}
