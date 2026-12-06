package com.wafflehq.lightdeck.data.db

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `light_events` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`light_id` TEXT NOT NULL, " +
                "`light_name` TEXT NOT NULL, " +
                "`timestamp` INTEGER NOT NULL, " +
                "`level` INTEGER NOT NULL, " +
                "`source` TEXT NOT NULL)",
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_light_events_light_id_timestamp` ON `light_events` (`light_id`, `timestamp`)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_light_events_timestamp` ON `light_events` (`timestamp`)")
    }
}

val AppMigrations = arrayOf(MIGRATION_1_2)
