package com.waysync.app.core.network

import javax.inject.Provider
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

class AuthInterceptor(
    private val tokenStorage: TokenStorage,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val token = tokenStorage.accessToken()
        if (token.isNullOrBlank() || original.header("Authorization") != null) {
            return chain.proceed(original)
        }
        val authed = original.newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
        return chain.proceed(authed)
    }
}

class TokenAuthenticator(
    private val tokenStorage: TokenStorage,
    private val authApi: Provider<AuthApi>,
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= 2) return null
        val refresh = tokenStorage.refreshToken() ?: return null

        synchronized(this) {
            val latestAccess = tokenStorage.accessToken()
            val requestToken = response.request.header("Authorization")?.removePrefix("Bearer ")
            if (!latestAccess.isNullOrBlank() && latestAccess != requestToken) {
                return response.request.newBuilder()
                    .header("Authorization", "Bearer $latestAccess")
                    .build()
            }

            val refreshed = runCatching {
                authApi.get().refreshSync(RefreshRequestDto(refresh)).execute()
            }.getOrNull() ?: return null

            if (!refreshed.isSuccessful) {
                tokenStorage.clear()
                return null
            }
            val body = refreshed.body() ?: return null
            tokenStorage.saveTokens(body.accessToken, body.refreshToken)
            return response.request.newBuilder()
                .header("Authorization", "Bearer ${body.accessToken}")
                .build()
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
