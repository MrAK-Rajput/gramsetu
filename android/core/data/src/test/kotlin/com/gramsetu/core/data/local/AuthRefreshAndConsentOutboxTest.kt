package com.gramsetu.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.remote.AuthApi
import com.gramsetu.core.data.remote.GramSetuPublicApi
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.model.ConsentMode
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.domain.repository.CaptureConsentInput
import com.gramsetu.core.domain.repository.LoginProfileInput
import com.gramsetu.core.domain.repository.LoginProfileResult
import com.gramsetu.core.domain.repository.RegisterProfileResult
import com.gramsetu.core.domain.repository.RegisterResidentInput
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@RunWith(RobolectricTestRunner::class)
class AuthRefreshAndConsentOutboxTest {
    private lateinit var context: Context
    private lateinit var database: GramSetuDatabase
    private lateinit var tokenStore: EncryptedTokenStore
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database =
            Room.inMemoryDatabaseBuilder(context, GramSetuDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        tokenStore = EncryptedTokenStore(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `online register, login, and eraseMyAccount persist and wipe JWT tokens and role`() =
        runTest {
            val tenantId = "0193a8f0-0000-7000-8000-000000000001"
            val retrofit =
                buildRetrofit { chain ->
                    val req = chain.request()
                    val body =
                        when {
                            req.url.encodedPath.endsWith("auth/register") ->
                                """
                                {"access_token":"acc-reg","refresh_token":"ref-reg-01234567890",
                                "expires_in":900,"role":"resident","tenant_id":"$tenantId"}
                                """.trimIndent()
                            req.url.encodedPath.endsWith("auth/login") ->
                                """
                                {"access_token":"acc-staff","refresh_token":"ref-stf-01234567890",
                                "expires_in":900,"role":"field_worker","tenant_id":"$tenantId"}
                                """.trimIndent()
                            req.url.encodedPath.endsWith("me") && req.method == "GET" ->
                                """
                                {"user_id":"srv-u-1","tenant_id":"$tenantId","username":"asha",
                                "display_name":"Asha Devi","language":"hi","ward":"Ward 1",
                                "role":"field_worker","status":"active"}
                                """.trimIndent()
                            req.url.encodedPath.endsWith("me") && req.method == "DELETE" ->
                                """{"status":"deleted","user_id":"srv-u-1"}"""
                            else -> "[]"
                        }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }

            val repo =
                RoomProfileRepository(
                    profileDao = database.profileDao(),
                    authApi = retrofit.create(AuthApi::class.java),
                    publicApi = retrofit.create(GramSetuPublicApi::class.java),
                    tokenStore = tokenStore,
                    json = json,
                )

            val reg =
                repo.registerResident(
                    RegisterResidentInput(
                        tenantId = tenantId,
                        username = "asha",
                        pin = "4321",
                        displayName = "Asha",
                        language = LanguageCode.HINDI,
                        ward = "Ward 1",
                        tenantName = "Rampur GP",
                    ),
                )
            assertTrue(reg is RegisterProfileResult.Success)
            val saved = (reg as RegisterProfileResult.Success).profile
            assertEquals("srv-u-1", saved.id)
            assertEquals("acc-reg", tokenStore.getTokens("srv-u-1")?.accessToken)

            val login = repo.login(LoginProfileInput(tenantId, "Rampur GP", "asha", "4321"))
            assertTrue(login is LoginProfileResult.Success)
            val logged = (login as LoginProfileResult.Success).profile
            assertEquals(UserRole.FIELD_WORKER, logged.role)
            assertEquals("acc-staff", tokenStore.getTokens("srv-u-1")?.accessToken)

            val erased = repo.eraseMyAccount()
            assertTrue(erased.isSuccess)
            assertNull(tokenStore.getTokens("srv-u-1"))
            assertNull(database.profileDao().getById("srv-u-1"))
        }

    @Test
    fun `recordConsent enqueues consent outbox item for batch sync`() =
        runTest {
            val consentRepo = RoomConsentRepository(database.consentDao(), null, null, null, null, json)
            val consent =
                consentRepo.recordConsent(
                    CaptureConsentInput(
                        tenantId = "gp-1",
                        operatorId = "op-1",
                        beneficiaryName = "Sita Devi",
                        purpose = "Filing",
                        mode = ConsentMode.VOICE,
                        consentGranted = true,
                    ),
                )
            val pending = database.outboxDao().getPendingItems(System.currentTimeMillis() + 1_000L)
            assertEquals(1, pending.size)
            assertEquals(consent.id, pending.single().entityUuid)
            assertEquals("consent", pending.single().entityType)
        }

    private fun buildRetrofit(interceptor: Interceptor): Retrofit {
        val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
        return Retrofit.Builder()
            .baseUrl("https://api.gramsetu.local/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }
}
