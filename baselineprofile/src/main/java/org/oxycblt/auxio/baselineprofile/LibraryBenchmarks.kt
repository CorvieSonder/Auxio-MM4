/*
 * Copyright (c) 2026 Auxio Project
 * LibraryBenchmarks.kt is part of Auxio.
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
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Startup and library loading, each without precompilation and with the baseline profile.
 *
 * StartupTimingMetric reports two numbers per run:
 * - timeToInitialDisplayMs: cold start to the first frame.
 * - timeToFullDisplayMs: cold start until the library has loaded (MainActivity reports fully drawn
 *   then).
 *
 * Run these on a real device; emulator timings say little.
 */
@RunWith(Parameterized::class)
class LibraryBenchmarks(private val compilationMode: CompilationMode) {
    @get:Rule val rule = MacrobenchmarkRule()

    /** Cold start with the music cache in place: the usual app start ("second scan"). */
    @Test
    fun coldStartWithCache() =
        rule.measureRepeated(
            packageName = targetAppId,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = StartupMode.COLD,
            iterations = 10,
            setupBlock = { pressHome() },
        ) {
            startActivityAndWait()
            waitForLibrary()
        }

    /** Cold start after the music cache was deleted: a first-time scan of the library. */
    @Test
    fun firstScan() =
        rule.measureRepeated(
            packageName = targetAppId,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = StartupMode.COLD,
            // A full scan of a large library takes a while, so fewer runs.
            iterations = 5,
            setupBlock = {
                pressHome()
                // Starts the app process for the receiver and stops it again.
                clearMusicCache()
            },
        ) {
            startActivityAndWait()
            waitForLibrary()
        }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}") fun parameters() = compilationModes()
    }
}
