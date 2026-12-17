#include <cstring>
#include <utility>
#include <android/asset_manager.h>
#include <oboe/Oboe.h>
#include "EmulatorArgsBuilder.h"
#include "MelonDS.h"
#include "MelonDSAudio.h"
#include "OboeCallback.h"
#include "MicInputOboeCallback.h"
#include "OpenGLContext.h"
#include "mic_blow.h"
#include "NDS.h"
#include "GPU.h"
#include "GPU3D.h"
#include "GBACart.h"
#include "SPU.h"
#include "Platform.h"
#include "Savestate.h"
#include "MelonInstance.h"
#include "RewindManager.h"
#include "ROMManager.h"
#include "LocalSession.h"
#include "AndroidCameraHandler.h"
#include "renderer/ScreenshotRenderer.h"
#include "renderer/FrameQueue.h"
#include "retroachievements/RetroAchievementsManager.h"
#include "net/Net.h"
#include "net/Net_Slirp.h"
#include <fstream>
#include <mutex>

namespace MelonDSAndroid
{
    OpenGLContext *openGlContext;
    AndroidFileHandler* fileHandler;
    AndroidCameraHandler* cameraHandler;
    std::string internalFilesDir;
    std::shared_ptr<MelonEventMessenger> eventMessenger;
    std::shared_ptr<EmulatorConfiguration> currentConfiguration;
    std::shared_ptr<Net> net;

    // Up to kMaxInstances emulator instances can live in the same process (instance 0 is the "main" one).
    constexpr int kMaxInstances = 2;
    std::shared_ptr<MelonInstance> instances[kMaxInstances];
    std::mutex instancesMutex;
    OpenGLContext* secondaryGlContexts[kMaxInstances] = { nullptr, nullptr };

    static std::shared_ptr<MelonInstance> getInstance(int instanceId)
    {
        if (instanceId < 0 || instanceId >= kMaxInstances)
            return nullptr;

        std::lock_guard<std::mutex> lock(instancesMutex);
        return instances[instanceId];
    }

    std::vector<u8> snapshotPrimary(bool gba)
    {
        auto instance = getInstance(0);
        if (!instance) return {};
        return instance->snapshotPrimary(gba);
    }

    std::vector<u8> snapshotSRAM(int id, u32 code)
    {
        auto instance = getInstance(id);
        if (!instance) return {};
        return instance->snapshotSRAM(code);
    }

    static bool hasAnyInstance()
    {
        std::lock_guard<std::mutex> lock(instancesMutex);
        for (auto& i : instances)
            if (i) return true;
        return false;
    }

    bool setupOpenGlContext();
    void cleanupOpenGlContext();

    /**
     * Used to set the emulator's initial configuration, before boot. To update the configuration during runtime, use @updateEmulatorConfiguration.
     *
     * @param emulatorConfiguration The emulator configuration during the next emulator run
     */
    void setConfiguration(EmulatorConfiguration emulatorConfiguration) {
        currentConfiguration = std::make_shared<EmulatorConfiguration>(std::move(emulatorConfiguration));
        internalFilesDir = currentConfiguration->internalFilesDir;

        // Only the primary instance owns the internet driver.
        if (net)
            return;

        net = std::make_shared<Net>();
        net->SetDriver(std::make_unique<Net_Slirp>([](const u8* data, int len) {
            net->RXEnqueue(data, len);
        }));
    }

    void setup(AndroidCameraHandler* androidCameraHandler, std::shared_ptr<MelonEventMessenger> androidEventMessenger, u32* screenshotBufferPointer, int instanceId)
    {
        if (instanceId < 0 || instanceId >= kMaxInstances)
            return;

        // Secondary instances share the initial configuration of the primary one, so it must already be running
        if (instanceId > 0 && (!currentConfiguration || !net || !getInstance(0)))
            return;

        // These are shared by all instances, so only the first one (or whoever comes first) defines them
        if (instanceId == 0 || !eventMessenger)
        {
            cameraHandler = androidCameraHandler;
            eventMessenger = androidEventMessenger;
            RetroAchievements::RetroAchievementsManager::EventMessenger = androidEventMessenger;
        }

        // A second DSi would share writable NAND. Restrict the local pair to DS.
        if (instanceId == 1 && (currentConfiguration->consoleType != 0 || getInstance(1)))
            return;

        auto instanceArgs = BuildArgsFromConfiguration(*currentConfiguration, instanceId);
        if (!instanceArgs.has_value())
        {
            // TODO: Handle this somehow?
            std::lock_guard<std::mutex> lock(instancesMutex);
            instances[instanceId] = nullptr;
            return;
        }

        auto newInstance = std::make_shared<MelonInstance>(
            instanceId,
            currentConfiguration,
            std::move(instanceArgs.value()),
            instanceId == 0 ? net : std::make_shared<Net>(),
            std::make_unique<ScreenshotRenderer>(screenshotBufferPointer),
            currentConfiguration->consoleType
        );

        {
            std::lock_guard<std::mutex> lock(instancesMutex);
            instances[instanceId] = newInstance;
        }

        if (instanceId == 1) LocalSession::enable(true);

        // Only instance 0 produces audio. Other instances are silent
        if (instanceId == 0)
        {
            setupAudio(currentConfiguration->audioSettings);
            setAudioActiveInstance(newInstance);
        }
    }

    void setCodeList(std::list<Cheat> cheats, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance)
            instance->loadCheats(std::move(cheats));
    }

    void setupAchievements(
        std::list<RetroAchievements::RAAchievement> achievements,
        std::list<RetroAchievements::RALeaderboard> leaderboards,
        std::optional<std::string> richPresenceScript
    )
    {
        auto instance = getInstance(0);
        if (instance)
            instance->setupAchievements(std::move(achievements), std::move(leaderboards), std::move(richPresenceScript));
    }

    void unloadRetroAchievementsData()
    {
        auto instance = getInstance(0);
        if (instance)
            instance->unloadRetroAchievementsData();
    }

    std::string getRichPresenceStatus()
    {
        auto instance = getInstance(0);
        if (!instance)
            return "";
        return instance->getRichPresenceStatus();
    }

    std::vector<RetroAchievements::RARuntimeAchievement> getRuntimeAchievements()
    {
        auto instance = getInstance(0);
        if (!instance)
            return {};
        return instance->getRuntimeAchievements();
    }

    /**
     * Used to update the emulator's configuration during runtime. Will only update the configurations that can actually change during runtime without causing issues,
     *
     * @param emulatorConfiguration The new emulator configuration
     */
    void updateEmulatorConfiguration(std::unique_ptr<EmulatorConfiguration> emulatorConfiguration) {
        std::shared_ptr<EmulatorConfiguration> sharedConfig = std::move(emulatorConfiguration);
        for (int i = 0; i < kMaxInstances; i++)
        {
            auto instance = getInstance(i);
            if (instance)
                instance->updateConfiguration(sharedConfig);
        }
        updateAudioSettings(sharedConfig->audioSettings);

        currentConfiguration = sharedConfig;
    }

    int loadRom(std::string romPath, std::string sramPath, RomGbaSlotConfig* gbaSlotConfig, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (!instance)
            return 2;

        if (!instance->loadRom(std::move(romPath), std::move(sramPath)))
            return 2;

        if (gbaSlotConfig->type == GBA_ROM)
        {
            RomGbaSlotConfigGbaRom* gbaRomConfig = (RomGbaSlotConfigGbaRom*) gbaSlotConfig;
            if (!instance->loadGbaRom(gbaRomConfig->romPath, gbaRomConfig->savePath))
                return 1;
        }
        else if (gbaSlotConfig->type == RUMBLE_PAK)
        {
            instance->loadRumblePak();
        }
        else if (gbaSlotConfig->type == MEMORY_EXPANSION)
        {
            instance->loadGbaMemoryExpansion();
        }
        else if (gbaSlotConfig->type == MOTION_PAK_HOMEBREW)
        {
            instance->loadMotionPakHomebrew();
        }
        else if (gbaSlotConfig->type == MOTION_PAK_RETAIL)
        {
            instance->loadMotionPakRetail();
        }

        return 0;
    }

    int bootFirmware(int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (!instance)
            return ROMManager::FIRMWARE_NOT_BOOTABLE;

        // TODO: Maybe validate BIOS and firmware?
        if (instance->bootFirmware())
            return ROMManager::SUCCESS;
        else
            return ROMManager::FIRMWARE_NOT_BOOTABLE;
    }

    void touchScreen(u16 x, u16 y, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance)
            instance->touchScreen(x, y);
    }

    void releaseScreen(int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance)
            instance->releaseScreen();
    }

    void pressKey(u32 key, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance)
            instance->pressKey(key);
    }

    void releaseKey(u32 key, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance)
            instance->releaseKey(key);
    }

    void updateMotionData(float ax, float ay, float az, float rx, float ry, float rz, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance)
            instance->updateMotionData(ax, ay, az, rx, ry, rz);
    }

    bool start(int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (!instance)
            return false;

        // The shared OpenGL context can only be current on one thread at a time, so only instance 0 uses it.
        // Other instances must run with the software renderer
        if (instanceId == 0)
        {
            startAudio();
            setupOpenGlContext();
        }
        else if (openGlContext != nullptr)
        {
            // Secondary instances render on their own thread, so they need their own EGL context. It is created sharing
            // resources with instance 0's context, which allows the UI to sample the frame textures that they produce
            auto* secondaryContext = new OpenGLContext();
            if (secondaryContext->InitContext((long) openGlContext->GetContext()) && secondaryContext->Use())
            {
                secondaryGlContexts[instanceId] = secondaryContext;
            }
            else
            {
                Platform::Log(Platform::LogLevel::Error, "Failed to create OpenGL context for instance %d", instanceId);
                ++SessionMeter::player[1].egl;
                secondaryContext->DeInit(false);
                delete secondaryContext;
                return false;
            }
        }

        else return false;

        instance->start();
        return true;
    }

    u32 loop(int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (!instance)
            return 0;

        {
            std::shared_lock guard(LocalSession::gate);
            MPInterface::Get().Process();
        }
        SessionMeter::pace(instanceId);
        return instance->runFrame();
    }

    Frame* getPresentationFrame(std::optional<std::chrono::time_point<std::chrono::steady_clock>> deadline, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (!instance)
            return nullptr;

        return instance->getPresentationFrame(deadline);
    }

    void pause(int instanceId)
    {
        if (instanceId == 0)
            pauseAudio();
    }

    void resume(int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance && currentConfiguration && currentConfiguration->syncRtcOnResume)
            instance->syncRtcToSystem();

        if (instanceId == 0)
            startAudio();
    }

    void reset(int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance)
            instance->reset();
    }

    bool saveState(const char* path, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (!instance)
            return false;

        Platform::FileHandle* saveStateFile = Platform::OpenFile(path, Platform::FileMode::Write);

        if (!saveStateFile)
            return false;

        Savestate state;
        if (state.Error)
        {
            Platform::CloseFile(saveStateFile);
            return false;
        }

        instance->saveState(&state);

        if (state.Error)
        {
            Platform::CloseFile(saveStateFile);
            return false;
        }

        if (Platform::FileWrite(state.Buffer(), state.Length(), 1, saveStateFile) == 0)
        {
            Platform::Log(Platform::Error, "Failed to write %d-byte savestate to %s\n", state.Length(), path);
            Platform::CloseFile(saveStateFile);
            return false;
        }

        Platform::CloseFile(saveStateFile);
        return true;
    }

    bool loadState(const char* path, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (!instance)
            return false;

        auto saveStateFile = Platform::OpenFile(path, Platform::FileMode::Read);
        if (!saveStateFile)
        {
            Platform::Log(Platform::LogLevel::Error, "Failed to open state file \"%s\"\n", path);
            return false;
        }

        std::unique_ptr<Savestate> backup = std::make_unique<Savestate>(Savestate::DEFAULT_SIZE);
        if (backup->Error)
        {
            Platform::Log(Platform::LogLevel::Error, "Failed to allocate memory for state backup\n");
            Platform::CloseFile(saveStateFile);
            return false;
        }

        if (!instance->saveState(backup.get()) || backup->Error)
        {
            Platform::Log(Platform::LogLevel::Error, "Failed to back up state, aborting load (from \"%s\")\n", path);
            Platform::CloseFile(saveStateFile);
            return false;
        }

        size_t size = Platform::FileLength(saveStateFile);

        // Allocate exactly as much memory as we need for the savestate
        std::vector<u8> buffer(size);
        if (Platform::FileRead(buffer.data(), size, 1, saveStateFile) == 0)
        {
            Platform::Log(Platform::LogLevel::Error, "Failed to read %u-byte state file \"%s\"\n", size, path);
            Platform::CloseFile(saveStateFile);
            return false;
        }
        Platform::CloseFile(saveStateFile);

        std::unique_ptr<Savestate> state = std::make_unique<Savestate>(buffer.data(), size, false);

        if (!instance->loadState(state.get()) || state->Error)
        {
            Platform::Log(Platform::LogLevel::Error, "Failed to load state file \"%s\" into emulator\n", path);
            // Restore backup
            if (!instance->loadState(backup.get()) || state->Error)
                Platform::Log(Platform::LogLevel::Error, "Failed to load backup state\n", path);
            else
                Platform::Log(Platform::LogLevel::Info, "Backup state loaded\n", path);

            return false;
        }
        return true;
    }

    bool loadRewindState(melonDS::RewindSaveState rewindSaveState, int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (!instance)
            return false;

        std::unique_ptr<Savestate> backup = std::make_unique<Savestate>(Savestate::DEFAULT_SIZE);
        if (backup->Error)
        {
            Platform::Log(Platform::LogLevel::Error, "Failed to allocate memory for state backup");
            return false;
        }

        if (!instance->saveState(backup.get()) || backup->Error)
        {
            Platform::Log(Platform::LogLevel::Error, "Failed to back up state, aborting rewind state load");
            return false;
        }

        bool result = instance->loadRewindState(rewindSaveState);
        if (!result)
        {
            Platform::Log(Platform::LogLevel::Error, "Failed to load rewind state");
            // Restore backup
            if (!instance->loadState(backup.get()) || backup->Error)
                Platform::Log(Platform::LogLevel::Error, "Failed to load backup state");
            else
                Platform::Log(Platform::LogLevel::Info, "Backup state loaded");
        }

        return result;
    }

    RewindWindow getRewindWindow(int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (!instance)
            return RewindWindow();

        return instance->getRewindWindow();
    }

    bool takeScreenshot(int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance)
            return instance->takeScreenshot();

        return false;
    }

    void stop(int instanceId)
    {
        auto instance = getInstance(instanceId);
        if (instance)
            instance->stop();

        if (instanceId == 0)
        {
            cleanupOpenGlContext();
        }
        else if (secondaryGlContexts[instanceId] != nullptr)
        {
            secondaryGlContexts[instanceId]->Release();
            secondaryGlContexts[instanceId]->DeInit(false);
            delete secondaryGlContexts[instanceId];
            secondaryGlContexts[instanceId] = nullptr;
        }
    }

    void cleanup(int instanceId)
    {
        if (instanceId < 0 || instanceId >= kMaxInstances)
            return;

        if (instanceId == 0)
            cleanupAudio();

        {
            std::lock_guard<std::mutex> lock(instancesMutex);
            instances[instanceId] = nullptr;
        }

        if (instanceId == 1) LocalSession::enable(false);

        // Shared state is only released when the last instance goes away
        if (!hasAnyInstance())
        {
            net = nullptr;
            eventMessenger = nullptr;
        }
    }

    bool setupOpenGlContext()
    {
        if (openGlContext == nullptr)
            return false;

        if (!openGlContext->Use())
        {
            Platform::Log(Platform::LogLevel::Error, "Failed to use OpenGL context");
            return false;
        }

        return true;
    }

    void cleanupOpenGlContext()
    {
        if (openGlContext == nullptr)
            return;

        openGlContext->Release();
    }
}
