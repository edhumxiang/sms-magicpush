package com.edx.smsforwarder

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/** MagicPush REST 客户端：POST {base}/api/push/{token}（系统 HttpURLConnection，无三方依赖） */
object PushClient {

    data class Result(val ok: Boolean, val message: String)

    private val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    })
    private val trustAllContext: SSLContext =
        SSLContext.getInstance("TLS").apply { init(null, trustAll, SecureRandom()) }
    private val trustAllVerifier = HostnameVerifier { _, _ -> true }

    suspend fun push(cfg: Prefs.Config, title: String, content: String): Result =
        withContext(Dispatchers.IO) {
            val base = cfg.serverUrl.trim().trimEnd('/')
            val token = cfg.token.trim()
            if (base.isEmpty() || token.isEmpty()) {
                return@withContext Result(false, "服务地址或 Token 未配置")
            }
            val body = JSONObject()
                .put("title", title)
                .put("content", content)
                .put("type", "text")
                .toString()
            try {
                val conn = (URL("$base/api/push/$token").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    if (this is HttpsURLConnection && cfg.ignoreSsl) {
                        sslSocketFactory = trustAllContext.socketFactory
                        hostnameVerifier = trustAllVerifier
                    }
                }
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                conn.disconnect()
                if (code !in 200..299) {
                    return@withContext Result(false, "推送失败")
                }
                try {
                    val obj = JSONObject(text)
                    val success = obj.optBoolean("success", false)
                    val okCount = obj.optInt("successCount", 0)
                    if (success && okCount > 0) {
                        Result(true, "推送成功")
                    } else {
                        Result(false, "推送失败")
                    }
                } catch (_: Exception) {
                    Result(false, "推送失败")
                }
            } catch (_: Exception) {
                Result(false, "推送失败")
            }
        }
}
