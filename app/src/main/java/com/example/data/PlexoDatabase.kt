package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities =
    [
      WatchHistoryEntity::class,
      FavoriteEntity::class,
      SubscriptionEntity::class,
      PlaylistEntity::class,
      PlaylistEntryEntity::class,
      VideoNoteEntity::class,
      DownloadEntity::class
    ],
  version = 3,
  exportSchema = false
)
abstract class PlexoDatabase : RoomDatabase() {
  abstract fun plexoDao(): PlexoDao

  companion object {
    @Volatile private var INSTANCE: PlexoDatabase? = null

    private val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE downloads ADD COLUMN audioRemoteUrl TEXT")
        }
      }

    private val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE downloads ADD COLUMN seriesKey TEXT")
          db.execSQL("ALTER TABLE downloads ADD COLUMN seriesTitle TEXT")
          db.execSQL("ALTER TABLE downloads ADD COLUMN episodeNumber INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE downloads ADD COLUMN totalBytes INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE downloads ADD COLUMN downloadedBytes INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE downloads ADD COLUMN headersJson TEXT")
          db.execSQL("ALTER TABLE downloads ADD COLUMN sourcePageUrl TEXT")
          db.execSQL("ALTER TABLE downloads ADD COLUMN preferredQuality TEXT")
          db.execSQL("ALTER TABLE downloads ADD COLUMN exportedPath TEXT")
          db.execSQL("ALTER TABLE downloads ADD COLUMN errorMessage TEXT")
        }
      }

    fun getInstance(context: Context): PlexoDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                PlexoDatabase::class.java,
                "plexo_local.db"
              )
              .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
              .fallbackToDestructiveMigration()
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
