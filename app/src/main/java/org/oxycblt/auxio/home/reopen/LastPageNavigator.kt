/*
 * Copyright (c) 2026 Auxio Project
 * LastPageNavigator.kt is part of Auxio.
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
 
package org.oxycblt.auxio.home.reopen

import android.os.Bundle
import androidx.core.os.BundleCompat
import androidx.core.os.bundleOf
import androidx.navigation.FloatingWindow
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import org.oxycblt.musikr.Music

/**
 * Connects a [LastPageViewModel] to a [NavController].
 *
 * @param model The [LastPageViewModel] to report the open page to.
 */
class LastPageNavigator(private val model: LastPageViewModel) :
    NavController.OnDestinationChangedListener {
    /**
     * Open a page on top of the home view. Does nothing if something else was opened already.
     *
     * @param navController The [NavController] to open the page with.
     * @param page The page to open.
     */
    fun reopen(navController: NavController, page: LastPage) {
        model.finishReopen()
        val current = navController.currentDestination ?: return
        if (current.id != navController.graph.startDestinationId) {
            onDestinationChanged(
                navController,
                current,
                navController.currentBackStackEntry?.arguments,
            )
            return
        }
        val destination =
            navController.graph.firstOrNull { it.pageArgument == page.argument } ?: return
        navController.navigate(destination.id, bundleOf(page.argument to page.uid))
    }

    override fun onDestinationChanged(
        controller: NavController,
        destination: NavDestination,
        arguments: Bundle?,
    ) {
        // The page below a dialog is still open.
        if (destination is FloatingWindow) return
        model.remember(
            destination.pageArgument?.let { argument ->
                arguments
                    ?.let { BundleCompat.getParcelable(it, argument, Music.UID::class.java) }
                    ?.let { LastPage(argument, it) }
            },
        )
    }

    /** The name of the only argument of a page that shows one item, or null for anything else. */
    private val NavDestination.pageArgument: String?
        get() = if (this is FloatingWindow) null else arguments.keys.singleOrNull()
}
