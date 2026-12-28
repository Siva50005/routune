package com.routune.app.data.repository

import com.routune.app.data.database.MusicDao
import com.routune.app.data.database.MusicProviderEntity
import com.routune.app.data.database.toDomain
import com.routune.app.domain.model.ProviderCapability
import com.routune.app.domain.repository.ProviderRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class RoomProviderRepository @Inject constructor(private val dao: MusicDao) : ProviderRepository {
    override fun observeCapabilities(): Flow<List<ProviderCapability>> =
        dao.observeProviders().map { rows -> rows.map { it.toDomain() } }

    /** Once a player has reported something it is known to be able to, so later gaps don't clear it. */
    override suspend fun recordSighting(capability: ProviderCapability) {
        val known = dao.provider(capability.provider.name)
        dao.saveProvider(
            MusicProviderEntity(
                provider = capability.provider.name,
                lastSeenMs = capability.lastSeenMs,
                reportsTitle = capability.reportsTitle || known?.reportsTitle == true,
                reportsArtist = capability.reportsArtist || known?.reportsArtist == true,
                reportsArtwork = capability.reportsArtwork || known?.reportsArtwork == true,
                reportsDuration = capability.reportsDuration || known?.reportsDuration == true,
            ),
        )
    }
}
