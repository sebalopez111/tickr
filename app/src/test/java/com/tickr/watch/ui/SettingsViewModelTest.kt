package com.tickr.watch.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.tickr.watch.data.local.ConfigRepository
import com.tickr.watch.domain.model.LtrpGrant
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The screens rely on one contract: every mutation answers with a [Result] carrying the
 * repository's validation message, never an exception, so a form can show it inline and
 * stay put. These tests pin that down end to end against a real DataStore.
 */
class SettingsViewModelTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    private lateinit var store: DataStore<Preferences>
    private lateinit var config: ConfigRepository
    private lateinit var vm: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.Unconfined)) {
            File(tmp.newFolder(), "tickr.preferences_pb")
        }
        config = ConfigRepository(store)
        vm = SettingsViewModel(config)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // -- Instruments ---------------------------------------------------------

    @Test
    fun `adding an instrument normalises the symbol and keeps the chosen name`() =
        runTest(dispatcher.scheduler) {
            assertTrue(vm.addInstrument("  aapl ", "Apple").isSuccess)

            val saved = config.instruments.first()
            assertEquals(listOf("AAPL"), saved.map { it.symbol })
            assertEquals(listOf("Apple"), saved.map { it.displayName })
        }

    @Test
    fun `a duplicate symbol fails with a readable message instead of throwing`() =
        runTest(dispatcher.scheduler) {
            vm.addInstrument("MELI", "MercadoLibre").getOrThrow()

            val result = vm.addInstrument("meli", "Again")

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()!!.message!!.contains("MELI"))
            assertEquals(1, config.instruments.first().size)
        }

    @Test
    fun `a blank display name fails and nothing is persisted`() = runTest(dispatcher.scheduler) {
        val result = vm.addInstrument("NVDA", "   ")

        assertTrue(result.isFailure)
        assertTrue(config.instruments.first().isEmpty())
    }

    @Test
    fun `renaming an instrument updates only the display name`() = runTest(dispatcher.scheduler) {
        vm.addInstrument("MELI", "MercadoLibre").getOrThrow()
        vm.addInstrument("AAPL", "Apple").getOrThrow()

        assertTrue(vm.renameInstrument("meli", "MELI Inc").isSuccess)

        assertEquals(
            listOf("MELI" to "MELI Inc", "AAPL" to "Apple"),
            config.instruments.first().map { it.symbol to it.displayName },
        )
    }

    @Test
    fun `renaming a symbol that is not on the list fails`() = runTest(dispatcher.scheduler) {
        val result = vm.renameInstrument("TSLA", "Tesla")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("TSLA"))
    }

    @Test
    fun `moving a symbol reorders the watchlist`() = runTest(dispatcher.scheduler) {
        vm.addInstrument("AAA", "First").getOrThrow()
        vm.addInstrument("BBB", "Second").getOrThrow()
        vm.addInstrument("CCC", "Third").getOrThrow()

        assertTrue(vm.moveInstrument("AAA", 2).isSuccess)

        assertEquals(listOf("BBB", "CCC", "AAA"), config.instruments.first().map { it.symbol })
    }

    @Test
    fun `removing a symbol drops it from the watchlist`() = runTest(dispatcher.scheduler) {
        vm.addInstrument("AAA", "First").getOrThrow()
        vm.addInstrument("BBB", "Second").getOrThrow()

        assertTrue(vm.removeInstrument("AAA").isSuccess)

        assertEquals(listOf("BBB"), config.instruments.first().map { it.symbol })
    }

    // -- LTRP grants ---------------------------------------------------------

    @Test
    fun `saving a grant persists it and keeps the list sorted by year`() =
        runTest(dispatcher.scheduler) {
            assertTrue(vm.saveGrant(LtrpGrant(2024, 80_000.0, 1_700.0)).isSuccess)
            assertTrue(vm.saveGrant(LtrpGrant(2022, 120_000.0, 600.0)).isSuccess)

            assertEquals(listOf(2022, 2024), config.grants.first().map { it.year })
        }

    @Test
    fun `re-saving an existing year replaces it instead of duplicating`() =
        runTest(dispatcher.scheduler) {
            vm.saveGrant(LtrpGrant(2024, 80_000.0, 1_700.0)).getOrThrow()

            vm.saveGrant(LtrpGrant(2024, 90_000.0, 1_500.0)).getOrThrow()

            val grants = config.grants.first()
            assertEquals(1, grants.size)
            assertEquals(90_000.0, grants.single().amount, 0.0)
        }

    @Test
    fun `an out of range year fails with the allowed range in the message`() =
        runTest(dispatcher.scheduler) {
            val result = vm.saveGrant(LtrpGrant(1899, 10_000.0, 100.0))

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()!!.message!!.contains("1990"))
            assertTrue(config.grants.first().isEmpty())
        }

    @Test
    fun `a non positive amount or price fails`() = runTest(dispatcher.scheduler) {
        assertTrue(vm.saveGrant(LtrpGrant(2024, 0.0, 100.0)).isFailure)
        assertTrue(vm.saveGrant(LtrpGrant(2024, 10_000.0, -1.0)).isFailure)
        assertTrue(config.grants.first().isEmpty())
    }

    @Test
    fun `removing a grant drops only that year`() = runTest(dispatcher.scheduler) {
        vm.saveGrant(LtrpGrant(2022, 120_000.0, 600.0)).getOrThrow()
        vm.saveGrant(LtrpGrant(2024, 80_000.0, 1_700.0)).getOrThrow()

        assertTrue(vm.removeGrant(2022).isSuccess)

        assertEquals(listOf(2024), config.grants.first().map { it.year })
    }

    // -- Flow wiring ---------------------------------------------------------

    @Test
    fun `the exposed flows reach the screens once subscribed`() = runTest(dispatcher.scheduler) {
        vm.addInstrument("MELI", "MercadoLibre").getOrThrow()
        vm.saveGrant(LtrpGrant(2024, 80_000.0, 1_700.0)).getOrThrow()

        assertEquals(listOf("MELI"), vm.instruments.first { it.isNotEmpty() }.map { it.symbol })
        assertEquals(listOf(2024), vm.grants.first { it.isNotEmpty() }.map { it.year })
    }
}
