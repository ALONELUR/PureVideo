package dev.njzy.purevideo.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock.elapsedRealtime
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pico.spatial.core.container.SpatialContainerStateOwner
import java.io.Closeable

private const val PRESENCE_TAG = "PureVideoPresence"

/** Default anti-jitter debounce window for headset doff signals (prevents brief headset adjustments from pausing). */
const val DEFAULT_HEADSET_DOFF_DEBOUNCE_MS = 450L

enum class HeadsetDoffReason(val label: String) {
    SCREEN_OFF("息屏"),
    PROXIMITY_FAR("距离传感器摘下"),
}

data class HeadsetPresenceDecision(
    val shouldPause: Boolean,
    val reason: HeadsetDoffReason? = null,
    val scheduleCheckInMs: Long? = null,
)

/**
 * Classifies an Android `Sensor.TYPE_PROXIMITY` reading as NEAR (headset worn) vs FAR (headset removed).
 * Uses standard Android `< min(maxRange, 5.0f)` threshold and fails safe to `true` (NEAR) on NaN/non-finite readings.
 */
fun isProximitySensorNear(distanceCm: Float, maxRangeCm: Float): Boolean {
    if (!distanceCm.isFinite()) return true
    if (maxRangeCm.isFinite() && maxRangeCm > 0f) {
        val threshold = minOf(maxRangeCm, 5.0f)
        return distanceCm < threshold
    }
    return distanceCm <= 0f
}

/**
 * Pure-JVM debounced state machine coordinating genuine headset-doff / sleep detection:
 * 1. Immediate hard signal: Android `ACTION_SCREEN_OFF` (display sleep / headset power-off).
 * 2. Debounced (`450 ms`) hardware wear signal: Android `Sensor.TYPE_PROXIMITY` (B3110
 *    `stk_stk3x1x_prox`, FAR after observed NEAR).
 *
 * Intentionally ignores `Lifecycle.Event.ON_STOP` and `SpatialContainerStateEvent.ON_UNSTAGED`
 * so opening another app in PICO OS 6 passthrough `SHARED_SPACE` never interrupts playback.
 *
 * Guarantees:
 * - Brief headset adjustments (< `debounceMs`) never trigger false pauses.
 * - Initial `FAR` proximity reports before any `NEAR` observation are ignored (protects emulators / uncalibrated sensors).
 * - Triggers strictly once per doff episode while actively playing.
 * - Never triggers when already paused or when `enabled == false`.
 * - Re-arms on headset don / screen-on without ever auto-resuming playback.
 */
class HeadsetPresenceStateMachine(
    val debounceMs: Long = DEFAULT_HEADSET_DOFF_DEBOUNCE_MS,
    private val requirePriorNearForProximity: Boolean = true,
) {
    private var proximitySawNear: Boolean = false
    private var proximityFarSinceMs: Long? = null
    private var screenOff: Boolean = false
    private var pausedForCurrentDoff: Boolean = false

    private fun clearLatchIfPresent() {
        if (!screenOff && proximityFarSinceMs == null) {
            pausedForCurrentDoff = false
        }
    }

    fun onScreenOff(nowMs: Long, enabled: Boolean, isPlaying: Boolean): HeadsetPresenceDecision {
        screenOff = true
        proximityFarSinceMs = null
        if (!enabled || !isPlaying || pausedForCurrentDoff) {
            return HeadsetPresenceDecision(shouldPause = false)
        }
        pausedForCurrentDoff = true
        return HeadsetPresenceDecision(shouldPause = true, reason = HeadsetDoffReason.SCREEN_OFF)
    }

    fun onScreenOn() {
        screenOff = false
        clearLatchIfPresent()
    }

    fun onProximityChanged(
        isNear: Boolean,
        nowMs: Long,
        enabled: Boolean,
        isPlaying: Boolean,
    ): HeadsetPresenceDecision {
        if (isNear) {
            proximitySawNear = true
            proximityFarSinceMs = null
            clearLatchIfPresent()
            return HeadsetPresenceDecision(shouldPause = false)
        }
        if (requirePriorNearForProximity && !proximitySawNear) {
            return HeadsetPresenceDecision(shouldPause = false)
        }
        if (proximityFarSinceMs == null) {
            proximityFarSinceMs = nowMs
        }
        return evaluatePending(nowMs = nowMs, enabled = enabled, isPlaying = isPlaying)
    }

    fun onUserPlaybackStateChanged(isPlaying: Boolean) {
        if (isPlaying) {
            clearLatchIfPresent()
        }
    }

    fun evaluatePending(nowMs: Long, enabled: Boolean, isPlaying: Boolean): HeadsetPresenceDecision {
        if (!enabled || !isPlaying || pausedForCurrentDoff) {
            return HeadsetPresenceDecision(shouldPause = false)
        }
        val since = proximityFarSinceMs ?: return HeadsetPresenceDecision(shouldPause = false)
        val elapsed = (nowMs - since).coerceAtLeast(0L)
        if (elapsed >= debounceMs) {
            pausedForCurrentDoff = true
            return HeadsetPresenceDecision(
                shouldPause = true,
                reason = HeadsetDoffReason.PROXIMITY_FAR,
            )
        }
        return HeadsetPresenceDecision(
            shouldPause = false,
            scheduleCheckInMs = debounceMs - elapsed,
        )
    }
}

/**
 * Unified PICO OS 6 / Android 16 headset presence monitor uniting strictly genuine headset-off signals:
 * 1. Android `Intent.ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON` broadcast receiver;
 * 2. Android `Sensor.TYPE_PROXIMITY` listener (B3110 `stk_stk3x1x_prox`, debounced 450 ms);
 * 3. Android Activity `Lifecycle` (`ON_STOP` persists local progress without pausing; `ON_RESUME` syncs volume).
 *
 * Opening other apps in passthrough `SHARED_SPACE` (window focus loss / `ON_STOP` / `ON_UNSTAGED`)
 * never pauses playback. All callbacks are serialized onto Android's Main Thread.
 */
class HeadsetPresenceMonitor(
    private val ctx: Context,
    private val lifecycle: Lifecycle,
    @Suppress("UNUSED_PARAMETER") spatialContainerStateOwner: SpatialContainerStateOwner? = null,
    private val isEnabled: () -> Boolean,
    private val isPlaying: () -> Boolean,
    private val onAutoPause: (HeadsetDoffReason) -> Unit,
    private val onLifecycleStopAlwaysSave: () -> Unit,
    private val onLifecycleResume: () -> Unit,
    debounceMs: Long = DEFAULT_HEADSET_DOFF_DEBOUNCE_MS,
) : Closeable {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateMachine = HeadsetPresenceStateMachine(debounceMs = debounceMs)
    private var closed = false
    private var pendingCheckRunnable: Runnable? = null

    private val sensorManager: SensorManager? =
        runCatching { ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }.getOrNull()
    private val proximitySensor: Sensor? =
        runCatching { sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY) }.getOrNull()
    val hasProximitySensor: Boolean
        get() = proximitySensor != null

    private val screenReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                runOnMain {
                    when (action) {
                        Intent.ACTION_SCREEN_OFF ->
                            applyDecision(
                                stateMachine.onScreenOff(
                                    nowMs = elapsedRealtime(),
                                    enabled = isEnabled(),
                                    isPlaying = isPlaying(),
                                )
                            )
                        Intent.ACTION_SCREEN_ON -> {
                            cancelPendingCheck()
                            stateMachine.onScreenOn()
                        }
                    }
                }
            }
        }

    private val lifecycleObserver = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_RESUME -> onLifecycleResume()
            // Persist playback position on background/stop without pausing multi-window passthrough playback
            Lifecycle.Event.ON_STOP -> onLifecycleStopAlwaysSave()
            else -> Unit
        }
    }

    private val proximityListener =
        object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val sensor = proximitySensor ?: return
                val dist = event?.values?.firstOrNull() ?: return
                val isNear = isProximitySensorNear(dist, sensor.maximumRange)
                runOnMain {
                    applyDecision(
                        stateMachine.onProximityChanged(
                            isNear = isNear,
                            nowMs = elapsedRealtime(),
                            enabled = isEnabled(),
                            isPlaying = isPlaying(),
                        )
                    )
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

    init {
        runCatching {
            val filter =
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                }
            ctx.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }
        lifecycle.addObserver(lifecycleObserver)
        proximitySensor?.let { sensor ->
            runCatching {
                sensorManager?.registerListener(
                    proximityListener,
                    sensor,
                    SensorManager.SENSOR_DELAY_NORMAL,
                    mainHandler,
                )
                Log.i(
                    PRESENCE_TAG,
                    "Registered proximity sensor name=${sensor.name} maxRange=${sensor.maximumRange} wakeup=${sensor.isWakeUpSensor}",
                )
            }
        }
    }

    fun onUserPlaybackStateChanged(playing: Boolean) {
        runOnMain { stateMachine.onUserPlaybackStateChanged(playing) }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!closed) block()
        } else {
            mainHandler.post { if (!closed) block() }
        }
    }

    private fun cancelPendingCheck() {
        pendingCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingCheckRunnable = null
    }

    private fun applyDecision(decision: HeadsetPresenceDecision) {
        if (closed) return
        if (decision.shouldPause && decision.reason != null) {
            cancelPendingCheck()
            Log.i(PRESENCE_TAG, "Auto-pausing playback reason=${decision.reason.name}")
            onAutoPause(decision.reason)
            return
        }
        val delayMs = decision.scheduleCheckInMs
        if (delayMs != null) {
            cancelPendingCheck()
            val runnable = Runnable {
                pendingCheckRunnable = null
                if (closed) return@Runnable
                applyDecision(
                    stateMachine.evaluatePending(
                        nowMs = elapsedRealtime(),
                        enabled = isEnabled(),
                        isPlaying = isPlaying(),
                    )
                )
            }
            pendingCheckRunnable = runnable
            mainHandler.postDelayed(runnable, delayMs.coerceAtLeast(16L))
        } else {
            cancelPendingCheck()
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        cancelPendingCheck()
        runCatching { ctx.unregisterReceiver(screenReceiver) }
        runCatching { lifecycle.removeObserver(lifecycleObserver) }
        if (proximitySensor != null) {
            runCatching { sensorManager?.unregisterListener(proximityListener) }
        }
    }
}
