package io.github.alien2003.nightbaseline.ui.interaction

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize

/**
 * Whether the layer the caller is drawn in moves as a whole now (ADR 0011, round 10): a motion of a stack host that
 * draws this layer (a push, a pop, a back gesture and its settle), or of any host around it. A moving layer only
 * changes its layer properties (translation, the dim), so whatever it draws looks the same in every frame of the
 * motion; [nbFrozenWhileMoving] keeps it so.
 */
@Stable
internal class NbLayerMotion(
    private val parent: NbLayerMotion?,
    private val own: State<Boolean>,
) {
    /** True while this layer or a layer around it moves. Reads derived snapshot state: only a change invalidates. */
    fun moving(): Boolean = own.value || parent?.moving() == true
}

/** The motion of the layer the caller is drawn in; null outside every stack host. */
internal val LocalNbLayerMotion = staticCompositionLocalOf<NbLayerMotion?> { null }

/** The [NbLayerMotion] of layer [key] of [transition], inside [parent]. */
internal fun layerMotion(
    transition: NbTransition,
    key: Any,
    parent: NbLayerMotion?,
): NbLayerMotion = NbLayerMotion(parent, derivedStateOf { transition.moving && key in transition.layers() })

/** The recording a frozen element draws, and the size it was made at. */
private class FrozenRecording(
    val layer: GraphicsLayer,
) {
    var valid = false
    var size = IntSize.Zero
}

/**
 * Draws the element as it was in the first frame of a motion that moves its whole layer, until the layer is at rest
 * again (ADR 0011, round 10). For content whose draw follows its position on screen although nothing in it changes
 * while its page moves: the glass blur of the shell records its backdrop again whenever its page moves, so a moving
 * page blurred its bars again in every frame of a push, a pop or a back gesture (twice the render-thread and GPU time
 * of a page without glass, measured on the owner's phone). The page moves as one piece, so the recording of the
 * motion's first frame is exactly what every later frame of the motion would draw. At rest the element draws itself
 * directly (nothing is added), so it looks the same pixel for pixel; a size change or a new [key] (what the element
 * draws changed: the top bar's strength) records it again.
 */
@Composable
fun Modifier.nbFrozenWhileMoving(key: Any? = null): Modifier {
    val motion = LocalNbLayerMotion.current ?: return this
    val layer = rememberGraphicsLayer()
    val recording = remember(layer, key) { FrozenRecording(layer) }
    return drawWithContent {
        if (!motion.moving()) {
            recording.valid = false
            drawContent()
            return@drawWithContent
        }
        val now = IntSize(size.width.toInt(), size.height.toInt())
        if (!recording.valid || recording.size != now) {
            recording.layer.record(now) { this@drawWithContent.drawContent() }
            recording.valid = true
            recording.size = now
        }
        drawLayer(recording.layer)
    }
}
