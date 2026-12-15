package com.edx.smsforwarder

import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/** MagicPush REST 客户端：POST {base}/api/push/{token} */
object PushClient {

    data class Result(val ok: Boolean, val message: String)

    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()

    private fun baseClient(cfg: Prefs.Config): OkHttpClient {
        val b = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
        if (cfg.ignoreSsl) {
            val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            })
            val ssl = SSLContext.getInstance("TLS").apply { init(null, trustAll, SecureRandom()) }
            b.sslSocketFactory(ssl.socketFactory, trustAll[0] as X509TrustManager)
            b.hostnameVerifier { _, _ -> true }
        }
        return b.build()
    }

    suspend fun push(cfg: Prefs.Config, title: String, content: String): Result =
        withContext(Dispatchers.IO) {
            val base = cfg.serverUrl.trim().trimEnd('/')
            val token = cfg.token.trim()
            if (base.isEmpty() || token.isEmpty()) {
                return@withContext Result(false, "服务地址或 Token 未配置")
            }
            val url = "$base/api/push/$token"
            val body = gson.toJson(mapOf("title" to title, "content" to content, "type" to "text"))
            try {
                val req = Request.Builder().url(url).post(body.toRequestBody(JSON)).build()
                baseClient(cfg).newCall(req).execute().use { resp ->
                    val text = resp.body?.string() ?: ""
                    if (!resp.isSuccessful) {
                        return@withContext Result(false, "推送失败")
                    }
                    try {
                        val obj = JsonParser.parseString(text).asJsonObject
                        val success = obj.get("success")?.asBoolean ?: false
                        val okCount = obj.get("successCount")?.asInt ?: 0
                        if (success && okCount > 0) {
                            Result(true, "推送成功")
                        } else {
                            Result(false, "推送失败")
                        }
                    } catch (_: Exception) {
                        Result(false, "推送失败")
                    }
                }
            } catch (e: Exception) {
                Result(false, "推送失败")
            }
        }
}
