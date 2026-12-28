package com.routune.reference.storage

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Runs on the JVM: the bundled driver brings its own SQLite. */
@RunWith(RobolectricTestRunner::class)
class JourneyDaoTest {
    private lateinit var db: JourneyDatabase
    private lateinit var dao: JourneyDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder<JourneyDatabase>(ApplicationProvider.getApplicationContext<Context>())
            .setDriver(BundledSQLiteDriver())
            .build()
        dao = db.journeyDao()
    }

    @After
    fun tearDown() = db.close()

    private fun journey(id: String) = JourneyEntity(id, startedAt = 1, endedAt = null, distanceM = 0.0, status = "RECORDING")
    private fun point(id: String, at: Long) = RoutePointEntity(
        journeyId = id, segment = 0, latitude = 1.0, longitude = 2.0, accuracyM = 5f, wallTimeMs = at,
    )

    @Test
    fun recordPoint_updatesRouteAndDistance_andSurvivesAsActive() = runTest {
        dao.insertJourney(journey("j"))
        dao.recordPoint(point("j", 20), 12.5)
        dao.recordPoint(point("j", 10), 7.5)
        assertThat(dao.route("j").map { it.wallTimeMs }).containsExactly(10L, 20L).inOrder()
        assertThat(dao.activeJourney()!!.distanceM).isEqualTo(20.0)
    }

    @Test
    fun observing_emitsAfterEachWrite_andDeleteCascades() = runTest {
        dao.observeJourneys().test {
            assertThat(awaitItem()).isEmpty()
            dao.insertJourney(journey("j"))
            assertThat(awaitItem().single().tracks).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
        dao.recordPoint(point("j", 1), 1.0)
        dao.delete("j")
        assertThat(dao.route("j")).isEmpty()
    }
}
