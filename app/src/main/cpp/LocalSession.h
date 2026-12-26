#pragma once
#include <atomic>
#include "SessionMeter.h"
#include <mutex>
#include <shared_mutex>
#include "net/MPInterface.h"

// A callback owns a shared lock through the entire virtual call. Receivers
// may block briefly, so a sender must be allowed to enter concurrently.
namespace LocalSession {
inline std::shared_mutex gate;
inline std::atomic_bool showSecond{false}, fastForward{false}, secondaryStopped{false};
inline std::atomic<unsigned> sent[2]{}, received[2]{};
inline bool radio[2]{};
// Zero inherits the legacy general preference. Separate presets survive player switches.
inline bool setFactor(int id, int factor) {
    if (id < 0 || id > 1 || (factor != 0 && factor != 2 && factor != 3 && factor != 4 && factor != 8 && factor != 16))
        return false;
    SessionMeter::factor[id] = factor;
    return true;
}
inline int request(int id) {
    if (!fastForward.load()) return 60;
    const int selected = showSecond.load() ? 1 : 0;
    if (id != selected && !SessionMeter::paired.load()) return 60;
    const int factor = SessionMeter::factor[selected].load();
    return factor ? factor*60 : SessionMeter::requested.load();
}
inline int target(int id) {
    const int fps = request(id);
    if (!SessionMeter::paired.load()) return fps;
    if (SessionMeter::guarded.load()) return 60;
    // Never run an unbounded radio pair. Keep individual unlimited mode.
    return fps <= 0 ? 120 : fps;
}
inline void enable(bool local) {
    using namespace melonDS;
    std::unique_lock lock(gate);
    const auto target = local ? MPInterface_Local : MPInterface_Dummy;
    if (MPInterface::GetType() != target) {
        MPInterface::Set(target);
        if (local)
            for (int i=0; i<2; ++i)
                if (radio[i]) MPInterface::Get().Begin(i);
    }
    if (!local) radio[1] = false;
    SessionMeter::pair(local && radio[0] && radio[1]);
}
}
