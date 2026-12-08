package com.gramsetu.core.data.di

import com.gramsetu.core.data.local.DataStoreOnboardingRepository
import com.gramsetu.core.data.local.DataStoreSessionRepository
import com.gramsetu.core.data.local.RoomConsentRepository
import com.gramsetu.core.data.local.RoomProfileRepository
import com.gramsetu.core.domain.repository.ConsentRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.repository.SessionRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    @Singleton
    abstract fun bindOnboardingRepository(impl: DataStoreOnboardingRepository): OnboardingRepository

    @Binds
    @Singleton
    abstract fun bindProfileRepository(impl: RoomProfileRepository): ProfileRepository

    @Binds
    @Singleton
    abstract fun bindConsentRepository(impl: RoomConsentRepository): ConsentRepository

    @Binds
    @Singleton
    abstract fun bindSessionRepository(impl: DataStoreSessionRepository): SessionRepository
}
