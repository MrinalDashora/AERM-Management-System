package com.example.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Restores AERM background notification sync automatically after phone reboot
 * or app update so alerts keep arriving even before the user re-opens the app.
 */
class AermBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val pendingResult = goAsync()
            val appCtx = context.applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val prefs = SessionPreferences(appCtx)
                    if (prefs.readSession() != null) {
                        AermNotificationManager.ensureBackgroundNotificationSync(appCtx)
                        AermNotificationManager.triggerImmediateBackgroundCheck(appCtx)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
