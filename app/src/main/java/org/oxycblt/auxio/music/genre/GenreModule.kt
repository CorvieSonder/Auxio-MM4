/*
 * Copyright (c) 2026 Auxio Project
 * GenreModule.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.genre

import android.content.Context
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton
import org.oxycblt.auxio.music.retag.SongDataStore
import org.oxycblt.auxio.music.write.PendingTagSource
import org.oxycblt.auxio.music.write.TagEditStore

@Module
@InstallIn(SingletonComponent::class)
interface GenreModule {
    @Binds fun repository(genreRepository: GenreRepositoryImpl): GenreRepository

    @Binds @IntoSet fun pendingTags(source: GenrePendingSource): PendingTagSource

    @Binds @IntoSet fun edits(genreRepository: GenreRepositoryImpl): TagEditStore

    @Binds @IntoSet fun songData(genreRepository: GenreRepositoryImpl): SongDataStore
}

@Module
@InstallIn(SingletonComponent::class)
class GenreRoomModule {
    @Singleton
    @Provides
    fun database(@ApplicationContext context: Context) =
        Room.databaseBuilder(context.applicationContext, GenreDatabase::class.java, "genres.db")
            .addMigrations(EditedGenres.MIGRATION_1_2)
            .build()

    @Provides fun genreDao(database: GenreDatabase) = database.genreDao()
}
