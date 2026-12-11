package com.waysync.app.core.data

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun auth(repository: FakeWaySyncRepository): AuthRepository
    @Binds abstract fun groups(repository: FakeWaySyncRepository): GroupRepository
    @Binds abstract fun trips(repository: FakeWaySyncRepository): TripRepository
    @Binds abstract fun safety(repository: FakeWaySyncRepository): SafetyRepository
    @Binds abstract fun settings(repository: FakeWaySyncRepository): SettingsRepository

    companion object {
        @Provides
        @Singleton
        fun provideSessionStorage(
            @ApplicationContext context: Context,
        ): SessionStorage = SharedPreferencesSessionStorage(context)

        @Provides
        @Singleton
        fun provideRepository(
            sessionStorage: SessionStorage,
        ) = FakeWaySyncRepository(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            sessionStorage = sessionStorage,
        )
    }
}
