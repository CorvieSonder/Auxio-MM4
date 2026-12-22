/*
 * Copyright (c) 2026 Auxio Project
 * BenchmarkFixtureReceiver.kt is part of Auxio.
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
 
package org.oxycblt.auxio.benchmark

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import timber.log.Timber as L

/**
 * Prepares app state for the benchmarks in the :baselineprofile module. Only present in the
 * benchmarkRelease and nonMinifiedRelease builds, and only callable from the shell, since it is
 * guarded by the DUMP permission.
 *
 * Clearing app data would also remove the user's music folders, so the benchmarks use this to
 * delete only the music cache, making the next start a first-time scan:
 * ```
 * adb shell am broadcast -n <app id>/org.oxycblt.auxio.benchmark.BenchmarkFixtureReceiver \
 *     -a org.oxycblt.auxio.benchmark.CLEAR_MUSIC_CACHE
 * ```
 */
class BenchmarkFixtureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CLEAR_MUSIC_CACHE) return
        // Must match the database name in musikr's CacheDatabase.
        val deleted = context.deleteDatabase("music_cache.db")
        L.d("Benchmark fixture: music cache deleted: $deleted")
    }

    private companion object {
        const val ACTION_CLEAR_MUSIC_CACHE = "org.oxycblt.auxio.benchmark.CLEAR_MUSIC_CACHE"
    }
}
