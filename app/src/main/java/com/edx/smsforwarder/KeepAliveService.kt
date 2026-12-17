package com.edx.smsforwarder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 常驻前台服务：持有配置缓存 + 消费发送队列（重试/退避） */
class KeepAliveService : Service() {

    companion object {
        const val CHANNEL_ID = "keepalive"
        const val NOTIF_ID = 1
        const val ACTION_SMS = "com.edx.smsforwarder.action.SMS_RECEIVED"
        const val ACTION_START = "com.edx.smsforwarder.action.START"
        const val ACTION_STOP = "com.edx.smsforwarder.action.STOP"

        @Volatile
        private var running = false

        /** 是否运行中：以系统 ActivityManager 的真实状态为准（静态变量在进程存活时会残留 true） */
        fun isRunning(context: Context): Boolean {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                ?: return running
            @Suppress("DEPRECATION")
            return am.getRunningServices(Int.MAX_VALUE)
                .any { it.service.className == KeepAliveService::class.java.name }
        }

        fun start(context: Context, action: String = ACTION_START) {
            val i = Intent(context, KeepAliveService::class.java).setAction(action)
            try {
                // STOP 用普通 startService：无需前台服务语义，避免
                //「startForegroundService 后未调 startForeground」的 RemoteServiceException
                if (action == ACTION_STOP) {
                    context.startService(i)
                } else {
                    ContextCompat.startForegroundService(context, i)
                }
            } catch (_: Exception) {
                // Android 12+ 后台启动限制场景下的兜底
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var drainJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        createChannel()
        // 配置变更实时进缓存，供广播接收器同步判断
        scope.launch {
            Prefs.flow(this@KeepAliveService).collect { ConfigCache.update(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, buildNotification())
        val delayMs = if (intent?.action == ACTION_SMS) 300L else 3000L
        triggerDrain(delayMs)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        running = false
        drainJob?.cancel()
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "常驻服务", NotificationManager.IMPORTANCE_LOW).apply {
                description = "短信转发前台服务通知"
                setShowBadge(false)
            }
        )
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("正在监听短信并转发到 MagicPush")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    private fun triggerDrain(delayMs: Long) {
        if (drainJob?.isActive == true) return
        drainJob = scope.launch {
            delay(delayMs)
            drainLoop()
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java)
        val nw: Network? = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(nw) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private suspend fun drainLoop() {
        while (currentCoroutineContext().isActive) {
            val cfg = ConfigCache.ensure(this)
            if (!cfg.enabled || cfg.token.isBlank() || cfg.serverUrl.isBlank()) {
                delay(10_000)
                continue
            }
            val queue = SmsQueue.snapshot(this)
            if (queue.isEmpty()) {
                delay(5_000)
                continue
            }
            if (!isNetworkAvailable()) {
                delay(5_000)
                continue
            }
            var busy = false
            for (sms in queue) {
                val now = System.currentTimeMillis()
                if (now < sms.nextAt) continue
                val title = Template.render(cfg.titleTemplate, sms)
                val content = Template.render(cfg.contentTemplate, sms)
                val r = PushClient.push(cfg, title, content)
                if (r.ok) {
                    SmsQueue.remove(this, sms.id)
                    SmsLog.add(this, sms.sender, sms.body, "成功", r.message)
                } else {
                    busy = true
                    val tries = sms.tries + 1
                    val backoff = minOf(30_000L * (1L shl minOf(tries, 5)), 15 * 60_000L)
                    SmsQueue.update(this, sms.copy(tries = tries, nextAt = now + backoff))
                    SmsLog.add(this, sms.sender, sms.body, "失败", "第 $tries 次：${r.message}")
                }
            }
            delay(if (busy) 1_000 else 5_000)
        }
    }
}
