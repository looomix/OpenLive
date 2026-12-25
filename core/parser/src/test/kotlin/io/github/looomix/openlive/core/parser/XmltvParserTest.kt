package io.github.looomix.openlive.core.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class XmltvParserTest {

    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv generator-info-name="openlive-test">
          <channel id="cctv1"><display-name>CCTV-1</display-name></channel>
          <programme start="20261224120000 +0800" stop="20261224130000 +0800" channel="cctv1">
            <title lang="zh">新闻联播</title>
            <desc>测试节目</desc>
            <category>新闻</category>
          </programme>
          <programme start="20261224130000 +0800" stop="20261224140000 +0800" channel="cctv1">
            <title>焦点访谈</title>
          </programme>
          <programme start="bad" stop="20261224150000 +0800" channel="cctv1">
            <title>无效</title>
          </programme>
        </tv>
    """.trimIndent()

    @Test
    fun parsesProgrammesAndSkipsInvalidEntries() {
        val programs = XmltvParser.parse(xml)

        assertEquals(2, programs.size)

        val first = programs[0]
        assertEquals("cctv1", first.channelEpgId)
        assertEquals("新闻联播", first.title)
        assertEquals("测试节目", first.description)
        assertEquals(listOf("新闻"), first.category)
        assertEquals("20261224120000 +0800".let(::expectedMillis), first.startUtcMillis)
        assertEquals("20261224130000 +0800".let(::expectedMillis), first.endUtcMillis)
        assertTrue(first.isCurrent(first.startUtcMillis + 1))

        assertEquals("焦点访谈", programs[1].title)
        assertNull(programs[1].description)
    }

    @Test
    fun parsesTimeWithAndWithoutOffset() {
        val withOffset = XmltvParser.parseTime("20261224120000 +0800")
        assertEquals(expectedMillis("20261224120000 +0800"), withOffset)

        // 无时区时按 UTC 处理
        assertEquals(expectedMillisUtc("20261224120000"), XmltvParser.parseTime("20261224120000"))

        // 时区紧贴时间（无空格）也能解析
        assertEquals(withOffset, XmltvParser.parseTime("20261224120000+0800"))

        assertNull(XmltvParser.parseTime("not-a-time"))
    }

    @Test
    fun parsesXmltvWithStandardDoctypeAndIgnoresExternalDtd() {
        val withDoctype = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE tv SYSTEM "xmltv.dtd">
            <tv>
              <channel id="1"><display-name>CCTV1</display-name></channel>
              <programme start="20261224120000 +0800" stop="20261224130000 +0800" channel="1">
                <title>新闻</title>
              </programme>
            </tv>
        """.trimIndent()

        val doc = XmltvParser.parseDocument(withDoctype)

        assertEquals(1, doc.channels.size)
        assertEquals("CCTV1", doc.channels.single().names.single())
        assertEquals("新闻", doc.programs.single().title)
    }

    @Test
    fun parsesChannelsWithDisplayNamesForNameMatching() {
        val doc = XmltvParser.parseDocument(xml)

        assertEquals(1, doc.channels.size)
        assertEquals("cctv1", doc.channels[0].id)
        assertEquals(listOf("CCTV-1"), doc.channels[0].names)
        assertEquals(2, doc.programs.size)
    }

    @Test
    fun parsesChannelsWithoutProgrammesAndIgnoresProgrammeWithoutTitle() {
        val doc = XmltvParser.parseDocument(
            """
            <tv>
              <channel id="a"><display-name>湖南卫视</display-name><display-name>湖南卫视HD</display-name></channel>
              <channel id="b"><display-name>浙江卫视</display-name></channel>
              <programme start="20261224120000 +0800" stop="20261224130000 +0800" channel="a"></programme>
            </tv>
            """.trimIndent(),
        )

        assertEquals(listOf("a", "b"), doc.channels.map { it.id })
        assertEquals(listOf("湖南卫视", "湖南卫视HD"), doc.channels[0].names)
        assertTrue(doc.programs.isEmpty())
    }

    @Test
    fun filtersProgrammesByWindowDuringParsing() {
        val xml = """
            <tv>
              <channel id="c1"><display-name>CCTV-1</display-name></channel>
              <programme start="20261224060000 +0800" stop="20261224070000 +0800" channel="c1"><title>太早</title></programme>
              <programme start="20261224120000 +0800" stop="20261224130000 +0800" channel="c1"><title>命中1</title></programme>
              <programme start="20261224130000 +0800" stop="20261224140000 +0800" channel="c1"><title>命中2</title></programme>
              <programme start="20261225120000 +0800" stop="20261225130000 +0800" channel="c1"><title>太晚</title></programme>
            </tv>
        """.trimIndent()
        val from = expectedMillis("20261224110000 +0800")
        val until = expectedMillis("20261224150000 +0800")

        val doc = XmltvParser.parseDocument(xml, windowFromUtcMillis = from, windowUntilUtcMillis = until)

        assertEquals(listOf("命中1", "命中2"), doc.programs.map { it.title })
        assertEquals(listOf("c1"), doc.channels.map { it.id })
    }

    private fun expectedMillis(raw: String): Long =
        SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).parse(raw)!!.time

    private fun expectedMillisUtc(raw: String): Long =
        SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.parse(raw)!!.time
}