/*
 * Copyright (c) 2026 Auxio Project
 * SmartPlaylistDatabase.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.smart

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

/** Provides raw access to the database storing the smart playlists. */
@Database(entities = [SavedSmartPlaylist::class], version = 1, exportSchema = false)
@TypeConverters(Music.UID.TypeConverters::class)
abstract class SmartPlaylistDatabase : RoomDatabase() {
    /** Get the current [SmartPlaylistDao]. */
    abstract fun smartPlaylistDao(): SmartPlaylistDao
}

@Dao
interface SmartPlaylistDao {
    /** Get every [SavedSmartPlaylist]. */
    @Query("SELECT * FROM SavedSmartPlaylist") suspend fun getAll(): List<SavedSmartPlaylist>

    /** Insert or replace [SavedSmartPlaylist]s. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(playlists: List<SavedSmartPlaylist>)

    /** Delete the [SavedSmartPlaylist] with the given [Music.UID]. */
    @Query("DELETE FROM SavedSmartPlaylist WHERE uid = :uid") suspend fun delete(uid: Music.UID)
}

/**
 * A smart playlist as it is saved.
 *
 * @param uid The [Music.UID] of the playlist.
 * @param name The name of the playlist.
 * @param rules The rules in the form of [SmartRuleJson].
 * @param mmId The ID of the MediaMonkey autoplaylist it was imported from or exported to, or null.
 */
@Entity
data class SavedSmartPlaylist(
    @PrimaryKey val uid: Music.UID,
    val name: String,
    val rules: String,
    val mmId: String?,
)
