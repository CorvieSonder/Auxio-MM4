/*
 * Copyright (c) 2026 Auxio Project
 * TagWriteModule.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.write

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

@Module
@InstallIn(SingletonComponent::class)
interface TagWriteModule {
    @Binds fun settings(tagWriteSettings: TagWriteSettingsImpl): TagWriteSettings

    @Binds fun writer(tagFileWriter: TagFileWriterImpl): TagFileWriter

    /** Allows the set of [PendingTagSource]s to be empty. */
    @Multibinds fun sources(): Set<PendingTagSource>

    /** Allows the set of [TagEditStore]s to be empty. */
    @Multibinds fun stores(): Set<TagEditStore>
}
