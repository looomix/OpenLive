package io.github.looomix.openlive.core.data

import io.github.looomix.openlive.core.model.Channel
import io.github.looomix.openlive.core.model.EpgProgram
import io.github.looomix.openlive.core.model.SourceKind
import io.github.looomix.openlive.core.model.SourceSubscription
import io.github.looomix.openlive.core.model.Stream
import io.github.looomix.openlive.core.model.StreamProtocol

// ---------- Entity -> Model ----------

internal fun ChannelWithStreams.toModel(): Channel = Channel(
    id = channel.id,
    name = channel.name,
    group = channel.groupName,
    logoUrl = channel.logoUrl,
    epgId = channel.epgId,
    streams = streams
        .sortedWith(
            compareBy<StreamEntity>(
                { it.sourceId },
                { it.id.substringAfterLast('#').toIntOrNull() ?: Int.MAX_VALUE },
            ),
        )
        .map { it.toModel() },
    favorite = channel.favorite,
    order = channel.sortIndex,
)

internal fun StreamEntity.toModel(): Stream = Stream(
    id = id,
    url = url,
    label = label,
    protocol = runCatching { StreamProtocol.valueOf(protocol) }.getOrDefault(StreamProtocol.AUTO),
    userAgent = userAgent,
    headers = headers,
)

internal fun EpgProgramEntity.toModel(): EpgProgram = EpgProgram(
    channelEpgId = channelEpgId,
    title = title,
    startUtcMillis = startUtcMillis,
    endUtcMillis = endUtcMillis,
    description = description,
)

// ---------- Model -> Entity ----------

internal fun Channel.toEntity(): ChannelEntity = ChannelEntity(
    id = id,
    name = name,
    groupName = group,
    logoUrl = logoUrl,
    epgId = epgId,
    favorite = favorite,
    sortIndex = order,
)

/** 线路 ID 带源前缀，保证多个订阅里同一频道的线路互不覆盖。 */
internal fun Stream.toEntity(channelId: String, sourceId: String, index: Int): StreamEntity = StreamEntity(
    id = "$sourceId|$channelId#${index + 1}",
    channelId = channelId,
    sourceId = sourceId,
    url = url,
    label = label,
    protocol = protocol.name,
    userAgent = userAgent,
    headers = headers,
)

internal fun EpgProgram.toEntity(): EpgProgramEntity = EpgProgramEntity(
    channelEpgId = channelEpgId,
    startUtcMillis = startUtcMillis,
    endUtcMillis = endUtcMillis,
    title = title,
    description = description,
)

internal fun SubscriptionEntity.toModel(): SourceSubscription = SourceSubscription(
    id = id,
    name = name,
    url = url,
    kind = runCatching { SourceKind.valueOf(kind) }.getOrDefault(SourceKind.AUTO),
    enabled = enabled,
    epgUrl = epgUrl,
    userAgent = userAgent,
    etag = etag,
    lastModified = lastModified,
    updatedAtMillis = updatedAtMillis,
    lastImportedAtMillis = lastImportedAtMillis,
)

internal fun SourceSubscription.toEntity(): SubscriptionEntity = SubscriptionEntity(
    id = id,
    name = name,
    url = url,
    kind = kind.name,
    enabled = enabled,
    epgUrl = epgUrl,
    userAgent = userAgent,
    etag = etag,
    lastModified = lastModified,
    updatedAtMillis = updatedAtMillis,
    lastImportedAtMillis = lastImportedAtMillis,
)