package io.github.alien2003.nightbaseline.nav

import android.app.Application
import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import io.github.alien2003.nightbaseline.testing.TestApp
import io.github.alien2003.nightbaseline.ui.interaction.NbClock
import io.github.alien2003.nightbaseline.ui.layout.LayoutInputs
import io.github.alien2003.nightbaseline.ui.layout.resolveLayout
import io.github.alien2003.nightbaseline.ui.material.EffectsDecision
import io.github.alien2003.nightbaseline.ui.sample.SampleData
import io.github.alien2003.nightbaseline.ui.shell.PerfProbe
import io.github.alien2003.nightbaseline.ui.theme.NightBaselineTheme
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Round 8 item 1 of ADR 0011 (owner: the back gesture from a Settings sub-page "lags a little"): on the owner's outer
 * screen, with Sensitivity open over the Settings list, the back gesture's start and first move frames compose and
 * measure nothing of the screen (the list below is parked, the sub-page only changes layer properties), the same
 * strict criterion as the page stack's R3-7 test (`NavRound6Test`). Counted through [PerfProbe].
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w482dp-h1107dp-port-378dpi")
class SettingsGestureCostTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var nav: NavHostController
    private lateinit var activity: ComponentActivity
    private val counts = ConcurrentHashMap<String, AtomicInteger>()

    @Before
    fun setUp() {
        PerfProbe.sink = { name -> counts.getOrPut(name) { AtomicInteger() }.incrementAndGet() }
        NbClock.nowNanos = { compose.mainClock.currentTime * NANOS_PER_MS }
    }

    @After
    fun tearDown() {
        PerfProbe.sink = null
        NbClock.nowNanos = System::nanoTime
    }

    private fun launch(effects: EffectsDecision) {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            nav = rememberNavController()
            CompositionLocalProvider(LocalViewModelFactory provides TestApp().factory) {
                NightBaselineTheme(darkTheme = false, effects = effects) {
                    AppNavHost(
                        resolveLayout(LayoutInputs(482f, 1107f)),
                        true,
                        SystemActions.None,
                        newestNight = SampleData.LAST_WAKE.toString(),
                        navController = nav,
                    )
                }
            }
        }
        idle()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private fun frame() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
    }

    private fun settle() {
        compose.mainClock.autoAdvance = true
        idle()
        compose.mainClock.autoAdvance = false
    }

    private fun snapshot(): Map<String, Int> = counts.mapValues { it.value.get() }.toSortedMap()

    private fun diff(
        before: Map<String, Int>,
        after: Map<String, Int>,
    ): Map<String, Int> = after.mapValues { (k, v) -> v - (before[k] ?: 0) }.filterValues { it != 0 }

    private val widthPx: Float get() =
        activity.resources.displayMetrics.widthPixels
            .toFloat()

    private fun openSensitivity(effects: EffectsDecision) {
        launch(effects)
        compose.onAllNodesWithText("Settings")[0].performClick()
        idle()
        compose.onNode(hasText("Balanced") and hasClickAction()).performScrollTo().performClick()
        settle()
        assertTrue("Sensitivity is open", compose.onAllNodesWithText("Fewer notes").fetchSemanticsNodes().isNotEmpty())
        assertTrue("the list was composed: ${snapshot()}", (counts["SettingsMainGroups"]?.get() ?: 0) > 0)
        // A few frames at rest: whatever the push left to do is done before the gesture.
        repeat(REST_FRAMES) { frame() }
    }

    /** The gesture's start and four move frames; returns what they composed and measured. */
    private fun startFrames(): Map<String, Int> {
        val back = activity.onBackPressedDispatcher
        val before = snapshot()
        compose.runOnUiThread { back.dispatchOnBackStarted(BackEventCompat(0f, TOUCH_Y, 0f, BackEventCompat.EDGE_LEFT)) }
        frame()
        for (f in listOf(0.05f, 0.1f, 0.15f, 0.2f)) {
            compose.runOnUiThread { back.dispatchOnBackProgressed(BackEventCompat(f * widthPx, TOUCH_Y, f, BackEventCompat.EDGE_LEFT)) }
            frame()
        }
        return diff(before, snapshot())
    }

    /** The commit of a held gesture and the frames to its settle; returns what the pages composed and measured. */
    private fun commitFrames(): Map<String, Int> {
        val back = activity.onBackPressedDispatcher
        compose.runOnUiThread { back.dispatchOnBackStarted(BackEventCompat(0f, TOUCH_Y, 0f, BackEventCompat.EDGE_LEFT)) }
        frame()
        compose.runOnUiThread { back.dispatchOnBackProgressed(BackEventCompat(0.3f * widthPx, TOUCH_Y, 0.3f, BackEventCompat.EDGE_LEFT)) }
        frame()
        val before = snapshot()
        compose.runOnUiThread { back.onBackPressed() }
        repeat(COMMIT_FRAMES) { frame() }
        settle()
        assertTrue("the list is back", compose.onAllNodesWithText("Fewer notes").fetchSemanticsNodes().isEmpty())
        // The screen itself recomposes (its page changed, so its stack does); nothing of the pages it draws may.
        return diff(before, snapshot()).filterKeys { it != "SettingsScreen" }
    }

    @Test
    fun `solid - the back gesture's start and first move frames compose and measure nothing of Settings`() {
        openSensitivity(EffectsDecision.ForcedSolid)
        assertEquals("nothing composed or measured in the gesture's first frames", emptyMap<String, Int>(), startFrames())
        compose.runOnUiThread { activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        settle()
    }

    @Test
    fun `glass - the back gesture's start and first move frames compose and measure nothing of Settings`() {
        openSensitivity(EffectsDecision.ForcedGlass)
        assertEquals("nothing composed or measured in the gesture's first frames", emptyMap<String, Int>(), startFrames())
        compose.runOnUiThread { activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        settle()
    }

    @Test
    fun `solid - the commit of the gesture composes and measures nothing of the list it reveals`() {
        openSensitivity(EffectsDecision.ForcedSolid)
        // Before round 8 the commit recomposed the list (SettingsMainGroups and two rows, measured again): the page
        // was part of the state every page read, and the actions were rebuilt with every page change.
        assertEquals("nothing of the pages composed or measured from the commit to the settle", emptyMap<String, Int>(), commitFrames())
    }

    @Test
    fun `glass - the commit of the gesture composes and measures nothing of the list it reveals`() {
        openSensitivity(EffectsDecision.ForcedGlass)
        assertEquals("nothing of the pages composed or measured from the commit to the settle", emptyMap<String, Int>(), commitFrames())
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
        const val TOUCH_Y = 600f
        const val REST_FRAMES = 6
        const val COMMIT_FRAMES = 6
    }
}
