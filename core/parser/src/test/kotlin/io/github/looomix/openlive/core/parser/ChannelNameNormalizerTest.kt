package io.github.looomix.openlive.core.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelNameNormalizerTest {

    @Test
    fun normalizesCctvVariantsToStableIds() {
        assertEquals("cctv-1", ChannelNameNormalizer.channelId("CCTV1"))
        assertEquals("cctv-1", ChannelNameNormalizer.channelId("cctv-1 综合"))
        assertEquals("cctv-1", ChannelNameNormalizer.channelId("CCTV-1 综合"))
        assertEquals("cctv-1", ChannelNameNormalizer.channelId("央视一套"))
        assertEquals("cctv-5+", ChannelNameNormalizer.channelId("CCTV-5+ 体育赛事"))
        assertEquals("cctv-5+", ChannelNameNormalizer.channelId("ＣＣＴＶ－５＋"))
        assertEquals("cctv-13", ChannelNameNormalizer.channelId(" 央视十三套 "))
    }

    @Test
    fun keepsOtherChannelNamesAsIdWithoutSpacesOrPunctuation() {
        assertEquals("湖南卫视", ChannelNameNormalizer.channelId("湖南卫视"))
        assertEquals("湖南卫视", ChannelNameNormalizer.channelId(" 湖南 卫视 "))
        assertEquals("", ChannelNameNormalizer.channelId("   "))
    }

    @Test
    fun keepsSuffixedCctvVariantsSeparateFromNumberedChannels() {
        // CCTV-4K / CCTV-8K 不应被折叠成 cctv-4 / cctv-8
        assertEquals("cctv4k", ChannelNameNormalizer.channelId("CCTV-4K"))
        assertEquals("cctv8k", ChannelNameNormalizer.channelId("CCTV-8K"))
        assertEquals("cctv-4", ChannelNameNormalizer.channelId("CCTV-4 中文国际"))
    }

    @Test
    fun displayNameOnlyCollapsesWhitespace() {
        assertEquals("CCTV-1 综合", ChannelNameNormalizer.displayName("  CCTV-1   综合 "))
    }

    @Test
    fun matchKeysKeepsExactKeyFirstThenStrippedSuffixVariants() {
        assertEquals(
            listOf("松原新闻综合", "松原", "松原新闻"),
            ChannelNameNormalizer.matchKeys("松原新闻综合"),
        )
        assertEquals(
            listOf("吉林市新闻综合", "吉林市", "吉林市新闻"),
            ChannelNameNormalizer.matchKeys("吉林市新闻综合"),
        )
        assertEquals(listOf("湖南卫视"), ChannelNameNormalizer.matchKeys("湖南卫视"))
        assertEquals(listOf("cctv-1"), ChannelNameNormalizer.matchKeys("CCTV-1 综合"))
        assertEquals(emptyList<String>(), ChannelNameNormalizer.matchKeys("  "))
    }
}