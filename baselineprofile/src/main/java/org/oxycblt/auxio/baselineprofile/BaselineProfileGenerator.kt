/*
 * Copyright (c) 2026 Auxio Project
 * BaselineProfileGenerator.kt is part of Auxio.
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
 
package org.oxycblt.auxio.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the baseline and startup profiles from the app's main journeys: a first-time library
 * scan, a start with the cache, scrolling the songs list and opening now playing.
 *
 * Needs API 33+ (or a rooted API 28+ device) with music folders already set in the app. See
 * README.md in this module for how to run it.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test
    fun generate() =
        rule.collect(packageName = targetAppId, includeInStartupProfile = true) {
            // First-time scan, without the music cache.
            clearMusicCache()
            startActivityAndWait()
            waitForLibrary()

            // Start again, now loading the library from the cache.
            killProcess()
            startActivityAndWait()
            waitForLibrary()

            openSongsTab()
            scrollSongs()
            ensurePlaybackBar()
            openAndCloseNowPlaying()
        }
}
