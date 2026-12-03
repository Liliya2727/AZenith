/*
 * Copyright (C) 2026-2027 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package zx.azenith.ui.viewmodel

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import zx.azenith.ui.util.FpsTelemetryRepo
import zx.azenith.ui.util.TelemetryPackageGroup
import zx.azenith.ui.util.TelemetryRating
import zx.azenith.ui.util.TelemetrySessionSummary

enum class TelemetrySortBy {
    NAME,
    DURATION
}

enum class TelemetrySortOrder {
    ASCENDING,
    DESCENDING
}

class FpsTelemetryViewModel : ViewModel() {

    var sessions by mutableStateOf<List<TelemetrySessionSummary>>(emptyList())
        private set

    var isLoading by mutableStateOf(true)
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    var searchTextFieldValue by mutableStateOf(TextFieldValue(""))
        private set

    var sortBy by mutableStateOf(TelemetrySortBy.NAME)
    var sortOrder by mutableStateOf(TelemetrySortOrder.ASCENDING)

    var selectedRatings by mutableStateOf<Set<TelemetryRating>>(emptySet())
        private set

    var selectedProfiles by mutableStateOf<Set<String>>(emptySet())
        private set

    val activeFilterCount: Int by derivedStateOf {
        selectedRatings.size + selectedProfiles.size
    }

    val availableProfiles: List<String> by derivedStateOf {
        sessions
            .map { FpsTelemetryRepo.formatProfileLabel(it.profile) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }

    fun toggleRating(rating: TelemetryRating) {
        selectedRatings = if (rating in selectedRatings) selectedRatings - rating else selectedRatings + rating
    }

    fun toggleProfile(profileLabel: String) {
        selectedProfiles = if (profileLabel in selectedProfiles) selectedProfiles - profileLabel else selectedProfiles + profileLabel
    }

    fun resetFilters() {
        selectedRatings = emptySet()
        selectedProfiles = emptySet()
        sortBy = TelemetrySortBy.NAME
        sortOrder = TelemetrySortOrder.ASCENDING
    }

    private fun baseSearchFiltered(): List<TelemetrySessionSummary> {
        val query = searchTextFieldValue.text.trim()
        return if (query.isEmpty()) {
            sessions
        } else {
            sessions.filter { s ->
                s.appLabel.contains(query, ignoreCase = true) ||
                    s.pkg.contains(query, ignoreCase = true)
            }
        }
    }

    fun countForRating(rating: TelemetryRating): Int {
        return baseSearchFiltered().count { s ->
            val profileOk = selectedProfiles.isEmpty() ||
                FpsTelemetryRepo.formatProfileLabel(s.profile) in selectedProfiles
            profileOk && s.rating == rating
        }
    }

    fun countForProfile(profileLabel: String): Int {
        return baseSearchFiltered().count { s ->
            val ratingOk = selectedRatings.isEmpty() || s.rating in selectedRatings
            ratingOk && FpsTelemetryRepo.formatProfileLabel(s.profile) == profileLabel
        }
    }

    val filteredSessions: List<TelemetrySessionSummary> by derivedStateOf {
        baseSearchFiltered().filter { s ->
            val ratingOk = selectedRatings.isEmpty() || s.rating in selectedRatings
            val profileOk = selectedProfiles.isEmpty() ||
                FpsTelemetryRepo.formatProfileLabel(s.profile) in selectedProfiles
            ratingOk && profileOk
        }
    }

    fun updateSearch(value: TextFieldValue) {
        searchTextFieldValue = value
    }

    fun clearSearch() {
        searchTextFieldValue = TextFieldValue("")
    }

    fun loadSessions(context: Context, isRefresh: Boolean = false) {
        viewModelScope.launch {
            if (isRefresh) {
                isRefreshing = true
            } else if (sessions.isEmpty()) {
                isLoading = true
            }
            sessions = FpsTelemetryRepo.loadAllSessions(context)
            isLoading = false
            isRefreshing = false
        }
    }

    val groupedPackages: List<TelemetryPackageGroup> by derivedStateOf {
        val filtered = filteredSessions

        val groups = filtered
            .groupBy { it.pkg }
            .map { (pkg, list) ->
                val sortedSessions = when (sortBy) {
                    TelemetrySortBy.NAME -> list.sortedByDescending { it.startEpochSec }
                    TelemetrySortBy.DURATION -> {
                        if (sortOrder == TelemetrySortOrder.ASCENDING) {
                            list.sortedBy { it.durationSec }
                        } else {
                            list.sortedByDescending { it.durationSec }
                        }
                    }
                }
                TelemetryPackageGroup(
                    pkg = pkg,
                    appLabel = list.firstOrNull()?.appLabel ?: pkg,
                    sessions = sortedSessions
                )
            }

        when (sortBy) {
            TelemetrySortBy.NAME -> {
                if (sortOrder == TelemetrySortOrder.ASCENDING) {
                    groups.sortedBy { it.appLabel.lowercase() }
                } else {
                    groups.sortedByDescending { it.appLabel.lowercase() }
                }
            }
            TelemetrySortBy.DURATION -> {
                if (sortOrder == TelemetrySortOrder.ASCENDING) {
                    groups.sortedWith(compareBy<TelemetryPackageGroup> { it.totalDurationSec }.thenBy { it.appLabel.lowercase() })
                } else {
                    groups.sortedWith(compareByDescending<TelemetryPackageGroup> { it.totalDurationSec }.thenBy { it.appLabel.lowercase() })
                }
            }
        }
    }
}
