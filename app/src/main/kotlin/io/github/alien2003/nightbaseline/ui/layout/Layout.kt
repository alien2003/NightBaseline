package io.github.alien2003.nightbaseline.ui.layout

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.alien2003.nightbaseline.ui.theme.NbDimens

/** A fold or hinge in the window, in dp from the start (vertical) or top (horizontal) edge. */
@Immutable
data class FoldInfo(
    /** Position of the fold's centre. */
    val positionDp: Float,
    /** Whether it separates the window into two logical areas (book, tabletop). */
    val separating: Boolean,
    /** Width of the occluded hinge area (0 for a seamless fold). */
    val occludedDp: Float = 0f,
)

/** Everything `resolveLayout` looks at (`layouts.md` 3.1); screenshot tests construct it directly. */
@Immutable
data class LayoutInputs(
    /** Window width. */
    val widthDp: Float,
    /** Window height. */
    val heightDp: Float,
    /** System font scale. */
    val fontScale: Float = 1f,
    /** A vertical fold (book posture when separating). */
    val verticalFold: FoldInfo? = null,
    /** A horizontal fold (tabletop when separating). */
    val horizontalFold: FoldInfo? = null,
    /** A mouse or trackpad was used. */
    val precisePointer: Boolean = false,
)

/** Layout modes of `layouts.md` 3.2, checked in this order. */
enum class LayoutMode {
    /** `min(w, h) < 320` or (`w < 400` and `h < 480`): flip cover screens, tiny windows. */
    Glance,

    /** Separating horizontal fold and `h >= 480`. */
    Tabletop,

    /** Separating vertical fold and `w >= 600`. */
    Book,

    /** `w < 600` and `h < 480`. */
    CompactShort,

    /** `w < 600`. */
    Compact,

    /** `w >= 600` and `h < 480`. */
    WideShort,

    /** `600 <= w < 840`. */
    Medium,

    /** `840 <= w < 1200`. */
    Expanded,

    /** `1200 <= w < 1600`. */
    Large,

    /** `w >= 1600`. */
    ExtraLarge,
}

/** The navigation shell of a layout (`layouts.md` 4). */
enum class NavigationKind {
    /** No bar; a "More" button opens a sheet (Glance). */
    None,

    /** Floating bottom bar. */
    Bar,

    /**
     * Floating rail, icons only (labels as content description and tooltip): WideShort and every split layout (Book,
     * Medium, Expanded, Large, ExtraLarge; ADR 0013).
     */
    RailIcons,
}

/** The one layout decision passed down the UI tree. */
@Immutable
data class LayoutSpec(
    /** Mode. */
    val mode: LayoutMode,
    /** Navigation shell. */
    val navigation: NavigationKind,
    /** Side gutter. */
    val gutter: Dp,
    /** Whether list-detail shows two panes: exactly the split layouts ([split] is set; ADR 0013). */
    val twoPanes: Boolean,
    /** Window width. */
    val widthDp: Float,
    /** Window height. */
    val heightDp: Float,
    /** The separating vertical fold, if any (panes split exactly there). */
    val verticalFold: FoldInfo? = null,
    /** The separating horizontal fold, if any. */
    val horizontalFold: FoldInfo? = null,
    /**
     * The split line of the two panes (ADR 0013, `layouts.md` 3.3): the separating vertical fold in Book, otherwise a
     * seam at the fixed proportion of [splitLineOf] (`separating = false`, nothing occluded). Null in the layouts
     * without the split (Glance, Compact, CompactShort, WideShort, Tabletop).
     */
    val split: FoldInfo? = null,
)

private const val GLANCE_MIN = 320f
private const val GLANCE_W = 400f
private const val SHORT_H = 480f
private const val MEDIUM_W = 600f
private const val EXPANDED_W = 840f
private const val LARGE_W = 1200f
private const val XL_W = 1600f
private const val DEFAULT_WIDTH_DP = 412f
private const val DEFAULT_HEIGHT_DP = 915f

/** Share of the width after the rail that the start (list) pane takes up to the split line (ADR 0013). */
const val SPLIT_SHARE: Float = 0.42f

/** The start pane's content never grows past this; the extra width goes to the detail pane (`listPaneMax`). */
const val SPLIT_LIST_MAX_DP: Float = 400f

/** The modes that split the window into two panes (ADR 0013): one layout family for book, open and tablet. */
val SPLIT_MODES: Set<LayoutMode> =
    setOf(LayoutMode.Book, LayoutMode.Medium, LayoutMode.Expanded, LayoutMode.Large, LayoutMode.ExtraLarge)

/**
 * `layouts.md` 3.2 and 3.3: picks exactly one mode, its navigation, gutter and the split line of the two panes. Pure.
 * Book, Medium, Expanded, Large and ExtraLarge are one layout family (ADR 0013): the same two panes, the same icon
 * rail; they differ only in where the split line is (at the hinge in Book, at [SPLIT_SHARE] otherwise).
 */
fun resolveLayout(inputs: LayoutInputs): LayoutSpec {
    val vFold = inputs.verticalFold?.takeIf { it.separating }
    val hFold = inputs.horizontalFold?.takeIf { it.separating }
    val mode = modeOf(inputs.widthDp, inputs.heightDp, vFold, hFold)
    val navigation = navigationOf(mode)
    val gutter = gutterOf(mode)
    val split = if (mode in SPLIT_MODES) vFold ?: splitLineOf(inputs.widthDp, gutter) else null
    return LayoutSpec(mode, navigation, gutter, split != null, inputs.widthDp, inputs.heightDp, vFold, hFold, split)
}

/**
 * The split line of a split layout without a separating fold (ADR 0013), in dp from the start edge: the rail area plus
 * [SPLIT_SHARE] of the rest, at most so far that the start pane's content is [SPLIT_LIST_MAX_DP] wide (rail area +
 * gutter + content + the 12 dp clearance before the line). The owner's open inner screen (692 dp) gets the line at
 * about 346 dp, where the hinge of the half-open book is.
 */
fun splitLineOf(
    widthDp: Float,
    gutter: Dp,
): FoldInfo {
    val rail = NbDimens.railArea.value
    val byShare = rail + (widthDp - rail) * SPLIT_SHARE
    val cap = rail + gutter.value + SPLIT_LIST_MAX_DP + NbDimens.hingeClearance.value
    return FoldInfo(minOf(byShare, cap), separating = false)
}

@Suppress("CyclomaticComplexMethod") // The ordered rule table of layouts.md 3.2; each line is one mode.
private fun modeOf(
    w: Float,
    h: Float,
    vFold: FoldInfo?,
    hFold: FoldInfo?,
): LayoutMode =
    when {
        minOf(w, h) < GLANCE_MIN || (w < GLANCE_W && h < SHORT_H) -> LayoutMode.Glance
        hFold != null && h >= SHORT_H -> LayoutMode.Tabletop
        vFold != null && w >= MEDIUM_W -> LayoutMode.Book
        w < MEDIUM_W && h < SHORT_H -> LayoutMode.CompactShort
        w < MEDIUM_W -> LayoutMode.Compact
        h < SHORT_H -> LayoutMode.WideShort
        w < EXPANDED_W -> LayoutMode.Medium
        w < LARGE_W -> LayoutMode.Expanded
        w < XL_W -> LayoutMode.Large
        else -> LayoutMode.ExtraLarge
    }

private fun navigationOf(mode: LayoutMode): NavigationKind =
    when (mode) {
        LayoutMode.Glance -> NavigationKind.None

        LayoutMode.Tabletop, LayoutMode.Compact, LayoutMode.CompactShort -> NavigationKind.Bar

        // WideShort and, as one rail for the whole split family (ADR 0013), the icon rail of the half-open book
        // (review round 1, integration). A labelled rail grows with its labels (about 94 dp at font 1.0, more at 2.0)
        // and would leave the start pane of the 692 dp inner screen too narrow for the list (layouts.md 4.2).
        else -> NavigationKind.RailIcons
    }

private fun gutterOf(mode: LayoutMode): Dp =
    when (mode) {
        LayoutMode.Glance -> NbDimens.gutterGlance
        LayoutMode.Compact, LayoutMode.CompactShort, LayoutMode.Tabletop -> NbDimens.gutterCompact
        LayoutMode.Large, LayoutMode.ExtraLarge -> NbDimens.gutterLarge
        else -> NbDimens.gutterMedium
    }

/** The layout in effect (provided by the app scaffold; screenshot tests provide their own). */
val LocalLayoutSpec =
    staticCompositionLocalOf { resolveLayout(LayoutInputs(widthDp = DEFAULT_WIDTH_DP, heightDp = DEFAULT_HEIGHT_DP)) }

/** Gap between panes. */
val PaneSpacer: Dp = 24.dp
