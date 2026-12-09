package com.gramsetu.core.data.di

import com.gramsetu.core.data.remote.DeltaSyncApi
import com.gramsetu.core.data.remote.GramSetuPublicApi
import com.gramsetu.core.data.remote.GrievanceSyncApi
import com.gramsetu.core.data.remote.GrievanceTrackingApi
import com.gramsetu.core.data.remote.InspectionApi
import com.gramsetu.core.data.remote.MediaUploadApi
import com.gramsetu.core.data.remote.PanchayatHubApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideJson(): Json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

    @Provides
    @Singleton
    fun provideRetrofit(
        @Named("apiBaseUrl") baseUrl: String,
        okHttpClient: OkHttpClient,
        json: Json,
    ): Retrofit {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @Provides
    @Singleton
    fun providePublicApi(retrofit: Retrofit): GramSetuPublicApi = retrofit.create(GramSetuPublicApi::class.java)

    @Provides
    @Singleton
    fun provideGrievanceSyncApi(retrofit: Retrofit): GrievanceSyncApi = retrofit.create(GrievanceSyncApi::class.java)

    @Provides
    @Singleton
    fun provideDeltaSyncApi(retrofit: Retrofit): DeltaSyncApi = retrofit.create(DeltaSyncApi::class.java)

    @Provides
    @Singleton
    fun provideMediaUploadApi(retrofit: Retrofit): MediaUploadApi = retrofit.create(MediaUploadApi::class.java)

    @Provides
    @Singleton
    fun providePanchayatHubApi(retrofit: Retrofit): PanchayatHubApi = retrofit.create(PanchayatHubApi::class.java)

    @Provides
    @Singleton
    fun provideGrievanceTrackingApi(retrofit: Retrofit): GrievanceTrackingApi {
        return retrofit.create(GrievanceTrackingApi::class.java)
    }

    @Provides
    @Singleton
    fun provideInspectionApi(retrofit: Retrofit): InspectionApi {
        return retrofit.create(InspectionApi::class.java)
    }
}
