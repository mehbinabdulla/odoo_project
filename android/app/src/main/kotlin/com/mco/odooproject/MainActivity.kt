package com.mco.odooproject

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import io.flutter.embedding.android.FlutterFragmentActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

// FlutterFragmentActivity (not FlutterActivity) is required by
// local_auth: the biometric prompt needs a FragmentActivity host.
class MainActivity : FlutterFragmentActivity() {

    private var timerChannel: MethodChannel? = null
    private var permissionResult: MethodChannel.Result? = null

    // Set when the notification's Save action launched the app
    // before Dart registered its handler; consumed via
    // "takePendingOpenStopTimer" once the shell registers.
    private var pendingOpenStopTimer = false

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val channel = MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            CHANNEL_NAME,
        )
        timerChannel = channel
        channel.setMethodCallHandler { call, result ->
            when (call.method) {
                "show" -> {
                    val args = call.arguments as? Map<*, *>
                    TimerNotificationHelper.show(
                        this,
                        projectName = args?.get("projectName") as? String ?: "Timer",
                        taskName = args?.get("taskName") as? String,
                        accumulatedMs = (args?.get("accumulatedMs") as? Number)?.toLong() ?: 0L,
                        segmentStartMs = (args?.get("segmentStartMs") as? Number)?.toLong(),
                        elapsedMs = (args?.get("elapsedMs") as? Number)?.toLong() ?: 0L,
                        paused = args?.get("paused") as? Boolean ?: false,
                    )
                    result.success(null)
                }
                "hide" -> {
                    TimerNotificationHelper.cancel(this)
                    result.success(null)
                }
                "requestPermission" -> requestNotificationPermission(result)
                "takePendingOpenStopTimer" -> {
                    val pending = pendingOpenStopTimer
                    pendingOpenStopTimer = false
                    result.success(pending)
                }
                else -> result.notImplemented()
            }
        }

        if (intent?.getBooleanExtra(TimerNotificationHelper.EXTRA_OPEN_STOP_TIMER, false) == true) {
            pendingOpenStopTimer = true
            // Warm-engine case: Dart may already have a handler.
            channel.invokeMethod("openStopTimer", null)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(TimerNotificationHelper.EXTRA_OPEN_STOP_TIMER, false)) {
            pendingOpenStopTimer = true
            timerChannel?.invokeMethod("openStopTimer", null)
        }
    }

    private fun requestNotificationPermission(result: MethodChannel.Result) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            result.success(true)
            return
        }
        permissionResult = result
        requestPermissions(
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            PERMISSION_REQUEST_CODE,
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST_CODE) {
            val granted =
                grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            permissionResult?.success(granted)
            permissionResult = null
        }
    }

    private companion object {
        const val CHANNEL_NAME = "do_your_projects/timer_notification"
        const val PERMISSION_REQUEST_CODE = 1002
    }
}
