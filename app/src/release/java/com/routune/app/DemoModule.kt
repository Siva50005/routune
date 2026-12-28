package com.routune.app

import com.routune.app.presentation.settings.DemoJourneys
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Release builds hold no sample data at all. */
@Module
@InstallIn(SingletonComponent::class)
object DemoModule {
    @Provides
    fun demo(): DemoJourneys = object : DemoJourneys {
        override val isAvailable = false
        override suspend fun add() = Unit
    }
}
