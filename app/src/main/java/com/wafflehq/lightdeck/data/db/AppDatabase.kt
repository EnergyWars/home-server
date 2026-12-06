package com.wafflehq.lightdeck.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [PresetEntity::class, SeededGroupEntity::class, LightEventEntity::class],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun presetDao(): PresetDao

    abstract fun lightEventDao(): LightEventDao

    companion object {
        const val VERSION = 2
        const val NAME = "lightdeck.db"
    }
}
