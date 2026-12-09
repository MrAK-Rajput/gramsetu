package com.gramsetu.core.ai

import com.gramsetu.core.domain.audio.SpeechCoordinator
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CoreAiBindingsModule {
    @Binds
    @Singleton
    abstract fun bindOnDeviceSpeechEngine(impl: PackManifestOnDeviceSpeechEngine): OnDeviceSpeechEngine

    @Binds
    @Singleton
    abstract fun bindSpeechCoordinator(impl: TieredSpeechCoordinator): SpeechCoordinator
}

@Module
@InstallIn(SingletonComponent::class)
object CoreAiNetworkModule {
    @Provides
    @Singleton
    fun provideAssistantTranscribeApi(retrofit: Retrofit): AssistantTranscribeApi {
        return retrofit.create(AssistantTranscribeApi::class.java)
    }
}
