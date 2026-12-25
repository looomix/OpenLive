package io.github.looomix.openlive.core.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "channels")
data class ChannelEntity(
    @PrimaryKey val id: String,
    val name: String,
    val groupName: String,
    val logoUrl: String?,
    val epgId: String?,
    val favorite: Boolean = false,
    val sortIndex: Int = 0,
    /** 用户隐藏的频道为 true（更新订阅时保留）。 */
    val hidden: Boolean = false,
)

@Entity(
    tableName = "streams",
    foreignKeys = [
        ForeignKey(
            entity = ChannelEntity::class,
            parentColumns = ["id"],
            childColumns = ["channelId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("channelId"), Index("sourceId")],
)
data class StreamEntity(
    /** 源内唯一：`$sourceId|$channelId#$index`，多订阅合并时不会互相覆盖。 */
    @PrimaryKey val id: String,
    val channelId: String,
    /** 该线路来自哪个订阅源（SubscriptionEntity.id）。 */
    val sourceId: String = "",
    val url: String,
    val label: String,
    val protocol: String,
    val userAgent: String?,
    val headers: Map<String, String> = emptyMap(),
)

data class ChannelWithStreams(
    @Embedded val channel: ChannelEntity,
    @Relation(parentColumn = "id", entityColumn = "channelId")
    val streams: List<StreamEntity>,
)

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val kind: String,
    val enabled: Boolean,
    val epgUrl: String?,
    val userAgent: String?,
    val etag: String? = null,
    val lastModified: String? = null,
    val updatedAtMillis: Long = 0L,
    val lastImportedAtMillis: Long = 0L,
)

@Entity(tableName = "epg_programs", primaryKeys = ["channelEpgId", "startUtcMillis"])
data class EpgProgramEntity(
    val channelEpgId: String,
    val startUtcMillis: Long,
    val endUtcMillis: Long,
    val title: String,
    val description: String?,
)

/**
 * XMLTV 频道别名索引：把 XMLTV 的 display-name 归一化成 [matchKey]，用于 `tvg-id` 与 EPG 站点 id 体系不一致时按频道名匹配。
 */
@Entity(tableName = "epg_channels", primaryKeys = ["epgId", "matchKey"], indices = [Index("matchKey")])
data class EpgChannelEntity(
    val epgId: String,
    val matchKey: String,
    val displayName: String,
    /** true 表示 matchKey 是 display-name 的精确归一化结果；false 是剥离后缀后的退化键。 */
    val exact: Boolean,
)