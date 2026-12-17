package com.edx.smsforwarder

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class QueuedSms(
    val id: Long,
    val sender: String,
    val body: String,
    val ts: Long,
    val slot: Int,
    val tries: Int = 0,
    val nextAt: Long = 0L,
)

/** 磁盘持久化发送队列：短信先落盘再推送，进程被杀不丢消息 */
object SmsQueue {
    private val mutex = Mutex()

    @Volatile
    private var items: MutableList<QueuedSms>? = null

    private fun file(context: Context): File = File(context.filesDir, "sms_queue.json")

    private fun toJson(list: List<QueuedSms>): String {
        val arr = JSONArray()
        for (s in list) {
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("sender", s.sender)
                    .put("body", s.body)
                    .put("ts", s.ts)
                    .put("slot", s.slot)
                    .put("tries", s.tries)
                    .put("nextAt", s.nextAt)
            )
        }
        return arr.toString()
    }

    private fun fromJson(text: String): MutableList<QueuedSms> {
        val arr = JSONArray(text)
        val out = ArrayList<QueuedSms>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                QueuedSms(
                    id = o.getLong("id"),
                    sender = o.getString("sender"),
                    body = o.getString("body"),
                    ts = o.getLong("ts"),
                    slot = o.getInt("slot"),
                    tries = o.optInt("tries", 0),
                    nextAt = o.optLong("nextAt", 0L),
                )
            )
        }
        return out
    }

    private fun loadLocked(context: Context): MutableList<QueuedSms> {
        items?.let { return it }
        val f = file(context)
        val list: MutableList<QueuedSms> = try {
            if (!f.exists()) mutableListOf()
            else {
                val bytes = f.readBytes()
                // decrypt 返回 null = 旧版明文文件，直接按明文解析（下次持久化时自动升级为密文）
                val text = SecureStore.decrypt(bytes) ?: String(bytes, Charsets.UTF_8)
                fromJson(text)
            }
        } catch (_: Exception) {
            mutableListOf()
        }
        items = list
        return list
    }

    private fun persistLocked(context: Context) {
        try {
            file(context).writeBytes(SecureStore.encrypt(toJson(items ?: return)))
        } catch (_: Exception) {
        }
    }

    suspend fun enqueue(context: Context, sms: QueuedSms) = mutex.withLock {
        loadLocked(context).add(sms)
        persistLocked(context)
    }

    suspend fun snapshot(context: Context): List<QueuedSms> = mutex.withLock {
        loadLocked(context).toList()
    }

    suspend fun remove(context: Context, id: Long) = mutex.withLock {
        val l = loadLocked(context)
        if (l.removeAll { it.id == id }) persistLocked(context)
    }

    suspend fun update(context: Context, sms: QueuedSms) = mutex.withLock {
        val l = loadLocked(context)
        val i = l.indexOfFirst { it.id == sms.id }
        if (i >= 0) {
            l[i] = sms
            persistLocked(context)
        }
    }

    suspend fun clear(context: Context) = mutex.withLock {
        items = mutableListOf()
        persistLocked(context)
    }
}
