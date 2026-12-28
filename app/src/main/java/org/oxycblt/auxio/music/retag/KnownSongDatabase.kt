/*
 * Copyright (c) 2026 Auxio Project
 * KnownSongDatabase.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.retag

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import org.oxycblt.musikr.Music

/** Stores which song each file held at the last load, to notice when its tags change. */
@Database(entities = [KnownSong::class], version = 1, exportSchema = false)
@TypeConverters(Music.UID.TypeConverters::class)
abstract class KnownSongDatabase : RoomDatabase() {
    abstract fun knownSongDao(): KnownSongDao
}

@Dao
interface KnownSongDao {
    @Query("SELECT * FROM KnownSong") suspend fun getAll(): List<KnownSong>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(songs: List<KnownSong>)
}

/**
 * The song in one file.
 *
 * @param path The location of the file.
 * @param uid The [Music.UID] of the song.
 * @param durationMs The length of the song.
 */
@Entity
data class KnownSong(
    @PrimaryKey val path: String,
    val uid: Music.UID,
    val durationMs: Long,
)
