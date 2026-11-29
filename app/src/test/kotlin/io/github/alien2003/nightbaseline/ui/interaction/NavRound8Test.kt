package io.github.alien2003.nightbaseline.ui.interaction

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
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

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
        const val RUN_FRAMES = 90
        const val MIN_FRAMES = 6
        const val TOL_PX = 0.5f
    }
}
