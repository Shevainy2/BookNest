package com.booknest.app.di

import com.booknest.app.data.metadata.AuthorTodayApi
import com.booknest.app.data.metadata.AuthorTodayAdapter
import com.booknest.app.data.metadata.FantasyWorldsApi
import com.booknest.app.data.metadata.FantasyWorldsAdapter
import com.booknest.app.data.metadata.FlibustaApi
import com.booknest.app.data.metadata.FlibustaAdapter
import com.booknest.app.data.metadata.LitmirApi
import com.booknest.app.data.metadata.LitmirAdapter
import com.booknest.app.data.metadata.LitnetApi
import com.booknest.app.data.metadata.LitnetAdapter
import com.booknest.app.data.metadata.MemoryCookieJar
import com.booknest.app.data.metadata.RoyallibApi
import com.booknest.app.data.metadata.RoyallibAdapter
import com.booknest.app.data.metadata.SearchfloorAdapter
import com.booknest.app.data.metadata.SearchfloorApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

const val BOOKNEST_METADATA_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) BookNest/1.0 (personal library metadata search)"

/**
 * Network clients for public catalogue pages. No account credentials, write requests or
 * paywall bypasses are used; all failures are returned to the UI as data.
 */
@Module
@InstallIn(SingletonComponent::class)
object MetadataNetworkModule {
    @Provides
    @Singleton
    fun provideMetadataHttpClient(cookieJar: MemoryCookieJar): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .cookieJar(cookieJar)
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("User-Agent", BOOKNEST_METADATA_USER_AGENT)
                        .header("Accept-Language", "ru-RU,ru;q=0.9,uk;q=0.8,en;q=0.7")
                        .build()
                )
            }
            .build()

    private fun retrofit(baseUrl: String, client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides @Singleton
    fun provideAuthorTodayApi(client: OkHttpClient): AuthorTodayApi =
        retrofit(AuthorTodayAdapter.BASE_URL, client).create(AuthorTodayApi::class.java)

    @Provides @Singleton
    fun provideSearchfloorApi(client: OkHttpClient): SearchfloorApi =
        retrofit(SearchfloorAdapter.BASE_URL, client).create(SearchfloorApi::class.java)

    @Provides @Singleton
    fun provideLitmirApi(client: OkHttpClient): LitmirApi =
        retrofit(LitmirAdapter.BASE_URL, client).create(LitmirApi::class.java)

    @Provides @Singleton
    fun provideLitnetApi(client: OkHttpClient): LitnetApi =
        retrofit(LitnetAdapter.BASE_URL, client).create(LitnetApi::class.java)

    @Provides @Singleton
    fun provideRoyallibApi(client: OkHttpClient): RoyallibApi =
        retrofit(RoyallibAdapter.BASE_URL, client).create(RoyallibApi::class.java)

    @Provides @Singleton
    fun provideFlibustaApi(client: OkHttpClient): FlibustaApi =
        retrofit(
            FlibustaAdapter.BASE_URL,
            client.newBuilder()
                .readTimeout(25, TimeUnit.SECONDS)
                .callTimeout(35, TimeUnit.SECONDS)
                .build()
        ).create(FlibustaApi::class.java)

    @Provides @Singleton
    fun provideFantasyWorldsApi(client: OkHttpClient): FantasyWorldsApi =
        retrofit(FantasyWorldsAdapter.BASE_URL, client).create(FantasyWorldsApi::class.java)
}
