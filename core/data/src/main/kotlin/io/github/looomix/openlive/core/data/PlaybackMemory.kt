package io.github.looomix.openlive.core.data

import android.content.Context

/** 记录"上次观看"的频道与线路，用于自动启播。仅存于本地 SharedPreferences。 */
class PlaybackMemory(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var lastChannelId: String?
        get() = prefs.getString(KEY_CHANNEL, null)
        set(value) {
            prefs.edit().putString(KEY_CHANNEL, value).apply()
        }

    var lastStreamId: String?
        get() = prefs.getString(KEY_STREAM, null)
        set(value) {
            prefs.edit().putString(KEY_STREAM, value).apply()
        }

    /** 用户是否已经主动开始过一次播放；首次启动据此显示「点击播放」而不是直接起播。 */
    var hasStartedOnce: Boolean
        get() = prefs.getBoolean(KEY_STARTED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_STARTED, value).apply()
        }

    private companion object {
        const val PREFS_NAME = "openlive_playback"
        const val KEY_CHANNEL = "last_channel_id"
        const val KEY_STREAM = "last_stream_id"
        const val KEY_STARTED = "has_started_once"
    }
}