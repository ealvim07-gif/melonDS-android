#include "Turbo28.h"
#include "TurboTiming.h"
#include "WorkHistogram.h"
#include "LocalSession.h"
#include <android/api-level.h>
#include <unistd.h>
#include "performancehint/NdkPerformanceHintManager.h"
#include "ROMList.h"
// JNI bindings for the secondary emulator instance (instance 1), used for local multiplayer.
// The primary instance (instance 0) is still handled by MelonDSAndroidJNI.cpp, which is left untouched.
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <jni.h>
#include <pthread.h>
#include <time.h>
#include <atomic>
#include <chrono>
#include <cmath>
#include <memory>
#include <optional>
#include <string>
#include <MelonDS.h>
#include <RomGbaSlotConfig.h>
#include "AndroidMelonEventMessenger.h"
#include "MelonDSAndroidCameraHandler.h"

// Defined in MelonDSAndroidJNI.cpp (camera handler created when the primary instance is set up)
extern MelonDSAndroidCameraHandler* androidCameraHandler;

namespace
{
    constexpr int kSecondaryInstanceId = 1;

    pthread_t secondaryThread;
    pthread_mutex_t secondaryMutex;
    pthread_cond_t secondaryCond;

    bool secondaryStarted = false;
    bool secondaryStop = false;
    bool secondaryPaused = false;
    std::atomic_bool secondaryReallyPaused(false);
    int secondaryObservedFrames = 0;
    std::atomic<float> secondaryFps{0};
    bool bootFinished, bootOk;

    double secondaryNowMs()
    {
        timespec now;
        clock_gettime(CLOCK_MONOTONIC, &now);
        return (now.tv_sec * 1000.0) + now.tv_nsec / 1000000.0;
    }

    void* secondaryEmulate(void*)
    {
        double lastTick = secondaryNowMs();
        double lastMeasureFpsTick = lastTick;
        double frameLimitError = 0.0;
        int lastTarget = 60;
        TurboTiming turboClock;
        Turbo28::HintBlock hintBlock;

        const bool ready = MelonDSAndroid::start(kSecondaryInstanceId);
        pthread_mutex_lock(&secondaryMutex);
        bootOk = ready;
        bootFinished = true;
        pthread_cond_broadcast(&secondaryCond);
        pthread_mutex_unlock(&secondaryMutex);
        if (!ready) return nullptr;
        // Owned exclusively by P2. No affinity or frequency overrides.
        std::unique_ptr<NdkPerformanceHintManager> hint;
        const bool supportsHints = android_get_device_api_level() >= 33;

        for (;;)
        {
            pthread_mutex_lock(&secondaryMutex);
            if (secondaryPaused || LocalSession::secondaryStopped)
            {
                secondaryReallyPaused = true;
                pthread_cond_broadcast(&secondaryCond);
                while ((secondaryPaused || LocalSession::secondaryStopped) && !secondaryStop)
                    pthread_cond_wait(&secondaryCond, &secondaryMutex);

                frameLimitError = 0;
                hintBlock.reset();
                turboClock.reset();
                lastMeasureFpsTick = lastTick = secondaryNowMs();
                secondaryObservedFrames = 0;
                secondaryReallyPaused = false;
            }

            if (secondaryStop)
            {
                pthread_mutex_unlock(&secondaryMutex);
                break;
            }
            pthread_mutex_unlock(&secondaryMutex);

            const bool useHints = supportsHints && (SessionMeter::profile.load() == 2 || Turbo28::on(Turbo28::Hints));
            if (useHints && !hint) {
                hint = std::make_unique<NdkPerformanceHintManager>();
                hint->createSession(gettid(), 16666666LL);
            } else if (!useHints && hint) {
                hint->destroySession();
                hint.reset();
            }
            auto workStart = hint ? SessionMeter::ns() : 0;
            const int frameTarget = LocalSession::target(1);
            u32 nLines = MelonDSAndroid::loop(kSecondaryInstanceId);
            hintBlock.send(hint.get(),frameTarget,hint ? SessionMeter::ns()-workStart : 0);

            double currentTick = secondaryNowMs();
            double delay = currentTick - lastTick;

            const int target = LocalSession::target(1);
            if (target != lastTarget) {
                frameLimitError = 0;
                lastTarget = target;

            }
            if (target > 60) {
                frameLimitError = 0;
                const auto now = SessionMeter::ns();
                const auto due = turboClock.plan(target,nLines,int64_t(lastTick*1000000.0),now);
                if (due) {
                    TurboTiming::waitUntil(due);
                    const auto wake = SessionMeter::ns();
                    SessionMeter::player[1].wait += wake-now;
                    if (wake-due>500000) ++SessionMeter::player[1].lateWake;
                    lastTick = double(wake)/1000000.0;
                } else lastTick = double(now)/1000000.0;
            } else {
            turboClock.reset();
            double frameTimeStep = target > 0 ? (double)nLines / (target * 263.0) * 1000.0 : 0;
            if (frameTimeStep < 1)
                frameTimeStep = 1;

            if (target > 0) frameLimitError += frameTimeStep - delay;
            else frameLimitError = 0;
            if (frameLimitError < -frameTimeStep)
                frameLimitError = -frameTimeStep;
            if (frameLimitError > frameTimeStep)
                frameLimitError = frameTimeStep;

            if (std::round(frameLimitError) > 0.0)
            {
                timespec sleepTime = {
                    .tv_sec = 0,
                    .tv_nsec = (long) (frameLimitError * 1000000),
                };
                clock_nanosleep(CLOCK_MONOTONIC, 0, &sleepTime, nullptr);
                double timeAfterSleep = secondaryNowMs();
                SessionMeter::player[1].wait += int64_t((timeAfterSleep-currentTick)*1e6);
                frameLimitError -= timeAfterSleep - currentTick;
                currentTick = timeAfterSleep;
            }
            lastTick = currentTick;

            }
            secondaryObservedFrames++;
            if (secondaryObservedFrames >= 30)
            {
                secondaryFps = (secondaryObservedFrames * 1000.0) / (lastTick - lastMeasureFpsTick);
                lastMeasureFpsTick = lastTick;
                secondaryObservedFrames = 0;
            }
        }

        if (hint) hint->destroySession();
        MelonDSAndroid::stop(kSecondaryInstanceId);
        return nullptr;
    }
}

extern "C"
{
JNIEXPORT jint JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_saveSize(JNIEnv*, jobject, jint code)
{
    constexpr int lengths[] = {0,512,8192,65536,131072,262144,524288,1048576,8388608,16777216,67108864};
    for (size_t i=0; i<melonDS::ROMListEntryCount; ++i)
    {
        const auto& row = melonDS::ROMList[i];
        if (row.GameCode == static_cast<u32>(code))
            return row.SaveMemType <= 10 ? lengths[row.SaveMemType] : 0;
    }
    return 0;
}

// Called by LocalPlayers after the primary worker acknowledges pause.
JNIEXPORT jbyteArray JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_snapshotPrimary(JNIEnv* env, jobject, jboolean gba)
{
    auto bytes = MelonDSAndroid::snapshotPrimary(gba);
    if (bytes.empty()) return nullptr;
    auto result = env->NewByteArray(bytes.size());
    if (result) env->SetByteArrayRegion(result, 0, bytes.size(), reinterpret_cast<const jbyte*>(bytes.data()));
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_snapshot(JNIEnv* env, jobject, jint id, jint code)
{
    if (id == 1) {
        if (!secondaryStarted) return nullptr;
        timespec deadline{};
        clock_gettime(CLOCK_REALTIME, &deadline);
        deadline.tv_sec += 3;
        pthread_mutex_lock(&secondaryMutex);
        while (secondaryPaused && !secondaryStop && !secondaryReallyPaused)
            if (pthread_cond_timedwait(&secondaryCond, &secondaryMutex, &deadline)) break;
        const bool safe = secondaryPaused && secondaryReallyPaused && !secondaryStop;
        pthread_mutex_unlock(&secondaryMutex);
        if (!safe) return nullptr;
    }
    auto bytes = MelonDSAndroid::snapshotSRAM(id, code);
    if (bytes.empty()) return nullptr;
    auto result = env->NewByteArray(bytes.size());
    if (result) env->SetByteArrayRegion(result, 0, bytes.size(), reinterpret_cast<const jbyte*>(bytes.data()));
    return result;
}

// The primary instance must already be set up (it defines the configuration that is shared by both instances)
JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_setupEmulator(JNIEnv* env, jobject thiz, jobject screenshotBuffer)
{
    LocalSession::secondaryStopped = false;
    for (int i = 0; i < 2; ++i) {
        LocalSession::sent[i] = 0;
        LocalSession::received[i] = 0;
    }
    auto androidEventMessenger = std::make_shared<AndroidMelonEventMessenger>();
    u32* screenshotBufferPointer = (u32*) env->GetDirectBufferAddress(screenshotBuffer);

    MelonDSAndroid::setup(androidCameraHandler, std::move(androidEventMessenger), screenshotBufferPointer, kSecondaryInstanceId);
    secondaryPaused = false;
}

JNIEXPORT jint JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_loadRomInternal(JNIEnv* env, jobject thiz, jstring romPath, jstring sramPath)
{
    const char* rom = romPath == nullptr ? nullptr : env->GetStringUTFChars(romPath, nullptr);
    const char* sram = sramPath == nullptr ? nullptr : env->GetStringUTFChars(sramPath, nullptr);

    MelonDSAndroid::RomGbaSlotConfig gbaSlotConfig = { .type = MelonDSAndroid::RomGbaSlotConfigType::NONE };
    int result = MelonDSAndroid::loadRom(rom ? rom : "", sram ? sram : "", &gbaSlotConfig, kSecondaryInstanceId);

    if (romPath) env->ReleaseStringUTFChars(romPath, rom);
    if (sramPath) env->ReleaseStringUTFChars(sramPath, sram);

    return result;
}

JNIEXPORT jint JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_bootFirmwareInternal(JNIEnv* env, jobject thiz)
{
    return MelonDSAndroid::bootFirmware(kSecondaryInstanceId);
}

JNIEXPORT jboolean JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_startEmulation(JNIEnv*, jobject)
{
    if (secondaryStarted) return JNI_FALSE;
    secondaryStop = bootFinished = bootOk = false;
    secondaryPaused = true;
    secondaryReallyPaused = false;
    secondaryFps = 0;
    secondaryObservedFrames = 0;
    if (pthread_mutex_init(&secondaryMutex, nullptr)) return JNI_FALSE;
    if (pthread_cond_init(&secondaryCond, nullptr)) {
        pthread_mutex_destroy(&secondaryMutex);
        return JNI_FALSE;
    }
    if (pthread_create(&secondaryThread, nullptr, secondaryEmulate, nullptr)) {
        pthread_cond_destroy(&secondaryCond);
        pthread_mutex_destroy(&secondaryMutex);
        return JNI_FALSE;
    }
    secondaryStarted = true;
    pthread_setname_np(secondaryThread, "EmulatorThread2");
    pthread_mutex_lock(&secondaryMutex);
    while (!bootFinished) pthread_cond_wait(&secondaryCond, &secondaryMutex);
    const bool ok = bootOk;
    pthread_mutex_unlock(&secondaryMutex);
    return ok;
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_presentFrame(JNIEnv* env, jobject thiz, jlong deadlineNs, jobject renderFrameCallback)
{
    jclass presentFrameWrapperClass = env->GetObjectClass(renderFrameCallback);
    jmethodID renderFrameMethodId = env->GetMethodID(presentFrameWrapperClass, "renderFrame", "(ZI)V");

    std::optional<std::chrono::time_point<std::chrono::steady_clock>> deadlineTime;
    if (deadlineNs > 0)
    {
        std::chrono::nanoseconds deadline(deadlineNs);
        deadlineTime = std::make_optional(std::chrono::time_point<std::chrono::steady_clock>(deadline));
    }
    else
    {
        deadlineTime = std::nullopt;
    }

    Frame* presentationFrame = MelonDSAndroid::getPresentationFrame(deadlineTime, kSecondaryInstanceId);
    EGLDisplay currentDisplay = eglGetCurrentDisplay();

    if (presentationFrame != nullptr && presentationFrame->presentFence)
    {
        eglDestroySyncKHR(currentDisplay, presentationFrame->presentFence);
        presentationFrame->presentFence = 0;
    }

    if (presentationFrame != nullptr)
    {
        if (!eglWaitSyncKHR(currentDisplay, presentationFrame->renderFence, 0))
            ++SessionMeter::player[1].egl;
        env->CallVoidMethod(renderFrameCallback, renderFrameMethodId, true, (jint) presentationFrame->frameTexture);
        if (env->ExceptionCheck()) { ++SessionMeter::player[1].jni; return; }
        if (presentationFrame->fresh) ++SessionMeter::player[1].presented;
        else ++SessionMeter::player[1].repeats;
        presentationFrame->fresh = false;
        EGLSyncKHR presentFence = eglCreateSyncKHR(currentDisplay, EGL_SYNC_FENCE_KHR, nullptr);
        if (!presentFence) ++SessionMeter::player[1].egl;
        presentationFrame->presentFence = presentFence;
    }
    else
    {
        env->CallVoidMethod(renderFrameCallback, renderFrameMethodId, false, 0);
    }
}

JNIEXPORT jfloat JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_getFPS(JNIEnv* env, jobject thiz)
{
    return secondaryFps;
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_pauseEmulation(JNIEnv* env, jobject thiz)
{
    if (secondaryStarted)
        pthread_mutex_lock(&secondaryMutex);

    if (!secondaryStop)
        secondaryPaused = true;

    if (secondaryStarted)
        pthread_mutex_unlock(&secondaryMutex);

    MelonDSAndroid::pause(kSecondaryInstanceId);
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_resumeEmulation(JNIEnv* env, jobject thiz)
{
    if (secondaryStarted)
        pthread_mutex_lock(&secondaryMutex);

    if (!secondaryStop)
    {
        secondaryPaused = false;
        MelonDSAndroid::resume(kSecondaryInstanceId);
        if (secondaryStarted)
            pthread_cond_broadcast(&secondaryCond);
    }

    if (secondaryStarted)
        pthread_mutex_unlock(&secondaryMutex);
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_stopEmulation(JNIEnv* env, jobject thiz)
{
    if (secondaryStarted)
    {
        pthread_mutex_lock(&secondaryMutex);
        secondaryStop = true;
        secondaryPaused = false;
        secondaryStarted = false;
        pthread_cond_broadcast(&secondaryCond);
        pthread_mutex_unlock(&secondaryMutex);

        pthread_join(secondaryThread, nullptr);
        pthread_mutex_destroy(&secondaryMutex);
        pthread_cond_destroy(&secondaryCond);
    }

    MelonDSAndroid::cleanup(kSecondaryInstanceId);
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_onScreenTouch(JNIEnv* env, jobject thiz, jint x, jint y)
{
    MelonDSAndroid::touchScreen(x, y, kSecondaryInstanceId);
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_onScreenRelease(JNIEnv* env, jobject thiz)
{
    MelonDSAndroid::releaseScreen(kSecondaryInstanceId);
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_onKeyPress(JNIEnv* env, jobject thiz, jint key)
{
    MelonDSAndroid::pressKey(key, kSecondaryInstanceId);
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_onKeyRelease(JNIEnv* env, jobject thiz, jint key)
{
    MelonDSAndroid::releaseKey(key, kSecondaryInstanceId);
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_selectSecond(JNIEnv*, jobject, jboolean value)
{
    LocalSession::showSecond = value;
}

JNIEXPORT jboolean JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_wasStopped(JNIEnv*, jobject)
{
    return LocalSession::secondaryStopped;
}

JNIEXPORT jstring JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_radioStats(JNIEnv* env, jobject)
{
    std::shared_lock lock(LocalSession::gate);
    std::string stats;
    for (int i=0; i<2; ++i) {
        stats += "P" + std::to_string(i+1) + " radio=" + std::to_string(LocalSession::radio[i])
            + " tx=" + std::to_string(LocalSession::sent[i].load())
            + " rx=" + std::to_string(LocalSession::received[i].load()) + "\n";
    }
    return env->NewStringUTF(stats.c_str());
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_performance(JNIEnv*, jobject, jint profile, jint skip)
{
    if (profile >= 0 && profile <= 3) SessionMeter::profile = profile;
    if (skip >= -1 && skip <= 3) SessionMeter::skip = skip;
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_speedPreset(JNIEnv*, jobject, jint id, jint factor)
{
    LocalSession::setFactor(id, factor);
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_benchmark(JNIEnv*, jobject, jboolean start)
{
    for (auto& h : SessionMeter::histogram) h.clear();
    SessionMeter::benchmarkUntil = start ? SessionMeter::ns()+30000000000LL : 0;
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_turboOptions(JNIEnv*, jobject, jint bits)
{
    Turbo28::options = unsigned(bits) & 63u;
    Turbo28::cpu[0] = -1;
    Turbo28::cpu[1] = -1;
}

JNIEXPORT jlongArray JNICALL
Java_me_magnum_melonds_SecondaryMelonEmulator_counters(JNIEnv* env, jobject, jint id)
{
    if (id < 0 || id > 1) return nullptr;
    const auto& p = SessionMeter::player[id];
    jlong values[] = {
        SessionMeter::ns(), p.frames.load(), p.presented.load(), p.cycles.load(),
        p.cpu.load(), p.render.load(), p.wait.load(), p.last.load(),
        p.jit.load(), p.renderer.load(), p.loaded.load(), p.writes.load(), p.errors.load(),
        p.egl.load(), p.jni.load(), p.drops.load(), p.timeouts.load(), p.acks.load(),
        LocalSession::request(id), SessionMeter::paired.load(),
        LocalSession::sent[id].load(), LocalSession::received[id].load(),
        p.omitted.load(), p.wireless.load(), p.pacing.load(), p.compiles.load(),
        p.invalidations.load(), p.fastMem.load(), p.block.load(), p.samples.load(),
        p.parts[0].load(), p.parts[1].load(), p.parts[2].load(), p.parts[3].load(), p.parts[4].load(), p.parts[5].load(), p.parts[6].load(), p.parts[7].load(), p.parts[8].load(), p.parts[9].load(), p.parts[10].load(), p.parts[11].load(), p.parts[12].load(), p.parts[13].load(),
        p.gpuNs.load(), p.gpuSamples.load(), p.repeats.load(),
        p.semaphoreNs.load(), p.mutexNs.load(), p.hidden.load(), p.threaded.load(),
        p.uploads.load(), p.rewindDraws.load(), LocalSession::target(id), LocalSession::fastForward.load() && SessionMeter::paired.load() && SessionMeter::guarded.load(), SessionMeter::factor[id].load(), SessionMeter::histogram[id].p95(),
        p.displayLimit.load(), p.overBudget.load(), p.stalls.load(), p.rewindDeferred.load(), p.lateWake.load(), Turbo28::cpu[id].load(),
        Turbo28::coreSamples[id][0].load(), Turbo28::coreSamples[id][1].load(), Turbo28::coreSamples[id][2].load(), Turbo28::coreSamples[id][3].load(), Turbo28::coreSamples[id][4].load(), Turbo28::coreSamples[id][5].load(), Turbo28::coreSamples[id][6].load(), Turbo28::coreSamples[id][7].load(), Turbo28::coreSamples[id][8].load()
    };
    auto count = sizeof(values)/sizeof(values[0]);
    auto result = env->NewLongArray(count);
    if (result) env->SetLongArrayRegion(result, 0, count, values);
    return result;
}
}
