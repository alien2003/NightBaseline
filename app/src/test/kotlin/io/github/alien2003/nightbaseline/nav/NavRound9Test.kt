package io.github.alien2003.nightbaseline.nav

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import io.github.alien2003.nightbaseline.algo.MetricId
import io.github.alien2003.nightbaseline.testing.TestApp
import io.github.alien2003.nightbaseline.ui.components.NbText
import io.github.alien2003.nightbaseline.ui.interaction.ModalHost
import io.github.alien2003.nightbaseline.ui.interaction.NbClock
import io.github.alien2003.nightbaseline.ui.interaction.NbFrame
import io.github.alien2003.nightbaseline.ui.interaction.NbMotionProbe
import io.github.alien2003.nightbaseline.ui.interaction.PREWARM_POSES
import io.github.alien2003.nightbaseline.ui.interaction.modalPanel
import io.github.alien2003.nightbaseline.ui.interaction.nbPush
import io.github.alien2003.nightbaseline.ui.layout.LayoutInputs
import io.github.alien2003.nightbaseline.ui.layout.resolveLayout
import io.github.alien2003.nightbaseline.ui.material.EffectsDecision
import io.github.alien2003.nightbaseline.ui.metric.MetricDetailState
import io.github.alien2003.nightbaseline.ui.metric.MetricDetailViewModel
import io.github.alien2003.nightbaseline.ui.sample.SampleData
import io.github.alien2003.nightbaseline.ui.shell.PerfProbe
import io.github.alien2003.nightbaseline.ui.theme.NightBaselineTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Round 9 of ADR 0011 (the cold-start costs measured on the emulator at round 8), each stated with the failure it shows
 * without its fix.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w412dp-h915dp-port-420dpi")
class NavRound9Test {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var nav: NavHostController
    private var controller: ActivityController<ComponentActivity>? = null
    private val activity: ComponentActivity get() = controller!!.get()
    private val counts = ConcurrentHashMap<String, AtomicInteger>()
    private val frames = CopyOnWriteArrayList<NbFrame>()

    @Before
    fun setUp() {
        PerfProbe.sink = { name -> counts.getOrPut(name) { AtomicInteger() }.incrementAndGet() }
        NbMotionProbe.frames = { frames += it }
        NbClock.nowNanos = { compose.mainClock.currentTime * NANOS_PER_MS }
    }

    @After
    fun tearDown() {
        PerfProbe.sink = null
        NbMotionProbe.frames = null
        NbClock.nowNanos = System::nanoTime
        compose.mainClock.autoAdvance = true
        controller?.pause()?.stop()?.destroy()
        controller = null
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private fun frame() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
    }

    private fun count(name: String): Int = counts[name]?.get() ?: 0

    private fun launch(app: TestApp) {
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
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
    }

    /**
     * Item 1 (measurement: the first sheet after a cold launch, "How the range works" on a Metric page, 237 ms against
     * 80 warm). The Metric page has its own explainer host; round 8 parked only the app's, so the first open on a Metric
     * page composed and measured the whole sheet in its open frame.
     */
    @Test
    fun `item 1 - the first explainer open on a Metric page composes and measures nothing of the sheet`() {
        launch(TestApp())
        compose.mainClock.autoAdvance = false
        val atPush = count(PANEL)
        compose.runOnUiThread { nav.nbPush(MetricRoute(METRIC)) }
        // The push's own frames: the page's explainer is not parked while the push moves (it would cost a frame of it).
        var moving = 0
        repeat(PUSH_FRAMES) {
            frames.clear()
            frame()
            if (frames.any { it.host == "pages" }) {
                moving++
                assertEquals("no explainer composed in a frame of the push (frame $moving)", atPush, count(PANEL))
            }
        }
        assertTrue("the push ran over several frames ($moving)", moving >= MIN_PUSH_FRAMES)
        compose.mainClock.autoAdvance = true
        idle()
        assertTrue("the Metric page parks its explainer once at rest (${count(PANEL)})", count(PANEL) > atPush)
        compose.mainClock.autoAdvance = false
        repeat(REST_FRAMES) { frame() }
        val c0 = count(PANEL)
        val m0 = count("measure:$BODY")
        compose.onAllNodesWithContentDescription("How the range works")[0].performClick()
        frame()
        assertEquals("zero compositions of the sheet in the open frame", c0, count(PANEL))
        assertEquals("zero measure passes of the sheet in the open frame", m0, count("measure:$BODY"))
        repeat(REST_FRAMES) { frame() }
        assertEquals("zero compositions while it opens", c0, count(PANEL))
        assertTrue(
            "the sheet is shown",
            compose.onAllNodesWithText("How your usual range works").fetchSemanticsNodes().isNotEmpty(),
        )
        compose.mainClock.autoAdvance = true
        idle()
    }

    /**
     * Item 1, the render paths: the warm-up of a parked panel draws an open's pose on the way (the scrim below full
     * alpha, the panel moving) and its rest, and both on screen (not only into an offscreen buffer at 1/100 alpha):
     * measured on the emulator, round 8's two offscreen frames at rest left four shader programs to the open's first
     * frames (TextureOp, FillRectOp, FillRRectOp, EllipticalRRectOp, about 240 ms on the render thread).
     */
    @Test
    fun `item 1 - a parked panel's warm-up draws an open's poses on screen, not only its rest offscreen`() {
        var open by mutableStateOf<Int?>(null)
        val drawn = CopyOnWriteArrayList<Float>()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        activity.setContent {
            NightBaselineTheme(darkTheme = true, effects = EffectsDecision.ForcedSolid) {
                Box(Modifier.fillMaxSize()) {
                    ModalHost(open, onDismiss = { open = null }, prewarm = 1) { v ->
                        // The panel's own layer reads the pose the host gives it in each frame.
                        Box(Modifier.modalPanel(state).graphicsLayer { if (state.warmPose) drawn += state.warmP }) {
                            NbText("sheet $v")
                        }
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        repeat(PARK_WAIT) { frame() }
        val warm = PREWARM_POSES.map { (if (it.offscreen) "offscreen " else "on screen ") + it.p }
        assertTrue(
            "a warm-up frame on the way (0 < p < 1) drawn on screen: $warm",
            PREWARM_POSES.any { !it.offscreen && it.p > 0f && it.p < 1f },
        )
        assertTrue("a warm-up frame at rest drawn on screen: $warm", PREWARM_POSES.any { !it.offscreen && it.p == 1f })
        assertTrue("the panel's layer saw the poses on the way: $drawn", drawn.any { it > 0f && it < 1f })
        compose.mainClock.autoAdvance = true
        idle()
    }

    /**
     * Item 2 (measurement: the first Metric push after a cold launch slid in as the skeleton, content about 250 ms after
     * the push settled). Home builds the Metric states of its rows ahead, so a push from Home finds its state in the
     * cache even when no read completes after Home was shown.
     */
    @Test
    fun `item 2 - after Home is shown, the first Metric push shows its content from its first frame`() {
        val gate = MutableStateFlow(true)
        val app = TestApp(nightsGate = gate)
        launch(app)
        val key = MetricDetailViewModel.cacheKey(MetricId(METRIC), null, null)
        val cached = app.data.screens.get<MetricDetailState>(key)
        assertNotNull("Home built the state of its row's Metric page ahead ($key)", cached)
        assertFalse("and it is the content, not the skeleton", cached!!.loading)
        // From now on no read completes: whatever the page shows in its first frame comes from the cache.
        gate.value = false
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { nav.nbPush(MetricRoute(METRIC)) }
        frame()
        assertTrue(
            "the page's content (the period selector) is there in the push's first frame",
            compose.onAllNodesWithText("30 nights").fetchSemanticsNodes().isNotEmpty(),
        )
        compose.mainClock.autoAdvance = true
        idle()
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
        const val METRIC = "respiratory_rate"
        const val PANEL = "RangeExplainerPanel"
        const val BODY = "RangeExplainerBody"
        const val PUSH_FRAMES = 30
        const val MIN_PUSH_FRAMES = 5
        const val REST_FRAMES = 30
        const val PARK_WAIT = 30
    }
}
