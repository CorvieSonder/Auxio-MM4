/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistFolderSync.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.tree

import android.content.Context
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.oxycblt.auxio.music.MusicRepository
import org.oxycblt.auxio.util.withUriAccess
import org.oxycblt.musikr.Library
import org.oxycblt.musikr.Music
import org.oxycblt.musikr.Playlist
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.playlist.PossiblePaths
import timber.log.Timber as L

/**
 * Syncs playlists with a folder exported by MediaMonkey: playlists linked by their MediaMonkey ID
 * are updated in place instead of copied.
 *
 * First a [Plan] is made, so that the user can be asked how to handle playlists changed on both
 * sides and whether to delete playlists that MediaMonkey no longer has. Then the plan is applied.
 */
class PlaylistFolderSync
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val playlistTreeRepository: PlaylistTreeRepository,
    private val playlistSyncRepository: PlaylistSyncRepository,
    private val importer: PlaylistFolderImporter,
) {
    /** How to handle a playlist changed both here and in MediaMonkey since the last sync. */
    enum class ConflictChoice {
        OVERWRITE,
        SKIP,
        MERGE,
    }

    /** One incoming playlist and what will happen to it. */
    class Item(
        val name: String,
        val songs: List<Song>,
        /**
         * The song paths that MediaMonkey has. Unlike [songs] with the songs that the playlist had
         * here before but that are gone now, so that it stays known that MediaMonkey has them.
         */
        val paths: List<String>,
        val missing: Int,
        val ids: PlaylistIds,
        /** The playlist here to update, or null to create a new one. */
        val target: Playlist?,
        /**
         * The last state known to be in MediaMonkey, without songs that are gone here. Null if the
         * playlist was never synced.
         */
        val base: PlaylistState?,
        /** The [base] to compare names and songs with, see [knownBaseOf]. */
        val knownBase: PlaylistState?,
        /** Whether MediaMonkey confirmed that it applied the change that was last sent. */
        val confirmed: Boolean,
        /** The playlist's current state here. */
        val current: PlaylistState?,
        /** Whether the playlist was deleted here since the last sync; it is not recreated. */
        val deletedHere: Boolean,
        /** Whether this has its own file. A folder without one says nothing about songs. */
        val hasFile: Boolean,
        /** Whether it is a library playlist on either side; its songs come from its children. */
        val library: Boolean,
        val children: List<Item>,
    ) {
        val incomingPaths = songs.map(PlaylistSyncRepository::pathOf)

        /** What to do with the name and songs of the [target]. */
        val outcome =
            when {
                current == null || library -> SyncOutcome.TAKE
                !hasFile -> SyncOutcome.KEEP
                else -> syncOutcomeOf(knownBase, current, name, incomingPaths)
            }

        val isConflict: Boolean
            get() = outcome == SyncOutcome.ASK
    }

    /** A sync waiting for the user's answers. */
    class Plan(
        val scan: PlaylistFolderImporter.Scan,
        val parentUid: Music.UID?,
        val items: List<Item>,
        /** Linked playlists here that MediaMonkey no longer has. */
        val missing: List<Playlist>,
        /** Playlists that neither side has any more. */
        val gone: List<Music.UID>,
        /** Whether a full export could not be read completely, so [missing] is not known. */
        val incomplete: Boolean,
    ) {
        /** This plan with only [selected] of its missing playlists. */
        fun deleting(selected: List<Playlist>) =
            Plan(scan, parentUid, items, selected, gone, incomplete)

        val conflicts: List<Item>
            get() = flatten(items).filter { it.isConflict }

        private fun flatten(items: List<Item>): List<Item> = items.flatMap {
            listOf(it) + flatten(it.children)
        }
    }

    /** The outcome of a sync. */
    data class Result(
        val created: Int,
        val updated: Int,
        val conflicts: Int,
        val deleted: Int,
        val missingSongs: Int,
        /** See [Plan.incomplete]. */
        val incomplete: Boolean,
    )

    /**
     * Plan syncing the [selected] items of [scan] into [parent], wrapped in one playlist for the
     * folder if [wrap].
     */
    suspend fun plan(
        scan: PlaylistFolderImporter.Scan,
        selected: List<PlaylistDocument>,
        wrap: Boolean,
        parent: Playlist?,
    ): Plan? {
        return try {
            val links = playlistSyncRepository.links()
            val library = musicRepository.library ?: return null
            val planner = Planner(scan, links, playlistSyncRepository.sent(), library)
            val items =
                if (wrap) {
                    listOf(
                        planner.folderItem(
                            scan.folder,
                            scan.own,
                            selected.filter { it != scan.own },
                            parent,
                        ),
                    )
                } else {
                    planner.items(selected, parent)
                }
            val seen = if (scan.fullExport) idsOf(scan) else null
            val (here, gone) =
                seen
                    ?.let { links.values.filterNot(it::has) }
                    .orEmpty()
                    .partition { library.findPlaylist(it.playlistUid) != null }
            // Without a MediaMonkey ID, MediaMonkey never had it, so did not delete it.
            val missing =
                here.filter { it.mmId != null }.mapNotNull { library.findPlaylist(it.playlistUid) }
            Plan(
                scan,
                parent?.uid,
                items.filterNotNull(),
                missing,
                gone.map { it.playlistUid },
                incomplete = scan.fullExport && seen == null,
            )
        } catch (e: Exception) {
            L.e("Unable to plan the sync of ${scan.treeUri}")
            L.e(e.stackTraceToString())
            null
        }
    }

    /** The IDs of the playlists in an export. */
    private class SeenIds {
        val mmIds = mutableSetOf<Long>()
        val auxioIds = mutableSetOf<String>()

        fun has(link: PlaylistSyncLink) =
            link.mmId in mmIds || link.playlistUid.toString() in auxioIds
    }

    /**
     * The IDs in every playlist file of the full export [scan], also of those not selected. Null if
     * anything could not be read, as it is then not known which playlists MediaMonkey still has.
     */
    private fun idsOf(scan: PlaylistFolderImporter.Scan): SeenIds? {
        val resolver = context.contentResolver
        val seen = SeenIds()

        fun visit(documents: List<PlaylistDocument>) {
            for (document in documents) {
                if (document.isFolder) {
                    visit(PlaylistDocuments.listChildren(resolver, scan.treeUri, document.id))
                } else if (PlaylistDocuments.isPlaylistFile(document.name)) {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(scan.treeUri, document.id)
                    val ids = PlaylistIds.parse(PlaylistSyncRepository.readText(resolver, uri))
                    // They are at the end of the file, so without any it may be cut off.
                    check(ids.mmId != null || ids.auxioId != null) { "No IDs in ${document.name}" }
                    ids.mmId?.let(seen.mmIds::add)
                    ids.auxioId?.let(seen.auxioIds::add)
                }
            }
        }

        return try {
            visit(scan.items)
            seen
        } catch (e: Exception) {
            L.e("Unable to read the whole export, not looking for deleted playlists: $e")
            null
        }
    }

    private inner class Planner(
        val scan: PlaylistFolderImporter.Scan,
        val links: Map<Music.UID, PlaylistSyncLink>,
        val sent: Map<Music.UID, SentPlaylist>,
        library: Library,
    ) {
        private val claimed = mutableSetOf<Music.UID>()
        private val pathsHere = library.songs.mapTo(mutableSetOf(), PlaylistSyncRepository::pathOf)

        suspend fun items(documents: List<PlaylistDocument>, parent: Playlist?): List<Item> =
            documents.mapNotNull { document ->
                if (document.isFolder) {
                    val children =
                        PlaylistDocuments.listChildren(
                            context.contentResolver,
                            scan.treeUri,
                            document.id,
                        )
                    val own = importer.findOwn(document, children)
                    val rest =
                        children
                            .filter {
                                it != own &&
                                    (it.isFolder || PlaylistDocuments.isPlaylistFile(it.name))
                            }
                            .sortedWith(compareBy({ !it.isFolder }, { it.name.lowercase() }))
                    folderItem(document, own, rest, parent)
                } else {
                    fileItem(document, parent, listOf())
                }
            }

        suspend fun folderItem(
            folder: PlaylistDocument,
            own: PlaylistDocument?,
            rest: List<PlaylistDocument>,
            parent: Playlist?,
        ): Item? {
            if (own != null) {
                return fileItem(own, parent, rest)
            }
            // A folder without its own file: a playlist without songs or IDs.
            val target = findTarget(PlaylistIds(), folder.name, parent)
            return item(folder.name, listOf(), PlaylistIds(), target, false, rest)
        }

        private suspend fun fileItem(
            file: PlaylistDocument,
            parent: Playlist?,
            rest: List<PlaylistDocument>,
        ): Item? {
            val imported = importer.read(scan.treeUri, file) ?: return null
            val text =
                PlaylistSyncRepository.readText(
                    context.contentResolver,
                    DocumentsContract.buildDocumentUriUsingTree(scan.treeUri, file.id),
                )
            val ids = PlaylistIds.parse(text)
            val name = importer.nameOf(imported, file)
            val entries = imported.paths.zip(importer.resolve(imported, EntryInfo.parseAll(text)))
            return item(name, entries, ids, findTarget(ids, name, parent), true, rest)
        }

        private fun withSongsHere(state: PlaylistState) =
            state.copy(songs = state.songs.filter { it in pathsHere })

        private suspend fun item(
            name: String,
            entries: List<Pair<PossiblePaths, Song?>>,
            ids: PlaylistIds,
            found: Found,
            hasFile: Boolean,
            rest: List<PlaylistDocument>,
        ): Item {
            val target = found.playlist
            target?.let { claimed.add(it.uid) }
            val link = target?.let { links[it.uid] }?.let(PlaylistState::of)
            val change = target?.let { sent[it.uid] }
            val confirmed = change != null && change.changeId == ids.appliedId
            val lastSent = change?.let(PlaylistState::of)
            // Once applied, what was sent is the last state that both sides had.
            val base = (if (confirmed) lastSent else link)?.let(::withSongsHere)
            val linked = target != null && links[target.uid]?.mmId != null
            val had = link?.songs.orEmpty() + lastSent?.songs.orEmpty()
            val paths =
                pathsOf(
                    entries.map { (candidates, song) ->
                        IncomingEntry(
                            song?.let(PlaylistSyncRepository::pathOf),
                            candidates.mapNotNullTo(mutableSetOf()) { it.name?.lowercase() },
                        )
                    },
                    had.filter { it !in pathsHere }.distinct(),
                )
            val current = target?.let { playlistSyncRepository.stateOf(it) }
            val children = items(rest, target)
            return Item(
                name,
                entries.mapNotNull { it.second },
                paths,
                entries.count { it.second == null },
                ids,
                target,
                base,
                knownBaseOf(base, linked, confirmed, current, lastSent?.let(::withSongsHere)),
                confirmed,
                current,
                found.deletedHere,
                hasFile,
                ids.library || target?.let(playlistTreeRepository::isLibrary) == true,
                children,
            )
        }

        /**
         * The playlist here that an incoming playlist updates: by its ID here, then by its
         * MediaMonkey ID (both also find one that was deleted here), then (for playlists never
         * synced) by name among [parent]'s children.
         */
        private suspend fun findTarget(ids: PlaylistIds, name: String, parent: Playlist?): Found {
            val library = musicRepository.library ?: return Found(null, false)
            val uid = ids.auxioId?.let { Music.UID.fromString(it) }
            val byId = uid?.let(library::findPlaylist)
            if (byId != null && byId.uid !in claimed) return Found(byId, false)
            val link =
                uid?.let { links[it] }
                    ?: ids.mmId?.let { mmId -> links.values.find { it.mmId == mmId } }
            if (link != null) {
                val linked = library.findPlaylist(link.playlistUid)
                return if (linked != null && linked.uid !in claimed) Found(linked, false)
                else Found(null, linked == null)
            }
            val byName =
                withContext(Dispatchers.Main) {
                    playlistTreeRepository.childrenOf(parent).find {
                        it.name.raw == name && it.uid !in links && it.uid !in claimed
                    }
                }
            return Found(byName, false)
        }
    }

    private class Found(val playlist: Playlist?, val deletedHere: Boolean)

    /**
     * Apply [plan], handling conflicts by [choice] and deleting its missing playlists if [delete].
     */
    suspend fun apply(plan: Plan, choice: ConflictChoice, delete: Boolean): Result? =
        context.withUriAccess(plan.scan.treeUri) { applyPlan(plan, choice, delete) }

    private suspend fun applyPlan(plan: Plan, choice: ConflictChoice, delete: Boolean): Result? {
        return try {
            val applier = Applier(choice)
            val parent = plan.parentUid?.let { musicRepository.library?.findPlaylist(it) }
            for (item in plan.items) {
                applier.apply(item, parent)
            }
            var deleted = 0
            if (delete) {
                for (playlist in plan.missing) {
                    val current = musicRepository.library?.findPlaylist(playlist.uid) ?: continue
                    musicRepository.deletePlaylist(current)
                    deleted++
                }
                playlistSyncRepository.forget(plan.missing.map { it.uid })
            }
            playlistSyncRepository.forget(plan.gone)
            if (applier.report.isNotEmpty()) {
                writeReport(plan, applier.report.toString())
            }
            Result(
                applier.created,
                applier.updated,
                applier.conflicts,
                deleted,
                applier.missing,
                plan.incomplete,
            )
        } catch (e: Exception) {
            L.e("Unable to sync ${plan.scan.treeUri}")
            L.e(e.stackTraceToString())
            null
        }
    }

    private inner class Applier(val choice: ConflictChoice) {
        var created = 0
        var updated = 0
        var conflicts = 0
        var missing = 0
        val report = StringBuilder()

        suspend fun apply(item: Item, parent: Playlist?) {
            if (item.deletedHere) {
                L.d("${item.name} was deleted here since the last sync, not recreating it")
                return
            }
            missing += item.missing
            val playlist =
                if (item.target == null) create(item, parent) else update(item, item.target, parent)
            if (playlist != null) {
                saveLink(item, playlist, parent)
            }
            for (child in item.children) {
                apply(child, playlist ?: parent)
            }
        }

        /**
         * Remember what MediaMonkey has. If the [playlist] here differs from it, it still counts as
         * changed and is sent with the next export.
         */
        private suspend fun saveLink(item: Item, playlist: Playlist, parent: Playlist?) {
            val current = playlistSyncRepository.stateOf(playlist)
            val state =
                if (item.target == null) {
                    // Just created. Its name may have got a number.
                    current
                } else {
                    val songs =
                        when {
                            item.ids.library -> listOf()
                            !item.hasFile -> current.songs
                            else -> item.paths
                        }
                    PlaylistState(item.name, parent?.uid, songs)
                }
            playlistSyncRepository.save(listOf(state.toLink(playlist.uid, item.ids.mmId)))
            if (item.confirmed || state == current) {
                playlistSyncRepository.forgetSent(playlist.uid)
            }
        }

        private suspend fun create(item: Item, parent: Playlist?): Playlist? {
            // A library playlist's songs come from its children.
            val songs = if (item.ids.library) listOf() else item.songs
            val playlist = importer.create(item.name, songs, parent) ?: return null
            if (item.ids.library && parent == null) {
                withContext(Dispatchers.Main) {
                    playlistTreeRepository.setLibrary(listOf(playlist), true)
                }
            }
            created++
            return playlist
        }

        private suspend fun update(item: Item, target: Playlist, parent: Playlist?): Playlist? {
            val base = item.base
            val current = item.current ?: playlistSyncRepository.stateOf(target)
            var name = item.name
            var paths = item.incomingPaths
            val wasLibrary = playlistTreeRepository.isLibrary(target)
            if (item.library) {
                // Made a library playlist in MediaMonkey: its own songs went into a child there,
                // which comes as a child item. Stopped in MediaMonkey: it kept its songs there.
                // Either way the songs are taken as they come.
                if (item.ids.library) paths = listOf()
                if (base != null && item.name == base.name) name = current.name
            } else if (item.isConflict) {
                conflicts++
                if (choice != ConflictChoice.OVERWRITE) {
                    report(item, current)
                }
                when (choice) {
                    ConflictChoice.OVERWRITE -> {}
                    ConflictChoice.SKIP -> {
                        name = current.name
                        paths = current.songs
                    }
                    ConflictChoice.MERGE -> {
                        val known = item.knownBase
                        val nameChangedThere = known != null && item.name != known.name
                        name = if (nameChangedThere) item.name else current.name
                        paths = PlaylistMerge.merge(known?.songs ?: listOf(), current.songs, paths)
                    }
                }
            } else if (item.outcome == SyncOutcome.KEEP) {
                name = current.name
                paths = current.songs
            }

            if (name != current.name) {
                musicRepository.renamePlaylist(target, name)
            }
            if (paths != current.songs) {
                val bySong = (target.songs + item.songs).associateBy(PlaylistSyncRepository::pathOf)
                val fresh = musicRepository.library?.findPlaylist(target.uid) ?: return null
                musicRepository.rewritePlaylist(fresh, paths.mapNotNull { bySong[it] })
            }
            val fresh = musicRepository.library?.findPlaylist(target.uid) ?: return null
            // Follow MediaMonkey's nesting, unless only this side moved the playlist.
            if (base == null || base.parentUid != parent?.uid) {
                if (current.parentUid != parent?.uid) {
                    withContext(Dispatchers.Main) {
                        if (playlistTreeRepository.canMove(fresh, parent)) {
                            playlistTreeRepository.move(listOf(fresh), parent)
                        }
                    }
                }
            }
            val libraryChanged = item.ids.library != wasLibrary
            if (libraryChanged) {
                withContext(Dispatchers.Main) {
                    if (!item.ids.library) {
                        playlistTreeRepository.setLibrary(listOf(fresh), false)
                    } else if (playlistTreeRepository.parentOf(fresh) == null) {
                        playlistTreeRepository.setLibrary(listOf(fresh), true)
                    }
                }
            }
            if (name != current.name || paths != current.songs || libraryChanged) {
                updated++
            }
            return fresh
        }

        private fun report(item: Item, current: PlaylistState) {
            val here = current.songs.toSet()
            val there = item.incomingPaths.toSet()
            report.append("== ${current.name}")
            if (item.name != current.name) report.append(" (MediaMonkey: ${item.name})")
            report.append(" ==\n")
            report.append("Only on the phone:\n")
            current.songs.filter { it !in there }.forEach { report.append("  $it\n") }
            report.append("Only in MediaMonkey:\n")
            item.incomingPaths.filter { it !in here }.forEach { report.append("  $it\n") }
            val base = item.base
            if (
                base != null &&
                    PlaylistMerge.reordered(current.songs, base.songs) &&
                    PlaylistMerge.reordered(item.incomingPaths, base.songs)
            ) {
                report.append("Order changed on both sides.\n")
            }
            report.append("\n")
        }
    }

    private fun writeReport(plan: Plan, text: String) {
        val treeUri = plan.scan.treeUri
        val folderUri =
            DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
        val uri =
            DocumentsContract.createDocument(
                context.contentResolver,
                folderUri,
                "text/plain",
                "_conflicts.txt",
            ) ?: return
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
    }
}
