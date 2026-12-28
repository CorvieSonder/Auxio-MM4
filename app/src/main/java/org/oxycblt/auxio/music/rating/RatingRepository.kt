/*
 * Copyright (c) 2026 Auxio Project
 * RatingRepository.kt is part of Auxio.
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

import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.oxycblt.auxio.music.retag.SongDataStore
import org.oxycblt.auxio.music.write.TagEditState
import org.oxycblt.auxio.music.write.TagEditStore
import org.oxycblt.auxio.music.write.TagFileWriter
import org.oxycblt.auxio.music.write.TagValue
import org.oxycblt.auxio.music.write.TagValues
import org.oxycblt.auxio.music.write.checkEdits
import org.oxycblt.auxio.music.write.editOf
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.SongFile
import org.oxycblt.musikr.fs.Format
import timber.log.Timber as L

/**
 * Manages song [Rating]s. A rating comes from the audio file's tags, unless one was given in the
 * app, which then takes priority. Ratings given in the app are kept in memory so that they can be
 * read synchronously, and are persisted in the background.
 */
interface RatingRepository {
    /** Whether ratings should be shown in song lists. */
    val showInLists: Boolean

    /** The lowest [Rating] of songs shown in search results, or null to show all songs. */
    var searchMinRating: Rating?

    /** The lowest [Rating] of songs shown on detail pages, or null to show all songs. */
    var detailMinRating: Rating?

    /**
     * Keep only the songs rated at least [minRating].
     *
     * @param songs The songs to filter.
     * @param minRating The lowest [Rating] to keep, or null to keep every song.
     * @return The filtered songs, in the same order.
     */
    fun filterSongs(songs: Collection<Song>, minRating: Rating?): List<Song>

    /**
     * Get the current [Rating] of a [Song].
     *
     * @param song The [Song] to get the [Rating] of.
     * @return The [Rating] given in the app, or the one from the audio file if there is none, or
     *   null if the song is not rated.
     */
    fun ratingOf(song: Song): Rating?

    /**
     * Get the [Rating] in the audio file of a [Song].
     *
     * @param song The [Song] to get the [Rating] of.
     * @return The [Rating] from the audio file, or null if it has none.
     */
    fun fileRatingOf(song: Song): Rating?

    /**
     * Get whether a [Song] has a rating that was given in the app.
     *
     * @param song The [Song] to check.
     * @return true if the [Song] was rated or explicitly left unrated in the app.
     */
    fun isRatedInApp(song: Song): Boolean

    /**
     * Rate a [Song] in the app.
     *
     * @param song The [Song] to rate.
     * @param rating The new [Rating], or null to leave the song unrated regardless of its audio
     *   file.
     */
    fun rate(song: Song, rating: Rating?)

    /**
     * Remove the rating given to a [Song] in the app, so that the audio file's is used again.
     *
     * @param song The [Song] to remove the rating of.
     */
    fun resetRating(song: Song)

    /**
     * Add a [Listener] to this instance.
     *
     * @param listener The [Listener] to add.
     */
    fun addListener(listener: Listener)

    /**
     * Remove a [Listener] from this instance.
     *
     * @param listener The [Listener] to remove.
     */
    fun removeListener(listener: Listener)

    /** A listener for changes to song [Rating]s. */
    interface Listener {
        /** Called when the [Rating] of one or more songs may have changed. */
        fun onRatingsChanged()
    }
}

@Singleton
class RatingRepositoryImpl
@Inject
constructor(
    private val ratingDao: RatingDao,
    private val ratingSettings: RatingSettings,
    private val tagFileWriter: Lazy<TagFileWriter>,
) : RatingRepository, RatingSettings.Listener, TagEditStore, SongDataStore {
    // One change at a time, so that they reach the database in the order they were made.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val mutex = Mutex()
    private val listeners = mutableListOf<RatingRepository.Listener>()
    @Volatile private var appRatings = mapOf<Music.UID, Int>()
    @Volatile private var sourceKeys = sourceKeys()
    @Volatile
    override var showInLists = ratingSettings.showInLists
        private set

    init {
        Ratings.repository = this
        ratingSettings.registerListener(this)
        scope.launch {
            val loaded =
                try {
                    ratingDao.getRatings().associate { it.songUid to it.halfStars }
                } catch (e: Exception) {
                    L.e("Unable to load ratings: $e")
                    return@launch
                }
            withContext(Dispatchers.Main) {
                // Keep anything that was rated while the load was still running.
                appRatings = loaded + appRatings
                dispatchChange()
            }
        }
    }

    override fun ratingOf(song: Song): Rating? {
        val appRating = appRatings[song.uid]
        return if (appRating != null) Rating.fromHalfStars(appRating) else fileRatingOf(song)
    }

    override fun fileRatingOf(song: Song) = ratingIn(song.extras)

    private fun ratingIn(extras: Map<String, List<String>>): Rating? {
        if (extras.isEmpty()) {
            return null
        }
        for (key in sourceKeys) {
            extras[key].popularimeterRating()?.let {
                return it
            }
        }
        // Not rated by a known program, try any other.
        for ((key, values) in extras) {
            if (key.startsWith(POPULARIMETER_PREFIX)) {
                values.popularimeterRating()?.let {
                    return it
                }
            }
        }
        return extras[FRACTION_KEY]?.firstOrNull()?.toFloatOrNull()?.let(Rating::fromFraction)
    }

    override fun isRatedInApp(song: Song) = appRatings.containsKey(song.uid)

    override var searchMinRating: Rating?
        get() = Rating.fromHalfStars(ratingSettings.searchMinRating)
        set(value) {
            ratingSettings.searchMinRating = value?.halfStars ?: 0
        }

    override var detailMinRating: Rating?
        get() = Rating.fromHalfStars(ratingSettings.detailMinRating)
        set(value) {
            ratingSettings.detailMinRating = value?.halfStars ?: 0
        }

    override fun filterSongs(songs: Collection<Song>, minRating: Rating?): List<Song> {
        if (minRating == null) {
            return songs as? List<Song> ?: songs.toList()
        }
        return songs.filter { song -> ratingOf(song)?.let { it >= minRating } == true }
    }

    override fun rate(song: Song, rating: Rating?) {
        L.d("Rating ${song.uid} with ${rating?.halfStars ?: 0} half stars")
        appRatings = appRatings + (song.uid to (rating?.halfStars ?: 0))
        scope.launch { save(song, RatedSong.valueOf(rating)) }
        dispatchChange()
    }

    override fun resetRating(song: Song) {
        if (!appRatings.containsKey(song.uid)) {
            return
        }
        L.d("Resetting rating of ${song.uid}")
        appRatings = appRatings - song.uid
        scope.launch { save(song, null) }
        dispatchChange()
    }

    /**
     * Save the change of a rating.
     *
     * @param change The new rating, or null to go back to the one in the file.
     */
    private suspend fun save(song: Song, change: TagValue?) {
        val shown = appRatings[song.uid]
        val state: TagEditState?
        try {
            state = mutex.withLock {
                editOf(
                        uid = song.uid,
                        existing = ratingDao.getRating(song.uid)?.toState(),
                        change = change,
                        file = RatedSong.valueOf(fileRatingOf(song)),
                        writable = song.format == Format.MPEG3,
                        nowMs = System.currentTimeMillis(),
                    )
                    .also {
                        if (it != null) {
                            ratingDao.insertRating(RatedSong.from(it))
                        } else {
                            ratingDao.deleteRating(song.uid)
                        }
                    }
            }
        } catch (e: Exception) {
            L.e("Unable to save rating: $e")
            return
        }
        val saved = state?.let { RatedSong.from(it).halfStars }
        withContext(Dispatchers.Main) {
            // Unless it was rated again since, show what was saved. That differs after going back
            // to the rating of a file that the app has already changed.
            if (saved != shown && appRatings[song.uid] == shown) {
                appRatings =
                    if (saved != null) appRatings + (song.uid to saved) else appRatings - song.uid
                dispatchChange()
            }
        }
        if (state != null) {
            tagFileWriter.get().flush()
        }
    }

    override suspend fun checkFiles(
        files: Map<Music.UID, List<SongFile>>,
        loadStartMs: Long,
    ): TagEditStore.Result {
        val check = mutex.withLock {
            val check =
                checkEdits(ratingDao.getRatings().map { it.toState() }, files, loadStartMs) {
                    RatedSong.valueOf(ratingIn(it.extras))
                }
            for (state in check.changed) {
                ratingDao.setChecked(
                    state.uid,
                    state.changedMs,
                    state.written,
                    TagValues.encode(state.before),
                )
            }
            check.removed.forEach { ratingDao.deleteRating(it.uid) }
            check
        }
        if (check.removed.isNotEmpty()) {
            L.d("Removed ${check.removed.size} ratings, ${check.fileWins} for newer files")
            withContext(Dispatchers.Main) {
                val removed = check.removed.associate { it.uid to RatedSong.from(it).halfStars }
                // Keep anything that was rated again in the meantime.
                appRatings = appRatings.filter { (uid, halfStars) -> removed[uid] != halfStars }
                dispatchChange()
            }
        }
        return TagEditStore.Result(
            fileWins = check.fileWins > 0,
            unwritten = check.changed.any { !it.written },
        )
    }

    override suspend fun moveSongs(moves: Map<Music.UID, Music.UID>) {
        val stored = mutex.withLock {
            for ((old, new) in moves) {
                ratingDao.move(old, new)
                ratingDao.deleteRating(old)
            }
            ratingDao.getRatings().associate { it.songUid to it.halfStars }
        }
        withContext(Dispatchers.Main) {
            val moved = moves.values.toSet()
            // Keep anything that was rated in the meantime.
            appRatings = stored.filterKeys { it in moved } + (appRatings - moves.keys)
            dispatchChange()
        }
    }

    override fun onRatingSettingsChanged() {
        val newSourceKeys = sourceKeys()
        if (newSourceKeys != sourceKeys) {
            sourceKeys = newSourceKeys
            // The same files may have other ratings now, which must not look like a change.
            scope.launch {
                try {
                    mutex.withLock { ratingDao.forgetFileValues() }
                } catch (e: Exception) {
                    L.e("Unable to forget the ratings in files: $e")
                }
            }
        }
        showInLists = ratingSettings.showInLists
        dispatchChange()
    }

    @Synchronized
    override fun addListener(listener: RatingRepository.Listener) {
        listeners.add(listener)
    }

    @Synchronized
    override fun removeListener(listener: RatingRepository.Listener) {
        listeners.remove(listener)
    }

    private fun dispatchChange() {
        val current = synchronized(this) { listeners.toList() }
        for (listener in current) {
            listener.onRatingsChanged()
        }
    }

    private fun sourceKeys(): List<String> {
        val preferred = ratingSettings.preferredSource
        return (listOf(preferred) + (RatingSource.entries - preferred)).map { it.key }
    }

    private fun List<String>?.popularimeterRating() =
        this?.firstOrNull()?.toIntOrNull()?.let(Rating::fromPopularimeter)

    private companion object {
        const val POPULARIMETER_PREFIX = "POPM:"
        const val FRACTION_KEY = "FMPS_RATING"
    }
}
