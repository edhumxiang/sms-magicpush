package com.edx.smsforwarder

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SmsLogEntry(
    val time: String,
    val sender: String,
    val body: String,
    val status: String,
    val detail: String,
)

/** 最近推送记录（最多 200 条），供状态页展示 */
object SmsLog {
    private const val MAX = 200
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    private fun file(context: Context): File = File(context.filesDir, "sms_log.json")

    private fun toJson(list: List<SmsLogEntry>): String {
        val arr = JSONArray()
        for (e in list) {
            arr.put(
                JSONObject()
                    .put("time", e.time)
                    .put("sender", e.sender)
                    .put("body", e.body)
                    .put("status", e.status)
                    .put("detail", e.detail)
            )
        }
        return arr.toString()
    }

    private fun fromJson(text: String): MutableList<SmsLogEntry> {
        val arr = JSONArray(text)
        val out = ArrayList<SmsLogEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                SmsLogEntry(
                    time = o.getString("time"),
                    sender = o.getString("sender"),
                    body = o.getString("body"),
                    status = o.getString("status"),
                    detail = o.optString("detail", ""),
                )
            )
        }
        return out
    }

    @Synchronized
    fun add(context: Context, sender: String, body: String, status: String, detail: String) {
        val f = file(context)
        val list: MutableList<SmsLogEntry> = try {
            if (!f.exists()) mutableListOf()
            else {
                val bytes = f.readBytes()
                // decrypt 返回 null = 旧版明文文件，直接按明文解析（下次写入时自动升级为密文）
                val text = SecureStore.decrypt(bytes) ?: String(bytes, Charsets.UTF_8)
                fromJson(text)
            }
        } catch (_: Exception) {
            mutableListOf()
        }
        list.add(0, SmsLogEntry(fmt.format(Date()), sender, body, status, detail))
        while (list.size > MAX) list.removeAt(list.size - 1)
        try {
            f.writeBytes(SecureStore.encrypt(toJson(list)))
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun read(context: Context): List<SmsLogEntry> {
        val f = file(context)
        return try {
            if (!f.exists()) emptyList()
            else {
                val bytes = f.readBytes()
                val text = SecureStore.decrypt(bytes) ?: String(bytes, Charsets.UTF_8)
                fromJson(text)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun clear(context: Context) {
        try {
            file(context).delete()
        } catch (_: Exception) {
        }
    }
}
