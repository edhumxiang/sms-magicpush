package com.edx.smsforwarder

import android.content.Context
import kotlinx.coroutines.flow.first

/** 配置的内存缓存：广播接收器里不能异步读 DataStore，由服务/界面维护这份缓存 */
object ConfigCache {

    @Volatile
    var config: Prefs.Config? = null

    suspend fun ensure(context: Context): Prefs.Config {
        config?.let { return it }
        return Prefs.flow(context).first().also { config = it }
    }

    fun update(cfg: Prefs.Config) {
        config = cfg
    }
}
