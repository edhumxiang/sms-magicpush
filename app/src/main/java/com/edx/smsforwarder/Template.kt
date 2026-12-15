package com.edx.smsforwarder

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 消息模板渲染，占位符：{sender} {body} {time} {slot} */
object Template {
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    fun render(tpl: String, sms: QueuedSms): String {
        val time = fmt.format(Date(if (sms.ts > 0) sms.ts else System.currentTimeMillis()))
        val slot = if (sms.slot >= 0) "卡${sms.slot + 1}" else "未知"
        return tpl
            .replace("{sender}", sms.sender)
            .replace("{body}", sms.body)
            .replace("{time}", time)
            .replace("{slot}", slot)
    }
}
