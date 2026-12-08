package com.gramsetu.app.di

import android.content.Context
import com.gramsetu.app.BuildConfig
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.audio.NoticeAudioPlayer
import com.gramsetu.core.ui.audio.AndroidNoticeAudioPlayer
import com.gramsetu.core.ui.audio.AndroidTextToSpeechPlayer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppConfigModule {
    @Provides
    @Named("apiBaseUrl")
    fun provideApiBaseUrl(): String = BuildConfig.API_BASE_URL

    @Provides
    @Singleton
    fun provideAudioPromptPlayer(
        @ApplicationContext context: Context,
    ): AudioPromptPlayer = AndroidTextToSpeechPlayer(context)

    @Provides
    @Singleton
    fun provideNoticeAudioPlayer(): NoticeAudioPlayer = AndroidNoticeAudioPlayer()
}
