package ca.kallistesoft.hunt.core.ads

import android.app.Activity
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The age → ads mapping (same table as Block Daily's age_signals.dart) and the once-per-launch ask with its fallbacks. */
@OptIn(ExperimentalCoroutinesApi::class)
class AgeSignalsTest {
    private val activity = mockk<Activity>()

    @Test
    fun `Play's age bands map to groups`() {
        assertEquals(AgeGroup.UNKNOWN, ageGroupOf(null))
        assertEquals(AgeGroup.CHILD, ageGroupOf(AgeSignal("self_declared", 0, 12)))
        assertEquals(AgeGroup.TEEN, ageGroupOf(AgeSignal("verified", 13, 15)))
        assertEquals(AgeGroup.TEEN, ageGroupOf(AgeSignal(null, 16, 17)))
        assertEquals(AgeGroup.ADULT, ageGroupOf(AgeSignal("verified", 18, null)))
        assertEquals("supervised without a range", AgeGroup.TEEN, ageGroupOf(AgeSignal("parent_managed")))
        assertEquals("no range at all", AgeGroup.UNKNOWN, ageGroupOf(AgeSignal("self_declared")))
        assertEquals("only a lower bound under 18", AgeGroup.UNKNOWN, ageGroupOf(AgeSignal(null, 13, null)))
    }

    @Test
    fun `only children and teens are minors`() {
        assertTrue(AgeGroup.CHILD.minor)
        assertTrue(AgeGroup.TEEN.minor)
        assertFalse(AgeGroup.ADULT.minor)
        assertFalse(AgeGroup.UNKNOWN.minor)
    }

    @Test
    fun `the stricter content rating wins, an unknown one gives way`() {
        assertEquals("G", stricterRating("G", "T"))
        assertEquals("T", stricterRating("MA", "T"))
        assertEquals("PG", stricterRating("T", "PG"))
        assertEquals("T", stricterRating("?", "T"))
        assertEquals("PG", stricterRating("PG", ""))
    }

    @Test
    fun `children get child treatment, G, non-personalised ads and the UMP tag`() {
        val child = adConfigFor(AgeGroup.CHILD)
        assertEquals(AgeTreatment.CHILD, child.treatment)
        assertEquals("G", child.maxAdContentRating)
        assertTrue(child.nonPersonalizedAds)
        assertTrue(child.underAgeOfConsent)
        assertFalse(child.unchanged)
    }

    @Test
    fun `teens get teen treatment, T or the app's stricter rating, non-personalised ads and the UMP tag`() {
        val teen = adConfigFor(AgeGroup.TEEN)
        assertEquals(AgeTreatment.TEEN, teen.treatment)
        assertEquals("the app's MA becomes T", "T", teen.maxAdContentRating)
        assertEquals("PG", adConfigFor(AgeGroup.TEEN, appRating = "PG").maxAdContentRating)
        assertTrue(teen.nonPersonalizedAds)
        assertTrue(teen.underAgeOfConsent)
    }

    @Test
    fun `adults and unknown ages are unchanged`() {
        assertTrue(adConfigFor(AgeGroup.ADULT).unchanged)
        assertEquals(AgeAdConfig(), adConfigFor(AgeGroup.UNKNOWN))
        assertFalse(AgeAdConfig().underAgeOfConsent)
        assertFalse(AgeAdConfig(maxAdContentRating = "G").unchanged)
        assertFalse(AgeAdConfig(nonPersonalizedAds = true).unchanged)
    }

    @Test
    fun `Play is asked once per launch and the answer is kept`() = runTest {
        val store = FakeStore()
        var asks = 0
        val signals = AgeSignals({ asks++; AgeSignal("verified", 0, 12) }, store, backgroundScope)
        assertEquals(AgeGroup.CHILD, signals.load(activity))
        assertEquals(AgeGroup.CHILD, signals.load(activity))
        assertEquals(1, asks)
        assertEquals(AgeGroup.CHILD, store.group)
    }

    @Test
    fun `no answer in 3 seconds means the last answer, and the late answer is kept for next launch`() = runTest {
        val store = FakeStore(AgeGroup.TEEN)
        val answer = CompletableDeferred<AgeSignal?>()
        val signals = AgeSignals({ answer.await() }, store, backgroundScope)
        val group = async { signals.load(activity) }
        advanceTimeBy(AgeSignals.TIMEOUT_MILLIS + 1)
        assertEquals(AgeGroup.TEEN, group.await())

        answer.complete(AgeSignal("verified", 18, null))
        runCurrent()
        assertEquals(AgeGroup.ADULT, store.group)
        assertEquals("this launch keeps its answer", AgeGroup.TEEN, signals.load(activity))
    }

    @Test
    fun `an error keeps the last answer, or today's behaviour`() = runTest {
        val store = FakeStore()
        val signals = AgeSignals({ error("no Play services") }, store, backgroundScope)
        assertEquals(AgeGroup.UNKNOWN, signals.load(activity))
        assertEquals("nothing saved", null, store.group)

        val kept = FakeStore(AgeGroup.CHILD)
        assertEquals(AgeGroup.CHILD, AgeSignals({ error("offline") }, kept, backgroundScope).load(activity))
    }

    @Test
    fun `nothing shared outside the mandatory regions is kept as unknown`() = runTest {
        val store = FakeStore(AgeGroup.CHILD)
        assertEquals(AgeGroup.UNKNOWN, AgeSignals({ null }, store, backgroundScope).load(activity))
        assertEquals(AgeGroup.UNKNOWN, store.group)
    }

    @Test
    fun `without an activity the last answer is used and Play isn't asked`() = runTest {
        var asks = 0
        val signals = AgeSignals({ asks++; null }, FakeStore(AgeGroup.TEEN), backgroundScope)
        assertEquals(AgeGroup.TEEN, signals.load(null))
        assertEquals(0, asks)
        signals.load(activity)
        assertEquals("the launch ask then wins", AgeGroup.UNKNOWN, signals.load(null))
    }

    private class FakeStore(var group: AgeGroup? = null) : AgeGroupStore {
        override suspend fun cached() = group ?: AgeGroup.UNKNOWN

        override suspend fun save(group: AgeGroup) {
            this.group = group
        }
    }
}
