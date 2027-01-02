package com.frmewtwo.bloom.data.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Entity(tableName = "artwork_cache")
data class ArtworkCacheEntity(
    @PrimaryKey val cacheKey: String,
    val url: String,
    val expiresAtMs: Long,
    val source: String,
)

@Entity(tableName = "app_overrides")
data class AppOverrideEntity(
    @PrimaryKey val packageName: String,
    val hidden: Boolean = false,
    val customName: String? = null,
    val customTitle: String? = null,
    val customDetails: String? = null,
    val verbOverride: String? = null,
    val statusDisplayOverride: Int? = null,
    val largeImageOverride: String? = null,
    val smallImageOverride: String? = null,
    @ColumnInfo(defaultValue = "0")
    val privacyMode: Boolean = false,
    @ColumnInfo(defaultValue = "1")
    val showArtwork: Boolean = true,
    @ColumnInfo(defaultValue = "1")
    val showTimestamps: Boolean = true,
    @ColumnInfo(defaultValue = "0")
    val priority: Int = 0,
    val button1Label: String? = null,
    val button1Url: String? = null,
    val button2Label: String? = null,
    val button2Url: String? = null,
    val streamingIdentity: String? = null,
)

@Entity(tableName = "recent_activities")
data class RecentActivityEntity(
    @PrimaryKey val key: String,
    val title: String,
    val subtitle: String,
    val verb: String,
    val packageName: String,
    val updatedAtMs: Long,
)

@Serializable
@Entity(tableName = "custom_presets")
data class CustomPresetEntity(
    @PrimaryKey val name: String,
    val verb: String,
    val statusDisplayValue: Int,
    val activityName: String,
    val details: String,
    val state: String,
    val largeImageUrl: String,
    val largeText: String,
    val smallImageUrl: String,
    val smallText: String,
    val timestampMode: String,
    val customStartEpochSec: Long,
    val customEndEpochSec: Long,
    val button1Label: String,
    val button1Url: String,
    val button2Label: String,
    val button2Url: String,
    val updatedAtMs: Long,
)

@Dao
interface ArtworkCacheDao {
    @Query("SELECT * FROM artwork_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): ArtworkCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ArtworkCacheEntity)

    @Query("DELETE FROM artwork_cache WHERE expiresAtMs < :nowMs")
    suspend fun pruneExpired(nowMs: Long)

    @Query("DELETE FROM artwork_cache")
    suspend fun clearAll()
}

@Dao
interface AppOverrideDao {
    @Query("SELECT * FROM app_overrides")
    fun observeAll(): Flow<List<AppOverrideEntity>>

    @Query("SELECT * FROM app_overrides WHERE packageName = :pkg LIMIT 1")
    suspend fun get(pkg: String): AppOverrideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: AppOverrideEntity)
}

@Dao
interface RecentActivityDao {
    @Query("SELECT * FROM recent_activities ORDER BY updatedAtMs DESC LIMIT 50")
    fun observeRecent(): Flow<List<RecentActivityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: RecentActivityEntity)
}

@Dao
interface CustomPresetDao {
    @Query("SELECT * FROM custom_presets ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<CustomPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(preset: CustomPresetEntity)

    @Query("DELETE FROM custom_presets WHERE name = :name")
    suspend fun delete(name: String)
}

@Database(
    entities = [
        ArtworkCacheEntity::class,
        AppOverrideEntity::class,
        RecentActivityEntity::class,
        CustomPresetEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class BloomDatabase : RoomDatabase() {
    abstract fun artworkCacheDao(): ArtworkCacheDao
    abstract fun appOverrideDao(): AppOverrideDao
    abstract fun recentActivityDao(): RecentActivityDao
    abstract fun customPresetDao(): CustomPresetDao

    companion object {
        /**
         * Explicit non-destructive SQL statements migrating `app_overrides` from v2 to v3.
         * Exposed for pure-JVM unit verification alongside Room's MIGRATION_2_3.
         */
        val MIGRATION_2_3_STATEMENTS: List<String> = listOf(
            "ALTER TABLE app_overrides ADD COLUMN privacyMode INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE app_overrides ADD COLUMN showArtwork INTEGER NOT NULL DEFAULT 1",
            "ALTER TABLE app_overrides ADD COLUMN showTimestamps INTEGER NOT NULL DEFAULT 1",
            "ALTER TABLE app_overrides ADD COLUMN priority INTEGER NOT NULL DEFAULT 0",
        )

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_2_3_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("button1Label", "button1Url", "button2Label", "button2Url", "streamingIdentity")
                    .forEach { column -> db.execSQL("ALTER TABLE app_overrides ADD COLUMN ${column} TEXT") }
            }
        }

        @Volatile
        private var instance: BloomDatabase? = null

        fun getInstance(context: Context): BloomDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BloomDatabase::class.java,
                    "bloom.db",
                ).addMigrations(MIGRATION_2_3, MIGRATION_3_4).fallbackToDestructiveMigrationFrom(false, 1).build().also { instance = it }
            }
    }
}
