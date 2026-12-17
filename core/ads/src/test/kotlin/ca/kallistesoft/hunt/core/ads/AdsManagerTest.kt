package ca.kallistesoft.hunt.core.ads

import android.app.Activity
import ca.kallistesoft.hunt.core.flags.FeatureFlag
import ca.kallistesoft.hunt.core.testing.FakeFeatureFlags
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ad rules on fake SDKs: consent gating, the `ads_enabled` flag, preloading, the 3-minute cap and fallbacks. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdsManagerTest {
    private val activity = mockk<Activity>()
    private val flags = FakeFeatureFlags()
    private val consent = FakeConsent()
    private val sdk = FakeSdk()
    private var now = 0L
    private var onScreen: Activity? = activity
    private var online = true
    private var adFree = false

    private var ageGroup = AgeGroup.UNKNOWN
    private val agesAskedWith = mutableListOf<Activity?>()

    private fun TestScope.manager(config: AdsConfig = AdsConfig("unit-1", rewardedUnitId = "rewarded-1")) = AdsManager(
        consent, sdk, flags, { onScreen }, config, backgroundScope, { now }, { online }, { adFree },
    ) { activity ->
        agesAskedWith += activity
        ageGroup
    }

    /** Consent gathered at launch, ads allowed: the SDK starts and an ad is preloaded. */
    private fun TestScope.started(): AdsManager = manager().also {
        it.gatherConsent(activity)
        runCurrent()
    }

    @Test
    fun `nothing starts before consent allows ads`() = runTest {
        consent.canRequest = false
        val ads = manager()
        ads.gatherConsent(activity)
        runCurrent()
        assertEquals(1, consent.updates)
        assertEquals(0, sdk.initialized)
        assertEquals(0, sdk.loads)

        ads.showBeforeResults()
        assertEquals("no ad without consent", 0, sdk.shown)
        assertEquals(0, sdk.initialized)
    }

    @Test
    fun `ads turned off in the config ask nothing and show nothing`() = runTest {
        val ads = manager(AdsConfig("unit-1", enabled = false))
        ads.gatherConsent(activity)
        runCurrent()
        ads.showBeforeResults()
        runCurrent()
        assertEquals("no consent request", 0, consent.updates)
        assertEquals(0 to 0, sdk.initialized to sdk.loads)
        assertEquals(0, sdk.shown)
    }

    @Test
    fun `consent given in the form starts the SDK and preloads the interstitial`() = runTest {
        consent.canRequest = false
        consent.onUpdate = { consent.canRequest = true }
        manager().gatherConsent(activity)
        runCurrent()
        assertEquals(1, sdk.initialized)
        assertEquals(listOf("unit-1"), sdk.unitIds)
    }

    @Test
    fun `consent from an earlier launch starts ads once, while the information refreshes`() = runTest {
        val update = CompletableDeferred<Unit>()
        consent.waitOnUpdate = update
        manager().gatherConsent(activity)
        runCurrent()
        assertEquals("started before the refresh ends", 1, sdk.initialized)
        update.complete(Unit)
        runCurrent()
        assertEquals("initialised once, one ad loaded", 1 to 1, sdk.initialized to sdk.loads)
    }

    @Test
    fun `the preloaded interstitial shows after a test, then the next one loads`() = runTest {
        val ads = started()
        ads.showBeforeResults()
        assertEquals(listOf(activity), sdk.shownOn)
        runCurrent()
        assertEquals(2, sdk.loads)
        assertEquals(1, sdk.initialized)
    }

    @Test
    fun `the results wait while the ad is on screen`() = runTest {
        val ads = started()
        val closed = CompletableDeferred<Unit>()
        sdk.closeAd = closed
        var resultsShown = false
        launch {
            ads.showBeforeResults()
            resultsShown = true
        }
        runCurrent()
        assertFalse(resultsShown)
        closed.complete(Unit)
        runCurrent()
        assertTrue(resultsShown)
    }

    @Test
    fun `at most one interstitial every 3 minutes`() = runTest {
        val ads = started()
        ads.showBeforeResults()
        runCurrent()
        now += 2 * 60_000
        ads.showBeforeResults()
        assertEquals("capped", 1, sdk.shown)
        now += 60_000
        ads.showBeforeResults()
        assertEquals(2, sdk.shown)
    }

    @Test
    fun `no ad loaded means the results come at once, and one starts loading`() = runTest {
        sdk.fill = false
        val ads = started()
        assertEquals(1, sdk.loads)
        ads.showBeforeResults()
        assertEquals(0, sdk.shown)
        runCurrent()
        assertEquals("loads again for the next test", 2, sdk.loads)

        sdk.fill = true
        ads.showBeforeResults()
        runCurrent()
        assertEquals(3, sdk.loads)
        ads.showBeforeResults()
        assertEquals(1, sdk.shown)
    }

    @Test
    fun `an ad still loading isn't waited for, nor loaded twice`() = runTest {
        val loaded = CompletableDeferred<Unit>()
        sdk.waitOnLoad = loaded
        val ads = started()
        ads.showBeforeResults()
        runCurrent()
        assertEquals(0, sdk.shown)
        assertEquals(1, sdk.loads)
        loaded.complete(Unit)
        runCurrent()
        ads.showBeforeResults()
        assertEquals(1, sdk.shown)
    }

    @Test
    fun `an ad loaded over an hour ago is dropped and loaded again`() = runTest {
        val ads = started()
        now += 60 * 60_000
        ads.showBeforeResults()
        assertEquals(0, sdk.shown)
        runCurrent()
        assertEquals(2, sdk.loads)
        ads.showBeforeResults()
        assertEquals(1, sdk.shown)
    }

    @Test
    fun `with ads_enabled off nothing loads or shows`() = runTest {
        flags.set(FeatureFlag.ADS_ENABLED, false)
        val ads = started()
        assertEquals(0, sdk.initialized)
        ads.showBeforeResults()
        assertEquals(0, sdk.shown)

        flags.set(FeatureFlag.ADS_ENABLED, true) // switched back on remotely: the next test loads one
        ads.showBeforeResults()
        runCurrent()
        assertEquals(1, sdk.loads)
    }

    @Test
    fun `ads_enabled switched off stops a preloaded ad from showing`() = runTest {
        val ads = started()
        flags.set(FeatureFlag.ADS_ENABLED, false)
        ads.showBeforeResults()
        assertEquals(0, sdk.shown)
    }

    @Test
    fun `no activity on screen, no ad, and the loaded one is kept`() = runTest {
        val ads = started()
        onScreen = null
        ads.showBeforeResults()
        runCurrent()
        assertEquals(0, sdk.shown)
        assertEquals("not loaded again", 1, sdk.loads)
        onScreen = activity
        ads.showBeforeResults()
        assertEquals(1, sdk.shown)
    }

    @Test
    fun `privacy options follow the consent, and the form shows on the current screen`() = runTest {
        consent.privacyRequired = true
        val ads = started()
        assertTrue(ads.privacyOptionsRequired.value)

        consent.onPrivacyOptions = { consent.privacyRequired = false }
        ads.showPrivacyOptions()
        runCurrent()
        assertEquals(listOf(activity), consent.privacyShownOn)
        assertFalse(ads.privacyOptionsRequired.value)
    }

    @Test
    fun `consent given from the privacy options starts ads`() = runTest {
        consent.canRequest = false
        val ads = started()
        consent.onPrivacyOptions = { consent.canRequest = true }
        ads.showPrivacyOptions()
        runCurrent()
        assertEquals(1, sdk.initialized)
    }

    @Test
    fun `privacy options need a screen to show on`() = runTest {
        val ads = started()
        onScreen = null
        ads.showPrivacyOptions()
        runCurrent()
        assertTrue(consent.privacyShownOn.isEmpty())
    }

    // Rewarded ads (P14): no network, no reward; given without an ad only when the user can't cause it.

    @Test
    fun `a rewarded ad watched to the end earns the reward, closed early it doesn't`() = runTest {
        val ads = started()
        ads.preload()
        runCurrent()
        assertEquals(1, sdk.rewardedLoads)
        assertEquals(RewardOutcome.EARNED, ads.showForReward())
        assertEquals(listOf(activity), sdk.rewardedShownOn)
        runCurrent()
        assertEquals("the next one preloads", 2, sdk.rewardedLoads)

        sdk.earn = false
        assertEquals(RewardOutcome.NOT_EARNED, ads.showForReward())
        assertEquals(listOf("rewarded-1"), sdk.rewardedUnitIds.distinct())
    }

    @Test
    fun `offline there is no reward, even if an ad was loaded`() = runTest {
        val ads = started()
        ads.preload()
        runCurrent()
        online = false
        assertEquals(RewardOutcome.OFFLINE, ads.showForReward())
        assertTrue(sdk.rewardedShownOn.isEmpty())
    }

    @Test
    fun `the network lost while loading means offline, no ad online means it's given`() = runTest {
        val ads = started()
        sdk.fill = false
        sdk.onRewardedLoad = { online = false }
        assertEquals(RewardOutcome.OFFLINE, ads.showForReward())
        online = true
        sdk.onRewardedLoad = {}
        assertEquals(RewardOutcome.NO_ADS, ads.showForReward())
    }

    @Test
    fun `an ad still loading is waited for a few seconds, then given up on, and kept for next time`() = runTest {
        val ads = started()
        sdk.waitOnLoad = CompletableDeferred()
        var outcome: RewardOutcome? = null
        backgroundScope.launch { outcome = ads.showForReward() }
        advanceTimeBy(REWARDED_WAIT_MILLIS - 1)
        assertEquals("still waiting", null, outcome)
        advanceTimeBy(2)
        assertEquals("online but nothing came: given", RewardOutcome.NO_ADS, outcome)

        sdk.waitOnLoad?.complete(Unit) // the late ad arrives
        runCurrent()
        assertEquals("no new load", RewardOutcome.EARNED, ads.showForReward())
        assertEquals(1, sdk.rewardedLoads)
    }

    @Test
    fun `ads turned off by us give the reward without an ad`() = runTest {
        flags.set(FeatureFlag.ADS_ENABLED, false)
        assertEquals(RewardOutcome.NO_ADS, started().showForReward())
        flags.set(FeatureFlag.ADS_ENABLED, true)
        assertEquals(RewardOutcome.NO_ADS, manager(AdsConfig("unit-1", enabled = false, rewardedUnitId = "r")).showForReward())
        assertEquals("no rewarded unit", RewardOutcome.NO_ADS, manager(AdsConfig("unit-1")).showForReward())
        online = false
        assertEquals("even offline", RewardOutcome.NO_ADS, manager(AdsConfig("unit-1")).showForReward())
        assertEquals(0, sdk.rewardedLoads)
    }

    @Test
    fun `consent not settled is asked for before the ad`() = runTest {
        consent.canRequest = false
        val ads = manager()
        consent.onUpdate = { consent.canRequest = true }
        assertEquals(RewardOutcome.EARNED, ads.showForReward())
        assertEquals(1, consent.updates)

        consent.canRequest = false
        consent.onUpdate = {}
        assertEquals("still no consent: given", RewardOutcome.NO_ADS, ads.showForReward())
    }

    @Test
    fun `no screen to show on means no reward`() = runTest {
        val ads = started()
        onScreen = null
        assertEquals(RewardOutcome.NOT_EARNED, ads.showForReward())
    }

    @Test
    fun `a rewarded ad loaded over an hour ago is loaded again`() = runTest {
        val ads = started()
        ads.preload()
        runCurrent()
        now += 60 * 60_000
        ads.preload()
        runCurrent()
        assertEquals(2, sdk.rewardedLoads)
        ads.preload()
        runCurrent()
        assertEquals("a fresh one is kept", 2, sdk.rewardedLoads)
    }

    @Test
    fun `while ads are removed nothing loads or shows, and rewards are given at once`() = runTest {
        adFree = true
        val ads = started()
        ads.preload()
        runCurrent()
        assertEquals(0, sdk.initialized)
        ads.showBeforeResults()
        assertEquals(0, sdk.shown)
        online = false
        assertEquals("even offline", RewardOutcome.NO_ADS, ads.showForReward())
        assertEquals(0, sdk.rewardedLoads)

        adFree = false // the week is over: ads come back
        online = true
        ads.showBeforeResults()
        runCurrent()
        assertEquals(1, sdk.loads)
    }

    @Test
    fun `a known child gets child treatment before the consent request and the SDK start`() = runTest {
        ageGroup = AgeGroup.CHILD
        started()
        assertEquals(listOf(adConfigFor(AgeGroup.CHILD)), sdk.ages)
        assertEquals("UMP told the user is under age", listOf(true), consent.underAge)
        assertEquals(1, sdk.initialized)
        assertEquals("asked once, with the launch activity", listOf<Activity?>(activity), agesAskedWith)
    }

    @Test
    fun `adults and unknown ages keep today's consent request`() = runTest {
        ageGroup = AgeGroup.ADULT
        started()
        assertEquals(listOf(AgeAdConfig()), sdk.ages)
        assertEquals(listOf(false), consent.underAge)
    }

    @Test
    fun `a teen's consent retry before a rewarded ad keeps the under-age tag`() = runTest {
        ageGroup = AgeGroup.TEEN
        consent.canRequest = false
        val ads = manager()
        ads.gatherConsent(activity)
        runCurrent()
        consent.onUpdate = { consent.canRequest = true }
        ads.showForReward()
        assertEquals(listOf(true, true), consent.underAge)
        assertEquals("asked once per launch", 1, agesAskedWith.size)
    }

    @Test
    fun `the age is asked at launch even when ads are removed`() = runTest {
        adFree = true
        ageGroup = AgeGroup.CHILD
        started()
        assertEquals(listOf<Activity?>(activity), agesAskedWith)
        assertEquals(0, sdk.initialized)
    }

    @Test
    fun `the SDK started outside the launch flow still gets the age first`() = runTest {
        ageGroup = AgeGroup.TEEN
        manager().preload()
        runCurrent()
        assertEquals(listOf(adConfigFor(AgeGroup.TEEN)), sdk.ages)
        assertEquals(1, sdk.initialized)
    }

    private class FakeConsent : ConsentGateway {
        var canRequest = true
        var privacyRequired = false
        var updates = 0
        var onUpdate: () -> Unit = {}
        var waitOnUpdate: CompletableDeferred<Unit>? = null
        var onPrivacyOptions: () -> Unit = {}
        val privacyShownOn = mutableListOf<Activity>()

        val underAge = mutableListOf<Boolean>()

        override suspend fun update(activity: Activity, underAgeOfConsent: Boolean) {
            underAge += underAgeOfConsent
            updates++
            waitOnUpdate?.await()
            onUpdate()
        }

        override fun canRequestAds() = canRequest

        override fun privacyOptionsRequired() = privacyRequired

        override suspend fun showPrivacyOptions(activity: Activity) {
            privacyShownOn += activity
            onPrivacyOptions()
        }
    }

    private class FakeSdk : AdsSdk {
        var initialized = 0
        var loads = 0
        val unitIds = mutableListOf<String>()
        var fill = true
        var waitOnLoad: CompletableDeferred<Unit>? = null
        var closeAd: CompletableDeferred<Unit>? = null
        val shownOn = mutableListOf<Activity>()
        val shown get() = shownOn.size

        val ages = mutableListOf<AgeAdConfig>()

        override fun applyAge(config: AgeAdConfig) {
            ages += config
        }

        override suspend fun initialize() {
            initialized++
        }

        var rewardedLoads = 0
        val rewardedUnitIds = mutableListOf<String>()
        val rewardedShownOn = mutableListOf<Activity>()
        var earn = true
        var onRewardedLoad: () -> Unit = {}

        override suspend fun loadRewarded(unitId: String): Rewarded? {
            rewardedLoads++
            rewardedUnitIds += unitId
            waitOnLoad?.await()
            onRewardedLoad()
            return if (fill) {
                Rewarded { activity ->
                    rewardedShownOn += activity
                    earn
                }
            } else {
                null
            }
        }

        override suspend fun loadInterstitial(unitId: String): Interstitial? {
            loads++
            unitIds += unitId
            waitOnLoad?.await()
            return if (fill) {
                Interstitial { activity ->
                    shownOn += activity
                    closeAd?.await()
                }
            } else {
                null
            }
        }
    }
}
