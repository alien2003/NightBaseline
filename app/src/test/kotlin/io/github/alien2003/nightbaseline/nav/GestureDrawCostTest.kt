package io.github.alien2003.nightbaseline.nav

import android.app.Application
import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import io.github.alien2003.nightbaseline.testing.TestApp
import io.github.alien2003.nightbaseline.ui.components.TopLevel
import io.github.alien2003.nightbaseline.ui.interaction.NbClock
import io.github.alien2003.nightbaseline.ui.interaction.NbMotionProbe
import io.github.alien2003.nightbaseline.ui.layout.LayoutInputs
import io.github.alien2003.nightbaseline.ui.layout.resolveLayout
import io.github.alien2003.nightbaseline.ui.material.EffectsDecision
import io.github.alien2003.nightbaseline.ui.sample.SampleData
import io.github.alien2003.nightbaseline.ui.shell.PerfProbe
import io.github.alien2003.nightbaseline.ui.theme.NightBaselineTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * ADR 0011 rounds 10 and 11: what each frame of a back gesture records again, counted through [PerfProbe] on real
 * hardware draws (a [RenderNode] recording of the window after every frame, so only invalidated layers record). The
 * glass bar of the moving page below records its Haze blur in every frame (Haze follows its position on screen); the
 * 0.1.5-beta.1 freeze kept it from the motion's first frame on, which made that first frame the dearest one (a hitch
 * at the start of every motion on the owner's phone). The freeze is gone: the criterion is the worst frame, every
 * frame of a gesture costs the same, and the blur itself is made cheaper with Haze's Performance mode.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "en-rUS-w482dp-h1107dp-port-378dpi")
class GestureDrawCostTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var nav: NavHostController
    private lateinit var activity: ComponentActivity
    private val counts = ConcurrentHashMap<String, AtomicInteger>()
    private val hosts = java.util.concurrent.CopyOnWriteArraySet<String>()

    @Before
    fun setUp() {
        PerfProbe.sink = { name -> counts.getOrPut(name) { AtomicInteger() }.incrementAndGet() }
        NbClock.nowNanos = { compose.mainClock.currentTime * NANOS_PER_MS }
    }

    @After
    fun tearDown() {
        PerfProbe.sink = null
        NbMotionProbe.frames = null
        NbClock.nowNanos = System::nanoTime
    }

    private fun launch(dark: Boolean) {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            nav = rememberNavController()
            CompositionLocalProvider(LocalViewModelFactory provides TestApp().factory) {
                NightBaselineTheme(darkTheme = dark, effects = EffectsDecision.ForcedGlass) {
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
        draw()
    }

    /** One hardware draw of the window: only the layers invalidated since the last draw record again. */
    private fun draw() {
        val view = activity.window.decorView
        if (view.width <= 0 || view.height <= 0) return
        val node = RenderNode("probe")
        node.setPosition(0, 0, view.width, view.height)
        val canvas = node.beginRecording(view.width, view.height)
        try {
            view.draw(canvas)
        } finally {
            node.endRecording()
            node.discardDisplayList()
        }
    }

    private fun frame() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idle()
        draw()
    }

    private fun settle() {
        compose.mainClock.autoAdvance = true
        idle()
        compose.mainClock.autoAdvance = false
        repeat(REST_FRAMES) { frame() }
    }

    private fun snapshot(): Map<String, Int> = counts.mapValues { it.value.get() }.toSortedMap()

    private val widthPx: Float get() =
        activity.resources.displayMetrics.widthPixels
            .toFloat()

    /** Gesture start and eight move frames: the draw hits of each frame. */
    private fun gestureFrames(): List<Map<String, Int>> {
        val back = activity.onBackPressedDispatcher
        val out = ArrayList<Map<String, Int>>()
        var before = snapshot()

        fun mark() {
            val now = snapshot()
            out += now.mapValues { (k, v) -> v - (before[k] ?: 0) }.filterValues { it != 0 }
            before = now
        }
        // A frame at rest first: what the window records with nothing moving.
        frame()
        mark()
        hosts.clear()
        NbMotionProbe.frames = { hosts += it.host }
        compose.runOnUiThread { back.dispatchOnBackStarted(BackEventCompat(0f, TOUCH_Y, 0f, BackEventCompat.EDGE_LEFT)) }
        frame()
        mark()
        for (i in 1..MOVES) {
            val f = i * 0.04f
            compose.runOnUiThread { back.dispatchOnBackProgressed(BackEventCompat(f * widthPx, TOUCH_Y, f, BackEventCompat.EDGE_LEFT)) }
            frame()
            mark()
        }
        NbMotionProbe.frames = null
        compose.runOnUiThread { back.dispatchOnBackCancelled() }
        settle()
        return out
    }

    private fun settings(
        dark: Boolean,
        row: String,
        opened: String,
    ): List<Map<String, Int>> {
        launch(dark)
        compose.onAllNodesWithText("Settings")[0].performClick()
        idle()
        // The row's own click action: the last rows of the list end under the floating bar, where a tap at the
        // row's centre lands on the bar.
        compose.onNode(hasText(row) and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.autoAdvance = false
        settle()
        assertTrue("the sub-page is open", compose.onAllNodesWithText(opened).fetchSemanticsNodes().isNotEmpty())
        return gestureFrames()
    }

    private fun night(
        dark: Boolean,
        from: TopLevel,
    ): List<Map<String, Int>> {
        launch(dark)
        compose.runOnIdle { nav.navigate(NightRoute(SampleData.LAST_WAKE.minusDays(3).toString(), from.name)) }
        compose.mainClock.autoAdvance = false
        settle()
        return gestureFrames()
    }

    /**
     * Frame 0 is at rest, frame 1 the gesture's start, then the moves. The worst-frame criterion (round 11, the owner
     * felt the 0.1.5-beta.1 freeze as a hitch at the start of every motion): no frame of the gesture, its first ones
     * included, records more glass blurs than the median frame. The glass of a moving page follows it live, as in
     * 0.1.4. (The gesture's start also records the page below once as it is drawn again after being parked; that is
     * the same in 0.1.4 and not the glass, so it is not counted here.)
     */
    private fun assertNoHitch(
        name: String,
        frames: List<Map<String, Int>>,
    ) {
        val routes = nav.currentBackStack.value.mapNotNull { it.destination.route?.substringAfterLast('.') }
        val report = "hosts moved: $hosts, routes: $routes\n" + frames.mapIndexed { i, f -> "frame $i: $f" }.joinToString("\n")
        assertTrue("$name: the gesture moves a page stack\n$report", hosts.any { it == "settings" || it == "pages" })
        assertTrue("$name: a glass surface was drawn at all\n$report", frames.any { f -> f.keys.any { it.startsWith(GLASS) } })
        val cost = frames.drop(1).map { f -> f.filterKeys { it.startsWith(GLASS) }.values.sum() }
        val median = cost.sorted()[cost.size / 2]
        cost.forEachIndexed { i, c ->
            assertTrue("$name: frame ${i + 1} of the gesture records $c glass blurs, the median frame $median\n$report", c <= median)
        }
    }

    @Test
    fun `settings - sensitivity, light - no frame of a back gesture blurs more glass than the median frame`() {
        assertNoHitch("settings sensitivity light", settings(false, "Balanced", "Fewer notes"))
    }

    @Test
    fun `settings - about, dark - no frame of a back gesture blurs more glass than the median frame`() {
        assertNoHitch("settings about dark", settings(true, "About NightBaseline", "Open-source licenses"))
    }

    @Test
    fun `settings - about, light - no frame of a back gesture blurs more glass than the median frame`() {
        assertNoHitch("settings about light", settings(false, "About NightBaseline", "Open-source licenses"))
    }

    @Test
    fun `night from home, light - no frame of a back gesture blurs more glass than the median frame`() {
        assertNoHitch("night home light", night(false, TopLevel.Home))
    }

    @Test
    fun `night from history, dark - no frame of a back gesture blurs more glass than the median frame`() {
        assertNoHitch("night history dark", night(true, TopLevel.History))
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
        const val TOUCH_Y = 600f
        const val REST_FRAMES = 4
        const val MOVES = 8
        const val GLASS = "draw:glass-"
    }
}
