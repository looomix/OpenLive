package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.StreamProtocol
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamProtocolDetectorTest {

    @Test
    fun detectsProtocolsFromUrl() {
        assertEquals(StreamProtocol.HLS, StreamProtocolDetector.detect("http://example.com/live/cctv1.m3u8?token=abc"))
        assertEquals(StreamProtocol.HLS, StreamProtocolDetector.detect("https://example.com/LIVE/CCTV1.M3U8"))
        assertEquals(StreamProtocol.FLV, StreamProtocolDetector.detect("http://example.com/live.flv"))
        assertEquals(StreamProtocol.MPEG_TS, StreamProtocolDetector.detect("http://example.com/live/x.ts"))
        assertEquals(StreamProtocol.RTSP, StreamProtocolDetector.detect("rtsp://example.com/live"))
        assertEquals(StreamProtocol.RTP, StreamProtocolDetector.detect("rtp://239.1.1.1:5000"))
        assertEquals(StreamProtocol.UDP, StreamProtocolDetector.detect("udp://239.1.1.1:5000"))
        assertEquals(StreamProtocol.AUTO, StreamProtocolDetector.detect("http://example.com/stream?id=1"))
    }
}