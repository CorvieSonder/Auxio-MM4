/*
 * Copyright (c) 2026 Auxio Project
 * RatingDatabase.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.rating

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.oxycblt.auxio.music.write.TagEditState
import org.oxycblt.auxio.music.write.TagValue
import org.oxycblt.auxio.music.write.TagValues
import org.oxycblt.musikr.Music

/**
 * Stores the ratings given to songs in the app. These take priority over the ratings in the audio
 * files, and are written into them when that is turned on.
 */
@Database(entities = [RatedSong::class], version = 3, exportSchema = false)
@TypeConverters(Music.UID.TypeConverters::class)
abstract class RatingDatabase : RoomDatabase() {
    /**
     * Get the current [RatingDao].
     *
     * @return A [RatingDao] providing control of the database's rating table.
     */
    abstract fun ratingDao(): RatingDao
}

@Dao
interface RatingDao {
    /**
     * Get every persisted [RatedSong].
     *
     * @return A list of every persisted [RatedSong].
     */
    @Query("SELECT * FROM RatedSong") suspend fun getRatings(): List<RatedSong>

    /**
     * Insert or replace the [RatedSong] of a song.
     *
     * @param item The [RatedSong] to insert.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertRating(item: RatedSong)

    /**
     * Delete the [RatedSong] of a song.
     *
     * @param songUid The [Music.UID] of the song to delete the rating of.
     */
    @Query("DELETE FROM RatedSong WHERE songUid = :songUid")
    suspend fun deleteRating(songUid: Music.UID)

    /** Get every [RatedSong] that has not been written into its file yet. */
    @Query("SELECT * FROM RatedSong WHERE fileWritten = 0")
    suspend fun getUnwritten(): List<RatedSong>

    /** Mark a rating as written, unless it changed after [changedMs]. */
    @Query(
        "UPDATE RatedSong SET fileWritten = 1 WHERE songUid = :songUid AND changedMs = :changedMs",
    )
    suspend fun markWritten(songUid: Music.UID, changedMs: Long)

    /** Get the [RatedSong] of a song, or null if it was not rated in the app. */
    @Query("SELECT * FROM RatedSong WHERE songUid = :songUid")
    suspend fun getRating(songUid: Music.UID): RatedSong?

    /** Give the edit of a song to another one, unless that has its own. */
    @Query("UPDATE OR IGNORE RatedSong SET songUid = :new WHERE songUid = :old")
    suspend fun move(old: Music.UID, new: Music.UID)

    /** Remember the date of a song's file after the app wrote to it. */
    @Query("UPDATE RatedSong SET writtenFileMs = :fileMs WHERE songUid = :songUid")
    suspend fun setWrittenFileMs(songUid: Music.UID, fileMs: Long?)

    /** Store what [org.oxycblt.auxio.music.write.checkEdits] found, unless the rating changed. */
    @Query(
        "UPDATE RatedSong SET fileWritten = :fileWritten, fileValues = :fileValues " +
            "WHERE songUid = :songUid AND changedMs = :changedMs",
    )
    suspend fun setChecked(
        songUid: Music.UID,
        changedMs: Long,
        fileWritten: Boolean,
        fileValues: String?,
    )

    /** Forget the ratings in the files, for when they have to be read in another way. */
    @Query("UPDATE RatedSong SET fileValues = NULL") suspend fun forgetFileValues()
}

/**
 * A rating given to a song in the app.
 *
 * @param songUid The [Music.UID] of the song.
 * @param halfStars The amount of half stars, or 0 if the song was explicitly left unrated.
 * @param changedMs When the rating was given, in milliseconds since the unix epoch.
 * @param fileWritten Whether this rating has been written into the audio file.
 * @param fileValues The rating in the file before this one, see [TagEditState.before].
 * @param writtenFileMs See [TagEditState.writtenFileMs].
 */
@Entity
data class RatedSong(
    @PrimaryKey val songUid: Music.UID,
    val halfStars: Int,
    val changedMs: Long,
    @ColumnInfo(defaultValue = "1") val fileWritten: Boolean = true,
    val fileValues: String? = null,
    val writtenFileMs: Long? = null,
) {
    fun toState() =
        TagEditState(
            uid = songUid,
            value = valueOf(Rating.fromHalfStars(halfStars)),
            before = TagValues.decode(fileValues),
            written = fileWritten,
            writtenFileMs = writtenFileMs,
            changedMs = changedMs,
        )

    companion object {
        /** Get the comparable form of a [Rating], or of having none. */
        fun valueOf(rating: Rating?): TagValue = setOf((rating?.halfStars ?: 0).toString())

        fun from(state: TagEditState) =
            RatedSong(
                songUid = state.uid,
                halfStars = state.value.first().toInt(),
                changedMs = state.changedMs,
                fileWritten = state.written,
                fileValues = TagValues.encode(state.before),
                writtenFileMs = state.writtenFileMs,
            )

        /** The old ratings in the files are not known for ratings given before this. */
        val MIGRATION_2_3 =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE RatedSong ADD COLUMN fileValues TEXT")
                    db.execSQL("ALTER TABLE RatedSong ADD COLUMN writtenFileMs INTEGER")
                }
            }

        /** Ratings given before file writing existed count as written, so no bulk write happens. */
        val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE RatedSong ADD COLUMN fileWritten INTEGER NOT NULL DEFAULT 1",
                    )
                }
            }
    }
}
