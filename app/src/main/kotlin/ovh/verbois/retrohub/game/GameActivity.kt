package ovh.verbois.retrohub.game

import android.content.Intent
import android.content.pm.ActivityInfo
import android.hardware.input.InputManager
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.Variable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath
import ovh.verbois.retrohub.BuildConfig
import ovh.verbois.retrohub.R
import ovh.verbois.retrohub.RetroHubApp
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.diagnostics.GameTelemetry
import ovh.verbois.retrohub.diagnostics.GpuInfo
import ovh.verbois.retrohub.emulation.CoreOptions
import ovh.verbois.retrohub.emulation.EmulatorEngine
import ovh.verbois.retrohub.emulation.FrameFigures
import ovh.verbois.retrohub.emulation.GraphicsApi
import ovh.verbois.retrohub.emulation.MenuShortcut
import ovh.verbois.retrohub.emulation.Orientation
import ovh.verbois.retrohub.emulation.PadKey
import ovh.verbois.retrohub.emulation.PerformanceAdvisor
import ovh.verbois.retrohub.emulation.PerformanceTiers
import ovh.verbois.retrohub.emulation.SessionWatch
import ovh.verbois.retrohub.emulation.Stick
import ovh.verbois.retrohub.sync.unzip
import ovh.verbois.retrohub.ui.components.ProvideHaptics
import ovh.verbois.retrohub.ui.play.GameScreen
import ovh.verbois.retrohub.ui.theme.RetroHubTheme
import java.io.File

/**
 * A game: the LibretroDroid view under the shared game interface (Compose). Gamepads and the
 * keyboard go to the core; the menu button, Select + Start or Back open the menu.
 */
class GameActivity : ComponentActivity() {
    private lateinit var engine: EmulatorEngine
    private lateinit var session: GameSession
    private var retroView: GLRetroView? = null
    private var vulkanView: VulkanRetroView? = null
    private val menuRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val backRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val held = mutableSetOf<Int>()
    private val physicalKeys = mutableSetOf<PadKey>()
    private var motionKeys = emptySet<PadKey>()
    private lateinit var plan: LaunchPlan
    private lateinit var router: InputRouter
    private var quitting = false
    private var returnToHome = false
    private var inspectingControls = false
    private val controllerInput = MutableStateFlow(ControllerInput())
    private val preparationError = MutableStateFlow<String?>(null)
    private val guide by lazy {
        GuideButton(
            lifecycleScope,
            onPress = { menuRequests.tryEmit(Unit) },
            onHold = {
                returnToHome = true
                finish()
            },
        )
    }
    private val inputListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = Unit
        override fun onInputDeviceChanged(deviceId: Int) = Unit
        override fun onInputDeviceRemoved(deviceId: Int) {
            releaseInputs()
            guide.cancel()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        immersive()
        val app = application as RetroHubApp
        val container = app.container
        plan = ApiJson.decodeFromString(LaunchPlan.serializer(), intent.getStringExtra(EXTRA_PLAN) ?: return finish())
        plan = plan.copy(options = plan.options + debugOptionOverrides())
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (android.os.Build.VERSION.SDK_INT >= 30) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        requestedOrientation =
            when (plan.orientation) {
                Orientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                Orientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                Orientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        setContent {
            val settings by container.settings.settings.collectAsState()
            RetroHubTheme(settings.theme, reducedMotion = settings.reduceMotion || app.platform.reducedMotion) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    val error by preparationError.collectAsState()
                    if (error == null) {
                        androidx.compose.material3.Text(getString(R.string.app_game_preparing))
                    } else {
                        ovh.verbois.retrohub.ui.play.GameFailurePanel(error, { finish() }, { container.openReport() })
                    }
                }
                ovh.verbois.retrohub.ui.components.ReportDialogs(container)
            }
        }
        lifecycleScope.launch {
            val compatible = withContext(Dispatchers.IO) {
                plan.console !in setOf("3ds", "ps2", "psp") || (plan.coreBuild != null && app.platform.coreBuild(plan.core) == plan.coreBuild)
            }
            if (!compatible) {
                android.widget.Toast.makeText(
                    this@GameActivity,
                    getString(R.string.app_game_core_changed),
                    android.widget.Toast.LENGTH_LONG,
                ).show()
                finish()
                return@launch
            }
            try {
                val sram = withContext(Dispatchers.IO) {
                    runCatching { app.platform.reportCapture.beginGame(plan, container.reportOwner(), app.platform.coreBuild(plan.core)) }
                    prepareSystem(plan)
                    if (plan.loadSram) File(plan.sramPath).takeIf { it.exists() }?.readBytes() else null
                }
                if (!isFinishing) createGame(app, sram)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                withContext(Dispatchers.IO) { runCatching { app.platform.reportCapture.failure("startup_failure", error.javaClass.simpleName) } }
                preparationError.value = getString(R.string.app_game_start_failed)
            }
        }
    }

    private fun createGame(app: RetroHubApp, sram: ByteArray?) {
        val container = app.container
        plan.saveOwner?.let { owner ->
            container.saveStore.boundTo(owner).also { store ->
                store.prepareGame(plan.playGameId, plan.console)
                store.setGameActive(plan.playGameId, true)
            }
        }
        val onFirstFrame = { gpu: GpuInfo? ->
            runCatching {
                if (gpu == null) {
                    app.platform.reportCapture.firstFrame()
                } else {
                    app.platform.reportCapture.firstFrame(gpu.gpuLabel, gpu.driverLabel, gpu.contextLabel, gpu.describe())
                }
            }
            Unit
        }
        val onFatalError = { code: Int, glIncompatible: Boolean ->
            val vulkanStartFailed = vulkanView != null && engine.frames.value == 0L
            if (vulkanStartFailed) VulkanHealth.failure(this, plan.core)
            if (vulkanStartFailed && plan.graphics == GraphicsApi.AUTO) {
                // The game starts again, with OpenGL this time.
                runOnUiThread { recreate() }
            } else {
                val outcome = if (glIncompatible || (::engine.isInitialized && engine.frames.value > 0L)) "render_failure" else "startup_failure"
                if (::session.isInitialized) {
                    session.reportError(getString(R.string.app_game_stopped), fatal = true)
                } else {
                    preparationError.value = getString(R.string.app_game_start_failed)
                }
                container.scope.launch(Dispatchers.IO) { runCatching { app.platform.reportCapture.failure(outcome, "libretro_$code") } }
            }
        }
        val corePath = app.platform.corePath(plan.core)
        val savesDir = plan.savesDir.also { File(it).mkdirs() }
        val vulkan = useVulkan()
        runCatching {
            app.platform.reportCapture.engine(
                if (vulkan) "vulkan" else "opengles",
                "setting ${plan.graphics.name.lowercase()}${if (!vulkan && CoreOptions.supportsVulkan(
                        plan.core,
                    ) && plan.graphics != GraphicsApi.OPENGL
                ) {
                    ", Vulkan unavailable or marked failed"
                } else {
                    ""
                }}",
                if (vulkan) CoreOptions.vulkanOptions(plan.core) else emptyMap(),
            )
        }
        if (vulkan) {
            VulkanHealth.starting(this, plan.core)
            val view = VulkanRetroView(this).also { vulkanView = it }
            engine = VulkanEngine(
                view,
                VulkanEngine.Config(
                    corePath = corePath,
                    gamePath = plan.romPath,
                    systemDir = plan.systemDir,
                    savesDir = savesDir,
                    options = plan.options + CoreOptions.vulkanOptions(plan.core),
                    sram = sram,
                    language = retroLanguage(),
                    lowLatencyAudio = plan.lowLatencyAudio,
                    rumble = plan.rumble,
                ),
                onFirstFrame = {
                    VulkanHealth.worked(this, plan.core)
                    onFirstFrame((engine as? VulkanEngine)?.gpuInfo() ?: GpuInfo("Vulkan", "unknown", "0", "0"))
                },
                onFatalError = { code -> onFatalError(code, false) },
            )
        } else {
            val data =
                GLRetroViewData(this).apply {
                    coreFilePath = corePath
                    gameFilePath = plan.romPath
                    systemDirectory = plan.systemDir
                    savesDirectory = savesDir
                    variables = plan.options.map { (key, value) -> Variable(key, value) }.toTypedArray()
                    saveRAMState = sram
                    shader = LibretroEngine.shaderConfig(plan.shader)
                    preferLowLatencyAudio = plan.lowLatencyAudio
                    rumbleEventsEnabled = plan.rumble
                    skipDuplicateFrames = false
                }
            val view = GLRetroView(this, data).also { retroView = it }
            lifecycle.addObserver(view)
            engine = LibretroEngine(
                view,
                corePath,
                restoreOnReset = plan.core == "melonds",
                onFirstFrame = { onFirstFrame(null) },
                onFatalError = { code -> onFatalError(code, code == GLRetroView.ERROR_GL_NOT_COMPATIBLE) },
            ).also { it.bind(this) }
        }
        current = java.lang.ref.WeakReference(this)
        engine.setAudio(plan.audio)
        // Figures for the reports: frames shown, and the engine's own line (frame pacing, audio underruns).
        app.platform.reportCapture.setProbe {
            GameTelemetry(
                frames = engine.frames.value,
                paused = ::session.isInitialized && session.ui.value.paused,
                details = (engine as? VulkanEngine)?.telemetry(),
            )
        }
        watchPerformance()
        router =
            InputRouter(
                engine,
                lifecycleScope,
                plan.turbo.mapNotNull { name -> PadKey.entries.firstOrNull { it.name == name } }.toSet(),
                plan.stickDeadzone,
                plan.stickSensitivity,
            )
        session = container.gameSession(plan, engine, lifecycleScope) { report ->
            // Duration of every automatic save: `adb logcat -s RetroHubSave`.
            android.util.Log.i(
                "RetroHubSave",
                "autosave ${plan.console}/${plan.core}: stalled=${report.stalledMs} ms capture=${report.captureMs} ms " +
                    "native=${report.nativeMs} ms write=${report.writeMs} ms total=${report.totalMs} ms state=${report.stateBytes / 1024} KiB",
            )
        }
        getSystemService(InputManager::class.java).registerInputDeviceListener(inputListener, null)
        lifecycleScope.launch {
            session.ui.map { it.paused }.distinctUntilChanged().collect { if (it) releaseInputs() }
        }
        lifecycleScope.launch {
            session.ui.map {
                it.started
            }.distinctUntilChanged().collect { if (it) withContext(Dispatchers.IO) { runCatching { app.platform.reportCapture.stage("playing") } } }
        }
        lifecycleScope.launch { engine.errors.collect { session.reportError(it) } }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (session.ui.value.paused) backRequests.tryEmit(Unit) else menuRequests.tryEmit(Unit)
                }
            },
        )
        setContent {
            val settings by container.settings.settings.collectAsState()
            RetroHubTheme(settings.theme, reducedMotion = settings.reduceMotion || app.platform.reducedMotion) {
                androidx.compose.runtime.CompositionLocalProvider(
                    ovh.verbois.retrohub.ui.components.LocalReturnHome provides {
                        returnToHome = true
                        finish()
                    },
                ) {
                    ProvideHaptics(plan.haptics, { app.platform.vibrate() }) {
                        GameScreen(
                            session,
                            engine,
                            app.platform.gamepadConnected,
                            container.sync.status,
                            menuRequests,
                            controllerInput = controllerInput,
                            onInspectControls = {
                                inspectingControls = it
                                releaseInputs()
                            },
                            backRequests = backRequests,
                            pauseBand = { ovh.verbois.retrohub.ui.console.game.ConsolePauseBand(it) },
                            haptic = { app.platform.vibrate(10) },
                            onQuit = { finish() },
                            onReport = {
                                session.pause()
                                container.openReport()
                            },
                            onConsoleSettings = { change -> container.settings.update { it.withPlayChange(plan.console, plan.gameId, change) } },
                            onCheats = { cheats -> container.scope.launch { container.cheats.put(plan.playGameId, cheats) } },
                            onRumble = { app.platform.rumble(it) },
                            onRotation = { value -> container.settings.update { it.copy(gameRotations = it.gameRotations + (plan.playGameId to value)) } },
                        ) { AndroidView({ vulkanView ?: checkNotNull(retroView) }) }
                        ovh.verbois.retrohub.ui.components.ReportDialogs(container)
                    }
                }
            }
        }
    }

    /**
     * Vulkan when the core and the phone support it and the player asked for it, or "Auto" picks it for this core.
     * "Auto" leaves it off after a failed start; a player's explicit choice is always honoured.
     */
    private fun useVulkan(): Boolean {
        if (!CoreOptions.supportsVulkan(plan.core) || !NativeVulkan.supported()) return false
        return when (plan.graphics) {
            GraphicsApi.OPENGL -> false
            GraphicsApi.VULKAN -> true
            GraphicsApi.AUTO -> CoreOptions.vulkanByDefault(plan.core) && !VulkanHealth.failed(this, plan.core)
        }
    }

    /** The phone's language as libretro numbers it (RETRO_LANGUAGE_*), for cores that translate themselves. */
    private fun retroLanguage(): Int = when (java.util.Locale.getDefault().language) {
        "ja" -> 1
        "fr" -> 2
        "es" -> 3
        "de" -> 4
        "it" -> 5
        "nl" -> 6
        "pt" -> if (java.util.Locale.getDefault().country == "PT") 8 else 7
        else -> 0
    }

    /** Files some cores expect in the system folder (Dolphin: Sys folder). */
    private fun prepareSystem(plan: LaunchPlan) {
        val system = File(plan.systemDir).also { it.mkdirs() }
        if (plan.core == "dolphin" && !File(system, "dolphin-emu/Sys").isDirectory) {
            val archive = File(cacheDir, "dolphin-sys.zip")
            assets.open("dolphin-sys.zip").use { input -> archive.outputStream().use { input.copyTo(it) } }
            unzip(okio.FileSystem.SYSTEM, archive.absolutePath.toPath(), system.absolutePath.toPath())
            archive.delete()
        }
        if (plan.core == "ppsspp" && !File(system, "PPSSPP/compat.ini").isFile) {
            val archive = File(cacheDir, "ppsspp-sys.zip")
            assets.open("ppsspp-sys.zip").use { input -> archive.outputStream().use { input.copyTo(it) } }
            unzip(okio.FileSystem.SYSTEM, archive.absolutePath.toPath(), system.absolutePath.toPath())
            archive.delete()
        }
        if (plan.console == "dreamcast") File(system, "dc").mkdirs()
    }

    // Lint false positive: super.dispatchKeyEvent is Activity's public API.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!::session.isInitialized) return super.dispatchKeyEvent(event)
        val paused = session.ui.value.paused
        val code = event.keyCode
        if (code in setOf(KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_HOME)) {
            guide.event(event.action == KeyEvent.ACTION_DOWN, event.isCanceled)
            return true
        }
        val mapped = remapped(code) ?: padKey(event)
        if (mapped != null) {
            if (event.action == KeyEvent.ACTION_DOWN) physicalKeys += mapped else physicalKeys -= mapped
            controllerInput.update { it.copy(keys = physicalKeys + motionKeys) }
        }
        if (paused && inspectingControls && mapped != null) return true
        // Menu: Guide / Menu button, or the chosen combination (Select + Start, L3 + R3).
        if (event.action == KeyEvent.ACTION_DOWN) held += code else held -= code
        val pair =
            when (plan.menuShortcut) {
                MenuShortcut.SELECT_START -> KeyEvent.KEYCODE_BUTTON_SELECT to KeyEvent.KEYCODE_BUTTON_START
                MenuShortcut.L3_R3 -> KeyEvent.KEYCODE_BUTTON_THUMBL to KeyEvent.KEYCODE_BUTTON_THUMBR
                MenuShortcut.GUIDE -> null
            }
        val combo = pair != null && pair.first in held && pair.second in held
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            combo
        ) {
            if (combo) {
                router.releaseAll()
                PadKey.entries.forEach { engine.key(it, false, port(event)) }
            }
            menuRequests.tryEmit(Unit)
            return true
        }
        if (paused) {
            if (event.action == KeyEvent.ACTION_DOWN && KeyEvent.isGamepadButton(code) && window.decorView.isInTouchMode) {
                window.decorView.requestFocusFromTouch()
            }
            if (super.dispatchKeyEvent(event)) return true
            if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_ESCAPE) {
                if (event.action == KeyEvent.ACTION_UP) backRequests.tryEmit(Unit)
                return true
            }
            return false
        }
        val key = remapped(code) ?: padKey(event) ?: return super.dispatchKeyEvent(event)
        if (event.repeatCount > 0) return true
        router.key(key, event.action == KeyEvent.ACTION_DOWN, port(event))
        return true
    }

    /** One gamepad per player; without multiplayer, all of them play player 1. */
    private fun port(event: android.view.InputEvent): Int = if (!plan.multiplayer) 0 else ((event.device?.controllerNumber ?: 1) - 1).coerceIn(0, 3)

    /** Buttons chosen by the player for this console (Controls page). */
    private fun remapped(code: Int): PadKey? = plan.remap.entries.firstOrNull { it.value == code }?.key?.let { name ->
        PadKey.entries.firstOrNull { it.name == name }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!::session.isInitialized || event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) {
            return super.dispatchGenericMotionEvent(event)
        }
        val port = port(event)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val leftX = event.getAxisValue(MotionEvent.AXIS_X)
        val leftY = event.getAxisValue(MotionEvent.AXIS_Y)
        val rightX = event.getAxisValue(MotionEvent.AXIS_Z)
        val rightY = event.getAxisValue(MotionEvent.AXIS_RZ)
        val leftTrigger = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rightTrigger = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
        controllerInput.update { input ->
            motionKeys = buildSet {
                if (hatX < -0.5f) add(PadKey.LEFT)
                if (hatX > 0.5f) add(PadKey.RIGHT)
                if (hatY < -0.5f) add(PadKey.UP)
                if (hatY > 0.5f) add(PadKey.DOWN)
                if (leftTrigger > 0.5f) add(PadKey.L2)
                if (rightTrigger > 0.5f) add(PadKey.R2)
            }
            input.copy(keys = physicalKeys + motionKeys, leftX = leftX, leftY = leftY, rightX = rightX, rightY = rightY)
        }
        if (session.ui.value.paused) return if (inspectingControls) true else super.dispatchGenericMotionEvent(event)
        router.key(PadKey.LEFT, hatX < -0.5f, port)
        router.key(PadKey.RIGHT, hatX > 0.5f, port)
        router.key(PadKey.UP, hatY < -0.5f, port)
        router.key(PadKey.DOWN, hatY > 0.5f, port)
        router.stick(Stick.LEFT, event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y), port)
        router.stick(Stick.RIGHT, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ), port)
        // Analog triggers (GameCube, Dreamcast): past halfway, L2/R2 is pressed.
        val left = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
        val right = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
        router.key(PadKey.L2, left > 0.5f, port)
        router.key(PadKey.R2, right > 0.5f, port)
        return true
    }

    private fun releaseInputs() {
        if (::router.isInitialized) router.releaseAll()
        held.clear()
        physicalKeys.clear()
        motionKeys = emptySet()
        controllerInput.value = ControllerInput()
    }

    /** Android gamepad to RetroPad (A and B, X and Y swapped), and a keyboard to play at a desk. */
    private fun padKey(event: KeyEvent): PadKey? = when (event.keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> PadKey.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> PadKey.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> PadKey.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> PadKey.RIGHT
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_Z -> PadKey.B
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_X -> PadKey.A
        KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_A -> PadKey.Y
        KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_S -> PadKey.X
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_Q -> PadKey.L
        KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_W -> PadKey.R
        KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_1 -> PadKey.L2
        KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_2 -> PadKey.R2
        KeyEvent.KEYCODE_BUTTON_THUMBL -> PadKey.L3
        KeyEvent.KEYCODE_BUTTON_THUMBR -> PadKey.R3
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ENTER -> PadKey.START
        KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_SHIFT_LEFT -> PadKey.SELECT
        else -> null
    }

    override fun onResume() {
        super.onResume()
        (application as RetroHubApp).platform.refreshControllers()
    }

    override fun onPause() {
        guide.cancel()
        releaseInputs()
        super.onPause()
        // No periodic save any more: the game is saved as soon as it leaves the player's sight
        // (Home, another app, locked screen, call), and when leaving the game (finish).
        if (!isFinishing && ::session.isInitialized) {
            session.pause()
            (application as RetroHubApp).container.scope.launch { session.saveInBackground() }
        }
    }

    override fun onDestroy() {
        releaseInputs()
        if (::engine.isInitialized) {
            (engine as? LibretroEngine)?.release()
            (engine as? VulkanEngine)?.release()
        }
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(inputListener)
        super.onDestroy()
    }

    override fun finish() {
        if (!::session.isInitialized) {
            (application as RetroHubApp).container.scope.launch(Dispatchers.IO) {
                runCatching { (application as RetroHubApp).platform.reportCapture.closeGame() }
            }
            super.finish()
            return
        }
        if (quitting) return
        quitting = true
        session.pause()
        lifecycleScope.launch {
            session.finish()
            learnPerformance()
            withContext(Dispatchers.IO) { runCatching { (application as RetroHubApp).platform.reportCapture.closeGame() } }
            if (returnToHome) {
                startActivity(
                    Intent(this@GameActivity, ovh.verbois.retrohub.MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(ovh.verbois.retrohub.MainActivity.EXTRA_RETURN_HOME, true),
                )
            }
            super@GameActivity.finish()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    private fun immersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    /** For instrumented tests: the game and its view. */
    internal val gameSession get() = session
    internal val gameView get() = checkNotNull(retroView) { "This game runs on Vulkan" }

    /** Frames rendered by the core (end-to-end tests check that the game runs). */
    val frames get() = engine.frames

    private val performance = SessionWatch(warmupSamples = PERFORMANCE_WARMUP_SAMPLES)

    /**
     * The Vulkan frontend times the core; every few seconds the figures go to [performance], which judges the session
     * when the game closes. A paused game and fast-forward say nothing about the level, so they are skipped.
     */
    private fun watchPerformance() {
        val vulkan = engine as? VulkanEngine ?: return
        lifecycleScope.launch {
            while (true) {
                delay(PERFORMANCE_SAMPLE_MILLIS)
                val state = if (::session.isInitialized) session.ui.value else null
                if (state?.paused == true || state?.fastForward == true) continue
                FrameFigures.parse(vulkan.telemetry())?.let { performance.add(it, (PERFORMANCE_SAMPLE_MILLIS / 1000).toInt()) }
            }
        }
    }

    /** Keeps the console's learned level for the next launch (see [PerformanceAdvisor]). */
    private fun learnPerformance() {
        val figures = performance.figures()
        if (BuildConfig.DEBUG) android.util.Log.i("RetroHubPerf", "session judged: $figures")
        if (figures == null) return
        val key = PerformanceTiers.stepKey(plan.console, plan.core)
        (application as RetroHubApp).container.settings.update { settings ->
            val current = settings.performanceSteps[key] ?: 0
            val next = PerformanceAdvisor.nextStep(current, figures)
            when {
                next == current -> settings
                next == 0 -> settings.copy(performanceSteps = settings.performanceSteps - key)
                else -> settings.copy(performanceSteps = settings.performanceSteps + (key to next))
            }
        }
    }

    /**
     * Debug builds only: `core-options-override.txt` in the app's files (one `key=value` per line) replaces core
     * options, to compare settings on a real phone without a rebuild. Release builds never read it.
     */
    private fun debugOptionOverrides(): Map<String, String> {
        if (!BuildConfig.DEBUG) return emptyMap()
        val file = File(filesDir, "core-options-override.txt").takeIf { it.isFile } ?: return emptyMap()
        return runCatching {
            file.readLines().map { it.trim() }.filter { '=' in it && !it.startsWith("#") }
                .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        }.getOrDefault(emptyMap())
    }

    companion object {
        private const val PERFORMANCE_SAMPLE_MILLIS = 5_000L
        private const val PERFORMANCE_WARMUP_SAMPLES = 6

        const val EXTRA_PLAN = "plan"

        /** Running game, for instrumented tests. */
        @Volatile
        var current: java.lang.ref.WeakReference<GameActivity>? = null
    }
}
