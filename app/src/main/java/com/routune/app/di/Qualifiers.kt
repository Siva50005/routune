package com.routune.app.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

/** Lives as long as the process, for work that must finish even if the screen that asked for it is gone. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
