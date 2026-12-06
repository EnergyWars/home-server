package com.wafflehq.lightdeck.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "presets",
    indices = [Index(value = ["group_id", "sort_order"])],
)
data class PresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "group_id") val groupId: String,
    val brightness: Int,
    @ColumnInfo(name = "color_mode") val colorMode: String,
    val mirek: Int?,
    @ColumnInfo(name = "color_x") val colorX: Double?,
    @ColumnInfo(name = "color_y") val colorY: Double?,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
)

@Entity(tableName = "seeded_groups")
data class SeededGroupEntity(
    @PrimaryKey @ColumnInfo(name = "group_id") val groupId: String,
)

@Entity(
    tableName = "light_events",
    indices = [Index(value = ["light_id", "timestamp"]), Index(value = ["timestamp"])],
)
data class LightEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "light_id") val lightId: String,
    @ColumnInfo(name = "light_name") val lightName: String,
    val timestamp: Long,
    val level: Int,
    val source: String,
)

object ColorModes {
    const val NONE = "none"
    const val TEMPERATURE = "temperature"
    const val XY = "xy"
}
