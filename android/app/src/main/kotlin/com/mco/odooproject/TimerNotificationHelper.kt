package com.mco.odooproject

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Ongoing (non-dismissable) notification for a running timer,
 * mirroring the Dart TimerProvider state persisted in
 * FlutterSharedPreferences. The elapsed clock is the system's
 * chronometer (setWhen = segment start - accumulated), so it
 * keeps counting without the app process running periodic work.
 *
 * Actions: Discard and Pause/Resume are broadcasts handled here
 * against the persisted state (no need to open the app); Save
 * launches MainActivity, which forwards "openStopTimer" to Dart
 * so the usual stop/save dialog appears.
 */
object TimerNotificationHelper {
    const val CHANNEL_ID = "timer_running"
    const val NOTIFICATION_ID = 1001
    const val EXTRA_OPEN_STOP_TIMER = "open_stop_timer"

    const val ACTION_PAUSE_RESUME = "com.mco.odooproject.ACTION_PAUSE_RESUME"
    const val ACTION_DISCARD = "com.mco.odooproject.ACTION_DISCARD"

    // Keys as written by Dart's TimerProvider via the
    // shared_preferences plugin ("flutter." prefix in the
    // FlutterSharedPreferences file).
    private const val PREFS_FILE = "FlutterSharedPreferences"
    private const val K_PROJECT_ID = "flutter.timer_project_id"
    private const val K_PROJECT_NAME = "flutter.timer_project_name"
    private const val K_TASK_NAME = "flutter.timer_task_name"
    private const val K_ACCUM_SEC = "flutter.timer_accum_sec"
    private const val K_SEGMENT_START = "flutter.timer_segment_start"
    private const val K_PAUSED = "flutter.timer_paused"

    fun flutterPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    private fun manager(context: Context): NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Running timer",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Shows the currently running timer"
                setShowBadge(false)
            }
            manager(context).createNotificationChannel(channel)
        }
    }

    @Suppress("DEPRECATION")
    private fun builder(context: Context): Notification.Builder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            Notification.Builder(context)
        }

    private fun activityIntent(context: Context, openStopTimer: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openStopTimer) {
                action = "OPEN_STOP_TIMER"
                putExtra(EXTRA_OPEN_STOP_TIMER, true)
            }
        }
        return PendingIntent.getActivity(
            context,
            if (openStopTimer) 3 else 0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun broadcastIntent(
        context: Context,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, TimerActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun formatElapsed(elapsedMs: Long): String {
        val totalSec = elapsedMs / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    fun show(
        context: Context,
        projectName: String,
        taskName: String?,
        accumulatedMs: Long,
        segmentStartMs: Long?,
        elapsedMs: Long,
        paused: Boolean,
    ) {
        ensureChannel(context)
        val hasTask = !taskName.isNullOrEmpty()
        val title = if (hasTask) taskName!! else projectName
        val text = if (paused) {
            val base = "Paused · ${formatElapsed(elapsedMs)}"
            if (hasTask) "$base · $projectName" else base
        } else {
            if (hasTask) projectName else "Timer running"
        }

        val notification = builder(context).apply {
            setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            setContentTitle(title)
            setContentText(text)
            setOngoing(true)
            setAutoCancel(false)
            setVisibility(Notification.VISIBILITY_PUBLIC)
            setContentIntent(activityIntent(context, openStopTimer = false))
            addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Discard",
                    broadcastIntent(context, ACTION_DISCARD, 1),
                ).build(),
            )
            addAction(
                Notification.Action.Builder(
                    if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                    if (paused) "Resume" else "Pause",
                    broadcastIntent(context, ACTION_PAUSE_RESUME, 2),
                ).build(),
            )
            addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_save,
                    "Save",
                    activityIntent(context, openStopTimer = true),
                ).build(),
            )
            if (!paused) {
                val segmentStart = segmentStartMs ?: System.currentTimeMillis()
                setUsesChronometer(true)
                setShowWhen(true)
                setWhen(segmentStart - accumulatedMs)
            } else {
                setUsesChronometer(false)
                setShowWhen(false)
            }
        }.build()

        manager(context).notify(NOTIFICATION_ID, notification)
    }

    fun cancel(context: Context) {
        manager(context).cancel(NOTIFICATION_ID)
    }

    private fun parseSegmentStartMs(iso: String?): Long? {
        if (iso.isNullOrEmpty()) return null
        return try {
            OffsetDateTime.parse(iso).toInstant().toEpochMilli()
        } catch (e: Exception) {
            null
        }
    }

    /** Rebuilds the notification from the persisted Dart state. */
    fun showFromPrefs(context: Context) {
        val prefs = flutterPrefs(context)
        if (prefs.getLong(K_PROJECT_ID, -1L) < 0L) {
            cancel(context)
            return
        }
        val projectName = prefs.getString(K_PROJECT_NAME, null) ?: "Timer"
        val taskName = prefs.getString(K_TASK_NAME, null)
        val accumulatedMs = prefs.getLong(K_ACCUM_SEC, 0L) * 1000L
        val segmentStartMs = parseSegmentStartMs(prefs.getString(K_SEGMENT_START, null))
        val paused = prefs.getBoolean(K_PAUSED, false)
        val elapsedMs = accumulatedMs +
            if (!paused && segmentStartMs != null) {
                (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
            } else {
                0L
            }
        show(context, projectName, taskName, accumulatedMs, segmentStartMs, elapsedMs, paused)
    }

    fun handleAction(context: Context, action: String) {
        val prefs = flutterPrefs(context)
        when (action) {
            ACTION_PAUSE_RESUME -> {
                val paused = prefs.getBoolean(K_PAUSED, false)
                if (!paused) {
                    val segmentStartMs =
                        parseSegmentStartMs(prefs.getString(K_SEGMENT_START, null))
                            ?: System.currentTimeMillis()
                    val accumulatedSec = prefs.getLong(K_ACCUM_SEC, 0L)
                    val newAccumulatedMs = accumulatedSec * 1000L +
                        (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
                    prefs.edit()
                        .putLong(K_ACCUM_SEC, newAccumulatedMs / 1000L)
                        .remove(K_SEGMENT_START)
                        .putBoolean(K_PAUSED, true)
                        .commit()
                } else {
                    val nowIso = OffsetDateTime.now()
                        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                    prefs.edit()
                        .putString(K_SEGMENT_START, nowIso)
                        .putBoolean(K_PAUSED, false)
                        .commit()
                }
                showFromPrefs(context)
            }
            ACTION_DISCARD -> {
                prefs.edit()
                    .remove(K_PROJECT_ID)
                    .remove(K_PROJECT_NAME)
                    .remove("flutter.timer_task_id")
                    .remove(K_TASK_NAME)
                    .remove(K_ACCUM_SEC)
                    .remove(K_SEGMENT_START)
                    .remove(K_PAUSED)
                    .commit()
                cancel(context)
            }
        }
    }
}
