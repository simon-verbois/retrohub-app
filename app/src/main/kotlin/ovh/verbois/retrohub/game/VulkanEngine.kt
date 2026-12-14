package ovh.verbois.retrohub.game

import android.util.Log
import android.view.Surface
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import ovh.verbois.retrohub.R
import ovh.verbois.retrohub.diagnostics.GpuInfo
import ovh.verbois.retrohub.emulation.ByteArraySnapshot
import ovh.verbois.retrohub.emulation.CoreVariable
import ovh.verbois.retrohub.emulation.EmulatorEngine
import ovh.verbois.retrohub.emulation.GameRotation
import ovh.verbois.retrohub.emulation.NormRect
import ovh.verbois.retrohub.emulation.PadKey
import ovh.verbois.retrohub.emulation.StateSnapshot
import ovh.verbois.retrohub.emulation.Stick
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The Vulkan engine behind the shared [EmulatorEngine] interface. One thread owns the core: it
 * loads it, runs the frames and executes the work other threads queue for it (states, reset...).
 */
internal class VulkanEngine(
    private val view: VulkanRetroView,
    private val config: Config,
    private val onFirstFrame: () -> Unit = {},
    private val onFatalError: (Int) -> Unit = {},
) : EmulatorEngine,
    VulkanRetroView.Listener {
    class Config(
        val corePath: String,
        val gamePath: String,
        val systemDir: String,
        val savesDir: String,
        val options: Map<String, String>,
        val sram: ByteArray?,
        val language: Int,
        val lowLatencyAudio: Boolean,
        val rumble: Boolean,
    )

    private val frameCount = MutableStateFlow(0L)
    override val frames: StateFlow<Long> = frameCount
    private val errorFlow = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val errors: SharedFlow<String> = errorFlow
    private val rumbleFlow = MutableSharedFlow<Float>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val rumble: Flow<Float> = rumbleFlow

    private val tasks = LinkedBlockingQueue<() -> Unit>()
    private val statePool = StatePool()
    private val lock = Any()
    private var thread: Thread? = null

    @Volatile private var handle = 0L

    @Volatile private var surface: Surface? = null

    @Volatile private var stopped = false

    @Volatile private var paused = false

    @Volatile private var speed = 1

    @Volatile private var audioEnabled = true

    @Volatile private var viewport = NormRect.Full

    @Volatile private var aspect = 0f

    @Volatile private var options = config.options

    init {
        view.listener = this
    }

    // The loop runs on its own thread; the callbacks it reaches (rendering state, error text) are thread-safe.
    @Suppress("ThreadConstraint")
    override fun surfaceAvailable(surface: Surface) {
        synchronized(lock) {
            this.surface = surface
            if (stopped) return
            if (thread == null) {
                thread = Thread(::emulationLoop, "retrohub-vulkan").also { it.start() }
            } else if (handle != 0L) {
                NativeVulkan.setSurface(handle, surface)
            }
        }
    }

    override fun surfaceGone() {
        synchronized(lock) {
            surface = null
            if (handle != 0L) NativeVulkan.setSurface(handle, null)
        }
    }

    private fun emulationLoop() {
        val owner = NativeVulkan.create(
            config.corePath,
            config.gamePath,
            config.systemDir,
            config.savesDir,
            options.flatMap { listOf(it.key, it.value) }.toTypedArray(),
            config.language,
            config.lowLatencyAudio,
        )
        if (owner == 0L) return fail(NativeVulkan.ERROR_LOAD_LIBRARY, R.string.app_engine_load_library)
        val start = synchronized(lock) {
            val current = surface
            if (current == null || !current.isValid) null else NativeVulkan.start(owner, current)
        }
        if (start == null) {
            NativeVulkan.destroy(owner)
            return fail(NativeVulkan.ERROR_VULKAN, R.string.app_engine_gl)
        }
        if (start != NativeVulkan.OK) {
            NativeVulkan.destroy(owner)
            return fail(
                start,
                when (start) {
                    NativeVulkan.ERROR_LOAD_GAME -> R.string.app_engine_load_game
                    NativeVulkan.ERROR_VULKAN -> R.string.app_engine_gl
                    else -> R.string.app_engine_load_library
                },
            )
        }
        synchronized(lock) {
            handle = owner
            // The surface may have been replaced while the game was loading.
            NativeVulkan.setSurface(owner, surface)
        }
        config.sram?.takeIf { it.isNotEmpty() }?.let { NativeVulkan.setSram(owner, it) }
        NativeVulkan.setAudio(owner, audioEnabled)
        applyView(owner)
        var lastRumble = 0f
        try {
            while (!stopped) {
                drainTasks()
                if (paused) {
                    tasks.poll(20, TimeUnit.MILLISECONDS)?.invoke()
                    continue
                }
                when (NativeVulkan.runFrame(owner, speed)) {
                    NativeVulkan.OK -> {
                        val count = NativeVulkan.frames(owner)
                        if (count != frameCount.value) {
                            if (frameCount.value == 0L) onFirstFrame()
                            frameCount.value = count
                        }
                        if (config.rumble) {
                            val level = NativeVulkan.rumble(owner)
                            if (level != lastRumble) {
                                lastRumble = level
                                rumbleFlow.tryEmit(level)
                            }
                        }
                    }

                    NativeVulkan.RUN_IDLE -> tasks.poll(10, TimeUnit.MILLISECONDS)?.invoke()

                    NativeVulkan.RUN_SHUTDOWN -> {
                        failLater(0, R.string.app_engine_stopped)
                        break
                    }

                    else -> {
                        failLater(NativeVulkan.RUN_FAILED, R.string.app_engine_stopped)
                        break
                    }
                }
            }
        } finally {
            synchronized(lock) { handle = 0L }
            // Queued work waits on this thread: release it before the core goes away.
            drainTasks()
            NativeVulkan.destroy(owner)
        }
    }

    /** Frame pacing and audio figures for the reports, null when the game is not running. */
    fun telemetry(): String? = synchronized(lock) { handle.takeIf { it != 0L }?.let { NativeVulkan.stats(it) } }

    /** The GPU the core renders on, null before the game has started. */
    fun gpuInfo(): GpuInfo? = synchronized(lock) {
        handle.takeIf { it != 0L }?.let { NativeVulkan.gpuInfo(it) }?.let(GpuInfo::parse)
    }

    private fun drainTasks() {
        while (true) tasks.poll()?.invoke() ?: break
    }

    private fun applyView(owner: Long) {
        val rect = viewport
        NativeVulkan.setViewport(owner, rect.left, rect.top, rect.width, rect.height)
        NativeVulkan.setAspect(owner, aspect)
    }

    private fun fail(code: Int, message: Int) = failLater(code, message)

    private fun failLater(code: Int, message: Int) {
        Log.e("RetroHubVulkan", "engine stopped with code $code")
        errorFlow.tryEmit(view.context.getString(message))
        onFatalError(code)
    }

    /** Runs [block] on the emulation thread and suspends the caller until it is done. */
    private suspend fun <T> onEmulationThread(block: (Long) -> T): T = suspendCancellableCoroutine { continuation ->
        tasks.put {
            if (continuation.isActive) {
                try {
                    continuation.resume(block(handle))
                } catch (error: Exception) {
                    continuation.resumeWithException(error)
                }
            }
        }
    }

    override fun pause() {
        paused = true
    }

    override fun resume() {
        if (!paused) return
        paused = false
        val owner = handle
        // Sound queued before the pause would play late.
        if (owner != 0L) NativeVulkan.setAudio(owner, audioEnabled)
    }

    override suspend fun saveState(): ByteArray? = onEmulationThread { owner -> if (owner == 0L) null else NativeVulkan.serialize(owner) }

    override suspend fun captureState(): StateSnapshot? = onEmulationThread { owner ->
        if (owner == 0L) return@onEmulationThread null
        val begin = System.nanoTime()
        captureDirect(config.corePath, statePool, begin)
            ?: NativeVulkan.serialize(owner)?.takeIf { it.isNotEmpty() }?.let { ByteArraySnapshot(it, (System.nanoTime() - begin) / 1_000_000) }
    }

    override suspend fun loadState(data: ByteArray): Boolean = onEmulationThread { owner -> owner != 0L && NativeVulkan.unserialize(owner, data) }

    override suspend fun saveSram(): ByteArray? = onEmulationThread { owner -> if (owner == 0L) null else NativeVulkan.sram(owner) }

    override suspend fun reset() = onEmulationThread { owner -> if (owner != 0L) NativeVulkan.reset(owner) }

    override fun setFastForward(speed: Int) {
        this.speed = speed.coerceIn(1, 8)
    }

    override fun setAudio(enabled: Boolean) {
        audioEnabled = enabled
        val owner = handle
        if (owner != 0L) NativeVulkan.setAudio(owner, enabled && !paused)
    }

    override fun key(key: PadKey, pressed: Boolean, port: Int) {
        val owner = handle
        if (owner != 0L) NativeVulkan.key(owner, port, retroId(key), pressed)
    }

    override fun stick(stick: Stick, x: Float, y: Float, port: Int) {
        val owner = handle
        if (owner != 0L) NativeVulkan.stick(owner, port, if (stick == Stick.LEFT) 0 else 1, x, y)
    }

    override fun touch(x: Float?, y: Float?) {
        val owner = handle
        if (owner == 0L) return
        if (x == null || y == null || view.width == 0 || view.height == 0) {
            NativeVulkan.touch(owner, 0f, 0f, false)
        } else {
            NativeVulkan.touch(owner, x / view.width, y / view.height, true)
        }
    }

    override fun setViewport(rect: NormRect) {
        viewport = rect
        val owner = handle
        if (owner != 0L) NativeVulkan.setViewport(owner, rect.left, rect.top, rect.width, rect.height)
    }

    override fun setRotation(rotation: GameRotation, aspect: Float) {
        this.aspect = aspect
        val owner = handle
        if (owner != 0L) NativeVulkan.setAspect(owner, aspect)
    }

    override fun setOptions(options: Map<String, String>) {
        this.options = this.options + options
        val owner = handle
        if (owner != 0L) NativeVulkan.setOptions(owner, options.flatMap { listOf(it.key, it.value) }.toTypedArray())
    }

    override fun variables(): List<CoreVariable> {
        val owner = handle
        if (owner == 0L) return emptyList()
        return NativeVulkan.variables(owner).toList().chunked(3).map { (key, value, description) -> CoreVariable.parse(key, value, description) }
    }

    override fun setCheat(index: Int, enabled: Boolean, code: String) {
        tasks.put { NativeVulkan.setCheat(handle, index, enabled, code) }
    }

    override fun setControllerType(port: Int, type: Int) {
        tasks.put { if (handle != 0L) NativeVulkan.setControllerType(handle, port, type) }
    }

    /** The game is over: stop the emulation thread and free the warm state buffer. */
    fun release() {
        synchronized(lock) {
            stopped = true
            view.listener = null
        }
        thread?.join(5_000)
        statePool.close()
    }

    private companion object {
        /** RetroPad button numbers (RETRO_DEVICE_ID_JOYPAD_*). */
        fun retroId(key: PadKey): Int = when (key) {
            PadKey.B -> 0
            PadKey.Y -> 1
            PadKey.SELECT -> 2
            PadKey.START -> 3
            PadKey.UP -> 4
            PadKey.DOWN -> 5
            PadKey.LEFT -> 6
            PadKey.RIGHT -> 7
            PadKey.A -> 8
            PadKey.X -> 9
            PadKey.L -> 10
            PadKey.R -> 11
            PadKey.L2 -> 12
            PadKey.R2 -> 13
            PadKey.L3 -> 14
            PadKey.R3 -> 15
        }
    }
}
