package me.magnum.melonds

import android.net.Uri
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.ui.emulator.render.FrameRenderCallback
import java.nio.ByteBuffer

/**
 * Controls the secondary emulator instance (instance 1), used for local multiplayer.
 * The primary instance (MelonEmulator) must be set up before this one, as it defines the shared configuration.
 */
object SecondaryMelonEmulator {
    external fun setupEmulator(screenshotBuffer: ByteBuffer)

    fun loadRom(romUri: Uri, sramPath: String): MelonEmulator.LoadResult {
        return when (loadRomInternal(romUri.toString(), sramPath)) {
            0, 1 -> MelonEmulator.LoadResult.SUCCESS
            2 -> MelonEmulator.LoadResult.NDS_FAILED
            3 -> MelonEmulator.LoadResult.BIOS_FAILED
            else -> throw RuntimeException("Unknown load result")
        }
    }

    fun bootFirmware(): MelonEmulator.FirmwareLoadResult {
        return MelonEmulator.FirmwareLoadResult.entries[bootFirmwareInternal()]
    }

    private external fun loadRomInternal(romPath: String, sramPath: String): Int

    private external fun bootFirmwareInternal(): Int

    external fun turboOptions(bits: Int)
    external fun counters(id: Int): LongArray
    external fun speedPreset(id: Int, factor: Int)
    external fun benchmark(start: Boolean)
    external fun performance(profile: Int, skip: Int)
    external fun saveSize(code: Int): Int
    external fun snapshotPrimary(gba: Boolean): ByteArray?
    external fun snapshot(id: Int, code: Int): ByteArray?
    external fun selectSecond(value: Boolean)
    external fun wasStopped(): Boolean
    external fun radioStats(): String

    external fun awaitPrimaryPause(): Boolean

    external fun startEmulation(): Boolean

    external fun presentFrame(deadlineNs: Long, frameRenderCallback: FrameRenderCallback)

    external fun getFPS(): Float

    external fun pauseEmulation()

    external fun resumeEmulation()

    external fun stopEmulation()

    external fun onScreenTouch(x: Int, y: Int)

    external fun onScreenRelease()

    fun onInputDown(input: Input) {
        onKeyPress(input.keyCode)
    }

    fun onInputUp(input: Input) {
        onKeyRelease(input.keyCode)
    }

    private external fun onKeyPress(key: Int)

    private external fun onKeyRelease(key: Int)
}
