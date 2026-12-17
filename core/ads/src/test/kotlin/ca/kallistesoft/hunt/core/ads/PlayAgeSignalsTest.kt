package ca.kallistesoft.hunt.core.ads

import android.app.Activity
import android.content.Context
import ca.kallistesoft.hunt.core.testing.ScreenshotDevice
import com.google.android.gms.tasks.Tasks
import com.google.android.play.agesignals.AgeSignalsAccessResult
import com.google.android.play.agesignals.AgeSignalsManager
import com.google.android.play.agesignals.AgeSignalsResult
import com.google.android.play.agesignals.ApplicableAgeFeaturesResult
import com.google.android.play.agesignals.model.AgeRangeSource
import com.google.android.play.agesignals.model.AgeSignalsStatus
import com.google.android.play.agesignals.model.ApplicableAgeFeature
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The Play adapter (the Age Signals library mocked) and the group kept in preferences. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ScreenshotDevice.SDK])
class PlayAgeSignalsTest {
    private val activity = mockk<Activity>()
    private val play = mockk<AgeSignalsManager>()

    private fun applicable(vararg features: Int) {
        every { play.getApplicableAgeFeatures(any()) } returns
            Tasks.forResult(ApplicableAgeFeaturesResult.builder().setFeatures(features.toSet()).build())
    }

    private fun access(status: Int) {
        every { play.requestAgeSignalsAccess(any()) } returns
            Tasks.forResult(AgeSignalsAccessResult.builder().setAgeSignalsStatus(status).build())
    }

    private fun result(source: Int?, lower: Int?, upper: Int?) {
        every { play.checkAgeSignals(any()) } returns Tasks.forResult(
            AgeSignalsResult.builder().setAgeRangeSource(source).setAgeLower(lower).setAgeUpper(upper).build(),
        )
    }

    @Test
    fun `outside the mandatory regions nothing is asked, so Play shows no prompt`() = runTest {
        applicable()
        assertNull(PlayAgeSignalSource { play }.ask(activity))
        verify(exactly = 0) { play.requestAgeSignalsAccess(any()) }
    }

    @Test
    fun `not shared means no signal`() = runTest {
        applicable(ApplicableAgeFeature.MANDATORY_SHARING)
        access(AgeSignalsStatus.NOT_SHARED)
        assertNull(PlayAgeSignalSource { play }.ask(activity))
        verify(exactly = 0) { play.checkAgeSignals(any()) }
    }

    @Test
    fun `a shared range comes back with its source`() = runTest {
        applicable(ApplicableAgeFeature.MANDATORY_SHARING)
        access(AgeSignalsStatus.SHARED)
        val source = PlayAgeSignalSource { play }
        result(AgeRangeSource.TIER_A, 0, 12)
        assertEquals(AgeSignal("self_declared", 0, 12), source.ask(activity))
        result(AgeRangeSource.TIER_B, null, null)
        assertEquals(AgeSignal("parent_managed"), source.ask(activity))
        result(AgeRangeSource.TIER_C, 13, 15)
        assertEquals(AgeSignal("verified", 13, 15), source.ask(activity))
        result(AgeRangeSource.TIER_D, 18, null)
        assertEquals(AgeSignal("verified", 18, null), source.ask(activity))
        result(null, 16, 17)
        assertEquals(AgeSignal(null, 16, 17), source.ask(activity))
    }

    @Test
    fun `the group is kept between launches, unknown before any answer`() = runTest {
        val context: Context = RuntimeEnvironment.getApplication()
        val prefs = { context.getSharedPreferences(PrefsAgeGroupStore.FILE, Context.MODE_PRIVATE) }
        val store = PrefsAgeGroupStore(prefs, StandardTestDispatcher(testScheduler))
        assertEquals(AgeGroup.UNKNOWN, store.cached())
        store.save(AgeGroup.TEEN)
        assertEquals(AgeGroup.TEEN, PrefsAgeGroupStore(prefs, StandardTestDispatcher(testScheduler)).cached())
        prefs().edit().putString(PrefsAgeGroupStore.KEY, "something else").commit()
        assertEquals(AgeGroup.UNKNOWN, store.cached())
    }
}
