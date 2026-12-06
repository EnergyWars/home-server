package com.wafflehq.lightdeck.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PresetDao {

    @Query("SELECT * FROM presets ORDER BY group_id, sort_order, id")
    fun observeAll(): Flow<List<PresetEntity>>

    @Query("SELECT * FROM presets WHERE group_id = :groupId ORDER BY sort_order, id")
    suspend fun forGroup(groupId: String): List<PresetEntity>

    @Query("SELECT * FROM presets WHERE id = :id")
    suspend fun byId(id: Long): PresetEntity?

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM presets WHERE group_id = :groupId")
    suspend fun maxSortOrder(groupId: String): Int

    @Insert
    suspend fun insert(preset: PresetEntity): Long

    @Insert
    suspend fun insertAll(presets: List<PresetEntity>)

    @Update
    suspend fun update(preset: PresetEntity)

    @Update
    suspend fun updateAll(presets: List<PresetEntity>)

    @Query("DELETE FROM presets WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT group_id FROM seeded_groups")
    suspend fun seededGroupIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markSeeded(groups: List<SeededGroupEntity>)

    @Transaction
    suspend fun seed(presets: List<PresetEntity>, groups: List<SeededGroupEntity>) {
        insertAll(presets)
        markSeeded(groups)
    }

    @Transaction
    suspend fun insertAtEnd(preset: PresetEntity): Long =
        insert(preset.copy(sortOrder = maxSortOrder(preset.groupId) + 1))
}
