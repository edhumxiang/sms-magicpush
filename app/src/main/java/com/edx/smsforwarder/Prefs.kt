package com.edx.smsforwarder

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore by preferencesDataStore(name = "settings")

/** 应用配置：全部运行时可改，无任何硬编码推送地址 */
object Prefs {

    data class Config(
        val enabled: Boolean = true,
        val serverUrl: String = "http://127.0.0.1:818",
        val token: String = "",
        val titleTemplate: String = "{sender} 发来短信",
        val contentTemplate: String = "【{sender}】{body}\n时间：{time}",
        val filterEnabled: Boolean = false,
        val filterMode: String = "only", // only=仅转发匹配, exclude=排除匹配
        val filterKeywords: String = "",
        val filterNumbers: String = "",
        val ignoreSsl: Boolean = false,
    )

    private val KEY_ENABLED = booleanPreferencesKey("enabled")
    private val KEY_SERVER_URL = stringPreferencesKey("server_url")
    private val KEY_TOKEN = stringPreferencesKey("token")
    private val KEY_TITLE_TPL = stringPreferencesKey("title_tpl")
    private val KEY_CONTENT_TPL = stringPreferencesKey("content_tpl")
    private val KEY_FILTER_ENABLED = booleanPreferencesKey("filter_enabled")
    private val KEY_FILTER_MODE = stringPreferencesKey("filter_mode")
    private val KEY_FILTER_KEYWORDS = stringPreferencesKey("filter_keywords")
    private val KEY_FILTER_NUMBERS = stringPreferencesKey("filter_numbers")
    private val KEY_IGNORE_SSL = booleanPreferencesKey("ignore_ssl")

    fun flow(context: Context): Flow<Config> = context.dataStore.data.map { p ->
        Config(
            enabled = p[KEY_ENABLED] ?: true,
            serverUrl = p[KEY_SERVER_URL] ?: "http://127.0.0.1:818",
            token = p[KEY_TOKEN] ?: "",
            titleTemplate = p[KEY_TITLE_TPL] ?: "{sender} 发来短信",
            contentTemplate = p[KEY_CONTENT_TPL] ?: "【{sender}】{body}\n时间：{time}",
            filterEnabled = p[KEY_FILTER_ENABLED] ?: false,
            filterMode = p[KEY_FILTER_MODE] ?: "only",
            filterKeywords = p[KEY_FILTER_KEYWORDS] ?: "",
            filterNumbers = p[KEY_FILTER_NUMBERS] ?: "",
            ignoreSsl = p[KEY_IGNORE_SSL] ?: false,
        )
    }

    suspend fun save(context: Context, cfg: Config) {
        context.dataStore.edit { p ->
            p[KEY_ENABLED] = cfg.enabled
            p[KEY_SERVER_URL] = cfg.serverUrl
            p[KEY_TOKEN] = cfg.token
            p[KEY_TITLE_TPL] = cfg.titleTemplate
            p[KEY_CONTENT_TPL] = cfg.contentTemplate
            p[KEY_FILTER_ENABLED] = cfg.filterEnabled
            p[KEY_FILTER_MODE] = cfg.filterMode
            p[KEY_FILTER_KEYWORDS] = cfg.filterKeywords
            p[KEY_FILTER_NUMBERS] = cfg.filterNumbers
            p[KEY_IGNORE_SSL] = cfg.ignoreSsl
        }
    }
}
