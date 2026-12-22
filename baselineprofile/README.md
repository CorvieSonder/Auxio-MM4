# baselineprofile

Generates Auxio's [baseline profile](https://developer.android.com/topic/performance/baselineprofiles/overview)
and benchmarks the app with [Macrobenchmark](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview).
Based on Gramophone's `:baselineprofile` module (FoedusProgramme/Gramophone).

## What it covers

- `BaselineProfileGenerator`: a first-time library scan, a start with the music cache, scrolling the
  songs list and opening now playing. The profiles go to `app/src/main/generated/baselineProfiles/`.
- `LibraryBenchmarks`: cold start with the cache (`timeToInitialDisplayMs` = first frame,
  `timeToFullDisplayMs` = library loaded) and a first-time scan.
- `UiBenchmarks`: frame timing for scrolling the songs list and opening now playing.

Each benchmark runs without precompilation and with the baseline profile.

## Build types

The `androidx.baselineprofile` plugin adds `nonMinifiedRelease` (for generating) and
`benchmarkRelease` (for benchmarking). In the app, both get a `.benchmark` id suffix and include
`BenchmarkFixtureReceiver` from `app/src/benchmarkShared/`, which the benchmarks call from the shell
to delete the music cache without losing the music folders.

## Running

1. Install the app build and open it once to set the music folders.
2. Generate on an API 33+ emulator or device (or a rooted API 28+ one):
   `./gradlew :app:generateBaselineProfile`
3. Benchmark on a real device: `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest`

Gradle's connected tasks install into every user on the device and uninstall the app afterwards,
which also removes the music folders. On a device with a work profile, install the APKs with
`adb install --user 0 -r` and run the tests with `adb shell am instrument --user 0`, passing
`-e targetAppId <app id>`; results are written to `/sdcard/Android/media/org.oxycblt.auxio.baselineprofile/`.

On API 33 and below without root, Macrobenchmark resets compilation by reinstalling the app, which
deletes its data. There, pass `-e compilationMode ignore` and set the compilation state yourself
before each run:

- Without precompilation: `adb shell cmd package compile -f -m verify <app id>`
- With the baseline profile: reinstall the app with `adb install -r` (keeps its data; `cmd package compile --reset` needs root there), then
  `adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE <app id>/androidx.profileinstaller.ProfileInstallReceiver`,
  then `adb shell cmd package compile -f -m speed-profile <app id>`
