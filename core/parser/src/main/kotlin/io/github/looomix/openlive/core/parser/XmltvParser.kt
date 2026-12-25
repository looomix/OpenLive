package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.EpgChannel
import io.github.looomix.openlive.core.model.EpgProgram
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.SAXParserFactory

/** XMLTV 解析结果：频道（含 display-name 别名）+ 节目列表。 */
data class XmltvDocument(
    val channels: List<EpgChannel>,
    val programs: List<EpgProgram>,
)

/**
 * XMLTV 节目单解析器（`channel` 与 `programme` 节点）。
 *
 * 时间格式：`yyyyMMddHHmmss +0800`（带时区）或 `yyyyMMddHHmmss`（无时区时按 UTC 处理）。
 * 使用 SAX 流式解析（不构建整棵 DOM），这样 8~10 MB、数万条节目的全量 EPG 也能在手机上流畅导入；
 * 禁用 DOCTYPE 与外部实体，避免 XXE。为兼容 Android minSdk 21 使用 [SimpleDateFormat]。
 */
object XmltvParser {

    private val whitespace = Regex("\\s+")

    private val withOffsetFormat = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private val noOffsetFormat = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun parse(content: String): List<EpgProgram> = parseDocument(content).programs

    /**
     * @param windowFromUtcMillis 可选：只保留 [windowFromUtcMillis] 之后结束（与窗口有交集）的节目
     * @param windowUntilUtcMillis 可选：只保留 [windowUntilUtcMillis] 之前开始（与窗口有交集）的节目
     *
     * 在 SAX 结束 `programme` 节点时立即做窗口过滤，避免全量 3~4 万条节目同时驻留内存。
     */
    fun parseDocument(
        content: String,
        windowFromUtcMillis: Long? = null,
        windowUntilUtcMillis: Long? = null,
    ): XmltvDocument {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            // 标准 XMLTV 文件头部通常带 `<!DOCTYPE tv SYSTEM "xmltv.dtd">`：
            // 不能启用 disallow-doctype-decl（否则会直接拒绝合法节目单），改为禁用外部实体 + 拦截 DTD 解析来防 XXE。
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val parser = factory.newSAXParser()
        runCatching {
            parser.xmlReader.entityResolver = org.xml.sax.EntityResolver { _, _ ->
                InputSource(StringReader(""))
            }
        }
        val handler = Handler(
            windowFromUtcMillis = windowFromUtcMillis,
            windowUntilUtcMillis = windowUntilUtcMillis,
        )
        parser.parse(InputSource(StringReader(content.trimStart('\uFEFF'))), handler)
        return XmltvDocument(channels = handler.channels, programs = handler.programs)
    }

    /** 解析 XMLTV 时间；失败返回 null。 */
    @Synchronized
    fun parseTime(raw: String): Long? {
        val value = raw.trim().replace(whitespace, " ")
        if (value.length < 14) return null
        val normalized = if (value.length > 14 && value[14] != ' ') {
            value.substring(0, 14) + " " + value.substring(14)
        } else {
            value
        }
        return runCatching {
            if (normalized.length > 14) withOffsetFormat.parse(normalized)?.time
            else noOffsetFormat.parse(normalized)?.time
        }.getOrNull()
    }

    private class Handler(
        private val windowFromUtcMillis: Long?,
        private val windowUntilUtcMillis: Long?,
    ) : DefaultHandler() {
        val channels = ArrayList<EpgChannel>()
        val programs = ArrayList<EpgProgram>()

        private var channelId: String? = null
        private val channelNames = ArrayList<String>()

        private var inProgramme = false
        private var programmeChannel: String? = null
        private var programmeStart: Long? = null
        private var programmeStop: Long? = null
        private var programmeTitle: String? = null
        private var programmeDesc: String? = null
        private val programmeCategories = ArrayList<String>()

        /** 当前正在收集文本的元素名（display-name / title / desc / category），其余元素文本一律忽略。 */
        private var textTarget: String? = null
        private val textBuf = StringBuilder()

        private fun beginText(tag: String) {
            textTarget = tag
            textBuf.setLength(0)
        }

        private fun endText(tag: String): String? {
            if (textTarget != tag) return null
            val value = textBuf.toString().trim()
            textTarget = null
            textBuf.setLength(0)
            return value.takeIf { it.isNotEmpty() }
        }

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            when (qName) {
                "channel" -> {
                    channelId = attributes.getValue("id")?.trim()?.takeIf { it.isNotEmpty() }
                    channelNames.clear()
                }

                "display-name" -> if (channelId != null) beginText("display-name")

                "programme" -> {
                    inProgramme = true
                    programmeChannel = attributes.getValue("channel")?.trim()
                    programmeStart = XmltvParser.parseTime(attributes.getValue("start").orEmpty())
                    programmeStop = XmltvParser.parseTime(attributes.getValue("stop").orEmpty())
                    programmeTitle = null
                    programmeDesc = null
                    programmeCategories.clear()
                }

                "title" -> if (inProgramme) beginText("title")
                "desc" -> if (inProgramme) beginText("desc")
                "category" -> if (inProgramme) beginText("category")
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (textTarget != null) textBuf.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            when (qName) {
                "display-name" -> endText("display-name")?.let { channelNames += it }

                "channel" -> {
                    channelId?.let { id -> channels += EpgChannel(id = id, names = channelNames.distinct()) }
                    channelId = null
                    channelNames.clear()
                }

                "title" -> if (inProgramme) programmeTitle = endText("title")

                "desc" -> if (inProgramme) programmeDesc = endText("desc")

                "category" -> if (inProgramme) endText("category")?.let { programmeCategories += it }

                "programme" -> finishProgramme()
            }
        }

        private fun finishProgramme() {
            val ch = programmeChannel
            val start = programmeStart
            val stop = programmeStop
            val title = programmeTitle
            if (inProgramme && !ch.isNullOrEmpty() && start != null && stop != null && stop > start && !title.isNullOrEmpty()) {
                val overlapsWindow =
                    (windowFromUtcMillis == null || stop >= windowFromUtcMillis) &&
                        (windowUntilUtcMillis == null || start <= windowUntilUtcMillis)
                if (overlapsWindow) {
                    programs += EpgProgram(
                        channelEpgId = ch,
                        title = title,
                        startUtcMillis = start,
                        endUtcMillis = stop,
                        description = programmeDesc,
                        category = programmeCategories.toList(),
                    )
                }
            }
            inProgramme = false
            programmeChannel = null
            programmeStart = null
            programmeStop = null
            programmeTitle = null
            programmeDesc = null
            programmeCategories.clear()
            textTarget = null
            textBuf.setLength(0)
        }
    }
}