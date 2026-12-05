package com.heaven.design.studio.android.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [ProjectEntity::class], version = 1, exportSchema = false)
abstract class HeavenStudioDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao

    companion object {
        @Volatile
        private var INSTANCE: HeavenStudioDatabase? = null

        fun getInstance(context: Context): HeavenStudioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HeavenStudioDatabase::class.java,
                    "heaven_studio_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
