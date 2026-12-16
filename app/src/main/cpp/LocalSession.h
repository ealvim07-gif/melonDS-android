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
// Nonpositive means unlimited. Hidden players and paired radios run normally.
inline int target(int id) {
    if (!fastForward.load() || SessionMeter::paired.load() || showSecond.load() != (id == 1))
        return 60;
    return SessionMeter::requested.load();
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
