package com.edx.smsforwarder

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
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
    private val gson = Gson()
    private val type = object : TypeToken<MutableList<SmsLogEntry>>() {}.type
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    private fun file(context: Context): File = File(context.filesDir, "sms_log.json")

    @Synchronized
    fun add(context: Context, sender: String, body: String, status: String, detail: String) {
        val f = file(context)
        val list: MutableList<SmsLogEntry> = try {
            if (f.exists()) gson.fromJson(f.readText(), type) ?: mutableListOf()
            else mutableListOf()
        } catch (_: Exception) {
            mutableListOf()
        }
        list.add(0, SmsLogEntry(fmt.format(Date()), sender, body, status, detail))
        while (list.size > MAX) list.removeAt(list.size - 1)
        try {
            f.writeText(gson.toJson(list))
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun read(context: Context): List<SmsLogEntry> {
        val f = file(context)
        return try {
            if (f.exists()) gson.fromJson(f.readText(), type) ?: emptyList()
            else emptyList()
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
