package com.edx.smsforwarder

/** 过滤规则：关键词 + 号码，支持「仅转发匹配」或「排除匹配」两种模式 */
object Filter {

    /** 返回 true 表示该短信应被过滤掉（不转发） */
    fun blocked(cfg: Prefs.Config, sender: String, body: String): Boolean {
        if (!cfg.filterEnabled) return false
        val keywords = split(cfg.filterKeywords)
        val numbers = split(cfg.filterNumbers)
        val matchKw = keywords.isEmpty() || keywords.any { body.contains(it) }
        val matchNum = numbers.isEmpty() || numbers.any { sender == it || sender.endsWith(it) }
        val matched = matchKw && matchNum
        return if (cfg.filterMode == "only") !matched else matched
    }

    private fun split(s: String): List<String> =
        s.split(',', '，', '、').map { it.trim() }.filter { it.isNotEmpty() }
}
