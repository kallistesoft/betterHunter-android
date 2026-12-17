package ca.kallistesoft.hunt.core.ads.di

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import ca.kallistesoft.hunt.core.ads.AdConsent
import ca.kallistesoft.hunt.core.ads.AdFree
import ca.kallistesoft.hunt.core.ads.AdsConfig
import ca.kallistesoft.hunt.core.ads.AdsManager
import ca.kallistesoft.hunt.core.ads.AgeSignals
import ca.kallistesoft.hunt.core.ads.GoogleAdsSdk
import ca.kallistesoft.hunt.core.ads.InterstitialAds
import ca.kallistesoft.hunt.core.ads.PlayAgeSignalSource
import ca.kallistesoft.hunt.core.ads.PrefsAgeGroupStore
import ca.kallistesoft.hunt.core.ads.ResumedActivity
import ca.kallistesoft.hunt.core.ads.RewardedAds
import ca.kallistesoft.hunt.core.ads.UmpConsent
import ca.kallistesoft.hunt.core.flags.FeatureFlags
import com.google.android.play.agesignals.AgeSignalsManagerFactory
import com.google.android.ump.UserMessagingPlatform
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/**
 * AdMob behind [InterstitialAds], [RewardedAds] and [AdConsent]; the app provides [AdsConfig] (the ad units of its build
 * type) and `:core:billing` provides [AdFree].
 */
@Module
@InstallIn(SingletonComponent::class)
internal object AdsModule {
    @Provides
    @Singleton
    fun adsManager(@ApplicationContext context: Context, flags: FeatureFlags, config: AdsConfig, adFree: AdFree): AdsManager {
        // Created when the activity is injected, before it resumes: the first resumed activity is seen.
        val resumed = ResumedActivity()
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(resumed)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        // Play Age Signals (California, Brazil): asked once per launch, the group kept for the next one.
        val ageSignals = AgeSignals(
            source = PlayAgeSignalSource { AgeSignalsManagerFactory.create(context.applicationContext) },
            store = PrefsAgeGroupStore({ context.getSharedPreferences(PrefsAgeGroupStore.FILE, Context.MODE_PRIVATE) }),
            scope = scope,
        )
        return AdsManager(
            consent = UmpConsent(UserMessagingPlatform.getConsentInformation(context)),
            sdk = GoogleAdsSdk(context),
            flags = flags,
            currentActivity = resumed::get,
            config = config,
            scope = scope,
            clock = SystemClock::elapsedRealtime,
            isOnline = { online(context) },
            adFree = adFree,
            ageGroup = ageSignals::load,
        )
    }

    /** A network that reaches the internet (validated), as far as Android knows. */
    fun online(context: Context): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    @Provides
    fun interstitialAds(manager: AdsManager): InterstitialAds = manager

    @Provides
    fun rewardedAds(manager: AdsManager): RewardedAds = manager

    @Provides
    fun adConsent(manager: AdsManager): AdConsent = manager
}
