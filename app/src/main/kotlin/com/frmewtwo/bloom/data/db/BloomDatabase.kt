package com.frmewtwo.bloom.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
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
    @Query("SELECT * FROM recent_activities ORDER BY updatedAtMs DESC LIMIT 12")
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
    version = 2,
    exportSchema = false,
)
abstract class BloomDatabase : RoomDatabase() {
    abstract fun artworkCacheDao(): ArtworkCacheDao
    abstract fun appOverrideDao(): AppOverrideDao
    abstract fun recentActivityDao(): RecentActivityDao
    abstract fun customPresetDao(): CustomPresetDao

    companion object {
        @Volatile
        private var instance: BloomDatabase? = null

        fun getInstance(context: Context): BloomDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BloomDatabase::class.java,
                    "bloom.db",
                ).fallbackToDestructiveMigration(true).build().also { instance = it }
            }
    }
}
