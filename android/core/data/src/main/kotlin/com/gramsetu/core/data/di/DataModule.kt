package com.gramsetu.core.data.di

import com.gramsetu.core.data.local.DataStoreOnboardingRepository
import com.gramsetu.core.data.local.DataStoreSessionRepository
import com.gramsetu.core.data.local.RoomConsentRepository
import com.gramsetu.core.data.local.RoomDeltaSyncRepository
import com.gramsetu.core.data.local.RoomFieldInspectionRepository
import com.gramsetu.core.data.local.RoomGrievanceTrackingRepository
import com.gramsetu.core.data.local.RoomHubRepository
import com.gramsetu.core.data.local.RoomOutboxRepository
import com.gramsetu.core.data.local.RoomProfileRepository
import com.gramsetu.core.data.security.RoomActiveBearerTokenProvider
import com.gramsetu.core.data.sync.RetrofitOutboxTransport
import com.gramsetu.core.data.sync.WorkManagerOutboxScheduler
import com.gramsetu.core.domain.repository.ActiveBearerTokenProvider
import com.gramsetu.core.domain.repository.ConsentRepository
import com.gramsetu.core.domain.repository.DeltaSyncRepository
import com.gramsetu.core.domain.repository.FieldInspectionRepository
import com.gramsetu.core.domain.repository.GrievanceTrackingRepository
import com.gramsetu.core.domain.repository.HubRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.OutboxRepository
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.repository.SessionRepository
import com.gramsetu.core.domain.sync.OutboxTransport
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

    @Binds
    @Singleton
    abstract fun bindOutboxRepository(impl: RoomOutboxRepository): OutboxRepository

    @Binds
    @Singleton
    abstract fun bindOutboxScheduler(impl: WorkManagerOutboxScheduler): OutboxScheduler

    @Binds
    @Singleton
    abstract fun bindOutboxTransport(impl: RetrofitOutboxTransport): OutboxTransport

    @Binds
    @Singleton
    abstract fun bindDeltaSyncRepository(impl: RoomDeltaSyncRepository): DeltaSyncRepository

    @Binds
    @Singleton
    abstract fun bindHubRepository(impl: RoomHubRepository): HubRepository

    @Binds
    @Singleton
    abstract fun bindGrievanceTrackingRepository(impl: RoomGrievanceTrackingRepository): GrievanceTrackingRepository

    @Binds
    @Singleton
    abstract fun bindActiveBearerTokenProvider(impl: RoomActiveBearerTokenProvider): ActiveBearerTokenProvider

    @Binds
    @Singleton
    abstract fun bindFieldInspectionRepository(impl: RoomFieldInspectionRepository): FieldInspectionRepository
}
