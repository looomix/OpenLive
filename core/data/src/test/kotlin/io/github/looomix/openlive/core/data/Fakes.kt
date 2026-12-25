package io.github.looomix.openlive.core.data

import io.github.looomix.openlive.core.model.Channel
import io.github.looomix.openlive.core.model.EpgChannel
import io.github.looomix.openlive.core.model.EpgProgram
import io.github.looomix.openlive.core.model.SourceKind
import io.github.looomix.openlive.core.model.SourceSubscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal class FakeFetcher : SourceFetcher {
    val requests = mutableListOf<FetchRequest>()
    val responses = mutableMapOf<String, FetchResult>()

    override suspend fun fetch(request: FetchRequest): FetchResult {
        requests += request
        return responses[request.url] ?: FetchResult.Failed(FetchFailure.Unexpected("no response for ${request.url}"))
    }
}

internal class FakeSubscriptions : SubscriptionRepository {
    val saved = mutableMapOf<String, SourceSubscription>()
    override val subscriptions: Flow<List<SourceSubscription>> = flowOf(emptyList())

    override suspend fun upsert(subscription: SourceSubscription) {
        saved[subscription.id] = subscription
    }

    override suspend fun delete(id: String) {
        saved.remove(id)
    }
}

internal class FakeChannels : ChannelRepository {
    val imported = mutableMapOf<String, List<Channel>>()
    val removed = mutableListOf<String>()
    override val channels: Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun importFromSource(sourceId: String, channels: List<Channel>) {
        imported[sourceId] = channels
    }

    override suspend fun removeSource(sourceId: String) {
        removed += sourceId
    }

    override suspend fun setFavorite(channelId: String, favorite: Boolean) = Unit

    override suspend fun sourceCounts(sourceId: String): Pair<Int, Int> {
        val list = imported[sourceId].orEmpty()
        return list.size to list.sumOf { it.streams.size }
    }
}

internal class FakeEpg : EpgRepository {
    val windows = mutableMapOf<String, List<EpgProgram>>()
    val channels = mutableListOf<EpgChannel>()
    var prunedBefore = -1L

    override suspend fun programsFrom(channelEpgId: String, fromUtcMillis: Long): List<EpgProgram> = emptyList()

    override suspend fun replaceChannelWindow(
        channelEpgId: String,
        fromUtcMillis: Long,
        programs: List<EpgProgram>,
    ) {
        windows[channelEpgId] = programs
    }

    override suspend fun pruneBefore(beforeUtcMillis: Long) {
        prunedBefore = beforeUtcMillis
    }

    override suspend fun replaceChannels(channels: List<EpgChannel>) {
        this.channels.clear()
        this.channels += channels
    }

    override suspend fun resolveChannelEpgIds(channelName: String): List<String> = emptyList()
}

internal fun subscription(
    id: String = "src-1",
    url: String = "http://example.com/list.m3u",
    kind: SourceKind = SourceKind.AUTO,
    epgUrl: String? = null,
    etag: String? = null,
    lastModified: String? = null,
) = SourceSubscription(
    id = id,
    name = "test",
    url = url,
    kind = kind,
    epgUrl = epgUrl,
    etag = etag,
    lastModified = lastModified,
)