package com.quantumslate.dashboard.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WeatherEntity::class,
        CalendarEventEntity::class,
        NewsArticleEntity::class,
        SettingsEntity::class,
        FlightEntity::class,
        SpotifyTrackEntity::class,
        MascotStateEntity::class
    ],
    // 5: Open-Meteo forecast columns on weather (2026-09-14). Caches only; destructive migration.
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun weatherDao(): WeatherDao
    abstract fun calendarDao(): CalendarDao
    abstract fun newsDao(): NewsDao
    abstract fun settingsDao(): SettingsDao
    abstract fun flightDao(): FlightDao
    abstract fun spotifyDao(): SpotifyDao
    abstract fun mascotStateDao(): MascotStateDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "quantumslate_database"
                )
                    // All tables are API caches; rebuilding on upgrade loses nothing.
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
