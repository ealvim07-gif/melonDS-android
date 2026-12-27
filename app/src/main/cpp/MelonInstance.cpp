#include "Turbo28.h"
#include <sched.h>
#include "WorkHistogram.h"
#include "LocalSession.h"
#include <ctime>
#include <android/trace.h>
#include <chrono>
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <filesystem>
#include <GLES3/gl3.h>
#include "Args.h"
#include "GPU3D_Compute.h"
#include "Configuration.h"
#include "DSi.h"
#include "DSiSupport.h"
#include "DSi_I2C.h"
#include "GPU3D_OpenGL.h"
#include "MelonDS.h"
#include "MelonInstance.h"
#include "NDS.h"
#include "NDSCart.h"
#include "net/Net_Slirp.h"
#include "Platform.h"
#include "SDCardArgsBuilder.h"

#if defined(__aarch64__) && !defined(JIT_ENABLED)
#error "ARM64 build is missing the JIT"
#endif

using namespace std;
using namespace melonDS;
using namespace melonDS::Platform;

namespace MelonDSAndroid
{

const int kRewindBufferSize = 1024 * 1024 * 20; // Use 20MB per savestate
const int kRewindScreenshotSize = 256 * 384 * 4;

MelonInstance::MelonInstance(int instanceId, std::shared_ptr<EmulatorConfiguration> configuration, std::unique_ptr<melonDS::NDSArgs> args, std::shared_ptr<Net> net, std::unique_ptr<ScreenshotRenderer> screenshotRenderer, int consoleType) :
    instanceId(instanceId),
    currentConfiguration(configuration),
    net(net),
    screenshotRenderer(std::move(screenshotRenderer)),
    consoleType(consoleType),
    rewindManager(instanceId == 0 && configuration->rewindEnabled, configuration->rewindLengthSeconds, configuration->rewindCaptureSpacingSeconds, kRewindBufferSize, kRewindScreenshotSize)
{
    // Software renderer is always used during initialisation. Actual renderer will be set of first frame run
    SessionMeter::player[instanceId].reset();
    SessionMeter::histogram[instanceId].clear();
    currentRenderer = Renderer::Software;
    isRenderConfigurationDirty = true;
    inputMask = 0xFFF;
    frame = 0;

    net->RegisterInstance(instanceId);

    if (consoleType == 1)
    {
        melonDS::DSiArgs &dsiArgs = static_cast<melonDS::DSiArgs &>(*args);
        nds = new DSi(std::move(dsiArgs), this);
    }
    else
    {
        nds = new NDS(std::move(*args), this);
    }

    if (instanceId == 1)
    {
        // Keep player two firmware changes in memory only.
    }
    else if (configuration->userInternalFirmwareAndBios)
    {
        std::filesystem::path firmwarePath = MelonDSAndroid::internalFilesDir;
        firmwarePath /= "wfcsettings.bin";
        firmwareSave = std::make_unique<SaveManager>(firmwarePath.string(), true);
    }
    else
    {
        std::string firmwarePathString;
        if (consoleType == 1)
            firmwarePathString = configuration->dsiFirmwarePath;
        else
            firmwarePathString = configuration->dsFirmwarePath;

        firmwareSave = std::make_unique<SaveManager>(firmwarePathString);
    }

    // All instances have a RetroAchievements manager, but only the first instance will actually load achievements
    retroAchievementsManager = std::make_unique<RetroAchievements::RetroAchievementsManager>(nds);

    nds->SPU.DiscardHostOutput = instanceId == 1;
    nds->Reset();
    setBatteryLevels();
    setDateTime();
}

MelonInstance::~MelonInstance()
{
    if (instanceId == 0) frameQueue.clear();
    net->UnregisterInstance(instanceId);
    delete nds;
}

bool MelonInstance::loadRom(std::string romPath, std::string sramPath)
{
    unique_ptr<u8[]> romData;
    unique_ptr<u8[]> sramData;
    u32 romFileLength = 0;
    u32 sramFileLength = 0;

    // ROM file loading
    Platform::FileHandle* romFile = Platform::OpenFile(romPath, FileMode::Read);
    if (!romFile)
        return false;

    u64 length = Platform::FileLength(romFile);
    if (length > 0x40000000)
    {
        Platform::CloseFile(romFile);
        return false;
    }

    romFileLength = (u32) length;
    Platform::FileRewind(romFile);
    romData = make_unique<u8[]>(romFileLength);
    size_t nread = Platform::FileRead(romData.get(), (size_t) romFileLength, 1, romFile);
    Platform::CloseFile(romFile);
    if (nread != 1)
    {
        return false;
    }

    // SRAM file loading
    FileHandle* sramFile = Platform::OpenFile(sramPath, FileMode::Read);
    if (!sramFile)
    {
        return false;
    }
    else if (!Platform::CheckFileWritable(sramPath))
    {
        CloseFile(sramFile);
        return false;
    }

    const auto rawSize = Platform::FileLength(sramFile);
    if (rawSize > 64ULL * 1024 * 1024) {
        CloseFile(sramFile);
        return false;
    }
    sramFileLength = static_cast<u32>(rawSize);

    FileRewind(sramFile);
    sramData = std::make_unique<u8[]>(sramFileLength);
    if (sramFileLength && FileRead(sramData.get(), sramFileLength, 1, sramFile) != 1)
    {
        CloseFile(sramFile);
        return false;
    }
    CloseFile(sramFile);

    NDSCart::NDSCartArgs cartargs{
        // Don't load the SD card itself yet, because we don't know if
        // the ROM is homebrew or not.
        // So this is the card we *would* load if the ROM were homebrew.
        .SDCard = std::nullopt, // getSDCardArgs("DLDI"), // TODO: Re-enable this
        .SRAM = std::move(sramData),
        .SRAMLength = sramFileLength,
    };

    auto cart = NDSCart::ParseROM(std::move(romData), romFileLength, this, std::move(cartargs));
    if (!cart)
    {
        return false;
    }

    nds->SetNDSCart(std::move(cart));
    ndsSave = std::make_unique<SaveManager>(sramPath, instanceId == 1 || (!sramPath.empty() && sramPath.front() == '/'), instanceId);
    SessionMeter::player[instanceId].loaded = sramFileLength ? 2 : 1;

    return true;
}

bool MelonInstance::loadGbaRom(std::string romPath, std::string sramPath)
{
    unique_ptr<u8[]> romData;
    unique_ptr<u8[]> sramData = nullptr;
    u32 romFileLength = 0;
    u32 sramFileLength = 0;

    if (nds->ConsoleType != 0 || romPath.empty()) return false;
    // ROM file loading
    Platform::FileHandle* romFile = Platform::OpenFile(romPath, FileMode::Read);
    if (!romFile)
        return false;

    u64 length = Platform::FileLength(romFile);
    if (length < 0xC0 || length > 0x2000000)
    {
        Platform::CloseFile(romFile);
        return false;
    }

    romFileLength = length;
    Platform::FileRewind(romFile);
    romData = make_unique<u8[]>(romFileLength);
    size_t nread = Platform::FileRead(romData.get(), (size_t) romFileLength, 1, romFile);
    Platform::CloseFile(romFile);
    if (nread != 1)
    {
        return false;
    }

    // Dual-slot encounters only read the cartridge. Do not create a save
    // manager or touch the DS save when no GBA save was requested.
    if (!sramPath.empty())
    {
        FileHandle* saveFile = Platform::OpenFile(sramPath, FileMode::Read);
        if (!saveFile) return false;
        const auto size = FileLength(saveFile);
        bool valid = size == 0 || size == 512 || size == 8192 || size == 32768 ||
                     size == 65536 || size == 131072 || size == 131088;
        if (valid && size)
        {
            sramFileLength = static_cast<u32>(size);
            FileRewind(saveFile);
            sramData = std::make_unique<u8[]>(sramFileLength);
            valid = FileRead(sramData.get(), sramFileLength, 1, saveFile) == 1;
        }
        CloseFile(saveFile);
        if (!valid || !Platform::CheckFileWritable(sramPath)) return false;
    }

    auto cart = GBACart::ParseROM(std::move(romData), romFileLength, std::move(sramData), sramFileLength, this);
    if (!cart)
    {
        return false;
    }

    nds->SetGBACart(std::move(cart));
    if (!nds->GetGBACart()) return false;
    gbaSave.reset();
    if (!sramPath.empty())
        gbaSave = std::make_unique<SaveManager>(sramPath, sramPath.front() == '/');

    return true;
}

void MelonInstance::loadRumblePak()
{
    auto rumblePakCart = GBACart::LoadAddon(GBAAddon_RumblePak, this);
    nds->SetGBACart(std::move(rumblePakCart));
}

void MelonInstance::loadGbaMemoryExpansion()
{
    auto memoryExpansionCart = GBACart::LoadAddon(GBAAddon_RAMExpansion, this);
    nds->SetGBACart(std::move(memoryExpansionCart));
}

void MelonInstance::loadMotionPakHomebrew()
{
    auto motionPakCart = GBACart::LoadAddon(GBAAddon_MotionPakHomebrew, this);
    nds->SetGBACart(std::move(motionPakCart));
}

void MelonInstance::loadMotionPakRetail()
{
    auto motionPakCart = GBACart::LoadAddon(GBAAddon_MotionPakRetail, this);
    nds->SetGBACart(std::move(motionPakCart));
}

bool MelonInstance::bootFirmware()
{
    if (nds->NeedsDirectBoot())
        return false;

    return true;
}

void MelonInstance::start()
{
    auto cart = nds->NDSCartSlot.GetCart();
    if (nds->ConsoleType == 1 && cart != nullptr && cart->GetHeader().IsDSiWare() && !currentConfiguration->showBootScreen)
    {
        auto dsi = (DSi*) nds;
        DSiSupport::SetupDSiDirectBoot(dsi);
    }
    else if (!currentConfiguration->showBootScreen || nds->NeedsDirectBoot())
    {
        // This seems to be unused, but it's required
        std::string romName;
        nds->SetupDirectBoot(romName);
    }
    nds->Start();

    screenshotRenderer->init();
}

void MelonInstance::reset()
{
    nds->Reset();
    setBatteryLevels();
    setDateTime();

    // If there is a cart inserted, check if direct boot is required
    if (nds->GetNDSCart())
    {
        if (!currentConfiguration->showBootScreen || nds->NeedsDirectBoot())
        {
            // This seems to be unused, but it's required
            std::string romName;
            nds->SetupDirectBoot(romName);
        }
    }

    rewindManager.Reset();
    rewindGate = {};
    uploads = {};
    retroAchievementsManager->Reset();
    nds->Start();
}

u32 MelonInstance::runFrame()
{
    auto& meter = SessionMeter::player[instanceId];
    const auto cpuStart = SessionMeter::ns(CLOCK_THREAD_CPUTIME_ID);
    const auto renderStart = SessionMeter::ns();
    const int profile = SessionMeter::profile.load();
    if (Turbo28::on(Turbo28::Monitor) && ((coreTick28++ & 31u)==0))
        Turbo28::sampleCore(instanceId, sched_getcpu());
    const bool mobile = Turbo28::on(Turbo28::Adreno);
    if (isRenderConfigurationDirty || appliedProfile != profile || mobile != adreno28)
    {
        adreno28 = mobile;
        appliedProfile = profile;
        updateRenderer();
        isRenderConfigurationDirty = false;
    }

    int screenWidth;
    int screenHeight;
    if (currentRenderer == Renderer::OpenGl)
    {
        int scale = static_cast<GLRenderer &>(nds->GPU.GetRenderer3D()).GetScaleFactor();
        screenWidth = 256 * scale;
        screenHeight = (192 + 1) * scale;
    }
    else if (currentRenderer == Renderer::Compute)
    {
        auto computeRenderSettings = static_cast<ComputeRenderSettings&>(*currentConfiguration->renderSettings);
        int scale = (appliedProfile || adreno28) ? 1 : computeRenderSettings.scale;
        screenWidth = 256 * scale;
        screenHeight = (192 + 1) * scale;
    }
    else
    {
        screenWidth = 256;
        screenHeight = 192 + 1;
    }

    const bool hidden = LocalSession::showSecond.load() != (instanceId == 1);
    const int requestedFps = LocalSession::target(instanceId);
    const bool fast = requestedFps != 60;
    // The 3D renderer latches this at submission, not at the first line.
    nds->GPU.GroupRows29 = requestedFps >= 480 && Turbo28::on(Turbo28::Rows) &&
        currentRenderer == Renderer::Software && !SessionMeter::paired.load();
    // Discard only the host conversion. The DS mixer, channel clocks, capture
    // and I2S continue, and P2 remains silent as before.
    if (instanceId == 0) {
        const bool silent = Turbo28::mute(requestedFps);
        if (silent != nds->SPU.DiscardHostOutput) {
            nds->SPU.DrainOutput();
            nds->SPU.DiscardHostOutput = silent;
        }
    }
    const int skip = SessionMeter::skip.load();
    // Decide before scanline zero, including screenshot and rewind consumers.
    const bool rewindDue = instanceId == 0 && rewindManager.ShouldCaptureState(frame + 1);
    const bool needsRewindCapture = rewindGate.accept(rewindDue, fast,
        currentConfiguration->rewindCaptureSpacingSeconds, renderStart);
    if (rewindDue && !needsRewindCapture) ++meter.rewindDeferred;
    const bool needsScreenshot = instanceId == 0 && screenshotRenderer->isScreenshotPending();
    const bool publish = uploads.show(hidden, fast, profile, skip, renderStart, requestedFps, Turbo28::on(Turbo28::Light));
    meter.displayLimit.store(uploads.displayLimit,std::memory_order_relaxed);
    const bool draw = publish || needsScreenshot || needsRewindCapture;
    nds->GPU.OmitDisplay = !draw;
    Frame* renderFrame = nullptr;
    EGLDisplay currentDisplay = EGL_NO_DISPLAY;
    if (draw)
    {
        renderFrame = frameQueue.getRenderFrame();
        currentDisplay = eglGetCurrentDisplay();
        if (renderFrame->renderFence)
        {
            eglDestroySyncKHR(currentDisplay, renderFrame->renderFence);
            renderFrame->renderFence = 0;
        }
        if (renderFrame->presentFence && !eglWaitSyncKHR(currentDisplay, renderFrame->presentFence, 0))
            ++meter.egl;
        frameQueue.validateRenderFrame(renderFrame, screenWidth, screenHeight * 2);
    }

    [[unlikely]] if (nds->GPU.GetRenderer3D().NeedsShaderCompile())
    {
        // Compile all required shaders at once
        do
        {
            int currentShader;
            int shadersCount;
            nds->GPU.GetRenderer3D().ShaderCompileStep(currentShader, shadersCount);
        }
        while (nds->GPU.GetRenderer3D().NeedsShaderCompile());
    }

    bool isRendererAccelerated = nds->GPU.GetRenderer3D().Accelerated;
    if (isRendererAccelerated && draw)
    {
        int backBuffer = nds->GPU.FrontBuffer ? 0 : 1;
        nds->GPU.GetRenderer3D().SetOutputTexture(backBuffer, renderFrame->frameTexture);
    }

    meter.jit = nds->IsJITEnabled();
    meter.renderer = static_cast<int>(currentRenderer);
    const auto before = SessionMeter::ns();
    const auto cyclesBefore = nds->GetSysClockCycles(0);
    if (!draw) ++meter.omitted;
    if (hidden) ++meter.hidden;
    if (needsRewindCapture) ++meter.rewindDraws;
    meter.threaded = currentRenderer == Renderer::Software &&
        static_cast<SoftRenderer&>(nds->GPU.GetRenderer3D()).IsThreaded();
    const bool benchmarking = before < SessionMeter::benchmarkUntil.load();
    const bool sample = benchmarking && frame % 29 == 0;
    NDS::FrameProbe probe{};
    const bool trace = before < SessionMeter::benchmarkUntil.load() && ATrace_isEnabled();
    if (trace) ATrace_beginSection(instanceId ? "P2 RunFrame" : "P1 RunFrame");
    // Offset GPU samples from instrumented CPU frames. Retire the previous query
    // only on a later sample, so a slow GPU never stalls the emulation thread.
    const bool timed = benchmarking && frame % 29 == 13
        && (draw || isRendererAccelerated) && gpuTimer.begin(meter);
    if (sample) nds->Probe = &probe;
    SessionMeter::measuring = benchmarking ? &meter : nullptr;
    u32 nLines = nds->RunFrame();
    SessionMeter::measuring = nullptr;
    nds->Probe = nullptr;
    if (trace) ATrace_endSection();
    const auto after = SessionMeter::ns();
    if (nds->GetSysClockCycles(0) >= cyclesBefore) meter.cycles += nds->GetSysClockCycles(0) - cyclesBefore;
    if (!instanceId) retroAchievementsManager->FrameUpdate();
    const auto postRA = SessionMeter::ns();
    if (sample) {
        const u64 times[] = {probe.arm9,probe.arm7,probe.dma,probe.timers,probe.geometry,
            probe.events,probe.lcd,probe.spu,probe.wifi,probe.raster};
        for (int i=0;i<10;++i) meter.parts[i]+=times[i];
        meter.parts[10]+=postRA-after;
    }

    if (!isRendererAccelerated && publish)
    {
        int frontbuf = nds->GPU.FrontBuffer;
        if (nds->GPU.Framebuffer[frontbuf][0] && nds->GPU.Framebuffer[frontbuf][1])
        {
            glBindTexture(GL_TEXTURE_2D, renderFrame->frameTexture);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 256, 192, GL_RGBA, GL_UNSIGNED_BYTE, nds->GPU.Framebuffer[frontbuf][0].get());
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 192 + 2, 256, 192, GL_RGBA, GL_UNSIGNED_BYTE, nds->GPU.Framebuffer[frontbuf][1].get());
            glBindTexture(GL_TEXTURE_2D, 0);
        }
    }
    else
    {
        // Do nothing. Emulator already renders into the texture, which was set-up above
    }

    // Consume the texture while this thread still owns it.
    if (needsRewindCapture || needsScreenshot)
        screenshotRenderer->renderScreenshot(&nds->GPU, currentRenderer, renderFrame);

    if (timed) gpuTimer.end();
    bool isSleeping = nds->CPUStop & CPUStop_Sleep;
    if (publish && !isSleeping) [[likely]]
    {
        renderFrame->renderFence = eglCreateSyncKHR(currentDisplay, EGL_SYNC_FENCE_KHR, nullptr);
        if (!renderFrame->renderFence) ++meter.egl;
        glFlush();
        ++meter.uploads;
        frameQueue.pushRenderedFrame(renderFrame);
    }
    else if (renderFrame)
    {
        frameQueue.discardRenderedFrame(renderFrame);
    }
    const auto saveStart = SessionMeter::ns();
    meter.render += before - renderStart + saveStart - postRA;

    if (ndsSave)
        ndsSave->CheckFlush();

    if (gbaSave)
        gbaSave->CheckFlush();

    if (firmwareSave)
        firmwareSave->CheckFlush();
    const auto saveEnd = sample ? SessionMeter::ns() : 0;

    frame++;
    if (needsRewindCapture)
    {
        auto nextRewindState = rewindManager.GetNextRewindSaveState(frame);
        saveRewindState(nextRewindState);
    }

    if (sample) {
        meter.parts[11]+=saveEnd-saveStart;
        meter.parts[12]+=SessionMeter::ns()-saveEnd;
        meter.parts[13]+=before-renderStart;
        ++meter.samples;
    }
#ifdef JIT_ENABLED
    if (frame % 30 == 1) {
        meter.fastMem = nds->JIT.FastMemoryEnabled();
        meter.block = nds->JIT.GetMaxBlockSize();
        meter.compiles = nds->JitCompiles;
        meter.invalidations = nds->JitInvalidations;
    }
#endif
    const auto work = SessionMeter::ns() - renderStart;
    uploads.observe(work);
    if (fast && work > 1000000000LL/(requestedFps>60 ? requestedFps : 120)) ++meter.overBudget;
    if (fast && work >= 25000000) ++meter.stalls;
    if (benchmarking) SessionMeter::histogram[instanceId].add(work);
    meter.cpu += SessionMeter::ns(CLOCK_THREAD_CPUTIME_ID) - cpuStart;
    meter.last = SessionMeter::ns();
    ++meter.frames;
    return nLines;
}

void MelonInstance::stop()
{
    retroAchievementsManager = nullptr;
    gpuTimer.release();
    screenshotRenderer->cleanup();
    if (instanceId == 1) frameQueue.clear();
}

void MelonInstance::updateMotionData(float ax, float ay, float az, float rx, float ry, float rz)
{
    motionData[MotionQueryType::MotionAccelerationX].store(ax, std::memory_order_relaxed);
    motionData[MotionQueryType::MotionAccelerationY].store(ay, std::memory_order_relaxed);
    motionData[MotionQueryType::MotionAccelerationZ].store(az, std::memory_order_relaxed);
    motionData[MotionQueryType::MotionRotationX].store(rx, std::memory_order_relaxed);
    motionData[MotionQueryType::MotionRotationY].store(ry, std::memory_order_relaxed);
    motionData[MotionQueryType::MotionRotationZ].store(rz, std::memory_order_relaxed);
}

float MelonInstance::getMotionData(MotionQueryType type)
{
    if (type < MotionQueryType::MotionAccelerationX || type > MotionQueryType::MotionRotationZ)
        return 0.0f;

    return motionData[type].load(std::memory_order_relaxed);
}

void MelonInstance::touchScreen(u16 x, u16 y)
{
    nds->TouchScreen(x, y);
}

void MelonInstance::releaseScreen()
{
    nds->ReleaseScreen();
}

void MelonInstance::pressKey(u32 key)
{
    // Special handling for Lid input
    if (key == 16 + 7)
    {
        nds->SetLidClosed(true);
    }
    else
    {
        inputMask &= ~(1 << key);
        nds->SetKeyMask(inputMask);
    }
}

void MelonInstance::releaseKey(u32 key)
{
    // Special handling for Lid input
    if (key == 16 + 7)
    {
        nds->SetLidClosed(false);
    }
    else
    {
        inputMask |= (1 << key);
        nds->SetKeyMask(inputMask);
    }
}

void MelonInstance::syncRtcToSystem()
{
    setDateTime();
}

int MelonInstance::readAudioOutput(s16* buffer, int length)
{
    return nds->SPU.ReadOutput(buffer, length);
}

void MelonInstance::setAudioOutputSkew(double skew)
{
    nds->SPU.SetOutputSkew(skew);
}

bool MelonInstance::takeScreenshot()
{
    return screenshotRenderer->takeScreenshot();
}

void MelonInstance::loadCheats(std::list<Cheat> cheats)
{
    std::vector<ARCode> codeList;

    for (auto cheat : cheats)
    {
        ARCode arCode {
            .Enabled = true,
            .Code = cheat.code,
        };
        codeList.push_back(arCode);
    }

    nds->AREngine.Cheats = codeList;
}

int MelonInstance::sendNetPacket(u8* data, int length)
{
    return net->SendPacket(data, length, instanceId);
}

int MelonInstance::receiveNetPacket(u8* data)
{
    return net->RecvPacket(data, instanceId);
}

Frame* MelonInstance::getPresentationFrame(std::optional<std::chrono::time_point<std::chrono::steady_clock>> deadline)
{
    return frameQueue.getPresentFrame(deadline);
}

void MelonInstance::updateConfiguration(std::shared_ptr<EmulatorConfiguration> newConfiguration)
{
    if (nds)
    {
        nds->SPU.SetInterpolation(static_cast<AudioInterpolation>(newConfiguration->audioSettings.audioInterpolation));
        nds->SPU.SetDegrade10Bit(static_cast<AudioBitDepth>(newConfiguration->audioSettings.audioBitrate));
    }

    rewindManager.UpdateRewindSettings(instanceId == 0 && newConfiguration->rewindEnabled, newConfiguration->rewindLengthSeconds, newConfiguration->rewindCaptureSpacingSeconds);

    currentConfiguration = newConfiguration;
    isRenderConfigurationDirty = true;
}

std::vector<u8> MelonInstance::snapshotPrimary(bool gba)
{
    if (!gba) {
        auto* cart = nds->GetNDSCart();
        if (!cart) return {};
        return snapshotSRAM(cart->GetHeader().GameCodeAsU32());
    }
    auto* cart = nds->GetGBACart();
    if (!cart || !gbaSave || !cart->GetSaveMemoryLength()) return {};
    auto* data = cart->GetSaveMemory();
    const auto size = cart->GetSaveMemoryLength();
    if (!data || size > 131088 || !gbaSave->FlushAndVerify(data, size)) return {};
    return std::vector<u8>(data, data + size);
}

std::vector<u8> MelonInstance::snapshotSRAM(u32 code)
{
    auto* cart = nds->GetNDSCart();
    if (!cart || !ndsSave || cart->GetHeader().GameCodeAsU32() != code) return {};
    const auto len = nds->GetNDSSaveLength();
    const auto* bytes = nds->GetNDSSave();
    if (!len || len > 64*1024*1024 || !ndsSave->FlushAndVerify(bytes, len)) return {};
    return std::vector<u8>(bytes, bytes + len);
}

void MelonInstance::requestNdsSaveWrite(const u8* saveData, u32 saveLength, u32 writeOffset, u32 writeLength)
{
    if (ndsSave)
        ndsSave->RequestFlush(saveData, saveLength, writeOffset, writeLength);
}

void MelonInstance::requestGbaSaveWrite(const u8* saveData, u32 saveLength, u32 writeOffset, u32 writeLength)
{
    if (gbaSave)
        gbaSave->RequestFlush(saveData, saveLength, writeOffset, writeLength);
}

void MelonInstance::requestFirmwareSaveWrite(const u8* saveData, u32 saveLength, u32 writeOffset, u32 writeLength)
{
    if (firmwareSave)
        firmwareSave->RequestFlush(saveData, saveLength, writeOffset, writeLength);
}

bool MelonInstance::saveState(Savestate* state)
{
    if (!retroAchievementsManager->DoSavestate(state))
        return false;

    return nds->DoSavestate(state);
}

bool MelonInstance::loadState(Savestate* state)
{
    if (!retroAchievementsManager->DoSavestate(state))
        return false;

    if (nds->DoSavestate(state))
    {
        setBatteryLevels();
        setDateTime();
        return true;
    }
    else
    {
        return false;
    }
}

RewindWindow MelonInstance::getRewindWindow()
{
    return RewindWindow {
        .currentFrame = frame,
        .rewindStates = rewindManager.GetRewindWindow(),
    };
}

bool MelonInstance::loadRewindState(RewindSaveState rewindSaveState)
{
    Savestate* savestate = new Savestate(rewindSaveState.buffer, rewindSaveState.bufferContentSize, false);
    if (savestate->Error)
    {
        delete savestate;
        return false;
    }

    bool result = loadState(savestate);
    if (result)
    {
        frame = rewindSaveState.frame;
        rewindGate = {};
        uploads = {};
        rewindManager.OnRewindFromState(rewindSaveState);
    }

    delete savestate;

    return result;
}

void MelonInstance::setupAchievements(
    std::list<RetroAchievements::RAAchievement> achievements,
    std::list<RetroAchievements::RALeaderboard> leaderboards,
    std::optional<std::string> richPresenceScript
)
{
    if (instanceId == 0)
    {
        retroAchievementsManager->LoadAchievements(achievements);
        retroAchievementsManager->LoadLeaderboards(leaderboards);
        if (richPresenceScript)
            retroAchievementsManager->SetupRichPresence(*richPresenceScript);
    }
}

void MelonInstance::unloadRetroAchievementsData()
{
    retroAchievementsManager->UnloadEverything();
}

std::string MelonInstance::getRichPresenceStatus()
{
    if (instanceId == 0 && retroAchievementsManager)
        return retroAchievementsManager->GetRichPresenceStatus();
    else
        return "";
}

std::vector<RetroAchievements::RARuntimeAchievement> MelonInstance::getRuntimeAchievements()
{
    if (instanceId == 0 && retroAchievementsManager)
        return retroAchievementsManager->GetRuntimeAchievements();
    else
        return { };
}

void MelonInstance::updateRenderer()
{
    if (instanceId == 1)
    {
        // The secondary starts with the software renderer and stays at native resolution.
        return;
    }
    Renderer newRenderer = currentConfiguration->renderer;

    if (newRenderer != currentRenderer)
    {
        switch (newRenderer)
        {
            case Renderer::Software:
                nds->GPU.SetRenderer3D(std::make_unique<SoftRenderer>());
                break;
            case Renderer::OpenGl:
                nds->GPU.SetRenderer3D(GLRenderer::New());
                break;
            case Renderer::Compute:
                nds->GPU.SetRenderer3D(ComputeRenderer::New());
                break;
            default: __builtin_unreachable();
        }
        currentRenderer = newRenderer;
    }

    switch (newRenderer)
    {
        case Renderer::Software:
        {
            auto softwareRenderSettings = static_cast<SoftwareRenderSettings&>(*currentConfiguration->renderSettings);
            static_cast<SoftRenderer&>(nds->GPU.GetRenderer3D()).SetThreaded(softwareRenderSettings.threadedRendering, nds->GPU);
            break;
        }
        case Renderer::OpenGl:
        {
            auto glRenderSettings = static_cast<OpenGlRenderSettings&>(*currentConfiguration->renderSettings);
            static_cast<GLRenderer&>(nds->GPU.GetRenderer3D()).SetRenderSettings(!adreno28 && appliedProfile != 2 && glRenderSettings.betterPolygons, (appliedProfile || adreno28) ? 1 : glRenderSettings.scale);
            break;
        }
        case Renderer::Compute:
        {
            auto computeRenderSettings = static_cast<ComputeRenderSettings&>(*currentConfiguration->renderSettings);
            static_cast<ComputeRenderer&>(nds->GPU.GetRenderer3D()).SetRenderSettings((appliedProfile || adreno28) ? 1 : computeRenderSettings.scale, !adreno28 && appliedProfile != 2 && computeRenderSettings.highResCoordinates);
            break;
        }
        default: __builtin_unreachable();
    }
}

void MelonInstance::setBatteryLevels()
{
    if (consoleType == 1)
    {
        auto dsi = static_cast<DSi*>(nds);
        dsi->I2C.GetBPTWL()->SetBatteryLevel(DSi_BPTWL::batteryLevel_Full);
        dsi->I2C.GetBPTWL()->SetBatteryCharging(false);
    }
    else
    {
        nds->SPI.GetPowerMan()->SetBatteryLevelOkay(true);
    }
}

void MelonInstance::setDateTime()
{
    std::time_t t = std::time(0);
    std::tm* now = std::localtime(&t);

    nds->RTC.SetDateTime(now->tm_year + 1900, now->tm_mon + 1, now->tm_mday, now->tm_hour, now->tm_min, now->tm_sec);
}

void MelonInstance::saveRewindState(RewindSaveState* rewindSaveState)
{
    Savestate* savestate = new Savestate(rewindSaveState->buffer, rewindSaveState->bufferSize, true);
    if (saveState(savestate))
    {
        rewindSaveState->bufferContentSize = savestate->Length();
        memcpy(rewindSaveState->screenshot, screenshotRenderer->getScreenshot(), rewindSaveState->screenshotSize);
    }

    delete savestate;
}

}
