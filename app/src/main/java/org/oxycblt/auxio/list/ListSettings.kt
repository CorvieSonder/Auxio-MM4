/*
 * Copyright (c) 2023 Auxio Project
 * ListSettings.kt is part of Auxio.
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
 
package org.oxycblt.auxio.list

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import org.oxycblt.auxio.R
import org.oxycblt.auxio.list.sort.Sort
import org.oxycblt.auxio.settings.Settings

interface ListSettings : Settings<ListSettings.Listener> {
    /** The [Sort] mode used in Song lists. */
    var songSort: Sort
    /** The [Sort] mode used in Album lists. */
    var albumSort: Sort
    /** The [Sort] mode used in Artist lists. */
    var artistSort: Sort
    /** The [Sort] mode used in Genre lists. */
    var genreSort: Sort
    /** The [Sort] mode used in Playlist lists. */
    var playlistSort: Sort
    /** The [Sort] mode used in an Album's Song list. */
    var albumSongSort: Sort
    /** The [Sort] mode used in an Artist's Song list. */
    var artistSongSort: Sort
    /** The [Sort] mode used in a Genre's Song list. */
    var genreSongSort: Sort
    /** The [Sort] mode used in Composer lists. */
    var composerSort: Sort
    /** The [Sort] mode used in a Composer's Song list. */
    var composerSongSort: Sort
    /** The [Sort] mode used in Mood lists. */
    var moodSort: Sort
    /** The [Sort] mode used in a Mood's Song list. */
    var moodSongSort: Sort
    /** The [Sort] mode used in Grouping lists. */
    var groupingSort: Sort
    /** The [Sort] mode used in a Grouping's Song list. */
    var groupingSongSort: Sort
    /** The [Sort] mode used in CustomValue lists. */
    var customValueSort: Sort
    /** The [Sort] mode used in a CustomValue's Song list. */
    var customValueSongSort: Sort

    interface Listener {
        fun onSongSortChanged() {}

        fun onAlbumSortChanged() {}

        fun onAlbumSongSortChanged() {}

        fun onArtistSortChanged() {}

        fun onArtistSongSortChanged() {}

        fun onGenreSortChanged() {}

        fun onGenreSongSortChanged() {}

        fun onComposerSortChanged() {}

        fun onComposerSongSortChanged() {}

        fun onMoodSortChanged() {}

        fun onMoodSongSortChanged() {}

        fun onGroupingSortChanged() {}

        fun onGroupingSongSortChanged() {}

        fun onCustomValueSortChanged() {}

        fun onCustomValueSongSortChanged() {}

        fun onPlaylistSortChanged() {}
    }
}

class ListSettingsImpl @Inject constructor(@ApplicationContext val context: Context) :
    Settings.Impl<ListSettings.Listener>(context), ListSettings {
    override var songSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(getString(R.string.set_key_songs_sort), Int.MIN_VALUE),
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_songs_sort), value.intCode)
                apply()
            }
        }

    override var albumSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(getString(R.string.set_key_albums_sort), Int.MIN_VALUE),
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_albums_sort), value.intCode)
                apply()
            }
        }

    override var artistSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(getString(R.string.set_key_artists_sort), Int.MIN_VALUE),
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_artists_sort), value.intCode)
                apply()
            }
        }

    override var genreSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(getString(R.string.set_key_genres_sort), Int.MIN_VALUE),
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_genres_sort), value.intCode)
                apply()
            }
        }

    override var playlistSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(getString(R.string.set_key_playlists_sort), Int.MIN_VALUE),
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_playlists_sort), value.intCode)
                apply()
            }
        }

    override var albumSongSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(
                    getString(R.string.set_key_album_songs_sort),
                    Int.MIN_VALUE,
                ),
            ) ?: Sort(Sort.Mode.ByDisc, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_album_songs_sort), value.intCode)
                apply()
            }
        }

    override var artistSongSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(
                    getString(R.string.set_key_artist_songs_sort),
                    Int.MIN_VALUE,
                ),
            ) ?: Sort(Sort.Mode.ByDate, Sort.Direction.DESCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_artist_songs_sort), value.intCode)
                apply()
            }
        }

    override var genreSongSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(
                    getString(R.string.set_key_genre_songs_sort),
                    Int.MIN_VALUE,
                ),
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_genre_songs_sort), value.intCode)
                apply()
            }
        }

    override var composerSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(getString(R.string.set_key_composers_sort), Int.MIN_VALUE)
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_composers_sort), value.intCode)
                apply()
            }
        }

    override var composerSongSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(
                    getString(R.string.set_key_composer_songs_sort),
                    Int.MIN_VALUE,
                )
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_composer_songs_sort), value.intCode)
                apply()
            }
        }

    override var moodSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(getString(R.string.set_key_moods_sort), Int.MIN_VALUE)
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_moods_sort), value.intCode)
                apply()
            }
        }

    override var moodSongSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(
                    getString(R.string.set_key_mood_songs_sort),
                    Int.MIN_VALUE,
                )
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_mood_songs_sort), value.intCode)
                apply()
            }
        }

    override var groupingSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(getString(R.string.set_key_groupings_sort), Int.MIN_VALUE)
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_groupings_sort), value.intCode)
                apply()
            }
        }

    override var groupingSongSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(
                    getString(R.string.set_key_grouping_songs_sort),
                    Int.MIN_VALUE,
                )
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_grouping_songs_sort), value.intCode)
                apply()
            }
        }

    override var customValueSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(
                    getString(R.string.set_key_custom_values_sort),
                    Int.MIN_VALUE,
                )
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_custom_values_sort), value.intCode)
                apply()
            }
        }

    override var customValueSongSort: Sort
        get() =
            Sort.fromIntCode(
                sharedPreferences.getInt(
                    getString(R.string.set_key_custom_value_songs_sort),
                    Int.MIN_VALUE,
                )
            ) ?: Sort(Sort.Mode.ByName, Sort.Direction.ASCENDING)
        set(value) {
            sharedPreferences.edit {
                putInt(getString(R.string.set_key_custom_value_songs_sort), value.intCode)
                apply()
            }
        }

    override fun onSettingChanged(key: String, listener: ListSettings.Listener) {
        when (key) {
            getString(R.string.set_key_songs_sort) -> listener.onSongSortChanged()
            getString(R.string.set_key_albums_sort) -> listener.onAlbumSortChanged()
            getString(R.string.set_key_album_songs_sort) -> listener.onAlbumSongSortChanged()
            getString(R.string.set_key_artists_sort) -> listener.onArtistSortChanged()
            getString(R.string.set_key_artist_songs_sort) -> listener.onArtistSongSortChanged()
            getString(R.string.set_key_genres_sort) -> listener.onGenreSortChanged()
            getString(R.string.set_key_genre_songs_sort) -> listener.onGenreSongSortChanged()
            getString(R.string.set_key_playlists_sort) -> listener.onPlaylistSortChanged()
            getString(R.string.set_key_composers_sort) -> listener.onComposerSortChanged()
            getString(R.string.set_key_composer_songs_sort) -> listener.onComposerSongSortChanged()
            getString(R.string.set_key_moods_sort) -> listener.onMoodSortChanged()
            getString(R.string.set_key_mood_songs_sort) -> listener.onMoodSongSortChanged()
            getString(R.string.set_key_groupings_sort) -> listener.onGroupingSortChanged()
            getString(R.string.set_key_grouping_songs_sort) -> listener.onGroupingSongSortChanged()
            getString(R.string.set_key_custom_values_sort) -> listener.onCustomValueSortChanged()
            getString(R.string.set_key_custom_value_songs_sort) ->
                listener.onCustomValueSongSortChanged()
        }
    }
}
