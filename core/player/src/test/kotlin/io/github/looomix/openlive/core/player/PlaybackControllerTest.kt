package io.github.looomix.openlive.core.player

import io.github.looomix.openlive.core.model.Channel
import io.github.looomix.openlive.core.model.Stream
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackControllerTest {

    private class FakeLivePlayer : LivePlayer {
        private val _status = MutableStateFlow<PlaybackStatus>(PlaybackStatus.Idle)
        override val status: StateFlow<PlaybackStatus> = _status
        val played = mutableListOf<String>()
        var stops = 0

        /** 每次 play 后同步产生的状态；Buffering 表示"卡住不出首帧"。 */
        var behavior: (Stream) -> PlaybackStatus = { PlaybackStatus.Playing }

        override fun play(stream: Stream) {
            played += stream.id
            _status.value = PlaybackStatus.Buffering
            val next = behavior(stream)
            if (next != PlaybackStatus.Buffering) _status.value = next
        }

        fun emit(status: PlaybackStatus) {
            _status.value = status
        }

        override fun stop() {
            stops++
            _status.value = PlaybackStatus.Idle
        }

        override fun release() {
            _status.value = PlaybackStatus.Idle
        }
    }

    private fun channel(vararg ids: String) = Channel(
        id = "test-channel",
        name = "测试频道",
        streams = ids.mapIndexed { index, id ->
            Stream(id = id, url = "http://example.com/$id.m3u8", label = "线路 ${index + 1}")
        },
    )

    /** 推进虚拟时间：先执行当前任务（启动协程），再跨过首帧超时（1s），最后执行到期任务。 */
    private fun TestScope.settle() {
        runCurrent()
        advanceTimeBy(5_000)
        runCurrent()
    }

    @Test
    fun fallsBackToNextStreamWhenFirstFails() = runTest {
        val player = FakeLivePlayer()
        player.behavior = { stream ->
            if (stream.id == "s1") {
                PlaybackStatus.Failed(PlaybackFailure.PlayerError("ERROR_CODE_IO_BAD_HTTP_STATUS"))
            } else {
                PlaybackStatus.Playing
            }
        }
        val controller = PlaybackController(player, backgroundScope, firstFrameTimeoutMs = 1_000)

        controller.playChannel(channel("s1", "s2"))
        settle()

        assertEquals(listOf("s1", "s2"), player.played)
        assertEquals(PlaybackStatus.Playing, controller.status.value)
        assertEquals("s2", controller.currentStream.value?.id)
        // 失败线路被显式停止，避免后台继续缓冲/出声
        assertTrue(player.stops >= 1)
    }

    @Test
    fun reportsFailureWhenAllStreamsFailAndStopsPlayer() = runTest {
        val player = FakeLivePlayer()
        player.behavior = { stream ->
            PlaybackStatus.Failed(PlaybackFailure.Unknown("boom-${stream.id}"))
        }
        val controller = PlaybackController(player, backgroundScope, firstFrameTimeoutMs = 1_000)

        controller.playChannel(channel("s1", "s2"))
        settle()

        assertEquals(listOf("s1", "s2"), player.played)
        val status = controller.status.value
        assertTrue(status is PlaybackStatus.Failed)
        assertEquals(
            PlaybackFailure.AllStreamsFailed(PlaybackFailure.Unknown("boom-s2")),
            (status as PlaybackStatus.Failed).failure,
        )
        assertNull(controller.currentStream.value)
        assertNull(controller.attempt.value)
        assertEquals(2, player.stops)
    }

    @Test
    fun timesOutStalledStreamAndStopsItBeforeMovingOn() = runTest {
        val player = FakeLivePlayer()
        player.behavior = { stream ->
            if (stream.id == "s1") PlaybackStatus.Buffering else PlaybackStatus.Playing
        }
        val controller = PlaybackController(player, backgroundScope, firstFrameTimeoutMs = 1_000)

        controller.playChannel(channel("s1", "s2"))
        settle()

        assertEquals(listOf("s1", "s2"), player.played)
        assertEquals(PlaybackStatus.Playing, controller.status.value)
        assertTrue(player.stops >= 1)
    }

    @Test
    fun triesPreferredStreamFirstThenFallsBackInOriginalOrder() = runTest {
        val player = FakeLivePlayer()
        // 首选 s3 与 s1 都失败，应回退到 s2 —— 尝试顺序为 s3 → s1 → s2
        player.behavior = { stream ->
            if (stream.id == "s2") {
                PlaybackStatus.Playing
            } else {
                PlaybackStatus.Failed(PlaybackFailure.Unknown("boom-${stream.id}"))
            }
        }
        val controller = PlaybackController(player, backgroundScope, firstFrameTimeoutMs = 1_000)

        controller.playChannel(channel("s1", "s2", "s3"), preferredStreamId = "s3")
        settle()

        assertEquals(listOf("s3", "s1", "s2"), player.played)
        assertEquals(PlaybackStatus.Playing, controller.status.value)
        assertEquals("s2", controller.currentStream.value?.id)
    }

    @Test
    fun reconnectsSameStreamOnceBeforeSwitching() = runTest {
        val player = FakeLivePlayer()
        val controller = PlaybackController(
            player,
            backgroundScope,
            firstFrameTimeoutMs = 1_000,
            reconnectDelayMs = 1_000,
        )

        controller.playChannel(channel("s1", "s2"))
        runCurrent() // s1 首帧成功，进入 Playing
        assertEquals(listOf("s1"), player.played)

        // 播放中失败：应原地重试 s1 一次
        player.emit(PlaybackStatus.Failed(PlaybackFailure.PlayerError("ERROR_CODE_IO_UNSPECIFIED")))
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf("s1", "s1"), player.played)

        // 再次失败：不再重试 s1，切换 s2
        player.emit(PlaybackStatus.Failed(PlaybackFailure.PlayerError("ERROR_CODE_IO_UNSPECIFIED")))
        runCurrent()
        assertEquals(listOf("s1", "s1", "s2"), player.played)
        assertEquals(PlaybackStatus.Playing, controller.status.value)
    }

    @Test
    fun channelWithoutStreamsFailsImmediately() = runTest {
        val player = FakeLivePlayer()
        val controller = PlaybackController(player, backgroundScope, firstFrameTimeoutMs = 1_000)

        controller.playChannel(channel())
        settle()

        assertTrue(player.played.isEmpty())
        assertEquals(
            PlaybackStatus.Failed(PlaybackFailure.NoStreams),
            controller.status.value,
        )
    }

    @Test
    fun pauseFreezesFirstFrameTimeoutAndResumesAfterBackToForeground() = runTest {
        val player = FakeLivePlayer()
        player.behavior = { stream ->
            if (stream.id == "s1") PlaybackStatus.Buffering else PlaybackStatus.Playing
        }
        val controller = PlaybackController(player, backgroundScope, firstFrameTimeoutMs = 1_000)

        controller.playChannel(channel("s1", "s2"))
        runCurrent()
        controller.pause()

        // 暂停期间即使远超首帧超时，也不应判超时或切到 s2
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf("s1"), player.played)
        assertEquals(PlaybackStatus.Buffering, controller.status.value)

        controller.resume()
        advanceTimeBy(1_500)
        runCurrent()
        assertEquals(listOf("s1", "s2"), player.played)
        assertEquals(PlaybackStatus.Playing, controller.status.value)
    }

    @Test
    fun stopCancelsRunningAttemptAndResetsState() = runTest {
        val player = FakeLivePlayer()
        player.behavior = { PlaybackStatus.Buffering }
        val controller = PlaybackController(player, backgroundScope, firstFrameTimeoutMs = 5_000)

        controller.playChannel(channel("s1", "s2"))
        runCurrent() // 协程已启动，正在等 s1 的首帧
        controller.stop() // 在首帧超时之前停止
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(listOf("s1"), player.played)
        assertEquals(PlaybackStatus.Idle, controller.status.value)
        assertNull(controller.attempt.value)
    }
}