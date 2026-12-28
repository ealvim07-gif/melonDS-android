#pragma once
#include <cstdint>
#include "TurboTiming.h"
#include "Turbo28.h"

// Only presentation copies are optional. Never skip an NDS frame.
struct FrameUploadPolicy {
    TurboDisplay turbo;
    int displayLimit=0;
    int64_t lastHighSpeedDraw = 0;
    int64_t next = 0;
    int64_t work = 0;
    int remaining = 0;
    bool lightActive=false;
    int lightHz=20;
    unsigned slowFrames=0, stableChecks=0;
    int64_t reviewAt=0;
    bool wasHidden = true;
    int previousProfile = -1, previousManual = -2;
    bool previousFast = false, pressure = false;

    void observe(int64_t ns) {
        if (lightActive && ns>=12000000 && slowFrames<3) ++slowFrames;
        if (displayLimit) turbo.observe(ns);
        if (ns > 0 && ns < 150000000)
            work = work ? (work * 7 + ns) / 8 : ns;
    }
    bool show(bool hidden, bool fast, int profile, int manual, int64_t now, int target=0, bool light=false) {
        const bool reduced=light && !hidden && manual<0 && fast && Turbo28::highSpeed(target);
        if (lightActive!=reduced) {
            next=0; remaining=0; lastHighSpeedDraw=0; turbo.reset(); lightActive=reduced;
            slowFrames=stableChecks=0; lightHz=20; reviewAt=now+250000000; work=0;
        }
        if (reduced) {
            // EWMA of the actual emulation cost, with hysteresis. Keep the
            // existing low-cost path when the frame budget is tight.
            if (now >= reviewAt && work>0) {
                reviewAt=now+250000000;
                if (work>7000000 || slowFrames>=3) {
                    lightHz=20; stableChecks=0;
                } else if (stableChecks<1) ++stableChecks;
                else if (work<3500000) lightHz=30;
                else if ((lightHz==20 && work<5500000) || (lightHz==30 && work>4500000)) lightHz=24;
                slowFrames=0;
            }
            displayLimit=lightHz;
            wasHidden=false;
            previousProfile=profile; previousFast=fast; previousManual=manual;
            return upload(false,true,now,displayLimit);
        }
        displayLimit=0;
        const bool high = !hidden && fast && manual < 0 && profile == 0 && target >= 480;
        if (!high && lastHighSpeedDraw) { lastHighSpeedDraw=0; next=0; remaining=0; }
        if (hidden || !fast || manual>=0) turbo.reset();
        if (hidden) { wasHidden = true; remaining = 0; next = 0; return false; }
        if (wasHidden || previousProfile != profile || previousManual != manual || previousFast != fast) { wasHidden = false; remaining = 0; next = 0; }
        previousProfile = profile; previousManual = manual; previousFast = fast;
        pressure = work > (pressure ? 13500000 : 16000000);
        if (manual < 0 && fast) {
            const int oldRate=turbo.ceiling;
            displayLimit=turbo.rate(target,profile,now);
            // Balanced 8x/16x: avoid back-to-back expensive draws under load.
            // Release the extra gap after 50ms, even if frames are very slow.
            if (high) {
                displayLimit=30;
                if (lastHighSpeedDraw && pressure && remaining > 0 &&
                    now >= lastHighSpeedDraw && now-lastHighSpeedDraw < 50000000) {
                    --remaining;
                    return false;
                }
                if (!lastHighSpeedDraw) next=0;
                if (!upload(false,true,now,displayLimit)) { remaining=0; return false; }
                lastHighSpeedDraw=now;
                remaining=1;
                return true;
            }
            if (displayLimit!=oldRate) next=0;
            // A wall-clock cap alone skips nothing when emulation falls below
            // presentation rate. Bound visible work in the two speed profiles.
            const bool optimize = profile == 1 || profile == 2;
            if (optimize && remaining > 0) { --remaining; return false; }
            if (!upload(false,true,now,displayLimit)) return false;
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
