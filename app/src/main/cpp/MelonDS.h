#ifndef MELONDS_MELONDS_H
#define MELONDS_MELONDS_H

#include <list>
#include <vector>
#include "AndroidFileHandler.h"
#include "AndroidCameraHandler.h"
#include "Configuration.h"
#include "MelonEventMessenger.h"
#include "RewindManager.h"
#include "RomGbaSlotConfig.h"
#include "retroachievements/RAAchievement.h"
#include "retroachievements/RALeaderboard.h"
#include "renderer/FrameQueue.h"
#include "types.h"
#include "../GPU.h"
#include <android/asset_manager.h>

using namespace melonDS;

namespace MelonDSAndroid {
    typedef struct {
        std::vector<u32> code;
    } Cheat;

    typedef enum {
        ROM,
        FIRMWARE
    } RunMode;

    extern OpenGLContext *openGlContext;
    extern AndroidFileHandler* fileHandler;
    extern AndroidCameraHandler* cameraHandler;
    extern std::string internalFilesDir;
    extern std::shared_ptr<MelonEventMessenger> eventMessenger;

    std::vector<u8> snapshotPrimary(bool gba);
    std::vector<u8> snapshotSRAM(int id, u32 code);
    extern void setConfiguration(EmulatorConfiguration emulatorConfiguration);
    extern void setup(AndroidCameraHandler* androidCameraHandler, std::shared_ptr<MelonEventMessenger> androidEventMessenger, u32* screenshotBufferPointer, int instanceId);
    extern void setCodeList(std::list<Cheat> cheats, int instanceId = 0);
    extern void setupAchievements(std::list<RetroAchievements::RAAchievement> achievements, std::list<RetroAchievements::RALeaderboard> leaderboards, std::optional<std::string> richPresenceScript);
    extern void unloadRetroAchievementsData();
    extern std::string getRichPresenceStatus();
    extern std::vector<RetroAchievements::RARuntimeAchievement> getRuntimeAchievements();
    extern void updateEmulatorConfiguration(std::unique_ptr<EmulatorConfiguration> emulatorConfiguration);

    /**
     * Loads the NDS ROM and, optionally, the GBA ROM.
     *
     * @param romPath The path to the NDS rom
     * @param sramPath The path to the rom's SRAM file
     * @param gbaSlotConfig The config to be used for the GBA slot
     * @return The load result. 0 if everything was loaded successfully, 1 if the NDS ROM was loaded but the GBA ROM
     * failed to load, 2 if the NDS ROM failed to load
     */
    extern int loadRom(std::string romPath, std::string sramPath, RomGbaSlotConfig* gbaSlotConfig, int instanceId = 0);
    extern int bootFirmware(int instanceId = 0);
    extern void touchScreen(u16 x, u16 y, int instanceId = 0);
    extern void releaseScreen(int instanceId = 0);
    extern void pressKey(u32 key, int instanceId = 0);
    extern void releaseKey(u32 key, int instanceId = 0);
    extern void updateMotionData(float ax, float ay, float az, float rx, float ry, float rz, int instanceId = 0);
    extern bool start(int instanceId = 0);
    extern u32 loop(int instanceId = 0);
    extern Frame* getPresentationFrame(std::optional<std::chrono::time_point<std::chrono::steady_clock>> deadline, int instanceId = 0);
    extern void pause(int instanceId = 0);
    extern void resume(int instanceId = 0);
    extern void reset(int instanceId = 0);
    extern bool saveState(const char* path, int instanceId = 0);
    extern bool loadState(const char* path, int instanceId = 0);
    extern bool loadRewindState(melonDS::RewindSaveState rewindSaveState, int instanceId = 0);
    extern RewindWindow getRewindWindow(int instanceId = 0);
    extern bool takeScreenshot(int instanceId = 0);
    extern void stop(int instanceId = 0);
    extern void cleanup(int instanceId = 0);
}

#endif //MELONDS_MELONDS_H
