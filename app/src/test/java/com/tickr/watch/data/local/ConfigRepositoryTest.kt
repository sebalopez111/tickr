package com.tickr.watch.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.tickr.watch.domain.model.Instrument
import com.tickr.watch.domain.model.LtrpGrant
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Config persistence and validation: watchlist CRUD, LTRP grant upsert with year
 * ordering, input validation, and survival across repository instances (app restart).
 */
class ConfigRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var file: File
    private var scope: CoroutineScope? = null
    private lateinit var store: DataStore<Preferences>
    private lateinit var repo: ConfigRepository

    @Before
    fun setUp() {
        file = File(tmp.newFolder(), "config.preferences_pb")
        store = newStore()
        repo = ConfigRepository(store)
    }

    private fun newStore(): DataStore<Preferences> {
        val s = CoroutineScope(Dispatchers.Unconfined)
        scope = s
        return PreferenceDataStoreFactory.create(scope = s) { file }
    }

    // -- Instruments ---------------------------------------------------------

    @Test
    fun `starts empty`() = runBlocking {
        assertTrue(repo.instruments.first().isEmpty())
        assertTrue(repo.grants.first().isEmpty())
    }

    @Test
    fun `add normalizes symbol and keeps display name`() = runBlocking {
        repo.addInstrument("  meli ", "MercadoLibre")

        val instruments = repo.instruments.first()
        assertEquals(1, instruments.size)
        assertEquals(Instrument("MELI", "MercadoLibre"), instruments.single())
    }

    @Test
    fun `add rejects blank symbol, blank name and duplicates`() = runBlocking {
        repo.addInstrument("MELI", "MercadoLibre")

        assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.addInstrument("   ", "X") } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.addInstrument("AAPL", "  ") } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.addInstrument("meli", "Again") } }

        assertEquals(1, repo.instruments.first().size)
    }

    @Test
    fun `remove and rename only touch the target symbol`() = runBlocking {
        repo.addInstrument("MELI", "MercadoLibre")
        repo.addInstrument("AAPL", "Apple")

        repo.renameInstrument("aapl", "Apple Inc.")
        repo.removeInstrument("MELI")

        val instruments = repo.instruments.first()
        assertEquals(listOf(Instrument("AAPL", "Apple Inc.")), instruments)
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.renameInstrument("TSLA", "Tesla") } }
        assertEquals(1, repo.instruments.first().size)
        Unit
    }

    @Test
    fun `move reorders preserving membership`() = runBlocking {
        repo.addInstrument("MELI", "Meli")
        repo.addInstrument("AAPL", "Apple")
        repo.addInstrument("SPY", "S&P")

        repo.moveInstrument("SPY", 0)

        assertEquals(listOf("SPY", "MELI", "AAPL"), repo.instruments.first().map { it.symbol })
        // Out-of-range target clamps instead of throwing.
        repo.moveInstrument("SPY", 99)
        assertEquals(listOf("MELI", "AAPL", "SPY"), repo.instruments.first().map { it.symbol })
        // Unknown symbol is a no-op.
        repo.moveInstrument("NOPE", 0)
        assertEquals(listOf("MELI", "AAPL", "SPY"), repo.instruments.first().map { it.symbol })
    }

    // -- LTRP grants ---------------------------------------------------------

    @Test
    fun `upsert inserts and replaces by year keeping chronological order`() = runBlocking {
        repo.upsertGrant(LtrpGrant(2024, 10_000.0, 1_800.0))
        repo.upsertGrant(LtrpGrant(2023, 8_000.0, 1_200.0))
        repo.upsertGrant(LtrpGrant(2024, 12_000.0, 1_900.0))

        val grants = repo.grants.first()
        assertEquals(listOf(2023, 2024), grants.map { it.year })
        assertEquals(12_000.0, grants[1].amount, 0.0)
        assertEquals(1_900.0, grants[1].grantPrice, 0.0)
    }

    @Test
    fun `upsert rejects invalid grants`() = runBlocking {
        val bad = listOf(
            LtrpGrant(1989, 10_000.0, 1_800.0),
            LtrpGrant(2101, 10_000.0, 1_800.0),
            LtrpGrant(2024, 0.0, 1_800.0),
            LtrpGrant(2024, -5.0, 1_800.0),
            LtrpGrant(2024, Double.NaN, 1_800.0),
            LtrpGrant(2024, 10_000.0, 0.0),
            LtrpGrant(2024, 10_000.0, Double.POSITIVE_INFINITY),
        )
        bad.forEach { grant ->
            assertThrows("expected rejection for $grant", IllegalArgumentException::class.java) {
                runBlocking { repo.upsertGrant(grant) }
            }
        }
        assertTrue(repo.grants.first().isEmpty())
    }

    @Test
    fun `removeGrant deletes only that year`() = runBlocking {
        repo.upsertGrant(LtrpGrant(2023, 8_000.0, 1_200.0))
        repo.upsertGrant(LtrpGrant(2024, 10_000.0, 1_800.0))

        repo.removeGrant(2023)

        assertEquals(listOf(2024), repo.grants.first().map { it.year })
    }

    // -- Snapshot and durability --------------------------------------------

    @Test
    fun `snapshot returns both lists in one read`() = runBlocking {
        repo.addInstrument("MELI", "MercadoLibre")
        repo.upsertGrant(LtrpGrant(2024, 10_000.0, 1_800.0))

        val snapshot = repo.snapshot()

        assertEquals(listOf("MELI"), snapshot.instruments.map { it.symbol })
        assertEquals(listOf(2024), snapshot.grants.map { it.year })
    }

    @Test
    fun `config survives an app restart`() = runBlocking {
        repo.addInstrument("MELI", "MercadoLibre")
        repo.upsertGrant(LtrpGrant(2024, 10_000.0, 1_800.0))

        // Simulate process death: tear the store down, then reopen the same file.
        scope?.cancel()
        store = newStore()
        repo = ConfigRepository(store)

        assertEquals(listOf(Instrument("MELI", "MercadoLibre")), repo.instruments.first())
        assertEquals(listOf(LtrpGrant(2024, 10_000.0, 1_800.0)), repo.grants.first())
    }

    @Test
    fun `corrupted payload degrades to empty instead of crashing`() = runBlocking {
        store.edit {
            it[ConfigKeys.instruments] = "{not valid json"
            it[ConfigKeys.grants] = "[]]also not valid"
        }

        assertTrue(repo.instruments.first().isEmpty())
        assertTrue(repo.grants.first().isEmpty())

        // The repository can still write over the corruption.
        repo.addInstrument("MELI", "MercadoLibre")
        assertEquals(1, repo.instruments.first().size)
    }
}
