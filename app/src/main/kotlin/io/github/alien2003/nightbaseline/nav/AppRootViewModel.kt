package io.github.alien2003.nightbaseline.nav

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.alien2003.nightbaseline.algo.MetricId
import io.github.alien2003.nightbaseline.app.AppData
import io.github.alien2003.nightbaseline.data.local.settings.GlassMode
import io.github.alien2003.nightbaseline.data.local.settings.ThemeMode
import io.github.alien2003.nightbaseline.ui.metric.MetricDetailViewModel
import io.github.alien2003.nightbaseline.ui.model.ChartPeriod
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** What the activity root needs before any screen: the theme, glass preference, onboarding and the newest night. */
data class RootState(
    /** Onboarding finished. */
    val onboardingDone: Boolean,
    /** Theme setting. */
    val theme: ThemeMode,
    /** Glass setting. */
    val glass: GlassMode,
    /** Wake date of the newest stored night of the source (a night deep link to it opens Home). */
    val newestNight: String?,
)

/**
 * The root of the activity: settings that shape the whole app, the platform status refresh on resume, and the
 * re-evaluation of stored nights when the algorithm or its parameters change.
 */
@HiltViewModel
class AppRootViewModel
    @Inject
    constructor(
        private val data: AppData,
    ) : ViewModel() {
        /** Null until the settings are read. */
        val state: StateFlow<RootState?> =
            combine(data.settings, data.currentNights) { s, nights ->
                RootState(s.onboardingDone, s.theme, s.glassMode, nights.firstOrNull()?.date)
            }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        init {
            // App start and every sensitivity change: stored nights follow the current algorithm and parameters.
            viewModelScope.launch(data.io) { data.keepEvaluationsCurrent() }
        }

        /** Re-checks Health Connect, permissions, the source and notifications (start, resume). */
        fun refresh() {
            viewModelScope.launch { data.refresh() }
        }

        /** "Check now" from anywhere (Ctrl+R). */
        fun checkNow() = data.checkNow()

        /**
         * Starts building the state of the page [route] opens, in the input event of the tap that pushes it (ADR 0011
         * round 8, item 3): the page's ViewModel then seeds itself from [AppData.screens] in its first frame.
         */
        fun prefetch(route: Any) {
            when (route) {
                is MetricRoute -> {
                    val period = route.period?.let { p -> ChartPeriod.entries.firstOrNull { it.name == p } }
                    MetricDetailViewModel.prefetch(data, MetricId(route.metric), route.date?.let(LocalDate::parse), period)
                }

                else -> {
                    Unit
                }
            }
        }
    }
