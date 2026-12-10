package com.twkevinzhang.newshub.ui.settings

import androidx.compose.ui.unit.dp
import com.twkevinzhang.data.AiCacheRepository
import com.twkevinzhang.newshub.ai.AiConfig
import com.twkevinzhang.newshub.ai.AiConfigStore
import com.twkevinzhang.newshub.ai.AiError
import com.twkevinzhang.newshub.ai.FakeAiCacheRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiSettingsViewModelTest {
    private var stored: String? = null
    private var writeFails = false
    private val store = AiConfigStore(
        read = { stored },
        write = { if (writeFails) error("disk") else stored = it },
        erase = { stored = null },
    )
    private var cacheCleared = 0
    private var cacheFails = false
    private var cacheGate: CompletableDeferred<Unit>? = null
    private val cache: AiCacheRepository = object : AiCacheRepository by FakeAiCacheRepository() {
        override suspend fun clearAll() {
            cacheGate?.await()
            if (cacheFails) error("db")
            cacheCleared++
        }
    }
    private var listModels: suspend (AiConfig) -> List<String> = { listOf("a", "b") }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = AiSettingsViewModel(store, { listModels(it) }, cache)

    private fun AiSettingsViewModel.fill(url: String = "https://a.test", token: String = "t", model: String = "m") {
        onUrlChange(url)
        onTokenChange(token)
        onModelChange(model)
    }

    @Test
    fun init_showsSavedConfig() {
        store.save(AiConfig("https://a.test", "t", "m", "id", "secret"))

        val viewModel = viewModel()

        assertEquals("https://a.test", viewModel.url)
        assertEquals("t", viewModel.token)
        assertEquals("m", viewModel.model)
        assertEquals("id", viewModel.cfClientId)
        assertEquals("secret", viewModel.cfClientSecret)
    }

    @Test
    fun save_validStoresNormalizedConfig() {
        val viewModel = viewModel()
        viewModel.fill(url = " https://a.test/v1/ ")

        viewModel.save()

        assertEquals(AiSettingsStatus.Saved, viewModel.status)
        assertEquals("https://a.test", store.config.value?.baseUrl)
        assertEquals("https://a.test", viewModel.url)
    }

    @Test
    fun save_invalidShowsError_keepsOldConfig() {
        val old = AiConfig("https://old.test", "t", "m")
        store.save(old)
        val viewModel = viewModel()

        listOf(
            { viewModel.fill(url = "http://a.test") },
            { viewModel.fill(token = "") },
            { viewModel.fill(model = " ") },
        ).forEach { edit ->
            edit()
            viewModel.save()

            assertEquals(AiSettingsStatus.Invalid, viewModel.status)
            assertEquals(old, store.config.value)
        }
    }

    @Test
    fun save_requiredAllBlankClearsConfig() {
        store.save(AiConfig("https://old.test", "t", "m", "id", "secret"))
        val viewModel = viewModel()
        viewModel.fill(url = " ", token = "", model = "")

        viewModel.save()

        assertEquals(AiSettingsStatus.Cleared, viewModel.status)
        assertNull(store.config.value)
        assertEquals("", viewModel.cfClientSecret)
    }

    @Test
    fun save_writeFailureShowsError() {
        writeFails = true
        val viewModel = viewModel()
        viewModel.fill()

        viewModel.save()

        assertEquals(AiSettingsStatus.SaveFailed, viewModel.status)
        assertNull(store.config.value)
    }

    @Test
    fun testConnection_fillsModels() {
        var asked: AiConfig? = null
        listModels = { asked = it; listOf("a", "b") }
        val viewModel = viewModel()
        viewModel.fill(model = "")

        viewModel.testConnection()

        assertEquals(listOf("a", "b"), viewModel.models)
        assertEquals(AiSettingsStatus.Connected, viewModel.status)
        assertEquals("https://a.test", asked?.baseUrl)
        assertEquals("", viewModel.model)
        assertNull(store.config.value)
    }

    @Test
    fun testConnection_auth_showsAuthError() {
        listModels = { throw AiError.Auth }
        val viewModel = viewModel()
        viewModel.fill()

        viewModel.testConnection()

        assertEquals(AiSettingsStatus.AuthFailed, viewModel.status)
        assertEquals(false, viewModel.testing)
    }

    @Test
    fun testConnection_mapsOtherErrors() {
        val viewModel = viewModel()
        viewModel.fill()

        mapOf(
            AiError.Network to AiSettingsStatus.Unreachable,
            AiError.RateLimited to AiSettingsStatus.RateLimited,
            AiError.BadResponse to AiSettingsStatus.BadResponse,
            AiError.Http(500) to AiSettingsStatus.ServerError,
        ).forEach { (error, status) ->
            listModels = { throw error }

            viewModel.testConnection()

            assertEquals(status, viewModel.status)
        }
    }

    @Test
    fun testConnection_invalidDoesNotRequest() {
        listModels = { error("must not be called") }
        val viewModel = viewModel()
        viewModel.fill(url = "http://a.test")

        viewModel.testConnection()

        assertEquals(AiSettingsStatus.Invalid, viewModel.status)
    }

    @Test
    fun cancelTest_stopsWaiting() {
        val reply = CompletableDeferred<List<String>>()
        listModels = { reply.await() }
        val viewModel = viewModel()
        viewModel.fill()
        viewModel.testConnection()
        assertEquals(true, viewModel.testing)

        viewModel.cancelTest()
        reply.complete(listOf("a"))

        assertEquals(false, viewModel.testing)
        assertNull(viewModel.status)
        assertEquals(emptyList<String>(), viewModel.models)
    }

    @Test
    fun editingConnectionFieldDropsPendingTestAndModels() {
        val viewModel = viewModel()
        viewModel.fill()
        viewModel.testConnection()

        viewModel.onTokenChange("other")

        assertEquals(emptyList<String>(), viewModel.models)
        assertNull(viewModel.status)

        val reply = CompletableDeferred<List<String>>()
        listModels = { reply.await() }
        viewModel.testConnection()
        viewModel.onUrlChange("https://b.test")
        reply.complete(listOf("a"))

        assertEquals(false, viewModel.testing)
        assertEquals(emptyList<String>(), viewModel.models)
    }

    @Test
    fun clearConfig_disablesAndEmptiesForm() {
        store.save(AiConfig("https://a.test", "t", "m"))
        val viewModel = viewModel()

        viewModel.clearConfig()

        assertNull(store.config.value)
        assertEquals("", viewModel.url)
        assertEquals("", viewModel.token)
        assertEquals("", viewModel.model)
        assertEquals(AiSettingsStatus.Cleared, viewModel.status)
    }

    @Test
    fun clearCache_reportsResult() {
        val viewModel = viewModel()

        viewModel.clearCache()

        assertEquals(1, cacheCleared)
        assertEquals(AiSettingsStatus.Cleared, viewModel.status)

        cacheFails = true
        viewModel.clearCache()

        assertEquals(AiSettingsStatus.ClearFailed, viewModel.status)
    }

    @Test
    fun clearCache_lateResultDoesNotOverwriteNewerStatus() {
        val gate = CompletableDeferred<Unit>()
        cacheGate = gate
        val viewModel = viewModel()
        viewModel.fill()
        viewModel.clearCache()

        viewModel.testConnection()
        gate.complete(Unit)

        assertEquals(1, cacheCleared)
        assertEquals(AiSettingsStatus.Connected, viewModel.status)
    }

    @Test
    fun imeBottomPadding_subtractsBottomOverlay() {
        assertEquals(220.dp, imeBottomPadding(ime = 300.dp, bottomOverlay = 80.dp))
        assertEquals(0.dp, imeBottomPadding(ime = 0.dp, bottomOverlay = 80.dp))
    }
}
