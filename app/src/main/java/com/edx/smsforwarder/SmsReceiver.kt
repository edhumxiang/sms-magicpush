package com.edx.smsforwarder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 系统短信广播接收器：解析 PDU → 过滤 → 落盘队列 → 唤醒服务推送 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val cfg = ConfigCache.ensure(appContext)
                if (!cfg.enabled) {
                    SmsLog.add(appContext, "系统", "收到短信但转发已关闭", "忽略", "")
                    return@launch
                }
                val slot = intent.getIntExtra("slot", -1)
                val messages = try {
                    Telephony.Sms.Intents.getMessagesFromIntent(intent).filterNotNull()
                } catch (_: Exception) {
                    emptyList()
                }
                var any = false
                aggregate(messages).forEachIndexed { idx, (sender, body, ts) ->
                    if (body.isEmpty()) return@forEachIndexed
                    if (Filter.blocked(cfg, sender, body)) {
                        SmsLog.add(appContext, sender, body, "过滤", "命中过滤规则，未转发")
                        return@forEachIndexed
                    }
                    SmsQueue.enqueue(
                        appContext,
                        QueuedSms(
                            id = System.currentTimeMillis() * 1000 + idx,
                            sender = sender,
                            body = body,
                            ts = ts,
                            slot = slot,
                        )
                    )
                    SmsLog.add(appContext, sender, body, "排队", "已加入发送队列")
                    any = true
                }
                if (any) KeepAliveService.start(appContext, KeepAliveService.ACTION_SMS)
            } catch (e: Exception) {
                SmsLog.add(appContext, "系统", "接收短信异常：${e.message}", "失败", e.javaClass.simpleName)
            } finally {
                pending.finish()
            }
        }
    }

    /**
     * 聚合一次广播内的 PDU。Android 一次 SMS_RECEIVED 广播携带的是同一条短信的
     * 全部 segments（已按 seq 排序）：长短信逐段拼接为完整正文，避免正文被截断。
     */
    private fun aggregate(messages: List<SmsMessage>): List<Triple<String, String, Long>> {
        if (messages.isEmpty()) return emptyList()
        val body = messages.joinToString("") { it.messageBody ?: "" }
        val sender = messages.firstNotNullOfOrNull {
            it.originatingAddress ?: it.displayOriginatingAddress
        } ?: "未知号码"
        val ts = messages.map { it.timestampMillis }.filter { it > 0 }.maxOrNull()
            ?: System.currentTimeMillis()
        return listOf(Triple(sender, body, ts))
    }
}
