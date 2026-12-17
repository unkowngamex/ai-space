package com.aispace.ar.spatialmemory

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        RoomEntity::class,
        SpatialWindowEntity::class,
        WorkspaceEntity::class,
        CalendarEventEntity::class,
        BrowserBookmarkEntity::class,
        BrowserHistoryEntity::class,
        LauncherAppMetaEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SpatialDatabase : RoomDatabase() {
    abstract fun spatialDao(): SpatialDao

    companion object {
        @Volatile
        private var INSTANCE: SpatialDatabase? = null

        fun getInstance(context: Context): SpatialDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SpatialDatabase::class.java,
                    "aispace_spatial_memory.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
