package io.github.looomix.openlive.core.data

/** 一次播放列表导入时，附带 EPG 的更新结果。 */
sealed interface EpgUpdate {
    data class Updated(val programCount: Int) : EpgUpdate
    data object Empty : EpgUpdate
    data object NotModified : EpgUpdate
    data class Failed(val failure: FetchFailure) : EpgUpdate
}

/** 导入失败的结构化原因；界面按当前语言渲染，避免数据层出现硬编码文案。 */
sealed interface ImportFailure {
    data class Fetch(val failure: FetchFailure) : ImportFailure
    data object EmptyEpg : ImportFailure
    data class EmptyPlaylist(val firstWarning: String? = null) : ImportFailure
    data class Unexpected(val detail: String? = null) : ImportFailure
}

/** 一次导入/刷新订阅的结果。 */
sealed interface ImportOutcome {
    data class Success(
        val channelCount: Int,
        val streamCount: Int,
        val warnings: List<String>,
        /** EPG 刷新结果，未配置 EPG 时为 null。 */
        val epg: EpgUpdate? = null,
        val epgUpdated: Boolean = false,
    ) : ImportOutcome

    data object NotModified : ImportOutcome

    data class Failed(val failure: ImportFailure) : ImportOutcome
}