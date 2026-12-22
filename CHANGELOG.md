# Changelog

Auxio-MM4's own changes. For upstream Auxio's history, see [Auxio's changelog](https://github.com/OxygenCobalt/Auxio/blob/dev/CHANGELOG.md).

## 4.1.5-mm4.4

- **Queue modes:** extend the queue automatically by genre/artist/randomly, play a random library song in between each song, or stop playing after the current song (long-press repeat or shuffle to see these). More coming in future. Inspired by [Symfonium](https://symfonium.app/) features, with no code taken & no names used.
- Queue modes are saved on app restart, but turn off when going to another song selection. They also give descriptive errors in places where they wouldn't work (e.g. no genres on a song).
- Songs added by a queue mode or by you (play next, add to queue) are marked "Added" in the queue.
- **New toggle in settings:** Remove random songs when turned off (for "Random song in between", on by default)
- Backups now include the queue & its modes. Restoring one replaces the current queue; older backups leave it alone.
- **Search by genre or mood:** pick several & find songs that have all of them (AND) or any of them (OR).
- **New toggle in settings:** When searching, either play just that song or all songs in search results
- **Faster app startup** (baseline profile, based on [Gramophone](https://github.com/FoedusProgramme/Gramophone)'s module).
- Fixed some crashes missed in earlier releases! ("Save queue" & "Go to genre" from Now Playing)

No change in library format.

## 4.1.5-mm4.3

FIRST BIG REBASE WOOO!! Planning to do one of these every month using the dev branch of upstream. So some upstream features & fixes may be a little untested, but no big deal because it's not like anyone uses this but me & maybe one other person lol. 

Disclosure: I did about half the rebase work myself, with the help of git-assembler & rerere. A lot of the actual conflict work (catching commas that changed upstream, moving code around, etc) was done by Claude, while I did the actual git work. It's a small start towards hopefully managing & working on this fork by myself with minimal AI intervention. Now, changelog:

Rebased latest upstream Auxio (same version, 20 new commits). No new fork features. No change in library format.

### From upstream
- Faster queue creation when starting playback
- Fixes for possible playback malfunctions
- M3U playlists: file paths with special characters are read correctly on import; a crash on export is fixed
- Songs with several title values show them joined instead of only the first
- Wavy progress bar follows the system animation setting & turns off properly when animations are disabled
- Fast-scroll popup fix
- Sorting songs by date refined
- Crash fixes in the queue list & when reading file paths from documents
- Newer Media3 & other libraries

### Fork features that could have been affected
These were adapted to upstream's changes. They shoooould work as before, but they're the first places to look if something feels wrong:
- **Crossfade, true gapless, resume position on long songs:** tested working on all.
- **Sleep timer fade:** not yet tested, but should be fine.
- **Now Playing bar, speed & pitch, quick settings sheet, reshuffle:** tested working.
- **Queue for the lock screen, Bluetooth & Android Auto (100 songs around the current one):** everything except android auto tested working.
- **Composer, Mood, Grouping & custom tag tabs:** tested working.
- **Select all / invert on the tag tabs, deleting songs & playlists from the selection bar, empty playlists selectable:** tested working.
- **Playlist sort & rating filter in the playlist sort dialog:** tested working.
- **Nested playlists & playlist folders:** seemed fine, call it tested working.
- **Playlist export/import & MediaMonkey 4 sync:** untested as of the moment, should be fine.
- **Song menu (ringtone, rating, mood):** tested working.
- **ReplayGain with crossfade:** tested working.
- **Fast scrolling:** tested working.

### Changed
- Fork-only glue code between features now lives on its own branch, so future upstream updates keep it

Important: PLEASE report any issues, & I will release a .1 apk post-haste!

*drafted by AI, rewritten by human*

## 4.1.5-mm4.2

Loading speed. Still based on Auxio 4.1.5. The first launch after updating does one full rescan, because the stored library data changed format.

### Faster
- The library from the last session shows straight away at startup while the real scan runs behind it (upstream PR [#1499](https://github.com/OxygenCobalt/Auxio/pull/1499))
- Faster loading of an already scanned library: names are no longer transliterated one by one, & the file walk runs alongside the rest of the loading (upstream PR [#1488](https://github.com/OxygenCobalt/Auxio/pull/1488))
- System mode (Android 11+): the full check at startup is skipped when the system's music database hasn't changed (restart ~18 s → ~4 s on ~8,000 songs)
- Names are reused within a load
- Loading progress updates at most every 100 ms (full rescan ~34 s → ~28 s)
- Faster song ID creation
- Smooth fast-scroll dragging on large libraries; covers load on a limited number of threads (upstream PR [#1437](https://github.com/OxygenCobalt/Auxio/pull/1437))
- Lock screen, Bluetooth & Android Auto get the 100 songs around the current one instead of the whole queue (upstream PR [#1437](https://github.com/OxygenCobalt/Auxio/pull/1437); the Tonewise fork does the same)

### Changed
- The Folder & System loading options say in bold which is slower but more reliable & which is faster but less reliable
- Bug report links, issue templates & the About screen point to Auxio-MM4
- Removed upstream's sponsor button, `fastlane/` & version history

## 4.1.5-mm4.1

First version of the fork, based on Auxio 4.1.5. See the [README](README.md#added-in-this-fork) for details of each feature.

### Added
- Nested playlists, library playlists, per-playlist sort, folder export & import, two-way sync with MediaMonkey 4, autoplaylists
- Ratings (POPM, with a choice of source & scale), Composer, Mood & Grouping tabs, MediaMonkey custom fields, editing moods & ratings & writing them into files
- Playback speed & pitch, sleep timer, crossfade, true gapless, resume for long songs, Now Playing bar with configurable buttons, landscape Now Playing, lyrics page
- Select all / invert selection, delete songs, set as ringtone, search in Settings, settings backup & restore, listened status export

### Faster
- Faster exit from Settings
