package io.github.alien2003.nightbaseline.ui.interaction

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import io.github.alien2003.nightbaseline.ui.components.NbText
import io.github.alien2003.nightbaseline.ui.material.EffectsDecision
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

/**
 * Round 8 of ADR 0011 in real hosts, each stated with the failure it shows without its fix (the owner's phone feedback
 * on 0.1.2 and the open items of round 7).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w412dp-h915dp-port-420dpi")
class NavRound8Test {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var controller: ActivityController<ComponentActivity>? = null
    private val activity: ComponentActivity get() = controller!!.get()
    private val frames = CopyOnWriteArrayList<NbFrame>()

    @Before
    fun setUp() {
        NbMotionProbe.frames = { frames += it }
        NbClock.nowNanos = { compose.mainClock.currentTime * NANOS_PER_MS }
        NbClock.framePeriodNanos = NbClock.DEFAULT_FRAME_NANOS
    }

    @After
    fun tearDown() {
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

    /** One layer of one frame: its translation, alpha and dim, and whether it is drawn on top. */
    private data class LayerFrame(
        val tx: Float,
        val alpha: Float,
        val dim: Float,
        val onTop: Boolean,
    )

    /** The frames of the section host's motion to [to]: the entering and the leaving layer of each drawn frame. */
    private fun tabRun(
        set: (Int) -> Unit,
        to: Int,
    ): List<Pair<LayerFrame, LayerFrame>> {
        frames.clear()
        set(to)
        repeat(RUN_FRAMES) { frame() }
        return frames.filter { it.host == "sec" }.map { f ->
            LayerFrame(f.toPose.tx, f.toPose.alpha, f.toPose.dim, f.upper == f.to) to
                LayerFrame(f.fromPose.tx, f.fromPose.alpha, f.fromPose.dim, f.upper == f.from)
        }
    }

    @Test
    fun `item 2 - a tab change to the right and the change back are mirror images frame by frame`() {
        for (dark in listOf(true, false)) {
            var selected by mutableStateOf(0)
            controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            activity.setContent {
                NightBaselineTheme(darkTheme = dark, effects = EffectsDecision.ForcedSolid) {
                    NbSectionHost(selected, listOf(0, 1, 2), onBackToFirst = { selected = 0 }, id = "sec") { _, _ ->
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
            idle()
            compose.mainClock.autoAdvance = false
            // Every section visited once first: a section composed for the first time reports its first frame before
            // its layer has a size (both directions then start from visited sections, as switching back and forth does).
            listOf(1, 2, 0).forEach { tabRun({ s -> selected = s }, it) }
            val right = tabRun({ selected = it }, 1)
            val left = tabRun({ selected = it }, 0)
            // Also between two sections further along the bar (1 -> 2 -> 1): the same curves.
            tabRun({ selected = it }, 1)
            val right2 = tabRun({ selected = it }, 2)
            val left2 = tabRun({ selected = it }, 1)
            for ((name, r, l) in listOf(Triple("0 <-> 1", right, left), Triple("1 <-> 2", right2, left2))) {
                assertTrue("dark=$dark $name: both directions move over frames (${r.size}, ${l.size})", r.size >= MIN_FRAMES)
                assertEquals("dark=$dark $name: the same number of frames", r.size, l.size)
                r.zip(l).forEachIndexed { k, (a, b) ->
                    val (aTo, aFrom) = a
                    val (bTo, bFrom) = b
                    // Before round 8: to the right the entering section was the upper layer (push curve), back to the
                    // left the leaving one was (pop curve), so the layers' curves differed by direction.
                    assertEquals("dark=$dark $name frame $k: entering tx mirrored", aTo.tx, -bTo.tx, TOL_PX)
                    assertEquals("dark=$dark $name frame $k: leaving tx mirrored", aFrom.tx, -bFrom.tx, TOL_PX)
                    assertEquals("dark=$dark $name frame $k: entering alpha", aTo.alpha, bTo.alpha, 1e-4f)
                    assertEquals("dark=$dark $name frame $k: leaving alpha", aFrom.alpha, bFrom.alpha, 1e-4f)
                    assertEquals("dark=$dark $name frame $k: entering dim", aTo.dim, bTo.dim, 1e-4f)
                    assertEquals("dark=$dark $name frame $k: leaving dim", aFrom.dim, bFrom.dim, 1e-4f)
                    assertEquals("dark=$dark $name frame $k: the same layer on top", aTo.onTop, bTo.onTop)
                    assertEquals("dark=$dark $name frame $k: the same layer on top", aFrom.onTop, bFrom.onTop)
                }
                assertTrue("dark=$dark $name: it moves", r.any { abs(it.first.tx) > 1f })
            }
            compose.mainClock.autoAdvance = true
            controller?.pause()?.stop()?.destroy()
            controller = null
        }
    }

    /** Compositions, measure passes and draws of a sheet's content. */
    private class SheetCounts {
        var compositions = 0
        var measures = 0
        var draws = 0
    }

    /** A sheet panel of [SHEET_ROWS] rows that counts its compositions, measure passes and draws into [c]. */
    @Composable
    private fun CountedSheet(
        state: ModalState,
        v: Int,
        c: SheetCounts,
    ) {
        SideEffect { c.compositions++ }
        Column(
            Modifier
                .modalPanel(state)
                .layout { m, k ->
                    c.measures++
                    val p = m.measure(k)
                    layout(p.width, p.height) { p.place(0, 0) }
                }.drawBehind { c.draws++ },
        ) {
            repeat(SHEET_ROWS) { NbText("sheet $v row $it") }
        }
    }

    @Test
    fun `item 4 (R3-5) - the first sheet open after launch composes and measures nothing of the sheet`() {
        var open by mutableStateOf<Int?>(null)
        val c = SheetCounts()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        activity.setContent {
            NightBaselineTheme(darkTheme = true, effects = EffectsDecision.ForcedSolid) {
                Box(Modifier.fillMaxSize()) {
                    // As in the app (AppNavHost's sheets): the host's lambda calls the panel's composable.
                    ModalHost(open, onDismiss = { open = null }, prewarm = 1) { v -> CountedSheet(state, v, c) }
                }
            }
        }
        // Launch: the parked panel is composed a few frames after the host appears and drawn once, invisibly.
        compose.mainClock.autoAdvance = false
        repeat(PARK_WAIT) {
            frame()
            drawWindow()
        }
        assertTrue("the sheet is composed ahead (parked) after launch", c.compositions > 0)
        assertTrue("and measured ahead", c.measures > 0)
        assertTrue("and drawn once to warm its render paths", c.draws > 0)
        assertEquals("parked: no semantics", 0, compose.onAllNodesWithText("sheet 1 row 0").fetchSemanticsNodes().size)
        val drawsParked = c.draws
        repeat(PARK_WAIT) {
            frame()
            drawWindow()
        }
        assertEquals("parked: not drawn after its warm-up", drawsParked, c.draws)
        val c0 = c.compositions
        val m0 = c.measures
        // The open frame and the frames of the motion: before round 8 the warmed panel had been dropped after two
        // frames, so the first open composed and measured the whole sheet in its first frame.
        compose.runOnUiThread { open = 1 }
        frame()
        assertEquals("zero compositions of the sheet in the open frame", c0, c.compositions)
        assertEquals("zero measure passes of the sheet in the open frame", m0, c.measures)
        frames.clear()
        repeat(RUN_FRAMES) { frame() }
        assertTrue("it opened on the spring (${frames.size} frames)", frames.count { it.host == "modal" } >= MIN_FRAMES)
        assertEquals("zero compositions while it opens", c0, c.compositions)
        assertTrue("shown: its semantics are there", compose.onAllNodesWithText("sheet 1 row 0").fetchSemanticsNodes().isNotEmpty())
        // Closed again: it is parked, not dropped, and the next open composes nothing either.
        compose.runOnUiThread { open = null }
        repeat(RUN_FRAMES) { frame() }
        assertEquals("parked again: no semantics", 0, compose.onAllNodesWithText("sheet 1 row 0").fetchSemanticsNodes().size)
        val c1 = c.compositions
        compose.runOnUiThread { open = 1 }
        frame()
        assertEquals("the second open composes nothing", c1, c.compositions)
        compose.mainClock.autoAdvance = true
        idle()
    }

    /** Draws the window once in software (the test clock's frames compose and lay out, they do not draw). */
    private fun drawWindow() {
        val view = activity.window.decorView
        val bitmap =
            android.graphics.Bitmap.createBitmap(
                view.width.coerceAtLeast(1),
                view.height.coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888,
            )
        view.draw(android.graphics.Canvas(bitmap))
    }

    @Test
    fun `item 5 (measurement 6) - an edge stroke the platform cancels for the back gesture never steps the pager`() {
        var previous = 0
        var next = 0
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        activity.setContent {
            NightBaselineTheme(darkTheme = true, effects = EffectsDecision.ForcedSolid) {
                Box(Modifier.fillMaxSize().testTag("pager").nbStepArea(onPrevious = { previous++ }, onNext = { next++ }))
            }
        }
        idle()
        val pager = compose.onNodeWithTag("pager")
        // The stroke from the left edge as the app sees it before the platform takes it for Back: a down at the
        // edge, moves well past the touch slop and the step distance, then the platform's cancel.
        for (stroke in 1..STROKES) {
            pager.performTouchInput {
                down(Offset(2f, centerY))
                repeat(EDGE_MOVES) { moveBy(Offset(EDGE_STEP_PX, 0f)) }
                cancel()
            }
            idle()
            // Before round 8 the cancel was taken as a lift: the projected travel stepped to the previous night.
            assertEquals("stroke $stroke: no step from a cancelled edge stroke", 0, previous + next)
        }
        // The same stroke lifted is a step (the control).
        pager.performTouchInput {
            down(Offset(2f, centerY))
            repeat(EDGE_MOVES) { moveBy(Offset(EDGE_STEP_PX, 0f)) }
            up()
        }
        idle()
        assertEquals("a lifted swipe steps once", 1, previous)
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
        const val RUN_FRAMES = 90
        const val MIN_FRAMES = 6
        const val TOL_PX = 0.5f
        const val SHEET_ROWS = 40
        const val PARK_WAIT = 30
        const val STROKES = 10
        const val EDGE_MOVES = 8
        const val EDGE_STEP_PX = 40f
    }
}
