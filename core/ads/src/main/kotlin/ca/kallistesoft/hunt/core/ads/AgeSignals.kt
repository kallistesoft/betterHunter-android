package ca.kallistesoft.hunt.core.ads

import android.app.Activity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Age signals (California AB 1043, Brazil Digital ECA, from January 2027): at launch the app asks Google Play for the
 * user's age range, and a known minor gets child or teen ad treatment. Same behaviour as Block Daily, Brick Shatter and
 * Critter Logic (lib/services/age_signals.dart there). The signal only ever makes ads stricter: Play's Age Signals
 * terms allow age-appropriate experiences, never ad targeting, profiling or analytics. Only the group name is kept on
 * the phone; nothing is sent anywhere. Never blocks the app: no answer, an error or a slow answer means today's
 * behaviour (or the last answer kept).
 */

/** What the app does with the user's age. */
internal enum class AgeGroup {
    /** Known under 13. */
    CHILD,

    /** Known 13 to 17, or a parent-managed account without a range. */
    TEEN,

    /** Known 18 or over. */
    ADULT,

    /** No signal (outside the regions that share one, no Play services, error, timeout): today's behaviour. */
    UNKNOWN,
    ;

    val minor: Boolean get() = this == CHILD || this == TEEN
}

/**
 * One answer from Play: the age range (bands 0-12, 13-15, 16-17, 18+, [ageUpper] null at the top) and where it comes
 * from ([source]: `self_declared`, `parent_managed`, `verified`, or null).
 */
internal data class AgeSignal(val source: String? = null, val ageLower: Int? = null, val ageUpper: Int? = null) {
    /** A supervised account (Family Link): parents only manage minors' accounts. */
    val parentManaged: Boolean get() = source == "parent_managed"
}

/** The age range decides; a parent-managed account with no range is treated as a teen. */
internal fun ageGroupOf(signal: AgeSignal?): AgeGroup {
    if (signal == null) return AgeGroup.UNKNOWN
    val upper = signal.ageUpper
    val lower = signal.ageLower
    return when {
        upper != null && upper < 13 -> AgeGroup.CHILD
        upper != null && upper < 18 -> AgeGroup.TEEN
        lower != null && lower >= 18 -> AgeGroup.ADULT
        signal.parentManaged -> AgeGroup.TEEN
        else -> AgeGroup.UNKNOWN
    }
}

/** AdMob content ratings from the most to the least strict. */
private val RATINGS = listOf("G", "PG", "T", "MA")

/** The stricter of two AdMob content ratings; an unknown one gives way to the other. */
internal fun stricterRating(a: String, b: String): String {
    val ia = RATINGS.indexOf(a)
    val ib = RATINGS.indexOf(b)
    return when {
        ia < 0 -> b
        ib < 0 -> a
        ia <= ib -> a
        else -> b
    }
}

/** AdMob age treatment; null in [AgeAdConfig] means unchanged. */
internal enum class AgeTreatment { CHILD, TEEN }

/** How ads treat a user of a given [AgeGroup]. The default is today's behaviour. */
internal data class AgeAdConfig(
    /** AdMob age-restricted treatment (child-directed, or under the age of consent); null = unchanged. */
    val treatment: AgeTreatment? = null,
    /** Highest ad content rating for this user; null = the AdMob console setting. */
    val maxAdContentRating: String? = null,
    /** Every ad request asks for non-personalised ads (`npa=1`). */
    val nonPersonalizedAds: Boolean = false,
    /** The consent form (UMP) is told the user is under the age of consent. */
    val underAgeOfConsent: Boolean = false,
) {
    /** Today's behaviour: nothing changed. */
    val unchanged: Boolean get() = treatment == null && maxAdContentRating == null && !nonPersonalizedAds
}

/**
 * The AdMob content rating set in the console's blocking controls (FOLLOW-UP.md: left at MA). Teens get the stricter of
 * this and T.
 */
internal const val APP_AD_RATING = "MA"

/** The age → ads mapping. [appRating] is the app's own AdMob content rating, kept for teens when it is stricter. */
internal fun adConfigFor(group: AgeGroup, appRating: String = APP_AD_RATING): AgeAdConfig = when (group) {
    AgeGroup.CHILD -> AgeAdConfig(
        treatment = AgeTreatment.CHILD,
        maxAdContentRating = "G",
        nonPersonalizedAds = true,
        underAgeOfConsent = true,
    )
    AgeGroup.TEEN -> AgeAdConfig(
        treatment = AgeTreatment.TEEN,
        maxAdContentRating = stricterRating(appRating, "T"),
        nonPersonalizedAds = true,
        underAgeOfConsent = true,
    )
    AgeGroup.ADULT, AgeGroup.UNKNOWN -> AgeAdConfig()
}

/** Google Play's age signal, as [AgeSignals] needs it ([PlayAgeSignalSource]). */
internal fun interface AgeSignalSource {
    /** The user's age range, or null when Play shares nothing. Errors are thrown. */
    suspend fun ask(activity: Activity): AgeSignal?
}

/** The group from the last answer, kept between launches ([PrefsAgeGroupStore]). */
internal interface AgeGroupStore {
    suspend fun cached(): AgeGroup

    suspend fun save(group: AgeGroup)
}

/**
 * Asks Play once per launch, keeps the answer for the next launch. [load] waits at most [timeoutMillis]; a later
 * answer is still kept. Runs on [scope], which outlives the timeout.
 */
internal class AgeSignals(
    private val source: AgeSignalSource,
    private val store: AgeGroupStore,
    private val scope: CoroutineScope,
    private val timeoutMillis: Long = TIMEOUT_MILLIS,
) {
    private var group: Deferred<AgeGroup>? = null

    /**
     * This launch's group. Asked once; every caller gets the same answer. Never throws. Without an [activity] (Play
     * needs one) and before any ask: the last answer kept, without asking.
     */
    suspend fun load(activity: Activity?): AgeGroup {
        val pending = group ?: activity?.let { scope.async { fresh(it) }.also { group = it } } ?: return store.cached()
        return pending.await()
    }

    private suspend fun fresh(activity: Activity): AgeGroup {
        val answer = scope.async { ask(activity) }
        // Timeout or error: the last answer kept, or today's behaviour.
        return withTimeoutOrNull(timeoutMillis) { answer.await() } ?: store.cached()
    }

    /** Play's answer, kept once it arrives (even after the timeout); null on an error. */
    private suspend fun ask(activity: Activity): AgeGroup? {
        val signal = try {
            source.ask(activity)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return ageGroupOf(signal).also { store.save(it) }
    }

    companion object {
        /** How long the ads wait for Play's answer. */
        const val TIMEOUT_MILLIS = 3_000L
    }
}
