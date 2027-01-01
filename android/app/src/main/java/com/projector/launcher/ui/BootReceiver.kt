package com.projector.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Boots the TV/projector directly into PIC immediately after boot (including direct-boot lock state).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_BOOT_COMPLETED
        ) {
            val launch = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
            }
            try {
                context.startActivity(launch)
            } catch (_: Exception) {
                // System Home role will also launch MainActivity automatically.
            }
        }
    }
}
