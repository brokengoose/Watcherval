package com.watcherval.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.watcherval.app.model.WorkoutConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "watcherval_prefs")

/**
 * Persists the user's most recent interval workout configuration.
 */
class WorkoutPreferencesRepository(private val context: Context) {

    val savedConfig: Flow<WorkoutConfig> = context.dataStore.data.map { prefs ->
        val set1 = (prefs[KEY_SET_1_SECONDS] ?: WorkoutConfig.DEFAULT_SET_1_SECONDS)
            .coerceIn(MIN_NON_ZERO_SECONDS, MAX_DURATION_SECONDS)
        val rawSet2 = prefs[KEY_SET_2_SECONDS] ?: WorkoutConfig.DEFAULT_SET_2_SECONDS
        val set2 = if (rawSet2 <= 0) 0 else rawSet2.coerceIn(MIN_NON_ZERO_SECONDS, MAX_DURATION_SECONDS)
        val sets = (prefs[KEY_TOTAL_SETS] ?: WorkoutConfig.DEFAULT_TOTAL_SETS)
            .coerceIn(1, MAX_SETS)
        WorkoutConfig(
            set1Seconds = set1,
            set2Seconds = set2,
            totalSets = sets,
        )
    }

    suspend fun saveConfig(config: WorkoutConfig) {
        if (!config.isValid) return
        context.dataStore.edit { prefs ->
            prefs[KEY_SET_1_SECONDS] = config.set1Seconds.coerceIn(MIN_NON_ZERO_SECONDS, MAX_DURATION_SECONDS)
            prefs[KEY_SET_2_SECONDS] = if (config.set2Seconds <= 0) {
                0
            } else {
                config.set2Seconds.coerceIn(MIN_NON_ZERO_SECONDS, MAX_DURATION_SECONDS)
            }
            prefs[KEY_TOTAL_SETS] = config.totalSets.coerceIn(1, MAX_SETS)
        }
    }

    companion object {
        const val MIN_NON_ZERO_SECONDS = 10
        const val MAX_DURATION_SECONDS = 59 * 60 + 50
        const val MAX_SETS = 99

        private val KEY_SET_1_SECONDS = intPreferencesKey("set1_seconds")
        private val KEY_SET_2_SECONDS = intPreferencesKey("set2_seconds")
        private val KEY_TOTAL_SETS = intPreferencesKey("total_sets")
    }
}
