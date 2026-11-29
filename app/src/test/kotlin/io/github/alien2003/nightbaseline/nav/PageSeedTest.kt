package io.github.alien2003.nightbaseline.nav

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import io.github.alien2003.nightbaseline.testing.TestApp
import io.github.alien2003.nightbaseline.ui.components.TOP_BAR_TITLE_TAG
import io.github.alien2003.nightbaseline.ui.interaction.NbClock
import io.github.alien2003.nightbaseline.ui.interaction.NbFrame
import io.github.alien2003.nightbaseline.ui.interaction.NbKind
import io.github.alien2003.nightbaseline.ui.interaction.NbMotionProbe
import io.github.alien2003.nightbaseline.ui.layout.LayoutInputs
import io.github.alien2003.nightbaseline.ui.layout.resolveLayout
import io.github.alien2003.nightbaseline.ui.material.EffectsDecision
import io.github.alien2003.nightbaseline.ui.sample.SampleData
import io.github.alien2003.nightbaseline.ui.theme.NightBaselineTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Round 8 item 3 of ADR 0011 (pages that slid in empty): for every pushed screen of the registry ([AppScreens]), with
 * a database whose reads have not completed, the push moves in its first frame and the page is not empty (its top bar
 * title is shown), and once the reads complete the registered anchors (every top bar title) keep their bounds within
 * 1 px: the data fades in, nothing of the chrome shifts.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w412dp-h915dp-port-420dpi")
class PageSeedTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var nav: NavHostController
    private val frames = CopyOnWriteArrayList<NbFrame>()

    @Before
    fun setUp() {
        NbMotionProbe.frames = { frames += it }
        NbClock.nowNanos = { compose.mainClock.currentTime * NANOS_PER_MS }
    }

    @After
    fun tearDown() {
        NbMotionProbe.frames = null
        NbClock.nowNanos = System::nanoTime
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    /** The shown top bar titles (hidden pages have no semantics) and their bounds. */
    private fun anchors(): Map<String, Rect> =
        compose
            .onAllNodes(hasTestTag(TOP_BAR_TITLE_TAG), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .associate { node ->
                val text =
                    node.config
                        .getOrNull(SemanticsProperties.Text)
                        ?.joinToString { it.text }
                        .orEmpty()
                text to node.boundsInRoot
            }

    @Test
    fun `every pushed page moves in its first frame, is never empty and keeps its anchors when the data arrives`() {
        val screens = AppScreens.all.filter { !it.name.startsWith("section") && !it.name.startsWith("onboarding") }
        assertTrue("pushed screens of the registry", screens.size >= MIN_SCREENS)
        val failures = mutableListOf<String>()
        for (screen in screens) {
            val gate = MutableStateFlow(false)
            val app = TestApp(nightsGate = gate)
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val activity = controller.get()
            activity.setContent {
                nav = rememberNavController()
                CompositionLocalProvider(LocalViewModelFactory provides app.factory) {
                    NightBaselineTheme(darkTheme = true, effects = EffectsDecision.ForcedSolid) {
                        AppNavHost(
                            resolveLayout(LayoutInputs(412f, 915f)),
                            true,
                            SystemActions.None,
                            newestNight = SampleData.LAST_WAKE.toString(),
                            navController = nav,
                        )
                    }
                }
            }
            idle()
            compose.mainClock.autoAdvance = false
            frames.clear()
            compose.runOnUiThread { screen.open(nav, SampleData.LAST_WAKE.minusDays(3), METRIC) }
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeByFrame()
            val first = frames.filter { it.host == "pages" }
            if (first.none { it.p > 0f }) failures += "${screen.name}: the push did not move in its first frame ($first)"
            compose.mainClock.autoAdvance = true
            idle()
            val held = anchors()
            if (held.keys.none { it.isNotBlank() }) failures += "${screen.name}: the page is empty while its data loads ($held)"
            frames.clear()
            gate.value = true
            idle()
            // Metric and the Settings pages fade their content in through an in-page Swap on the Nav spring.
            val fade = frames.filter { it.host == "metric-content" || it.host == "settings-content" }
            val fades = screen.name == "metric" || screen.name.startsWith("settings")
            if (fades && (fade.size < MIN_FADE_FRAMES || fade.any { it.kind != NbKind.Swap })) {
                failures += "${screen.name}: the content did not fade in through a Swap (${fade.map { it.host to it.p }})"
            }
            val loaded = anchors()
            for ((title, rect) in held) {
                val after = loaded[title]
                if (after == null) {
                    failures += "${screen.name}: anchor '$title' is gone when the data arrives ($loaded)"
                } else if (listOf(after.left - rect.left, after.top - rect.top, after.right - rect.right, after.bottom - rect.bottom)
                        .any { kotlin.math.abs(it) > 1f }
                ) {
                    failures += "${screen.name}: anchor '$title' moved from $rect to $after"
                }
            }
            controller.pause().stop().destroy()
        }
        assertEquals("pages that slid in empty or shifted", emptyList<String>(), failures)
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
        const val METRIC = "respiratory_rate"
        const val MIN_SCREENS = 5
        const val MIN_FADE_FRAMES = 3
    }
}
