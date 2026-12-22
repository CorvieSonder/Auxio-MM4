/*
 * Copyright (c) 2026 Auxio Project
 * UiBenchmarks.kt is part of Auxio.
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

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Frame timing for scrolling the songs list and opening now playing, each without precompilation
 * and with the baseline profile. Run these on a real device.
 */
@RunWith(Parameterized::class)
class UiBenchmarks(private val compilationMode: CompilationMode) {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test
    fun scrollSongs() =
        rule.measureRepeated(
            packageName = targetAppId,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = compilationMode,
            iterations = 5,
            setupBlock = {
                pressHome()
                startActivityAndWait()
                waitForLibrary()
                closeNowPlaying()
                openSongsTab()
            },
        ) {
            scrollSongs()
        }

    @Test
    fun openNowPlaying() =
        rule.measureRepeated(
            packageName = targetAppId,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = compilationMode,
            iterations = 5,
            setupBlock = {
                pressHome()
                startActivityAndWait()
                waitForLibrary()
                ensurePlaybackBar()
            },
        ) {
            openAndCloseNowPlaying()
        }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}") fun parameters() = compilationModes()
    }
}
