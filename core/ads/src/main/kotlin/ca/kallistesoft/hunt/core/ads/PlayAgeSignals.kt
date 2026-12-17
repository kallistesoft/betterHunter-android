package ca.kallistesoft.hunt.core.ads

import android.app.Activity
import android.content.SharedPreferences
import com.google.android.play.agesignals.AgeSignalsAccessRequest
import com.google.android.play.agesignals.AgeSignalsManager
import com.google.android.play.agesignals.AgeSignalsRequest
import com.google.android.play.agesignals.ApplicableAgeFeaturesRequest
import com.google.android.play.agesignals.model.AgeRangeSource
import com.google.android.play.agesignals.model.AgeSignalsStatus
import com.google.android.play.agesignals.model.ApplicableAgeFeature
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Google Play Age Signals API (`com.google.android.play:age-signals`). Asked only where Play makes sharing mandatory
 * (`MANDATORY_SHARING`: California, Brazil, Texas...): there Play shows no prompt. Elsewhere the access request can
 * show a Play prompt ("Ask before sharing"), and this app never shows age UI, so nothing is asked = today's behaviour.
 */
internal class PlayAgeSignalSource(private val manager: () -> AgeSignalsManager) : AgeSignalSource {
    override suspend fun ask(activity: Activity): AgeSignal? {
        val play = manager()
        val applicable = play.getApplicableAgeFeatures(ApplicableAgeFeaturesRequest.builder().build()).await()
        if (ApplicableAgeFeature.MANDATORY_SHARING !in applicable.features()) return null
        val access = play.requestAgeSignalsAccess(AgeSignalsAccessRequest.builder().setActivity(activity).build()).await()
        if (access.ageSignalsStatus() != AgeSignalsStatus.SHARED) return null
        val result = play.checkAgeSignals(AgeSignalsRequest.builder().build()).await()
        return AgeSignal(source(result.ageRangeSource()), result.ageLower(), result.ageUpper())
    }

    private fun source(value: Int?): String? = when (value) {
        AgeRangeSource.TIER_A -> "self_declared"
        AgeRangeSource.TIER_B -> "parent_managed"
        AgeRangeSource.TIER_C, AgeRangeSource.TIER_D -> "verified"
        else -> null
    }
}

/** Only the group name (child/teen/adult/unknown) is kept, in its own preferences file. */
internal class PrefsAgeGroupStore(
    private val prefs: () -> SharedPreferences,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AgeGroupStore {
    override suspend fun cached(): AgeGroup = withContext(io) {
        val name = prefs().getString(KEY, null)
        AgeGroup.entries.firstOrNull { it.name == name } ?: AgeGroup.UNKNOWN
    }

    override suspend fun save(group: AgeGroup) = withContext(io) {
        prefs().edit().putString(KEY, group.name).apply()
    }

    companion object {
        const val FILE = "age_signals"
        const val KEY = "age_group"
    }
}
