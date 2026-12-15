package com.edx.smsforwarder

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val gson = Gson()
    private val type = object : TypeToken<MutableList<QueuedSms>>() {}.type

    @Volatile
    private var items: MutableList<QueuedSms>? = null

    private fun file(context: Context): File = File(context.filesDir, "sms_queue.json")

    private fun loadLocked(context: Context): MutableList<QueuedSms> {
        items?.let { return it }
        val f = file(context)
        val list: MutableList<QueuedSms> = try {
            if (f.exists()) gson.fromJson(f.readText(), type) ?: mutableListOf()
            else mutableListOf()
        } catch (_: Exception) {
            mutableListOf()
        }
        items = list
        return list
    }

    private fun persistLocked(context: Context) {
        try {
            file(context).writeText(gson.toJson(items ?: return))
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
