package com.wafflehq.lightdeck.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LightEventDao {

    @Insert
    suspend fun insertAll(events: List<LightEventEntity>)

    @Query(
        "SELECT e.* FROM light_events e INNER JOIN " +
            "(SELECT light_id, MAX(timestamp) AS ts FROM light_events GROUP BY light_id) m " +
            "ON e.light_id = m.light_id AND e.timestamp = m.ts GROUP BY e.light_id",
    )
    suspend fun latestPerLight(): List<LightEventEntity>

    @Query(
        "SELECT e.* FROM light_events e INNER JOIN " +
            "(SELECT light_id, MAX(timestamp) AS ts FROM light_events WHERE timestamp < :before GROUP BY light_id) m " +
            "ON e.light_id = m.light_id AND e.timestamp = m.ts GROUP BY e.light_id",
    )
    suspend fun latestBefore(before: Long): List<LightEventEntity>

    @Query("SELECT * FROM light_events WHERE timestamp >= :from AND timestamp < :to ORDER BY timestamp, id")
    fun observeBetween(from: Long, to: Long): Flow<List<LightEventEntity>>

    @Query("DELETE FROM light_events WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long)
}
