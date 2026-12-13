package com.gramsetu.core.data.sync

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkManagerOutboxSchedulerTest {
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val config =
            Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @Test
    fun `schedules unique connected one-time sync without duplicate polling`() {
        val scheduler = WorkManagerOutboxScheduler(context)

        scheduler.scheduleImmediateOrWhenOnline()
        scheduler.scheduleImmediateOrWhenOnline()

        val workInfos = WorkManager.getInstance(context).getWorkInfosForUniqueWork("gramsetu_outbox_sync").get()
        assertEquals(1, workInfos.size)
        val info = workInfos.first()
        assertFalse(info.state == WorkInfo.State.CANCELLED)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertEquals(0L, info.periodicityInfo?.repeatIntervalMillis ?: 0L)
    }
}
