/*
 * Copyright (c) 2026 Auxio Project
 * Journeys.kt is part of Auxio.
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

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMacrobenchmarkApi
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern

/** The id of the app under test, passed in by the Gradle build or by tools/baseline-profile.sh. */
val targetAppId: String
    get() =
        requireNotNull(InstrumentationRegistry.getArguments().getString("targetAppId")) {
            "targetAppId not passed as an instrumentation argument"
        }

/**
 * The compilation modes to benchmark. By default, without precompilation and with the baseline
 * profile. On API 33 and below without root, Macrobenchmark resets compilation by reinstalling the
 * app, which deletes its data (the music folders too). There, pass `-e compilationMode ignore` and
 * set the compilation state with `cmd package compile` before the run (see README.md).
 */
@OptIn(ExperimentalMacrobenchmarkApi::class)
fun compilationModes(): List<CompilationMode> =
    if (InstrumentationRegistry.getArguments().getString("compilationMode") == "ignore") {
        listOf(CompilationMode.Ignore())
    } else {
        listOf(CompilationMode.None(), CompilationMode.Partial(BaselineProfileMode.Require))
    }

/** How long a full scan of a large library may take before a journey gives up. */
private const val LIBRARY_TIMEOUT_MS = 5 * 60 * 1000L
private const val UI_TIMEOUT_MS = 5000L

/**
 * Delete the music cache through the benchmark-only BenchmarkFixtureReceiver, so that the next
 * start scans the library from scratch. The music folders are kept. Leaves the app stopped.
 */
fun MacrobenchmarkScope.clearMusicCache() {
    killProcess()
    device.executeShellCommand(
        "am broadcast -n $packageName/org.oxycblt.auxio.benchmark.BenchmarkFixtureReceiver " +
            "-a org.oxycblt.auxio.benchmark.CLEAR_MUSIC_CACHE",
    )
    killProcess()
}

/** Wait until the library has loaded and the home lists are shown. */
fun MacrobenchmarkScope.waitForLibrary() {
    device.wait(Until.hasObject(homeListSelector()), UI_TIMEOUT_MS)
    device.wait(Until.gone(By.res(packageName, "home_indexing_container")), LIBRARY_TIMEOUT_MS)
    device.waitForIdle()
}

/** Switch to the songs tab, if it is not already selected. */
fun MacrobenchmarkScope.openSongsTab() {
    device
        .findObject(By.res(packageName, "home_tabs"))
        ?.findObject(By.text(Pattern.compile("songs", Pattern.CASE_INSENSITIVE)))
        ?.click()
    device.waitForIdle()
}

/**
 * The list of the selected home tab. Each tab's list gets its own id at runtime
 * (home_song_recycler, home_album_recycler, ...), and the lists of other tabs can still be in the
 * view tree off screen, so pick the one that is shown.
 */
fun MacrobenchmarkScope.visibleHomeList(): UiObject2 =
    device.findObjects(homeListSelector()).maxByOrNull {
        it.visibleBounds.width() * it.visibleBounds.height()
    } ?: failWithScreenDump("No home list found")

private fun MacrobenchmarkScope.homeListSelector() =
    By.res(Pattern.compile("${Pattern.quote(packageName)}:id/home_\\w*recycler"))

/** Save the current view tree next to the benchmark results, then fail. */
private fun MacrobenchmarkScope.failWithScreenDump(message: String): Nothing {
    val context = InstrumentationRegistry.getInstrumentation().context
    val file =
        File(context.externalMediaDirs.first(), "screen-dump-${System.currentTimeMillis()}.xml")
    device.dumpWindowHierarchy(file)
    error("$message (screen saved to ${file.name})")
}

/** Close the now playing panel if it is open, so that the home lists are visible. */
fun MacrobenchmarkScope.closeNowPlaying() {
    repeat(2) {
        if (!device.hasObject(By.res(packageName, "playback_skip_next"))) return
        device.pressBack()
        device.wait(Until.gone(By.res(packageName, "playback_skip_next")), UI_TIMEOUT_MS)
    }
}

/** Fling the songs list down and back up a few times. */
fun MacrobenchmarkScope.scrollSongs() {
    for (direction in listOf(Direction.DOWN, Direction.UP)) {
        repeat(3) {
            // Look the list up again each time: its node goes stale while the list rebinds.
            val list = visibleHomeList()
            // Keep gestures away from the screen edges, which start system navigation, and above
            // the playback bar, which a swipe would drag open.
            val bar = device.findObject(By.res(packageName, "playback_bar_fragment"))
            val bottomMargin =
                if (bar != null) {
                    list.visibleBounds.bottom - bar.visibleBounds.top + device.displayHeight / 20
                } else {
                    device.displayHeight / 8
                }
            list.setGestureMargins(
                device.displayWidth / 5,
                device.displayHeight / 20,
                device.displayWidth / 5,
                bottomMargin,
            )
            list.fling(direction)
            device.waitForIdle()
        }
    }
}

/**
 * Make sure the playback bar is shown: if nothing was restored from the last session, start the
 * first song of the list, then pause it so the benchmark stays quiet.
 */
fun MacrobenchmarkScope.ensurePlaybackBar() {
    if (device.hasObject(By.res(packageName, "playback_play_pause"))) return
    visibleHomeList().children.firstOrNull()?.click()
    device.wait(Until.hasObject(By.res(packageName, "playback_play_pause")), UI_TIMEOUT_MS)
    device.findObject(By.res(packageName, "playback_play_pause"))?.click()
    device.waitForIdle()
}

/** Open the now playing panel from the playback bar, then close it again. */
fun MacrobenchmarkScope.openAndCloseNowPlaying() {
    device.findObject(By.res(packageName, "playback_bar_fragment"))?.click() ?: return
    device.wait(Until.hasObject(By.res(packageName, "playback_skip_next")), UI_TIMEOUT_MS)
    device.waitForIdle()
    device.pressBack()
    device.wait(Until.gone(By.res(packageName, "playback_skip_next")), UI_TIMEOUT_MS)
    device.waitForIdle()
}
