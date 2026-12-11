package com.waysync.app.core.data

import android.content.Context
import com.waysync.app.core.network.AuthApi
import com.waysync.app.core.network.TokenStorage
import com.waysync.app.core.network.TripWebSocketClient
import com.waysync.app.core.network.WaySyncApi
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
    @Binds abstract fun auth(repository: NetworkAuthRepository): AuthRepository
    @Binds abstract fun groups(repository: NetworkGroupRepository): GroupRepository
    @Binds abstract fun trips(repository: NetworkTripRepository): TripRepository
    @Binds abstract fun safety(repository: NetworkSafetyRepository): SafetyRepository
    @Binds abstract fun settings(repository: FakeWaySyncRepository): SettingsRepository

    companion object {
        @Provides
        @Singleton
        fun provideSessionStorage(
            @ApplicationContext context: Context,
        ): SessionStorage = SharedPreferencesSessionStorage(context)

        @Provides
        @Singleton
        fun provideFakeRepository(
            sessionStorage: SessionStorage,
        ) = FakeWaySyncRepository(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            sessionStorage = sessionStorage,
        )

        @Provides
        @Singleton
        fun provideNetworkAuthRepository(
            authApi: AuthApi,
            api: WaySyncApi,
            tokenStorage: TokenStorage,
            sessionStorage: SessionStorage,
            fallback: FakeWaySyncRepository,
        ) = NetworkAuthRepository(
            authApi = authApi,
            api = api,
            tokenStorage = tokenStorage,
            sessionStorage = sessionStorage,
            fallback = fallback,
        )

        @Provides
        @Singleton
        fun provideLocalCache(
            @ApplicationContext context: Context,
            json: kotlinx.serialization.json.Json,
        ): WaySyncLocalCache = SharedPreferencesLocalCache(context, json)

        @Provides
        @Singleton
        fun provideNetworkGroupRepository(
            api: WaySyncApi,
            tokenStorage: TokenStorage,
            fallback: FakeWaySyncRepository,
            authRepository: NetworkAuthRepository,
            localCache: WaySyncLocalCache,
        ) = NetworkGroupRepository(
            api = api,
            tokenStorage = tokenStorage,
            fallback = fallback,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            userFlow = authRepository.currentUser,
            localCache = localCache,
        )

        @Provides
        @Singleton
        fun provideNetworkTripRepository(
            @ApplicationContext context: Context,
            api: WaySyncApi,
            tokenStorage: TokenStorage,
            wsClient: TripWebSocketClient,
            fallback: FakeWaySyncRepository,
            authRepository: NetworkAuthRepository,
            localCache: WaySyncLocalCache,
        ) = NetworkTripRepository(
            context = context,
            api = api,
            tokenStorage = tokenStorage,
            wsClient = wsClient,
            fallback = fallback,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            userFlow = authRepository.currentUser,
            localCache = localCache,
        )

        @Provides
        @Singleton
        fun provideNetworkSafetyRepository(
            api: WaySyncApi,
            tokenStorage: TokenStorage,
            wsClient: TripWebSocketClient,
            tripSession: com.waysync.app.core.location.TripSession,
            tripRepository: NetworkTripRepository,
        ) = NetworkSafetyRepository(
            api = api,
            tokenStorage = tokenStorage,
            wsClient = wsClient,
            tripSession = tripSession,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            tripsFlow = tripRepository.trips,
        )
    }
}
