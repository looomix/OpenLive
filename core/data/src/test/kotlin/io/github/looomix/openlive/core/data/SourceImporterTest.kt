package io.github.looomix.openlive.core.data

import io.github.looomix.openlive.core.model.SourceKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceImporterTest {

    private val now = 1_800_000_000_000L // 固定时钟，避免依赖当前时间
    private val fetcher = FakeFetcher()
    private val subscriptions = FakeSubscriptions()
    private val channels = FakeChannels()
    private val epg = FakeEpg()
    private val importer = SourceImporter(fetcher, subscriptions, channels, epg, clock = { now })

    private fun format(utcMillis: Long): String {
        val fmt = java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        return fmt.format(java.util.Date(utcMillis)) + " +0000"
    }

    @Test
    fun importsAutoDetectedM3uWithEpgAndKeepsAutoKind() = runTest {
        val m3u = "#EXTM3U\n" +
            "#EXTINF:-1 tvg-id=\"c1\" group-title=\"G\",CCTV-1 综合\n" +
            "http://example.com/a.m3u8\n" +
            "#EXTINF:-1 group-title=\"G\",CCTV-1 综合\n" +
            "http://example.com/b.m3u8\n" +
            "#EXTINF:-1 group-title=\"G\",湖南卫视\n" +
            "http://example.com/h.m3u8\n"
        fetcher.responses["http://example.com/list.m3u"] = FetchResult.Success(m3u, etag = "\"v1\"", lastModified = "lm")
        val epgXml = "<tv>" +
            "<programme start=\"${format(now - 60_000)}\" stop=\"${format(now + 3_600_000)}\" channel=\"c1\"><title>A</title></programme>" +
            "<programme start=\"${format(now - 48 * 3_600_000L)}\" stop=\"${format(now - 47 * 3_600_000L)}\" channel=\"c1\"><title>Old</title></programme>" +
            "<programme start=\"${format(now + 100 * 3_600_000L)}\" stop=\"${format(now + 101 * 3_600_000L)}\" channel=\"c1\"><title>Far</title></programme>" +
            "</tv>"
        fetcher.responses["http://example.com/epg.xml"] = FetchResult.Success(epgXml, etag = null, lastModified = null)

        val outcome = importer.importNew(subscription(epgUrl = "http://example.com/epg.xml"))

        assertTrue(outcome is ImportOutcome.Success)
        outcome as ImportOutcome.Success
        assertEquals(2, outcome.channelCount)
        assertEquals(3, outcome.streamCount)
        assertTrue(outcome.epg is EpgUpdate.Updated)
        assertEquals(2, channels.imported.getValue("src-1").size)

        val saved = subscriptions.saved.getValue("src-1")
        assertEquals(SourceKind.AUTO, saved.kind) // AUTO 不被识别结果覆盖
        assertEquals("\"v1\"", saved.etag)
        assertEquals("lm", saved.lastModified)
        assertEquals(now, saved.lastImportedAtMillis)

        // EPG 只保留 [-24h, +72h] 窗口内的节目，且只替换对应频道
        val kept = epg.windows.getValue("c1")
        assertEquals(listOf("A"), kept.map { it.title })
        assertEquals(now - 24 * 3_600_000L, epg.prunedBefore)
    }

    @Test
    fun refreshSendsConditionalHeadersAndHandlesNotModified() = runTest {
        fetcher.responses["http://example.com/list.txt"] = FetchResult.NotModified
        val sub = subscription(
            url = "http://example.com/list.txt",
            kind = SourceKind.TXT,
            etag = "\"e\"",
            lastModified = "Mon",
        )

        val outcome = importer.refresh(sub)

        assertEquals(ImportOutcome.NotModified, outcome)
        val request = fetcher.requests.single()
        assertEquals("\"e\"", request.etag)
        assertEquals("Mon", request.lastModified)
        assertTrue(subscriptions.saved.isEmpty())
    }

    @Test
    fun importNewDoesNotSendConditionalHeaders() = runTest {
        fetcher.responses["http://example.com/list.txt"] = FetchResult.Failed(FetchFailure.Http(404))
        val sub = subscription(url = "http://example.com/list.txt", kind = SourceKind.TXT, etag = "x", lastModified = "y")

        val outcome = importer.importNew(sub)

        assertTrue(outcome is ImportOutcome.Failed)
        assertNull(fetcher.requests.single().etag)
        assertNull(fetcher.requests.single().lastModified)
    }

    @Test
    fun failsWhenPlaylistHasNoChannelsOrFetchFails() = runTest {
        fetcher.responses["http://example.com/empty.txt"] = FetchResult.Success("乱码一行", etag = null, lastModified = null)
        val empty = importer.importNew(subscription(id = "a", url = "http://example.com/empty.txt", kind = SourceKind.TXT))
        assertTrue(empty is ImportOutcome.Failed)
        assertTrue(subscriptions.saved.isEmpty())
        assertFalse(channels.imported.containsKey("a"))

        fetcher.responses["http://example.com/bad.m3u"] = FetchResult.Failed(FetchFailure.Http(500))
        val failed = importer.importNew(subscription(id = "b", url = "http://example.com/bad.m3u"))
        assertEquals(ImportOutcome.Failed(ImportFailure.Fetch(FetchFailure.Http(500))), failed)
    }

    @Test
    fun importsXmltvSubscriptionAsEpgOnly() = runTest {
        val epgXml = "<tv>" +
            "<channel id=\"c1\"><display-name>湖南卫视</display-name></channel>" +
            "<programme start=\"${format(now - 60_000)}\" stop=\"${format(now + 3_600_000)}\" channel=\"c1\"><title>News</title></programme>" +
            "</tv>"
        fetcher.responses["http://example.com/epg.xml"] = FetchResult.Success(epgXml, etag = null, lastModified = null)

        val outcome = importer.importNew(
            subscription(id = "epg", url = "http://example.com/epg.xml", kind = SourceKind.XMLTV_EPG),
        )

        assertTrue(outcome is ImportOutcome.Success)
        outcome as ImportOutcome.Success
        assertEquals(0, outcome.channelCount)
        assertTrue(outcome.epg is EpgUpdate.Updated)
        assertNotNull(epg.windows["c1"])
        assertEquals(listOf("News"), epg.windows.getValue("c1").map { it.title })
        assertEquals(1, epg.channels.size)
        assertEquals("c1", epg.channels[0].id)
        assertEquals(listOf("湖南卫视"), epg.channels[0].names)
        assertTrue(subscriptions.saved.containsKey("epg"))
    }

    @Test
    fun xmltvWithNoProgramsInWindowFailsWithoutReplacingExistingChannelIndex() = runTest {
        epg.replaceChannels(
            listOf(io.github.looomix.openlive.core.model.EpgChannel(id = "old", names = listOf("CCTV1"))),
        )
        // 只有一个远超窗口的节目：解析成功但窗口内 0 条，应返回 EmptyEpg，且不动已有别名索引
        val farXml = "<tv><channel id=\"new\"><display-name>CCTV1</display-name></channel>" +
            "<programme start=\"${format(now + 100 * 3_600_000L)}\" stop=\"${format(now + 101 * 3_600_000L)}\" channel=\"new\"><title>Far</title></programme></tv>"
        fetcher.responses["http://example.com/far.xml"] = FetchResult.Success(farXml, etag = null, lastModified = null)

        val outcome = importer.importNew(
            subscription(id = "far", url = "http://example.com/far.xml", kind = SourceKind.XMLTV_EPG),
        )

        assertEquals(ImportOutcome.Failed(ImportFailure.EmptyEpg), outcome)
        assertEquals(listOf("old"), epg.channels.map { it.id })
        assertTrue(epg.windows.isEmpty())
    }

    @Test
    fun brokenXmltvKeepsExistingChannelsAndFails() = runTest {
        fetcher.responses["http://example.com/broken.xml"] = FetchResult.Success("<tv><programme", etag = null, lastModified = null)

        val outcome = importer.importNew(
            subscription(id = "broken", url = "http://example.com/broken.xml", kind = SourceKind.XMLTV_EPG),
        )

        assertEquals(ImportOutcome.Failed(ImportFailure.EmptyEpg), outcome)
        assertTrue(epg.channels.isEmpty())
        assertTrue(epg.windows.isEmpty())
    }
}