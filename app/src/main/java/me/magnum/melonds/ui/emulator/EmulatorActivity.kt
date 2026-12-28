package me.magnum.melonds.ui.emulator

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.os.ConfigurationCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.squareup.picasso.Picasso
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import me.magnum.melonds.LocalPlayers
import me.magnum.melonds.MelonEmulator
import me.magnum.melonds.R
import me.magnum.melonds.common.PermissionHandler
import me.magnum.melonds.databinding.ActivityEmulatorBinding
import me.magnum.melonds.domain.model.ConsoleType
import me.magnum.melonds.domain.model.ControllerConfiguration
import me.magnum.melonds.domain.model.FpsCounterPosition
import me.magnum.melonds.domain.model.Rect
import me.magnum.melonds.domain.model.SaveStateSlot
import me.magnum.melonds.domain.model.layout.Insets
import me.magnum.melonds.domain.model.layout.LayoutComponent
import me.magnum.melonds.domain.model.layout.ScreenFold
import me.magnum.melonds.domain.model.rewind.RewindWindowPosition
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.model.rom.config.RomGbaSlotConfig
import me.magnum.melonds.domain.model.ui.Orientation
import me.magnum.melonds.extensions.insetsControllerCompat
import me.magnum.melonds.extensions.setLayoutOrientation
import me.magnum.melonds.impl.emulator.LifecycleOwnerProvider
import me.magnum.melonds.impl.layout.DeviceLayoutDisplayMapper
import me.magnum.melonds.impl.layout.SecondaryDisplaySelector
import me.magnum.melonds.impl.system.AppForegroundStateObserver
import me.magnum.melonds.parcelables.RomInfoParcelable
import me.magnum.melonds.parcelables.RomParcelable
import me.magnum.melonds.ui.cheats.CheatsActivity
import me.magnum.melonds.ui.common.rom.EmulatorLaunchValidatorDelegate
import me.magnum.melonds.ui.emulator.component.EmulatorOverlayTracker
import me.magnum.melonds.ui.emulator.input.ConnectedControllerManager
import me.magnum.melonds.ui.emulator.input.EmulatorMotionManager
import me.magnum.melonds.ui.emulator.input.EmulatorRumbleManager
import me.magnum.melonds.ui.emulator.input.FrontendInputHandler
import me.magnum.melonds.ui.emulator.input.INativeInputListener
import me.magnum.melonds.ui.emulator.input.InputProcessor
import me.magnum.melonds.ui.emulator.input.MelonTouchHandler
import me.magnum.melonds.ui.emulator.model.EmulatorOverlay
import me.magnum.melonds.ui.emulator.model.EmulatorState
import me.magnum.melonds.ui.emulator.model.EmulatorUiEvent
import me.magnum.melonds.ui.emulator.model.LaunchArgs
import me.magnum.melonds.ui.emulator.model.PauseMenu
import me.magnum.melonds.ui.emulator.model.RAEventUi
import me.magnum.melonds.ui.emulator.model.RewindWindowState
import me.magnum.melonds.ui.emulator.model.RumbleEvent
import me.magnum.melonds.ui.emulator.model.RuntimeInputLayoutConfiguration
import me.magnum.melonds.ui.emulator.model.ToastEvent
import me.magnum.melonds.ui.emulator.render.ChoreographerFrameRenderer
import me.magnum.melonds.ui.emulator.render.ChoreographerFrameRendererFactory
import me.magnum.melonds.ui.emulator.render.ExternalPresentation
import me.magnum.melonds.ui.emulator.render.FrameRenderCoordinator
import me.magnum.melonds.ui.emulator.rewind.model.RewindWindow
import me.magnum.melonds.ui.emulator.rom.SaveStateAdapter
import me.magnum.melonds.ui.emulator.ui.AchievementListDialog
import me.magnum.melonds.ui.emulator.ui.AchievementUpdatesUi
import me.magnum.melonds.ui.emulator.ui.PendingSubmissionsDialog
import me.magnum.melonds.ui.emulator.ui.RewindWindowUi
import me.magnum.melonds.ui.layouteditor.model.LayoutTarget
import me.magnum.melonds.ui.settings.SettingsActivity
import me.magnum.melonds.ui.theme.MelonTheme
import java.text.SimpleDateFormat
import javax.inject.Inject

@AndroidEntryPoint
class EmulatorActivity : AppCompatActivity() {
    companion object {
        val wfcRunning = java.util.concurrent.atomic.AtomicInteger()
        const val KEY_ROM = "rom"
        const val KEY_PATH = "PATH"
        const val KEY_URI = "uri"
        const val KEY_BOOT_FIRMWARE_CONSOLE = "boot_firmware_console"
        const val KEY_BOOT_FIRMWARE_ONLY = "boot_firmware_only"

        fun getRomEmulatorActivityIntent(context: Context, rom: Rom): Intent {
            return Intent(context, EmulatorActivity::class.java).apply {
                putExtra(KEY_ROM, RomParcelable(rom))
            }
        }

        fun getFirmwareEmulatorActivityIntent(context: Context, consoleType: ConsoleType): Intent {
            return Intent(context, EmulatorActivity::class.java).apply {
                putExtra(KEY_BOOT_FIRMWARE_ONLY, true)
                putExtra(KEY_BOOT_FIRMWARE_CONSOLE, consoleType.ordinal)
            }
        }
    }

    private lateinit var binding: ActivityEmulatorBinding
    private val viewModel: EmulatorViewModel by viewModels(
        extrasProducer = {
            val extras = MutableCreationExtras(defaultViewModelCreationExtras)
            // Inject intent data into view-model creation extras to make it accessible through the SavedStateHandle
            intent.data?.let { dataUri ->
                val existingExtras = extras[DEFAULT_ARGS_KEY]?.let { Bundle(it) } ?: Bundle()
                existingExtras.putString(KEY_URI, dataUri.toString())
                extras[DEFAULT_ARGS_KEY] = existingExtras
            }
            extras
        }
    )

    @Inject
    lateinit var secondaryDisplaySelector: SecondaryDisplaySelector

    @Inject
    lateinit var deviceLayoutDisplayMapper: DeviceLayoutDisplayMapper

    @Inject
    lateinit var picasso: Picasso

    @Inject
    lateinit var permissionHandler: PermissionHandler

    @Inject
    lateinit var lifecycleOwnerProvider: LifecycleOwnerProvider

    @Inject
    lateinit var appForegroundStateObserver: AppForegroundStateObserver

    private var presentation: ExternalPresentation? = null

    private lateinit var handler: Handler
    private val displayListener = object : DisplayManager.DisplayListener {

        override fun onDisplayAdded(displayId: Int) {
            runOnUiThread {
                updateDisplays()
            }
        }

        override fun onDisplayRemoved(displayId: Int) {
            runOnUiThread {
                updateDisplays()
            }
        }

        override fun onDisplayChanged(displayId: Int) {
            updateDisplays()
        }
    }

    private val connectedControllerManager = ConnectedControllerManager()
    private lateinit var emulatorLaunchValidatorDelegate: EmulatorLaunchValidatorDelegate
    private lateinit var emulatorRumbleManager: EmulatorRumbleManager
    private lateinit var emulatorMotionManager: EmulatorMotionManager
    private lateinit var frameRenderCoordinator: FrameRenderCoordinator
    private lateinit var choreographerFrameRenderer: ChoreographerFrameRenderer
    private lateinit var mainScreenRenderer: DSRenderer
    private lateinit var melonTouchHandler: MelonTouchHandler
    private lateinit var nativeInputListener: INativeInputListener
    private val frontendInputHandler = object : FrontendInputHandler() {
        val fastForwardEnabled: Boolean get() = MelonEmulator.fastForwardActive()
        var microphoneEnabled = true
            private set

        override fun onSoftInputTogglePressed() {
            binding.viewLayoutControls.toggleSoftInputVisibility()
            presentation?.layoutView?.toggleSoftInputVisibility()
        }

        override fun onPausePressed() {
            viewModel.pauseEmulator(true)
        }

        override fun onFastForwardPressed() {
            if (LocalPlayers.pinned(applicationContext)) {
                Toast.makeText(this@EmulatorActivity, "Avanço fixo · segure ⏩ para desativar", Toast.LENGTH_SHORT).show()
                syncSpeed()
                return
            }
            MelonEmulator.setFastForwardEnabled(!fastForwardEnabled)
            syncSpeed()
        }

        fun syncSpeed() {
            binding.viewLayoutControls.setLayoutComponentToggleState(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE, fastForwardEnabled)
            presentation?.layoutView?.setLayoutComponentToggleState(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE, fastForwardEnabled)
            refreshTools()
        }

        override fun onMicrophonePressed() {
            microphoneEnabled = !microphoneEnabled
            binding.viewLayoutControls.setLayoutComponentToggleState(LayoutComponent.BUTTON_MICROPHONE_TOGGLE, microphoneEnabled)
            presentation?.layoutView?.setLayoutComponentToggleState(LayoutComponent.BUTTON_MICROPHONE_TOGGLE, microphoneEnabled)
            MelonEmulator.setMicrophoneEnabled(microphoneEnabled)
        }

        override fun onResetPressed() {
            viewModel.resetEmulator()
        }

        override fun onSwapScreens() {
            swapScreen()
        }

        override fun onQuickSave() {
            viewModel.doQuickSave()
        }

        override fun onQuickLoad() {
            viewModel.doQuickLoad()
        }

        override fun onRewind() {
            viewModel.onOpenRewind()
        }
    }
    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.onSettingsChanged()
        setupSustainedPerformanceMode()
        setupFpsCounter()
        viewModel.resumeEmulator()
    }
    private val cheatsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.onCheatsChanged()
        viewModel.resumeEmulator()
    }
    private val permissionRequestLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        lifecycleScope.launch {
            it.keys.forEach { permission ->
                permissionHandler.notifyPermissionStatusUpdated(permission)
            }
        }
    }
    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            handleBackPressed()
        }
    }

    private val rewindWindowState = mutableStateOf<RewindWindowState>(RewindWindowState.Hidden)
    private val showAchievementList = mutableStateOf(false)
    private val showPendingSubmissionsDialog = mutableStateOf(false)

    private val activeOverlays = EmulatorOverlayTracker(
        onOverlaysCleared = {
            disableScreenTimeOut()
            presentation?.setPauseOverlayVisibility(false)
        },
        onOverlaysPresent = {
            enableScreenTimeOut()
            presentation?.setPauseOverlayVisibility(true)
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wfcRunning.incrementAndGet()
        handler = Handler(mainLooper)
        lifecycleOwnerProvider.setCurrentLifecycleOwner(this)
        binding = ActivityEmulatorBinding.inflate(layoutInflater)
        supportRequestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(binding.root)
        binding.quickSettings.setOnClickListener { quickSettings() }
        binding.quickSpeed.setOnClickListener {
            frontendInputHandler.onFastForwardPressed()
            if (!LocalPlayers.pinned(applicationContext)) Toast.makeText(this, if (frontendInputHandler.fastForwardEnabled) LocalPlayers.speedMessage() else "Avanço desligado · velocidade normal",Toast.LENGTH_SHORT).show()
        }
        binding.quickSpeed.setOnLongClickListener {
            chooseSpeed(if (LocalPlayers.second) 1 else 0)
            true
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                LocalPlayers.speedFallback.collectLatest { limited ->
                    refreshTools()
                    if (limited) Toast.makeText(this@EmulatorActivity,
                        "Proteção wireless · 60 FPS temporários. O avanço volta automaticamente quando a conexão estabilizar.",
                        Toast.LENGTH_LONG).show()
                }
            }
        }
        binding.quickPlayer.setOnClickListener {
            if (LocalPlayers.active) {
                LocalPlayers.switchPlayer()
                refreshTools()
            }
        }
        setupFullscreen()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
            binding.quickTools.updateLayoutParams<ConstraintLayout.LayoutParams> {
                topMargin = insets.top
                rightMargin = insets.right
            }
            toolTop = insets.top
            toolRight = insets.right
            binding.textFps.updateLayoutParams<ConstraintLayout.LayoutParams> {
                setMargins(insets.left, insets.top + toolHeight, insets.right, insets.bottom)
            }

            val uiInsets = Insets(insets.left, insets.top, insets.right, insets.bottom)
            viewModel.setUiInsets(uiInsets)

            WindowInsetsCompat.CONSUMED
        }

        onBackPressedDispatcher.addCallback(backPressedCallback)

        emulatorLaunchValidatorDelegate = EmulatorLaunchValidatorDelegate(this, object : EmulatorLaunchValidatorDelegate.Callback {
            override fun onRomValidated(rom: Rom) {
                viewModel.onRomLaunchValidated(rom)
            }

            override fun onFirmwareValidated(consoleType: ConsoleType) {
                viewModel.onFirmwareLaunchValidated(consoleType)
            }

            override fun onValidationAborted() {
                finish()
            }
        })
        emulatorRumbleManager = EmulatorRumbleManager(this, lifecycleScope, connectedControllerManager)
        emulatorMotionManager = EmulatorMotionManager(this, lifecycleScope, connectedControllerManager)
        frameRenderCoordinator = FrameRenderCoordinator(LocalPlayers::present)
        choreographerFrameRenderer = ChoreographerFrameRendererFactory.createFrameRenderer(frameRenderCoordinator)
        melonTouchHandler = MelonTouchHandler()
        mainScreenRenderer = DSRenderer(this)
        binding.surfaceMain.apply {
            setRenderer(mainScreenRenderer)
        }

        binding.textFps.visibility = View.INVISIBLE
        binding.viewLayoutControls.setLayoutComponentViewBuilderFactory(RuntimeLayoutComponentViewBuilderFactory())
        binding.viewLayoutControls.apply {
            setFrontendInputHandler(frontendInputHandler)
            setSystemInputHandler(melonTouchHandler)
        }

        val layoutChangeListener = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val oldWith = oldRight - oldLeft
            val oldHeight = oldBottom - oldTop

            val newWidth = right - left
            val newHeight = bottom - top

            if (newWidth != oldWith || newHeight != oldHeight) {
                updateRendererScreenAreas()
                viewModel.setUiSize(newWidth, newHeight)
            }
        }
        binding.viewLayoutControls.addOnLayoutChangeListener(layoutChangeListener)

        updateOrientation(resources.configuration)
        disableScreenTimeOut()

        binding.layoutCompose.setContent {
            MelonTheme {
                val achievementsViewModel = viewModels<EmulatorRetroAchievementsViewModel>().value

                LaunchedEffect(Unit) {
                    viewModel.achievementsEvent.filterIsInstance<RAEventUi.Reset>().collect {
                        achievementsViewModel.onSessionReset()
                    }
                }

                AchievementUpdatesUi(viewModel)

                RewindWindowUi(
                    state = rewindWindowState.value,
                    onRewindSaveStateSelected = { state ->
                        viewModel.rewindToState(state)
                        closeRewindWindow()
                    },
                    onDismiss = ::closeRewindWindow,
                )

                if (showAchievementList.value) {
                    AchievementListDialog(
                        viewModel = achievementsViewModel,
                        onDismiss = {
                            activeOverlays.removeActiveOverlay(EmulatorOverlay.ACHIEVEMENTS_DIALOG)
                            viewModel.resumeEmulator()
                            showAchievementList.value = false
                        }
                    )
                }

                if (showPendingSubmissionsDialog.value) {
                    PendingSubmissionsDialog(
                        pendingSubmissionsSummaryFlow = viewModel.pendingSubmissionsSummary,
                        onExit = { viewModel.exitEmulator(force = true) },
                        onCancel = {
                            activeOverlays.removeActiveOverlay(EmulatorOverlay.PENDING_SUBMISSION_CONFIRM_EXIT)
                            viewModel.resumeEmulator()
                            showPendingSubmissionsDialog.value = false
                        }
                    )
                }
            }
        }

        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                permissionHandler.observePermissionRequests().collect {
                    permissionRequestLauncher.launch(arrayOf(it))
                }
            }
        }

        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.runtimeLayout.collectLatest {
                    setupSoftInput(it)
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.controllerConfiguration.collect {
                    setupInputHandling(it)
                    connectedControllerManager.setCurrentControllerConfiguration(it)
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                connectedControllerManager.controllersState.collect {
                    binding.viewLayoutControls.setConnectedControllersState(it)
                    presentation?.layoutView?.setConnectedControllersState(it)
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.mainScreenBackground.collectLatest {
                    mainScreenRenderer.setBackground(it)
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.secondaryScreenBackground.collectLatest {
                    presentation?.updateBackground(it)
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.runtimeRendererConfiguration.collectLatest {
                    if (it != null) {
                        frameRenderCoordinator.setRenderStrategy(it.renderStrategy)
                    }
                    mainScreenRenderer.updateRendererConfiguration(it)
                    presentation?.updateRendererConfiguration(it)
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.currentFps.collectLatest {
                    if (it == null) {
                        binding.textFps.text = null
                    } else {
                        val label = if (!LocalPlayers.active) "" else if (LocalPlayers.second) "P2 " else "P1 "
                        binding.textFps.text = label + getString(R.string.info_fps, it) + LocalPlayers.speedReadout()
                    }
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.toastEvent.collectLatest {
                    val (message, duration) = when (it) {
                        ToastEvent.GbaLoadFailed -> R.string.error_load_gba_rom to Toast.LENGTH_SHORT
                        ToastEvent.QuickSaveSuccessful -> R.string.saved to Toast.LENGTH_SHORT
                        ToastEvent.QuickLoadSuccessful -> R.string.loaded to Toast.LENGTH_SHORT
                        ToastEvent.RewindNotEnabled -> R.string.rewind_not_enabled to Toast.LENGTH_SHORT
                        ToastEvent.RewindNotAvailableWhileRAHardcoreModeEnabled -> R.string.rewind_unavailable_ra_hardcore_enabled to Toast.LENGTH_LONG
                        ToastEvent.StateLoadFailed -> R.string.failed_load_state to Toast.LENGTH_SHORT
                        ToastEvent.StateSaveFailed -> R.string.failed_save_state to Toast.LENGTH_SHORT
                        ToastEvent.StateStateDoesNotExist -> R.string.cant_load_empty_slot to Toast.LENGTH_SHORT
                        ToastEvent.CannotUseSaveStatesWhenRAHardcoreIsEnabled -> R.string.save_states_unavailable_ra_hardcore_enabled to Toast.LENGTH_LONG
                        ToastEvent.CannotLoadStateWhenRunningFirmware,
                        ToastEvent.CannotSaveStateWhenRunningFirmware -> R.string.save_states_not_supported to Toast.LENGTH_LONG
                        ToastEvent.CannotSwitchRetroAchievementsMode -> R.string.retro_achievements_relaunch_to_apply_settings to Toast.LENGTH_LONG
                        ToastEvent.GbaModeNotSupported -> R.string.emulator_stop_gba_mode_unsupported to Toast.LENGTH_SHORT
                        ToastEvent.InternalError -> R.string.emulator_stop_internal_error to Toast.LENGTH_LONG
                    }

                    Toast.makeText(this@EmulatorActivity, message, duration).show()
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiEvent.collectLatest {
                    when (it) {
                        EmulatorUiEvent.CloseEmulator -> {
                            choreographerFrameRenderer.stopRendering()
                            presentation?.dismiss()
                            visitAfterStop?.let { rom ->
                                visitAfterStop = null
                                startActivity(Intent(this@EmulatorActivity, me.magnum.melonds.ui.romdetails.RomDetailsActivity::class.java)
                                    .putExtra(KEY_ROM, RomParcelable(rom)).putExtra("islandAfterStop", true))
                            }
                            finish()
                        }
                        is EmulatorUiEvent.OpenScreen.CheatsScreen -> {
                            val intent = Intent(this@EmulatorActivity, CheatsActivity::class.java)
                            intent.putExtra(CheatsActivity.KEY_ROM_INFO, RomInfoParcelable.fromRomInfo(it.romInfo))
                            cheatsLauncher.launch(intent)
                        }
                        EmulatorUiEvent.OpenScreen.SettingsScreen -> {
                            val settingsIntent = Intent(this@EmulatorActivity, SettingsActivity::class.java)
                            settingsLauncher.launch(settingsIntent)
                        }
                        is EmulatorUiEvent.ShowPauseMenu -> openWheel(it.pauseMenu)
                        is EmulatorUiEvent.ShowRewindWindow -> showRewindWindow(it.rewindWindow, it.windowPosition)
                        is EmulatorUiEvent.ShowRomSaveStates -> {
                            showSaveStateSlotsDialog(it.saveStates) { slot ->
                                if (it.reason == EmulatorUiEvent.ShowRomSaveStates.Reason.SAVING) {
                                    viewModel.saveStateToSlot(slot)
                                } else {
                                    viewModel.loadStateFromSlot(slot)
                                }
                            }
                        }
                        EmulatorUiEvent.ShowAchievementList -> {
                            activeOverlays.addActiveOverlay(EmulatorOverlay.ACHIEVEMENTS_DIALOG)
                            showAchievementList.value = true
                        }
                        EmulatorUiEvent.ShowPendingSubmissionsDialog -> {
                            visitAfterStop = null
                            activeOverlays.addActiveOverlay(EmulatorOverlay.PENDING_SUBMISSION_CONFIRM_EXIT)
                            showPendingSubmissionsDialog.value = true
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.rumbleEvent.collect {
                    when (it) {
                        is RumbleEvent.RumbleStart -> emulatorRumbleManager.startRumbling()
                        RumbleEvent.RumbleStop -> emulatorRumbleManager.stopRumbling()
                    }
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.emulatorState.collectLatest {
                    binding.quickTools.isVisible = it.isRunning()
                    if (it.isRunning()) {
                        frontendInputHandler.syncSpeed()
                    }
                    when (it) {
                        is EmulatorState.Uninitialized -> {
                            binding.viewLayoutControls.isInvisible = true
                            binding.textFps.isGone = true
                            binding.textLoading.isGone = true
                        }
                        is EmulatorState.ValidatingFirmware -> {
                            showLoadingState()
                            emulatorMotionManager.stop()
                            emulatorLaunchValidatorDelegate.validateFirmware(it.consoleType)
                        }
                        is EmulatorState.ValidatingRom -> {
                            showLoadingState()
                            emulatorMotionManager.stop()
                            emulatorLaunchValidatorDelegate.validateRom(it.rom)
                        }
                        EmulatorState.LoadingFirmware,
                        EmulatorState.LoadingRom -> showLoadingState()
                        is EmulatorState.RunningRom,
                        is EmulatorState.RunningFirmware -> {
                            setupSustainedPerformanceMode()
                            setupFpsCounter()
                            binding.textLoading.isGone = true
                            binding.viewLayoutControls.isVisible = true
                            backPressedCallback.isEnabled = true
                            if (it is EmulatorState.RunningRom) {
                                startMotionManagerIfNeeded(it.rom)
                            }
                        }
                        is EmulatorState.RomLoadError -> {
                            binding.viewLayoutControls.isInvisible = true
                            binding.textFps.isGone = true
                            binding.textLoading.isGone = true
                            showRomLoadErrorDialog()
                        }
                        is EmulatorState.FirmwareLoadError -> {
                            binding.viewLayoutControls.isInvisible = true
                            binding.textFps.isGone = true
                            binding.textLoading.isGone = true
                            showFirmwareLoadErrorDialog(it)
                        }
                        is EmulatorState.RomNotFoundError -> {
                            binding.viewLayoutControls.isInvisible = true
                            binding.textFps.isGone = true
                            binding.textLoading.isGone = true
                            showRomNotFoundDialog(it.romPath)
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker.getOrCreate(this@EmulatorActivity).windowLayoutInfo(this@EmulatorActivity).collect {
                    val folds = it.displayFeatures.mapNotNull {
                        if (it is FoldingFeature) {
                            ScreenFold(
                                orientation = if (it.orientation == FoldingFeature.Orientation.HORIZONTAL) Orientation.LANDSCAPE else Orientation.PORTRAIT,
                                type = if (it.isSeparating) ScreenFold.FoldType.SEAMLESS else ScreenFold.FoldType.GAP,
                                foldBounds = Rect(it.bounds.left, it.bounds.top, it.bounds.width(), it.bounds.height())
                            )
                        } else {
                            null
                        }
                    }
                    viewModel.setScreenFolds(folds)
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.CREATED) {
                appForegroundStateObserver.onAppMovedToBackgroundEvent.collect {
                    presentation?.dismiss()
                    presentation = null
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        updateDisplays()
        getSystemService<DisplayManager>()?.registerDisplayListener(displayListener, null)
        getSystemService<InputManager>()?.registerInputDeviceListener(connectedControllerManager, null)
        connectedControllerManager.startTrackingControllers()
        frameRenderCoordinator.addSurface(binding.surfaceMain)
    }

    private fun updateDisplays() {
        val currentDisplay = ContextCompat.getDisplayOrDefault(this)
        val secondaryDisplay = secondaryDisplaySelector.getSecondaryDisplay(this)

        val displays = deviceLayoutDisplayMapper.mapDisplaysToLayoutDisplays(currentDisplay, secondaryDisplay)
        viewModel.setConnectedDisplays(displays)

        showExternalDisplay(secondaryDisplay)
    }

    private fun showExternalDisplay(secondaryDisplay: Display?) {
        if (presentation?.display?.displayId == secondaryDisplay?.displayId) {
            return
        }

        presentation?.dismiss()
        presentation = null

        if (secondaryDisplay != null) {
            presentation = ExternalPresentation(
                context = this,
                display = secondaryDisplay,
                frameRenderCoordinator = frameRenderCoordinator,
            ).apply {
                layoutView.apply {
                    setLayoutComponentViewBuilderFactory(RuntimeLayoutComponentViewBuilderFactory())
                    setFrontendInputHandler(frontendInputHandler)
                    setSystemInputHandler(melonTouchHandler)
                    viewModel.runtimeLayout.value?.let {
                        updateLayout(it)
                    }

                    setLayoutComponentToggleState(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE, frontendInputHandler.fastForwardEnabled)
                    setLayoutComponentToggleState(LayoutComponent.BUTTON_MICROPHONE_TOGGLE, frontendInputHandler.microphoneEnabled)
                    setConnectedControllersState(connectedControllerManager.controllersState.value)
                }

                updateRendererConfiguration(viewModel.runtimeRendererConfiguration.value)
                updateBackground(viewModel.secondaryScreenBackground.value)
                if (binding.viewLayoutControls.areScreensSwapped()) {
                    swapScreens()
                }
                if (activeOverlays.hasActiveOverlays()) {
                    setPauseOverlayVisibility(true)
                }

                show()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        val launchArgs = LaunchArgs.fromIntent(intent)
        // Invalid arguments. Ignore completely
        if (launchArgs == null)
            return

        val currentState = viewModel.emulatorState.value
        if (currentState.isRunning()) {
            // If the same ROM/firmware is already running, ignore the intent
            if (launchArgs.matchesRunningState(currentState)) {
                return
            }

            viewModel.pauseEmulator(false)

            activeOverlays.addActiveOverlay(EmulatorOverlay.SWITCH_NEW_ROM_DIALOG)
            AlertDialog.Builder(this)
                    .setTitle(getString(R.string.title_emulator_running))
                    .setMessage(getString(R.string.message_stop_emulation))
                    .setPositiveButton(R.string.ok) { _, _ ->
                        setIntent(intent)
                        viewModel.relaunchWithNewArgs(launchArgs)
                    }
                    .setNegativeButton(R.string.no) { dialog, _ ->
                        dialog.cancel()
                    }
                    .setOnDismissListener {
                        activeOverlays.removeActiveOverlay(EmulatorOverlay.SWITCH_NEW_ROM_DIALOG)
                    }
                    .setOnCancelListener {
                        viewModel.resumeEmulator()
                    }
                    .show()
        }
    }

    override fun onResume() {
        super.onResume()
        choreographerFrameRenderer.startRendering()
        emulatorMotionManager.resume()

        if (!activeOverlays.hasActiveOverlays()) {
            disableScreenTimeOut()
            viewModel.resumeEmulator()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        setupFullscreen()
    }

    private fun setupFullscreen() {
        window.insetsControllerCompat?.let {
            it.hide(WindowInsetsCompat.Type.navigationBars())
            it.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun startMotionManagerIfNeeded(rom: Rom) {
        val gbaSlotConfig = rom.config.gbaSlotConfig
        if (gbaSlotConfig is RomGbaSlotConfig.MotionPakHomebrew || gbaSlotConfig is RomGbaSlotConfig.MotionPakRetail) {
            emulatorMotionManager.start()
        }
    }

    private fun setupSustainedPerformanceMode() {
        window.setSustainedPerformanceMode(viewModel.isSustainedPerformanceModeEnabled())
    }

    private fun setupFpsCounter() {
        val fpsCounterPosition = viewModel.getFpsCounterPosition()
        if (fpsCounterPosition == FpsCounterPosition.HIDDEN) {
            binding.textFps.isGone = true
        } else {
            binding.textFps.isVisible = true
            val newParams = binding.textFps.layoutParams as ConstraintLayout.LayoutParams
            when (fpsCounterPosition) {
                FpsCounterPosition.TOP_LEFT -> {
                    newParams.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                    newParams.leftToLeft = ConstraintLayout.LayoutParams.PARENT_ID
                }
                FpsCounterPosition.TOP_CENTER -> {
                    newParams.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                    newParams.leftToLeft = ConstraintLayout.LayoutParams.PARENT_ID
                    newParams.rightToRight = ConstraintLayout.LayoutParams.PARENT_ID
                }
                FpsCounterPosition.TOP_RIGHT -> {
                    newParams.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                    newParams.rightToRight = ConstraintLayout.LayoutParams.PARENT_ID
                }
                FpsCounterPosition.BOTTOM_LEFT -> {
                    newParams.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                    newParams.leftToLeft = ConstraintLayout.LayoutParams.PARENT_ID
                }
                FpsCounterPosition.BOTTOM_CENTER -> {
                    newParams.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                    newParams.leftToLeft = ConstraintLayout.LayoutParams.PARENT_ID
                    newParams.rightToRight = ConstraintLayout.LayoutParams.PARENT_ID
                }
                FpsCounterPosition.BOTTOM_RIGHT -> {
                    newParams.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                    newParams.rightToRight = ConstraintLayout.LayoutParams.PARENT_ID
                }
                FpsCounterPosition.HIDDEN -> { /* Do nothing here */ }
            }
            binding.textFps.layoutParams = newParams
        }
    }

    private fun setupSoftInput(layoutConfiguration: RuntimeInputLayoutConfiguration?) {
        if (layoutConfiguration != null) {
            setLayoutOrientation(layoutConfiguration.layoutOrientation)
            with(binding.viewLayoutControls) {
                instantiateLayout(reserveTools(layoutConfiguration), LayoutTarget.MAIN_SCREEN)
                setLayoutComponentToggleState(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE, frontendInputHandler.fastForwardEnabled)
                setLayoutComponentToggleState(LayoutComponent.BUTTON_MICROPHONE_TOGGLE, frontendInputHandler.microphoneEnabled)
            }
            handler.post {
                updateRendererScreenAreas()
            }

            presentation?.apply {
                updateLayout(layoutConfiguration)
                layoutView.setLayoutComponentToggleState(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE, frontendInputHandler.fastForwardEnabled)
                layoutView.setLayoutComponentToggleState(LayoutComponent.BUTTON_MICROPHONE_TOGGLE, frontendInputHandler.microphoneEnabled)
            }
        } else {
            binding.viewLayoutControls.destroyLayout()
            presentation?.layoutView?.destroyLayout()
        }
    }

    private fun swapScreen() {
        binding.viewLayoutControls.swapScreens()
        presentation?.swapScreens()

        updateRendererScreenAreas()
    }

    private fun updateRendererScreenAreas() {
        val (topScreen, bottomScreen) = if (binding.viewLayoutControls.areScreensSwapped()) {
            LayoutComponent.BOTTOM_SCREEN to LayoutComponent.TOP_SCREEN
        } else {
            LayoutComponent.TOP_SCREEN to LayoutComponent.BOTTOM_SCREEN
        }
        val topView = binding.viewLayoutControls.getLayoutComponentView(topScreen)
        val bottomView = binding.viewLayoutControls.getLayoutComponentView(bottomScreen)
        mainScreenRenderer.updateScreenAreas(
            topView?.getRect(),
            bottomView?.getRect(),
            topView?.baseAlpha ?: 1f,
            bottomView?.baseAlpha ?: 1f,
            topView?.onTop ?: false,
            bottomView?.onTop ?: false,
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val touchScreenArea = bottomView?.getRect()?.let {
                val rect = android.graphics.Rect(it.x, it.y, it.right, it.bottom)
                listOf(rect)
            }
            window?.systemGestureExclusionRects = touchScreenArea.orEmpty()
        }
    }

    private fun setupInputHandling(controllerConfiguration: ControllerConfiguration) {
        nativeInputListener = InputProcessor(controllerConfiguration, melonTouchHandler, frontendInputHandler)
    }

    private fun handleBackPressed() {
        viewModel.pauseEmulator(true)
    }

    private val exportStats = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        lifecycleScope.launch {
            try {
                if (uri != null) withContext(Dispatchers.IO) {
                    val revisions = runCatching { assets.open("build-revisions.txt").bufferedReader().use { it.readText() } }
                        .getOrDefault("local build\n")
                    val report = revisions + LocalPlayers.diagnostics(applicationContext)
                    checkNotNull(contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(report) }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Toast.makeText(this@EmulatorActivity, "Falha ao exportar diagnóstico", Toast.LENGTH_LONG).show()
            } finally {
                finishPlayerPicker()
            }
        }
    }

    private fun finishPlayerPicker() {
        refreshTools()
        activeOverlays.removeActiveOverlay(EmulatorOverlay.PLAYER_PICKER)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !activeOverlays.hasActiveOverlays())
            viewModel.resumeEmulator()
    }

    private var pendingRom: android.net.Uri? = null
    private var pendingSave: me.magnum.melonds.PlayerSave? = null

    private fun saveError() {
        Toast.makeText(this, "Confira a ROM, o tamanho do save e se o jogo foi salvo pelo menu interno.", Toast.LENGTH_LONG).show()
        finishPlayerPicker()
    }

    private fun launchBackup(pair: Boolean, gba: Boolean) {
        if (LocalPlayers.paired()) {
            Toast.makeText(this, "Saia da comunicação local antes de exportar.", Toast.LENGTH_LONG).show()
            return
        }
        activeOverlays.addActiveOverlay(EmulatorOverlay.PLAYER_PICKER)
        viewModel.pauseEmulator(false)
        when {
            pair && gba -> exportAll.launch("DS-e-GBA.zip")
            pair -> exportDs.launch("Jogadores-DS.zip")
            gba -> exportGba.launch("GBA.sav")
            else -> exportPrimary.launch("Player1.sav")
        }
    }

    private fun saveCenter() {
        if (viewModel.emulatorState.value !is EmulatorState.RunningRom) return
        val options = mutableListOf("Exportar Player 1", "Exportar GBA", "Backup ZIP · jogadores DS ativos", "Backup ZIP · DS ativos + GBA")
        if (LocalPlayers.active) options.add("Exportar Player 2")
        options.add("Como importar ou restaurar")
        AlertDialog.Builder(this).setTitle("Saves internos · salve no jogo antes")
            .setItems(options.toTypedArray()) { _, i ->
                when {
                    i == options.lastIndex -> AlertDialog.Builder(this).setTitle("Restaurar progresso")
                        .setMessage("Escolha o mesmo ZIP para cada jogador. A verificação é automática. Na engrenagem da ROM, escolha Importar save para P1 ou Pal Park para GBA. Para P2, abra a ROM secundária e escolha Importar. Use o jogo e a versão correspondentes. A pasta padrão só localiza arquivos com o nome esperado.")
                        .setPositiveButton("Fechar", null).show()
                    i == 4 -> {
                        if (LocalPlayers.paired()) Toast.makeText(this, "Saia da comunicação local primeiro.", Toast.LENGTH_LONG).show()
                        else {
                            activeOverlays.addActiveOverlay(EmulatorOverlay.PLAYER_PICKER)
                            viewModel.pauseEmulator(false)
                            exportPlayer.launch("Player2.sav")
                        }
                    }
                    else -> launchBackup(i >= 2, i == 1 || i == 3)
                }
            }.show()
    }

    private fun saveResult(uri: android.net.Uri?, pair: Boolean, gba: Boolean) {
        lifecycleScope.launch {
            try {
                if (uri != null) {
                    val names = withContext(Dispatchers.IO) {
                        val files = LocalPlayers.backup(pair, gba)
                        me.magnum.melonds.VerifiedBackup.write(contentResolver, uri, files, pair)
                        files.keys.joinToString()
                    }
                    Toast.makeText(this@EmulatorActivity, "Exportação verificada · $names", Toast.LENGTH_LONG).show()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                Toast.makeText(this@EmulatorActivity, "Backup não confirmado. Confira os saves ativos e o destino. Descarte o arquivo incompleto.", Toast.LENGTH_LONG).show()
            } finally { finishPlayerPicker() }
        }
    }

    private val exportPrimary = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { saveResult(it, false, false) }
    private val exportGba = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { saveResult(it, false, true) }
    private val exportDs = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { saveResult(it, true, false) }
    private val exportAll = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { saveResult(it, true, true) }

    private val exportPlayer = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { dest ->
        lifecycleScope.launch {
            try {
                if (dest != null) withContext(Dispatchers.IO) {
                    val bytes = LocalPlayers.exportSave()
                    me.magnum.melonds.VerifiedBackup.write(contentResolver, dest, mapOf("Player2.sav" to bytes), false)
                }
                finishPlayerPicker()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { saveError() }
        }
    }

    private fun launchPlayer(mode: Int, confirmed: Boolean, source: android.net.Uri? = null, backup: java.io.File? = null) {
        lifecycleScope.launch {
            try {
                val rom = checkNotNull(pendingRom)
                val save = checkNotNull(pendingSave)
                withContext(Dispatchers.IO) {
                    val imported = backup?.inputStream()?.use(save::read) ?: source?.let {
                        val name = androidx.documentfile.provider.DocumentFile.fromSingleUri(applicationContext, it)?.name.orEmpty()
                        me.magnum.melonds.VerifiedBackup.open(applicationContext, it, name, "Player2.sav", save.size).use(save::read)
                    }
                    check(LocalPlayers.open(rom, save, mode, imported, confirmed))
                }
                finishPlayerPicker()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { saveError() }
        }
    }

    private var replacementApproved = false
    private val importPlayer = registerForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        if (source == null) finishPlayerPicker() else launchPlayer(2, replacementApproved, source)
    }

    private fun chooseSource(mode: Int, confirmed: Boolean) {
        if (mode == 4) {
            val copies = pendingSave?.backups().orEmpty()
            if (copies.isEmpty()) return saveError()
            val labels = copies.map { java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it.lastModified())) }
            AlertDialog.Builder(this)
                .setTitle("Restaurar cópia do Player 2")
                .setItems(labels.toTypedArray()) { _, index -> launchPlayer(2, confirmed, backup = copies[index]) }
                .setOnCancelListener { finishPlayerPicker() }.show()
        } else if (mode == 2) {
            replacementApproved = confirmed
            importPlayer.launch(arrayOf("*/*"))
        } else launchPlayer(mode, confirmed)
    }

    private val playerPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            finishPlayerPicker()
            return@registerForActivityResult
        }
        lifecycleScope.launch {
            try {
                val save = withContext(Dispatchers.IO) {
                    val doc = androidx.documentfile.provider.DocumentFile.fromSingleUri(applicationContext, uri)
                    require(doc?.name?.endsWith(".nds", ignoreCase = true) == true)
                    LocalPlayers.saveFor(applicationContext, uri)
                }
                pendingSave = save
                pendingRom = uri
                val exists = save.file.length() > 0
                val options = arrayOf("Continuar save do Player 2", "Copiar save do Player 1", "Importar .sav, .srm ou ZIP", "Iniciar novo jogo", "Restaurar cópia de segurança")
                val available = options.indices.filter { it == 3 || (it == 4 && save.backups().isNotEmpty()) || (it == 0 && exists) || (it in 1..2 && save.size > 0) }
                AlertDialog.Builder(this@EmulatorActivity)
                    .setTitle("Player 2 · Save interno")
                    .setItems(available.map { options[it] }.toTypedArray()) { _, index ->
                        val mode = available[index]
                        if (exists && mode != 0) {
                            AlertDialog.Builder(this@EmulatorActivity)
                                .setTitle("Substituir save do Player 2?")
                                .setMessage("O save anterior ficará em uma cópia de segurança privada. Importe somente saves da mesma versão do jogo.")
                                .setPositiveButton("Continuar") { _, _ -> chooseSource(mode, true) }
                                .setNegativeButton("Cancelar") { _, _ -> finishPlayerPicker() }
                                .setOnCancelListener { finishPlayerPicker() }.show()
                        } else chooseSource(mode, false)
                    }
                    .setOnCancelListener { finishPlayerPicker() }.show()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { saveError() }
        }
    }

    private var toolTop = 0
    private var toolRight = 0
    private val toolHeight get() = (48 * resources.displayMetrics.density + 0.5f).toInt()

    // Only transform runtime coordinates. Touch and renderer share this same layout.
    private fun reserveTools(config: RuntimeInputLayoutConfiguration): RuntimeInputLayoutConfiguration {
        val screen = config.layout.mainScreenLayout
        val parts = screen.components?.takeIf { it.isNotEmpty() } ?: return config
        val w = binding.viewLayoutControls.width
        val h = binding.viewLayoutControls.height
        val top = toolTop + toolHeight
        if (w <= 0 || h <= top || parts.none {
                it.rect.right > w - toolRight - 3*toolHeight && it.rect.y < top
            }) return config
        val y = parts.minOf { it.rect.y }
        val bottom = parts.maxOf { it.rect.bottom }
        val scale = ((h-top).toFloat() / (bottom-y).coerceAtLeast(1)).coerceAtMost(1f)
        val fitted = parts.map { part ->
            val r = part.rect
            part.copy(rect = r.copy(
                x = (w/2 + (r.x-w/2)*scale).toInt(),
                y = top + ((r.y-y)*scale).toInt(),
                width = (r.width*scale).toInt(), height = (r.height*scale).toInt()
            ))
        }
        return config.copy(layout = config.layout.copy(mainScreenLayout = screen.copy(components = fitted)))
    }

    private fun refreshTools() {
        binding.quickPlayer.isVisible = LocalPlayers.active
        binding.quickPlayer.text = if (LocalPlayers.second) "P1" else "P2"
        binding.quickSpeed.contentDescription = when {
            !frontendInputHandler.fastForwardEnabled -> "Avanço rápido desligado"
            LocalPlayers.speedFallback.value -> "Proteção wireless, alvo temporário de 60 FPS"
            LocalPlayers.pinned(applicationContext) -> "Avanço rápido fixo. Segure para configurar"
            else -> "Avanço rápido ligado"
        }
        binding.quickSpeed.setColorFilter(when {
            !frontendInputHandler.fastForwardEnabled -> -1
            LocalPlayers.speedFallback.value -> 0xffffaf46.toInt()
            LocalPlayers.pinned(applicationContext) -> 0xff65caff.toInt()
            else -> 0xff52ebbf.toInt()
        })
    }

    private fun speedLabel(id: Int): String {
        val value = LocalPlayers.speedFactor(applicationContext,id)
        return if (value == 0) "Geral" else "$value×"
    }

    private fun chooseSpeed(id: Int) {
        val factors = intArrayOf(2,3,4,8,16,0)
        val labels = arrayOf("2×  ·  até 120 FPS", "3×  ·  até 180 FPS", "4×  ·  até 240 FPS", "8×  ·  até 480 FPS", "16×  ·  até 960 FPS", "Usar configuração geral")
        AlertDialog.Builder(this)
            .setTitle("Avanço rápido · P${id+1}\nEscolha para acelerar o jogador visível")
            .setNeutralButton(if (LocalPlayers.pinned(applicationContext)) "Desativar avanço fixo" else "Fixar avanço ao jogar") { _, _ ->
                val enable = !LocalPlayers.pinned(applicationContext)
                LocalPlayers.pin(applicationContext, enable)
                if (MelonEmulator.fastForwardActive() != enable) MelonEmulator.setFastForwardEnabled(enable)
                frontendInputHandler.syncSpeed()
                Toast.makeText(this, if (enable) "Avanço fixo para P1 e P2 · segure ⏩ para desativar" else "Velocidade normal", Toast.LENGTH_LONG).show()
            }
            .setSingleChoiceItems(labels, factors.indexOf(LocalPlayers.speedFactor(applicationContext,id))) { dialog, index ->
                val factor = factors[index]
                LocalPlayers.setSpeedFactor(applicationContext,id,factor)
                val visible = id == (if (LocalPlayers.second) 1 else 0)
                if (visible && factor > 0 && !MelonEmulator.fastForwardActive()) {
                    MelonEmulator.setFastForwardEnabled(true)
                }
                dialog.dismiss()
                frontendInputHandler.syncSpeed()
                val message = if (visible && MelonEmulator.fastForwardActive())
                    LocalPlayers.speedMessage()
                else "P${id+1} · ${speedLabel(id)} salvo · toque em ⏩ para acelerar ao jogar"
                Toast.makeText(this,message,Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar",null).show()
    }

    private fun speedOptions() {
        val items = arrayOf("Player 1     ${speedLabel(0)}", "Player 2     ${speedLabel(1)}")
        AlertDialog.Builder(this)
            .setTitle("Avanço rápido por jogador\nCom rádio pareado, ambos seguem o jogador visível.")
            .setItems(items) { _, id -> chooseSpeed(id) }
            .setPositiveButton("Fechar", null).show()
    }

    private var visitAfterStop: Rom? = null

    private fun visitDreamWorld() {
        val game = viewModel.emulatorState.value as? EmulatorState.RunningRom
        if (game == null || LocalPlayers.active) {
            Toast.makeText(this, "Use uma ROM de White 2 ou Black 2 com apenas o Player 1.", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Dream World • visita local")
            .setMessage("Salve dentro do jogo e termine qualquer conexão. Esta opção encerra a partida e abre sua equipe. Progresso não salvo será perdido. Não entre no Game Sync Online e não apague os dados Wi-Fi.")
            .setNegativeButton("Voltar ao jogo", null)
            .setPositiveButton("Já salvei • sair e visitar") { _, _ ->
                if (!LocalPlayers.active && viewModel.emulatorState.value == game) {
                    visitAfterStop = game.rom
                    viewModel.exitEmulator()
                }
            }.show()
    }

    private fun quickSettings() {
        if (!viewModel.emulatorState.value.isRunning() || activeOverlays.hasActiveOverlays()) return
        val items = arrayOf("Perfis de desempenho e frameskip", "Configurações · JIT, renderizador e avanço rápido",
            "Medir por 30 segundos", "Resultados e configuração ativa", "Exportar diagnóstico TXT", "Menu circular do jogo", "Avanço rápido · P1 ${speedLabel(0)} / P2 ${speedLabel(1)}", "Central de saves e backups", "Dream World · visita local", "C-Gear · configurar Game Sync", "Snapdragon 3.1 · ajustes e diagnóstico")
        AlertDialog.Builder(this).setTitle("Emulador · " + LocalPlayers.profileName())
            .setItems(items) { _, index ->
                when (index) {
                    10 -> turboOptions28()
                    0 -> performanceOptions()
                    1 -> AlertDialog.Builder(this)
                        .setTitle("Configurações do emulador")
                        .setMessage("Os dois jogadores serão pausados juntos. Salve antes de reiniciar para aplicar o JIT ou mudanças de renderizador. Evite mudar durante trocas e batalhas.")
                        .setPositiveButton("Abrir") { _, _ -> settingsLauncher.launch(Intent(this, SettingsActivity::class.java)) }
                        .setNegativeButton("Cancelar", null).show()
                    2 -> {
                        LocalPlayers.measure(applicationContext)
                        Toast.makeText(this, "Medição iniciada · mantenha o jogo aberto por 30 s", Toast.LENGTH_LONG).show()
                    }
                    3 -> AlertDialog.Builder(this).setTitle("Desempenho")
                        .setMessage(LocalPlayers.summary(applicationContext)).setPositiveButton("Fechar", null).show()
                    9 -> AlertDialog.Builder(this)
                        .setTitle("Game Sync • servidor no celular")
                        .setMessage("Inicie o servidor na Ilha 2.5. Na edição Local, use melonAP com IP e DNS automáticos. Se houver um DNS manual antigo, troque pelo automático. O endereço da Ilha é 10.64.0.1. No C-Gear, escolha Online → Game Sync. Aguarde o fim da sincronização antes de trocar de aplicativo. Para acordar, volte ao mesmo perfil.")
                        .setNeutralButton("Abrir Ilha 2.5") { _, _ ->
                            try { startActivity(android.content.Intent().setClassName("lab.reborn.v25rc", "lab.reborn.Main")) }
                            catch (e: android.content.ActivityNotFoundException) { android.widget.Toast.makeText(this, "Instale a Ilha 2.5 RC.", android.widget.Toast.LENGTH_LONG).show() }
                        }.setPositiveButton("Entendi", null).show()
                    8 -> visitDreamWorld()
                    7 -> saveCenter()
                    6 -> speedOptions()
                    5 -> viewModel.pauseEmulator(true)
                    4 -> {
                        activeOverlays.addActiveOverlay(EmulatorOverlay.PLAYER_PICKER)
                        exportStats.launch("melonDS.txt")
                    }
                }
            }.show()
    }

    private fun turboOptions28() {
        val names = arrayOf(
            "Avanço leve · exibir de 20 a 30 FPS conforme a carga em 8×, 16× ou ilimitado com frameskip automático",
            "ADPF · agrupar medições e incluir P2 no Android compatível",
            "Silenciar e dispensar a conversão de áudio no avanço rápido",
            "Adreno · resolução 1× sem melhorias extras em OpenGL ou Compute",
            "Monitor · bateria, frequência e amostras por núcleo no TXT",
            "3D em blocos · Software com renderização encadeada em 8×, 16× ou ilimitado, sem pareamento"
        )
        var bits = LocalPlayers.options28
        val checks = BooleanArray(names.size) { bits and (1 shl it) != 0 }
        AlertDialog.Builder(this).setTitle("Snapdragon 3.1 · experimental")
            .setMultiChoiceItems(names, checks) { _, i, enabled ->
                bits = if (enabled) bits or (1 shl i) else bits and (1 shl i).inv()
            }
            .setPositiveButton("Aplicar") { _, _ ->
                LocalPlayers.setOptions28(applicationContext,bits)
                val note = when {
                    bits and 32 != 0 -> "3D em blocos exige Software. Adreno só atua em OpenGL ou Compute."
                    bits and 8 != 0 -> "O ajuste Adreno exige OpenGL ou Compute em Vídeo."
                    else -> "Ajustes salvos"
                }
                Toast.makeText(this,note,Toast.LENGTH_LONG).show()
            }
            .setNeutralButton("Sem extras") { _, _ ->
                LocalPlayers.setOptions28(applicationContext,0)
                Toast.makeText(this,"Experimentos desligados. Configurações de vídeo mantidas.",Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancelar",null).show()
    }

    private fun performanceOptions() {
        activeOverlays.addActiveOverlay(EmulatorOverlay.PLAYER_PICKER)
        val choices = arrayOf("Equilibrado · resolução configurada", "Desempenho máximo · 1×", "Multiplayer · 1× adaptativo", "Frameskip · automático", "Frameskip · desligado", "Frameskip · 1", "Frameskip · 2", "Frameskip · 3", "Economia · 1× e apresentação alternada", "Medir por 30 s · exportar no diagnóstico")
        AlertDialog.Builder(this)
            .setTitle("${LocalPlayers.profileName()} · Frameskip ${if (LocalPlayers.skip < 0) "auto" else LocalPlayers.skip.toString()}")
            .setItems(choices) { _, index ->
                when (index) {
                    0 -> LocalPlayers.configure(applicationContext, 0, -1)
                    1 -> LocalPlayers.configure(applicationContext, 1, -1)
                    2 -> LocalPlayers.configure(applicationContext, 2, -1)
                    8 -> LocalPlayers.configure(applicationContext, 3, -1)
                    9 -> LocalPlayers.measure(applicationContext)
                    else -> LocalPlayers.configure(applicationContext, LocalPlayers.profile, index - 4)
                }
            }
            .setOnDismissListener { finishPlayerPicker() }
            .show()
    }

    private fun openWheel(menu: PauseMenu) {
        val dual = LocalPlayers.active
        val save = menu.options.indexOf(me.magnum.melonds.ui.emulator.rom.RomPauseMenuOption.SAVE_STATE)
        val load = menu.options.indexOf(me.magnum.melonds.ui.emulator.rom.RomPauseMenuOption.LOAD_STATE)
        val canSave = !dual && save >= 0
        val canLoad = !dual && load >= 0
        val labels = listOf(
            if (dual) "Perfil" else "Tampa",
            if (frontendInputHandler.microphoneEnabled) "Mic ligado" else "Mic off",
            if (canSave) "Salvar" else "Opções",
            "Trocar\ntelas", "Menu",
            if (LocalPlayers.pinned(applicationContext)) "Fixo" else if (frontendInputHandler.fastForwardEnabled) "Normal" else "Acelerar",
            if (canLoad) "Carregar" else if (dual) (if (LocalPlayers.second) "Ir ao P1" else "Ir ao P2") else "Perfil",
            "Controles", "▶"
        )
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        dialog.window?.setDimAmount(.58f)
        var handled = false
        val icons = intArrayOf(
            if (dual) R.drawable.ic_clock else R.drawable.ic_video,
            android.R.drawable.ic_btn_speak_now,
            if (canSave) android.R.drawable.ic_menu_save else R.drawable.ic_settings,
            R.drawable.ic_refresh, R.drawable.ic_menu,
            if (frontendInputHandler.fastForwardEnabled) android.R.drawable.ic_media_play else android.R.drawable.ic_media_ff,
            if (canLoad) R.drawable.ic_folder else if (dual) R.drawable.ic_link else R.drawable.ic_clock,
            R.drawable.ic_input
        )
        val wheel = ControlWheel(this,labels,icons) { item ->
            if (!handled) {
                handled = true
                dialog.dismiss()
                activeOverlays.removeActiveOverlay(EmulatorOverlay.PAUSE_MENU)
                when {
                    item == 4 -> showPauseMenu(menu)
                    item == 2 && canSave -> viewModel.onPauseMenuOptionSelected(menu.options[save])
                    item == 6 && canLoad -> viewModel.onPauseMenuOptionSelected(menu.options[load])
                    item == 2 -> {
                        viewModel.resumeEmulator()
                        quickSettings()
                    }
                    (item == 0 && dual) || (item == 6 && !dual) -> performanceOptions()
                    else -> {
                        when (item) {
                            0 -> melonTouchHandler.onKeyPress(me.magnum.melonds.domain.model.Input.HINGE)
                            1 -> frontendInputHandler.onMicrophonePressed()
                            3 -> swapScreen()
                            5 -> frontendInputHandler.onFastForwardPressed()
                            6 -> { LocalPlayers.switchPlayer(); refreshTools() }
                            7 -> frontendInputHandler.onSoftInputTogglePressed()
                        }
                        viewModel.resumeEmulator()
                    }
                }
            }
        }
        wheel.getChildAt(8).contentDescription = "Continuar jogo"
        dialog.setContentView(wheel)
        dialog.setOnDismissListener {
            if (!handled) {
                activeOverlays.removeActiveOverlay(EmulatorOverlay.PAUSE_MENU)
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) viewModel.resumeEmulator()
            }
        }
        activeOverlays.addActiveOverlay(EmulatorOverlay.PAUSE_MENU)
        dialog.show()
        val side = minOf(binding.root.width, binding.root.height, toolHeight*9)
        dialog.window?.setLayout((side*.94f).toInt(),(side*.94f).toInt())
    }

    private fun showPauseMenu(pauseMenu: PauseMenu) {
        val extras = when {
            LocalPlayers.active -> listOf(if (LocalPlayers.second) "Controlar Player 1" else "Controlar Player 2", "Encerrar Player 2", "Exportar save do Player 2")
            viewModel.emulatorState.value is EmulatorState.RunningRom -> listOf("Player 2 · Abrir ROM .nds")
            else -> emptyList()
        }
        val options = (pauseMenu.options.map { getString(it.textResource) } + extras + "Desempenho e frameskip" + "Exportar diagnóstico").toTypedArray()

        activeOverlays.addActiveOverlay(EmulatorOverlay.PAUSE_MENU)
        AlertDialog.Builder(this)
                .setCustomTitle(android.widget.TextView(this).apply {
                    text = "Menu do jogo"
                    textSize = 21f
                    setTextColor(-1)
                    setBackgroundColor(0xff345668.toInt())
                    setPadding(toolHeight/2,toolHeight/3,toolHeight/2,toolHeight/3)
                })
                .setAdapter(GameMenuAdapter(this,options,pauseMenu.options)) { _, which ->
                    if (which < pauseMenu.options.size) {
                        viewModel.onPauseMenuOptionSelected(pauseMenu.options[which])
                    } else if (which == options.lastIndex - 1) {
                        performanceOptions()
                    } else if (which == options.lastIndex) {
                        activeOverlays.addActiveOverlay(EmulatorOverlay.PLAYER_PICKER)
                        exportStats.launch("melonDS.txt")
                    } else if (LocalPlayers.active && which == pauseMenu.options.size + 2) {
                        activeOverlays.addActiveOverlay(EmulatorOverlay.PLAYER_PICKER)
                        exportPlayer.launch("Player2.sav")
                    } else if (!LocalPlayers.active) {
                        activeOverlays.addActiveOverlay(EmulatorOverlay.PLAYER_PICKER)
                        playerPicker.launch(arrayOf("*/*"))
                    } else {
                        if (which == pauseMenu.options.size) LocalPlayers.switchPlayer() else LocalPlayers.close()
                        refreshTools()
                        viewModel.resumeEmulator()
                    }
                }
                .setOnDismissListener {
                    activeOverlays.removeActiveOverlay(EmulatorOverlay.PAUSE_MENU)
                }
                .setOnCancelListener {
                    viewModel.resumeEmulator()
                }
                .show()
    }

    private fun disableScreenTimeOut() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun enableScreenTimeOut() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!activeOverlays.hasActiveOverlays() && nativeInputListener.onKeyEvent(event))
            return true

        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!activeOverlays.hasActiveOverlays() && nativeInputListener.onMotionEvent(event))
            return true

        return super.dispatchGenericMotionEvent(event)
    }

    private fun showSaveStateSlotsDialog(slots: List<SaveStateSlot>, onSlotPicked: (SaveStateSlot) -> Unit) {
        val dateFormatter = SimpleDateFormat("EEE, dd MMM yyyy", ConfigurationCompat.getLocales(resources.configuration)[0])
        val timeFormatter = SimpleDateFormat("kk:mm:ss", ConfigurationCompat.getLocales(resources.configuration)[0])
        var dialog: AlertDialog? = null
        var adapter: SaveStateAdapter? = null

        adapter = SaveStateAdapter(
            slots = slots,
            picasso = picasso,
            dateFormat = dateFormatter,
            timeFormat = timeFormatter,
            onSlotSelected = {
                dialog?.dismiss()
                onSlotPicked(it)
            },
            onDeletedSlot = {
                viewModel.deleteSaveStateSlot(it)?.let { newSlots ->
                    adapter?.updateSaveStateSlots(newSlots)
                }
            },
        )

        val recyclerView = RecyclerView(this).apply {
            val layoutManager = LinearLayoutManager(this@EmulatorActivity)
            this.layoutManager = layoutManager
            addItemDecoration(DividerItemDecoration(context, layoutManager.orientation))
            this.adapter = adapter
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        }

        activeOverlays.addActiveOverlay(EmulatorOverlay.SAVE_STATES_DIALOG)

        dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.save_slot))
            .setView(recyclerView)
            .setNegativeButton(R.string.cancel) { _dialog, _ ->
                _dialog.cancel()
            }
            .setOnDismissListener {
                activeOverlays.removeActiveOverlay(EmulatorOverlay.SAVE_STATES_DIALOG)
            }
            .setOnCancelListener {
                viewModel.resumeEmulator()
            }
            .show()
    }

    private fun showRomLoadErrorDialog() {
        activeOverlays.addActiveOverlay(EmulatorOverlay.ROM_LOAD_ERROR_DIALOG)
        AlertDialog.Builder(this)
            .setCancelable(false)
            .setTitle(R.string.error_load_rom)
            .setMessage(R.string.error_load_rom_message)
            .setPositiveButton(R.string.ok) { dialog, _ ->
                dialog.dismiss()
                finish()
            }
            .show()
    }

    private fun showRomNotFoundDialog(romPath: String) {
        activeOverlays.addActiveOverlay(EmulatorOverlay.ROM_NOT_FOUND_DIALOG)
        AlertDialog.Builder(this)
            .setTitle(R.string.error_rom_not_found)
            .setMessage(getString(R.string.error_rom_not_found_info, romPath))
            .setPositiveButton(R.string.ok) { _, _ ->
                finish()
            }
            .setOnDismissListener {
                finish()
            }
            .show()
    }

    private fun showFirmwareLoadErrorDialog(error: EmulatorState.FirmwareLoadError) {
        activeOverlays.addActiveOverlay(EmulatorOverlay.FIRMWARE_LOAD_ERROR_DIALOG)
        AlertDialog.Builder(this)
            .setCancelable(false)
            .setTitle(R.string.error_load_firmware)
            .setMessage(resources.getString(R.string.error_load_firmware_message, error.reason.toString()))
            .setPositiveButton(R.string.ok) { dialog, _ ->
                dialog.dismiss()
                finish()
            }
            .show()
    }

    private fun showRewindWindow(rewindWindow: RewindWindow, windowPosition: RewindWindowPosition) {
        activeOverlays.addActiveOverlay(EmulatorOverlay.REWIND_WINDOW)
        rewindWindowState.value = RewindWindowState.Visible(rewindWindow, windowPosition)
    }

    private fun closeRewindWindow() {
        activeOverlays.removeActiveOverlay(EmulatorOverlay.REWIND_WINDOW)
        rewindWindowState.value = RewindWindowState.Hidden
        viewModel.resumeEmulator()
    }

    private fun showLoadingState() {
        binding.viewLayoutControls.isInvisible = true
        binding.textFps.isGone = true
        binding.textLoading.isVisible = true
    }

    private fun updateOrientation(configuration: Configuration) {
        val orientation = if (configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            Orientation.PORTRAIT
        } else {
            Orientation.LANDSCAPE
        }
        viewModel.setSystemOrientation(orientation)
    }

    override fun onPause() {
        super.onPause()
        enableScreenTimeOut()
        choreographerFrameRenderer.stopRendering()
        emulatorMotionManager.pause()
        viewModel.pauseEmulator(false)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateOrientation(newConfig)
        // There is an issue in which, after moving the app to a different display, the app reports that it is still running on the previous display. Adding a frame of delay
        // seems to fix the problem.
        handler.post {
            updateDisplays()
        }
    }

    override fun onStop() {
        super.onStop()
        getSystemService<DisplayManager>()?.unregisterDisplayListener(displayListener)
        getSystemService<InputManager>()?.unregisterInputDeviceListener(connectedControllerManager)
        connectedControllerManager.stopTrackingControllers()
        frameRenderCoordinator.removeSurface(binding.surfaceMain)
    }

    override fun onDestroy() {
        super.onDestroy()
        wfcRunning.decrementAndGet()
        emulatorMotionManager.stop()
        frameRenderCoordinator.stop()
        presentation?.dismiss()
    }
}
