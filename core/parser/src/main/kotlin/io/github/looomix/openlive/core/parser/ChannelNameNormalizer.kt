package io.github.looomix.openlive.core.parser

/**
 * 频道名归一化：把各种写法收敛成稳定 ID，供跨订阅合并、EPG / 台标匹配使用。
 *
 * 示例：
 * - `CCTV1`、`CCTV-1`、`CCTV-1 综合`、`央视一套` → `cctv-1`
 * - `CCTV-5+`、`ＣＣＴＶ－５＋` → `cctv-5+`
 * - `湖南卫视` → `湖南卫视`
 */
object ChannelNameNormalizer {

    // 数字 / 加号后紧跟 ASCII 字母或数字（如 CCTV-4K、CCTV-8K）不视为 CCTV-N，避免与 CCTV-4 / CCTV-8 撞 ID
    private val cctvRegex = Regex("^CCTV-?(\\d+)(\\+)?(?![A-Za-z0-9+])(.*)$", RegexOption.IGNORE_CASE)
    private val idNoise = Regex("[\\s\\-_·•｜|]+")

    private val cctvAliases: Map<String, String> = buildMap {
        val numerals = listOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二", "十三", "十四", "十五", "十六", "十七")
        numerals.forEachIndexed { index, cn ->
            put("央视${cn}套", "cctv-${index + 1}")
            put("中央电视台${cn}套", "cctv-${index + 1}")
        }
    }

    /** 展示名：只做空白折叠，保留原始大小写与写法。 */
    fun displayName(raw: String): String = raw.replace(Regex("\\s+"), " ").trim()

    /** 稳定 ID（小写，无空格）：用于去重、合并、匹配。 */
    fun channelId(raw: String): String {
        val cleaned = toHalfWidth(raw).trim().replace(Regex("\\s+"), "")
        if (cleaned.isEmpty()) return ""

        cctvAliases[cleaned]?.let { return it }

        val unified = cleaned
            .replace("中央电视台", "CCTV")
            .replace("央视", "CCTV")

        cctvRegex.matchEntire(unified)?.let { match ->
            val number = match.groupValues[1]
            val plus = match.groupValues[2]
            return "cctv-$number$plus"
        }

        return unified.lowercase().replace(idNoise, "")
    }

    /**
     * EPG 按频道名匹配时使用的候选键：第 1 个是精确归一化 ID，之后是去掉常见后缀的退化键。
     *
     * 例：`松原新闻综合` → [`松原新闻综合`, `松原`, `松原新闻`]，可匹配 EPG 里的 `松原综合` / `松原`；
     * `湖南卫视` 没有可剥离后缀 → 只返回精确键。
     * 退化键只做“唯一命中”匹配，避免把不同频道错配到同一份节目单。
     */
    fun matchKeys(raw: String): List<String> {
        val base = channelId(raw)
        if (base.isEmpty()) return emptyList()
        val keys = LinkedHashSet<String>()
        keys += base
        for (suffix in MATCH_SUFFIXES) {
            if (base.length > suffix.length + 1 && base.endsWith(suffix, ignoreCase = true)) {
                val stripped = base.dropLast(suffix.length)
                if (stripped.length >= 2) keys += stripped
            }
        }
        return keys.toList()
    }

    private val MATCH_SUFFIXES = listOf("新闻综合", "综合频道", "综合", "新闻", "高清", "超清", "频道", "hd")

    /** 全角字符转半角（含全角空格）。 */
    fun toHalfWidth(input: String): String = buildString(input.length) {
        for (c in input) {
            when {
                c == '\u3000' -> append(' ')
                c in '\uFF01'..'\uFF5E' -> append((c.code - 0xFEE0).toChar())
                else -> append(c)
            }
        }
    }
}