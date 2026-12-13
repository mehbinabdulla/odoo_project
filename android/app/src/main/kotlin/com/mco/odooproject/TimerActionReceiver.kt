package com.mco.odooproject

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles the running-timer notification's Pause/Resume and
 * Discard actions without opening the app: updates the same
 * persisted timer state TimerProvider reads on resume.
 */
class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action == TimerNotificationHelper.ACTION_PAUSE_RESUME ||
            action == TimerNotificationHelper.ACTION_DISCARD
        ) {
            TimerNotificationHelper.handleAction(context, action)
        }
    }
}
