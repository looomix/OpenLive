package io.github.looomix.openlive.core.data

import io.github.looomix.openlive.core.model.SourceKind
import io.github.looomix.openlive.core.model.SourceSubscription
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetSeederTest {

    private class FakeFlag : PresetFlag {
        val ids = mutableSetOf<String>()
        var markCalls = 0
        override fun seededIds(): Set<String> = ids.toSet()
        override fun markSeeded(id: String) {
            ids += id
            markCalls++
        }
    }

    private val now = 1_800_000_000_000L
    private val fetcher = FakeFetcher()
    private val subscriptions = FakeSubscriptions()
    private val channels = FakeChannels()
    private val epg = FakeEpg()
    private val importer = SourceImporter(fetcher, subscriptions, channels, epg, clock = { now })

    private fun preset(id: String, url: String, kind: SourceKind) = SourceSubscription(
        id = id,
        name = "preset-$id",
        url = url,
        kind = kind,
    )

    @Test
    fun seedsAllPresetsOnceAndSkipsAfterwards() = runTest {
        val flag = FakeFlag()
        val seeder = PresetSeeder(subscriptions, importer, flag)
        val m3u = "#EXTM3U\n#EXTINF:-1 group-title=\"央视\",CCTV-1 综合\nhttp://example.com/a.m3u8\n"
        fetcher.responses[PresetSources.CN_PLAYLIST_URL] = FetchResult.Success(m3u, etag = "\"v1\"", lastModified = null)
        fetcher.responses[PresetSources.CN_EPG_URL] = FetchResult.Success(
            "<tv><channel id=\"c1\"><display-name>CCTV-1</display-name></channel>" +
                "<programme start=\"${format(now - 60_000)}\" stop=\"${format(now + 3_600_000)}\" channel=\"c1\"><title>A</title></programme></tv>",
            etag = null,
            lastModified = null,
        )
        val states = mutableListOf<PresetStatus>()

        val result = seeder.seedIfNeeded { states += it }

        assertEquals(PresetStatus.Finished(imported = 2, failed = 0), result)
        assertEquals(setOf(PresetSources.CN_PLAYLIST_ID, PresetSources.CN_EPG_ID), flag.ids)
        assertEquals(setOf("preset-cn-playlist", "preset-cn-epg"), subscriptions.saved.keys)
        assertEquals(1, channels.imported.getValue("preset-cn-playlist").size)
        assertEquals(listOf("c1"), epg.channels.map { it.id })
        assertTrue(states.any { it is PresetStatus.Seeding })

        // 第二次启动不再重复导入
        val requestCount = fetcher.requests.size
        assertNull(seeder.seedIfNeeded())
        assertEquals(requestCount, fetcher.requests.size)
        assertEquals(2, flag.markCalls)
    }

    @Test
    fun retriesOnlyPreviouslyFailedPresetOnNextLaunch() = runTest {
        val flag = FakeFlag()
        val presets = listOf(
            preset("a", "http://example.com/a.m3u", SourceKind.AUTO),
            preset("b", "http://example.com/b.xml", SourceKind.XMLTV_EPG),
        )
        val seeder = PresetSeeder(subscriptions, importer, flag, presets)

        val first = seeder.seedIfNeeded()
        assertEquals(PresetStatus.Finished(imported = 0, failed = 2), first)
        assertTrue(flag.ids.isEmpty())
        assertEquals(setOf("a", "b"), subscriptions.saved.keys) // 失败也在源管理里可见，可手动刷新

        // 下次冷启动：a 恢复成功、b 仍失败 → 只给 a 落标记
        fetcher.responses["http://example.com/a.m3u"] =
            FetchResult.Success("#EXTINF:-1,测试频道\nhttp://example.com/c.m3u8\n", etag = null, lastModified = null)
        fetcher.responses["http://example.com/b.xml"] = FetchResult.Failed(FetchFailure.Http(500))
        val second = seeder.seedIfNeeded()

        assertEquals(PresetStatus.Finished(imported = 1, failed = 1), second)
        assertEquals(setOf("a"), flag.ids)

        // 第三次启动只重试失败的 b，不再重复请求已成功的 a
        val before = fetcher.requests.size
        val third = seeder.seedIfNeeded()
        assertEquals(PresetStatus.Finished(imported = 0, failed = 1), third)
        assertEquals(before + 1, fetcher.requests.size)
        assertEquals("http://example.com/b.xml", fetcher.requests.last().url)
    }

    private fun format(utcMillis: Long): String {
        val fmt = java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        return fmt.format(java.util.Date(utcMillis)) + " +0000"
    }
}