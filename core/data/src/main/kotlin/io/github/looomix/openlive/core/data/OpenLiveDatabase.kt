package io.github.looomix.openlive.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChannelEntity::class,
        StreamEntity::class,
        SubscriptionEntity::class,
        EpgProgramEntity::class,
        EpgChannelEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class OpenLiveDatabase : RoomDatabase() {

    abstract fun liveDao(): LiveDao

    companion object {
        private const val DB_NAME = "openlive.db"

        /** v2 → v3：新增 EPG 频道别名表（按频道名匹配节目单）。 */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `epg_channels` (" +
                        "`epgId` TEXT NOT NULL, `matchKey` TEXT NOT NULL, " +
                        "`displayName` TEXT NOT NULL, `exact` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`epgId`, `matchKey`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_epg_channels_matchKey` ON `epg_channels` (`matchKey`)",
                )
            }
        }

        fun create(context: Context): OpenLiveDatabase =
            Room.databaseBuilder(context.applicationContext, OpenLiveDatabase::class.java, DB_NAME)
                .addMigrations(MIGRATION_2_3)
                // 不使用破坏性回退：未来版本必须显式提供 Migration，避免静默清空用户的订阅、收藏与缓存
                .build()
    }
}