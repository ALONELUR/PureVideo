package dev.njzy.purevideo.core.offline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.njzy.purevideo.R
import dev.njzy.purevideo.platform.LaunchActivity

/**
 * Compliant Android 15 (API 35) `dataSync` foreground service powering live notification-bar
 * download progress, EMA speed readout, Pause/Resume/Cancel quick actions, completion alerts,
 * and click-to-open deep linking straight into PureVideo's built-in「离线缓存」downloads view.
 */
class OfflineDownloadService : Service() {
    companion object {
        const val ONGOING_NOTIFICATION_ID = 41001
        private const val DONE_NOTIFICATION_BASE_ID = 42000

        const val ACTION_SYNC = "dev.njzy.purevideo.offline.ACTION_SYNC"
        const val ACTION_PAUSE = "dev.njzy.purevideo.offline.ACTION_PAUSE"
        const val ACTION_RESUME = "dev.njzy.purevideo.offline.ACTION_RESUME"
        const val ACTION_CANCEL = "dev.njzy.purevideo.offline.ACTION_CANCEL"

        private const val EXTRA_TASK_ID = "task_id"

        fun ensureChannels(ctx: Context) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(OFFLINE_PROGRESS_CHANNEL_ID) == null) {
                val progressCh =
                    NotificationChannel(
                        OFFLINE_PROGRESS_CHANNEL_ID,
                        "离线缓存进度",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = "显示正在进行的离线视频缓存进度与实时下载速度"
                        setShowBadge(false)
                        setSound(null, null)
                        enableVibration(false)
                    }
                nm.createNotificationChannel(progressCh)
            }
            if (nm.getNotificationChannel(OFFLINE_DONE_CHANNEL_ID) == null) {
                val doneCh =
                    NotificationChannel(
                        OFFLINE_DONE_CHANNEL_ID,
                        "离线缓存完成",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = "影片离线缓存完成提醒，点击直达离线缓存页"
                        setShowBadge(true)
                    }
                nm.createNotificationChannel(doneCh)
            }
        }

        fun buildOpenOfflinePendingIntent(ctx: Context, taskId: String): PendingIntent {
            val intent =
                Intent(ctx, LaunchActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    flags =
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_OPEN_OFFLINE_DOWNLOADS, true)
                    if (taskId.isNotBlank()) {
                        putExtra(EXTRA_OFFLINE_TASK_ID, taskId)
                    }
                }
            val reqCode = 61000 + (taskId.hashCode() and 0x0FFF)
            return PendingIntent.getActivity(
                ctx,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun requestSync(ctx: Context, startForegroundIfActive: Boolean) {
            ensureChannels(ctx)
            val intent = Intent(ctx, OfflineDownloadService::class.java).apply { action = ACTION_SYNC }
            if (startForegroundIfActive) {
                runCatching { ContextCompat.startForegroundService(ctx, intent) }
                    .onFailure {
                        // Graceful fallback if OS restricts background FGS start: still post progress notification
                        postNotificationSnapshot(ctx)
                    }
            } else {
                runCatching { ctx.startService(intent) }
                    .onFailure { postNotificationSnapshot(ctx) }
            }
        }

        fun notifyTaskCompleted(ctx: Context, task: OfflineTask) {
            ensureChannels(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val sizeText = formatOfflineBytes(task.effectiveBytes)
            val body =
                if (sizeText.isNotBlank() && task.effectiveBytes > 0L) "$sizeText · 无网也可即点即播"
                else "已完成缓存 · 无网也可即点即播"
            val notif =
                NotificationCompat.Builder(ctx, OFFLINE_DONE_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_offline_done)
                    .setContentTitle("已完成下载 · ${task.title}")
                    .setContentText(body)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setContentIntent(buildOpenOfflinePendingIntent(ctx, task.taskId))
                    .build()
            val notifId = DONE_NOTIFICATION_BASE_ID + (task.taskId.hashCode() and 0x3FFF)
            runCatching { nm.notify(notifId, notif) }
        }

        internal fun buildProgressNotification(
            ctx: Context,
            task: OfflineTask,
            queuedCount: Int,
            paused: Boolean,
        ): Notification {
            val pct = computeProgressPercent(task.downloadedBytes, task.totalBytes)
            val indeterminate = !paused && task.totalBytes <= 0L
            val title = formatNotificationTitle(task.title, queuedCount, paused = paused)
            val body =
                formatNotificationBody(
                    downloadedBytes = task.downloadedBytes,
                    totalBytes = task.totalBytes,
                    speedBps = task.speedBytesPerSec,
                    paused = paused,
                )

            val toggleAction =
                if (paused) {
                    val resumePi =
                        PendingIntent.getService(
                            ctx,
                            62001,
                            Intent(ctx, OfflineDownloadService::class.java).apply {
                                action = ACTION_RESUME
                                putExtra(EXTRA_TASK_ID, task.taskId)
                            },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        )
                    NotificationCompat.Action.Builder(0, "继续", resumePi).build()
                } else {
                    val pausePi =
                        PendingIntent.getService(
                            ctx,
                            62002,
                            Intent(ctx, OfflineDownloadService::class.java).apply {
                                action = ACTION_PAUSE
                                putExtra(EXTRA_TASK_ID, task.taskId)
                            },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        )
                    NotificationCompat.Action.Builder(0, "暂停", pausePi).build()
                }

            val cancelPi =
                PendingIntent.getService(
                    ctx,
                    62003,
                    Intent(ctx, OfflineDownloadService::class.java).apply {
                        action = ACTION_CANCEL
                        putExtra(EXTRA_TASK_ID, task.taskId)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val cancelAction = NotificationCompat.Action.Builder(0, "取消", cancelPi).build()

            return NotificationCompat.Builder(ctx, OFFLINE_PROGRESS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_offline_download)
                .setContentTitle(title)
                .setContentText(body)
                .setProgress(100, pct, indeterminate)
                .setOngoing(!paused)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setContentIntent(buildOpenOfflinePendingIntent(ctx, task.taskId))
                .addAction(toggleAction)
                .addAction(cancelAction)
                .build()
        }

        private fun postNotificationSnapshot(ctx: Context) {
            val mgr = OfflineDownloadManager.get(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val tasks = mgr.tasks.value
            val active = tasks.firstOrNull { it.status == OfflineStatus.DOWNLOADING }
                ?: tasks.firstOrNull { it.status == OfflineStatus.QUEUED }
            if (active != null) {
                val queued = tasks.count { it.status == OfflineStatus.QUEUED && it.taskId != active.taskId }
                val notif = buildProgressNotification(ctx, active, queued, paused = false)
                runCatching { nm.notify(ONGOING_NOTIFICATION_ID, notif) }
            } else {
                val paused = tasks.firstOrNull { it.status == OfflineStatus.PAUSED }
                if (paused != null) {
                    val notif = buildProgressNotification(ctx, paused, 0, paused = true)
                    runCatching { nm.notify(ONGOING_NOTIFICATION_ID, notif) }
                } else {
                    runCatching { nm.cancel(ONGOING_NOTIFICATION_ID) }
                }
            }
        }
    }

    private var inForeground = false

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels(this)
        val mgr = OfflineDownloadManager.get(this)
        val taskId = intent?.getStringExtra(EXTRA_TASK_ID).orEmpty()
        when (intent?.action) {
            ACTION_PAUSE -> if (taskId.isNotBlank()) mgr.pause(taskId)
            ACTION_RESUME -> if (taskId.isNotBlank()) mgr.resume(taskId)
            ACTION_CANCEL -> if (taskId.isNotBlank()) mgr.cancel(taskId)
        }
        syncForegroundState(mgr)
        return START_NOT_STICKY
    }

    private fun syncForegroundState(mgr: OfflineDownloadManager) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val tasks = mgr.tasks.value
        val active =
            tasks.firstOrNull { it.status == OfflineStatus.DOWNLOADING }
                ?: tasks.firstOrNull { it.status == OfflineStatus.QUEUED }
        if (active != null) {
            val queued = tasks.count { it.status == OfflineStatus.QUEUED && it.taskId != active.taskId }
            val notif = buildProgressNotification(this, active, queued, paused = false)
            if (!inForeground) {
                val started =
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            startForeground(
                                ONGOING_NOTIFICATION_ID,
                                notif,
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                            )
                        } else {
                            startForeground(ONGOING_NOTIFICATION_ID, notif)
                        }
                        true
                    }.getOrDefault(false)
                inForeground = started
                if (!started) {
                    runCatching { nm?.notify(ONGOING_NOTIFICATION_ID, notif) }
                }
            } else {
                runCatching { nm?.notify(ONGOING_NOTIFICATION_ID, notif) }
            }
            return
        }

        val paused = tasks.firstOrNull { it.status == OfflineStatus.PAUSED }
        if (paused != null) {
            if (inForeground) {
                runCatching { stopForeground(STOP_FOREGROUND_DETACH) }
                inForeground = false
            }
            val notif = buildProgressNotification(this, paused, 0, paused = true)
            runCatching { nm?.notify(ONGOING_NOTIFICATION_ID, notif) }
            stopSelf()
            return
        }

        if (inForeground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            inForeground = false
        }
        runCatching { nm?.cancel(ONGOING_NOTIFICATION_ID) }
        stopSelf()
    }
}
