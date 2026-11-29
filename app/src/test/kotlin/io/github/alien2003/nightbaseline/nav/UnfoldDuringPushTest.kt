package io.github.alien2003.nightbaseline.nav

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import io.github.alien2003.nightbaseline.testing.TestApp
import io.github.alien2003.nightbaseline.ui.components.TOP_BAR_TITLE_TAG
import io.github.alien2003.nightbaseline.ui.components.TopLevel
import io.github.alien2003.nightbaseline.ui.interaction.NbClock
import io.github.alien2003.nightbaseline.ui.interaction.nbPush
import io.github.alien2003.nightbaseline.ui.layout.LayoutInputs
import io.github.alien2003.nightbaseline.ui.layout.resolveLayout
import io.github.alien2003.nightbaseline.ui.material.EffectsDecision
import io.github.alien2003.nightbaseline.ui.sample.SampleData
import io.github.alien2003.nightbaseline.ui.theme.NightBaselineTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * Round 8 item 5 of ADR 0011: unfolding while the push of a Metric page still moves ends in the same place as unfolding
 * after it: the two-pane Home with the metric in its detail pane, the same back stack and the same titles.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w412dp-h915dp-port-420dpi")
class UnfoldDuringPushTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val compact = resolveLayout(LayoutInputs(412f, 915f))
    private val expanded = resolveLayout(LayoutInputs(1000f, 800f))
    private lateinit var nav: NavHostController
    private val layout = mutableStateOf(compact)
    private var controller: ActivityController<ComponentActivity>? = null

    @Before
    fun setUp() {
        NbClock.nowNanos = { compose.mainClock.currentTime * NANOS_PER_MS }
    }

    @After
    fun tearDown() {
        NbClock.nowNanos = System::nanoTime
        controller?.pause()?.stop()?.destroy()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private fun launch() {
        layout.value = compact
        val app = TestApp()
        controller?.pause()?.stop()?.destroy()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller!!.get()
        activity.setContent {
            nav = rememberNavController()
            CompositionLocalProvider(LocalViewModelFactory provides app.factory) {
                NightBaselineTheme(darkTheme = false, effects = EffectsDecision.ForcedSolid) {
                    AppNavHost(layout.value, true, SystemActions.None, newestNight = SampleData.LAST_WAKE.toString(), navController = nav)
                }
            }
        }
        idle()
    }

    /** The back stack's routes and the shown titles once everything settled. */
    private fun outcome(): Pair<List<String>, List<String>> {
        val stack =
            nav.currentBackStack.value
                .mapNotNull { e -> e.topLevelTab()?.let { "${it.name}Route" } ?: e.destination.route }
        val titles =
            compose
                .onAllNodes(hasTestTag(TOP_BAR_TITLE_TAG), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } }
                .sorted()
        val metric = compose.onAllNodes(hasText(METRIC_NAME), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        return stack to (titles + "metric shown: $metric")
    }

    private fun unfold(
        afterFrames: Int?,
        night: Boolean = false,
    ): Pair<List<String>, List<String>> {
        launch()
        if (night) {
            compose.runOnIdle { nav.toTop(TopLevel.History) }
            idle()
        }
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            if (night) {
                nav.nbPush(
                    NightRoute(SampleData.LAST_WAKE.minusDays(2).toString(), TopLevel.History.name),
                )
            } else {
                nav.nbPush(MetricRoute(METRIC))
            }
        }
        if (afterFrames == null) {
            compose.mainClock.autoAdvance = true
            idle()
            compose.mainClock.autoAdvance = false
        } else {
            repeat(afterFrames) {
                shadowOf(Looper.getMainLooper()).idle()
                compose.mainClock.advanceTimeByFrame()
            }
        }
        compose.runOnUiThread { layout.value = expanded }
        compose.mainClock.autoAdvance = true
        idle()
        return outcome()
    }

    @Test
    fun `an unfold during a push ends in the two panes an unfold after it ends in`() {
        val after = unfold(afterFrames = null)
        assertEquals("after the push, the unfold shows Home with the metric in its pane: $after", listOf("HomeRoute"), after.first)
        assertEquals("the metric is in the pane: $after", true, after.second.contains("metric shown: true"))
        for (frames in listOf(0, 1, 2, 4, 8, 12, 16, 24)) {
            assertEquals("unfold $frames frames into the push", after, unfold(afterFrames = frames))
        }
    }

    @Test
    fun `an unfold during the push of a night ends in History's two panes like an unfold after it`() {
        val after = unfold(afterFrames = null, night = true)
        assertEquals("after the push, the unfold shows History: $after", listOf("HistoryRoute"), after.first)
        for (frames in listOf(0, 1, 2, 4, 8, 12, 16, 24)) {
            assertEquals("unfold $frames frames into the push", after, unfold(afterFrames = frames, night = true))
        }
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
        const val METRIC = "respiratory_rate"
        const val METRIC_NAME = "Respiratory rate"
    }
}
