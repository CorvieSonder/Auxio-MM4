/*
 * Copyright (c) 2026 Auxio Project
 * ReplacedQueueDatabase.kt is part of Auxio.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
 
package org.oxycblt.auxio.playback.mode

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverters
import org.oxycblt.musikr.Music

/** Stores the queue that a [QueueMode] replaced, so that it can be brought back later. */
@Database(entities = [ReplacedQueueItem::class], version = 1, exportSchema = false)
@TypeConverters(Music.UID.TypeConverters::class)
abstract class ReplacedQueueDatabase : RoomDatabase() {
    abstract fun replacedQueueDao(): ReplacedQueueDao
}

@Dao
interface ReplacedQueueDao {
    /** Get every song of the stored queue, in the order that they have without shuffle. */
    @Query("SELECT * FROM ReplacedQueueItem ORDER BY id")
    suspend fun getAll(): List<ReplacedQueueItem>

    /** Store another queue in place of the current one. */
    @Transaction
    suspend fun replaceAll(items: List<ReplacedQueueItem>) {
        deleteAll()
        insertAll(items)
    }

    @Query("DELETE FROM ReplacedQueueItem") suspend fun deleteAll()

    @Insert suspend fun insertAll(items: List<ReplacedQueueItem>)
}

/**
 * A song of a queue that was replaced.
 *
 * @param id The position of the song without shuffle.
 * @param songUid The [Music.UID] of the song.
 * @param upcomingAt The position of the song among the ones that were still to come, or null if it
 *   does not come back.
 * @param isMixed Whether the song was added by a genre mix.
 */
@Entity
data class ReplacedQueueItem(
    @PrimaryKey val id: Int,
    val songUid: Music.UID,
    val upcomingAt: Int?,
    val isMixed: Boolean,
)
