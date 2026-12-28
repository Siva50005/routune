package com.routune.app

import com.routune.app.demo.SampleDemoJourneys
import com.routune.app.presentation.settings.DemoJourneys
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class DemoModule {
    @Binds abstract fun demo(impl: SampleDemoJourneys): DemoJourneys
}
