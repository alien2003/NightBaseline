package io.github.alien2003.nightbaseline.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout

/**
 * Counting hooks for the cost tests (`TabSwitchCostTest`): how often a screen or row body runs (composition or
 * recomposition) and how often a ViewModel maps its inputs to UI state. A no-op in the app: nothing installs a
 * [sink], so a hook is one volatile read.
 */
object PerfProbe {
    /** Receives the name of every hit; set by tests only. */
    @Volatile
    var sink: ((String) -> Unit)? = null

    /** Records one hit of [name]. */
    fun hit(name: String) {
        sink?.invoke(name)
    }
}

/** Records one run of the calling composable's body under [name] (it runs in the caller's restart scope). */
@Composable
@NonRestartableComposable
fun CountComposition(name: String) {
    PerfProbe.sink?.invoke(name)
}

/**
 * Counts every measure pass of the element it modifies under [name] (`"measure:" + name`); nothing is added unless a
 * test installed a [PerfProbe.sink] before the element was composed.
 */
fun Modifier.countMeasure(name: String): Modifier {
    if (PerfProbe.sink == null) return this
    val hit = "measure:$name"
    return layout { measurable, constraints ->
        PerfProbe.hit(hit)
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

/**
 * Counts every recording of the element's draw under [name] (`"draw:" + name`): it runs only when the layer that holds
 * the element records its content again, not when a layer above it only moves (layer properties). Nothing is added
 * unless a test installed a [PerfProbe.sink] before the element was composed.
 */
fun Modifier.countDraw(name: String): Modifier {
    if (PerfProbe.sink == null) return this
    val hit = "draw:$name"
    return drawWithContent {
        PerfProbe.hit(hit)
        drawContent()
    }
}
