package com.edx.smsforwarder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 开机自启：仅在转发开关开启时拉起常驻服务 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val cfg = Prefs.flow(appContext).first()
                if (cfg.enabled) KeepAliveService.start(appContext)
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }
    }
}
