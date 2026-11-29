package io.github.alien2003.nightbaseline.ui.layout

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The device matrix of `layouts.md` 11 maps to the modes it names; the split family of ADR 0013 holds. */
class LayoutResolverTest {
    private fun mode(
        w: Float,
        h: Float,
        vFold: FoldInfo? = null,
        hFold: FoldInfo? = null,
    ) = resolveLayout(LayoutInputs(w, h, verticalFold = vFold, horizontalFold = hFold)).mode

    private fun spec(
        w: Float,
        h: Float,
        vFold: FoldInfo? = null,
        hFold: FoldInfo? = null,
        fontScale: Float = 1f,
    ) = resolveLayout(LayoutInputs(w, h, fontScale = fontScale, verticalFold = vFold, horizontalFold = hFold))

    /** What a layout shows apart from where its split line is (ADR 0013): two panes, a split line, the navigation. */
    private fun panes(spec: LayoutSpec) = Triple(spec.twoPanes, spec.split != null, spec.navigation)

    private fun line(
        w: Float,
        h: Float,
        vFold: FoldInfo? = null,
    ): FoldInfo = spec(w, h, vFold = vFold).split ?: error("no split line at $w x $h")

    @Test
    fun `layouts md 11 device ids resolve to their modes`() {
        assertEquals(LayoutMode.Compact, mode(412f, 915f))
        assertEquals(LayoutMode.Compact, mode(360f, 640f))
        assertEquals(LayoutMode.Compact, mode(482f, 1107f))
        assertEquals(LayoutMode.WideShort, mode(915f, 412f))
        assertEquals(LayoutMode.CompactShort, mode(412f, 430f))
        assertEquals(LayoutMode.Glance, mode(340f, 352f))
        assertEquals(LayoutMode.Glance, mode(256f, 480f))
        assertEquals(LayoutMode.Glance, mode(260f, 260f))
        assertEquals(LayoutMode.Tabletop, mode(412f, 915f, hFold = FoldInfo(457f, separating = true)))
        assertEquals(LayoutMode.Medium, mode(692f, 763f, vFold = FoldInfo(346f, separating = false)))
        assertEquals(LayoutMode.Expanded, mode(951f, 1050f, vFold = FoldInfo(475f, separating = false)))
        assertEquals(LayoutMode.Book, mode(692f, 763f, vFold = FoldInfo(346f, separating = true)))
        assertEquals(LayoutMode.Tabletop, mode(763f, 692f, hFold = FoldInfo(346f, separating = true)))
        assertEquals(LayoutMode.Medium, mode(800f, 1280f))
        assertEquals(LayoutMode.Large, mode(1280f, 800f))
        assertEquals(LayoutMode.Expanded, mode(1024f, 640f))
        assertEquals(LayoutMode.ExtraLarge, mode(1600f, 900f))
    }

    @Test
    fun `half-open, open and tablet share one pane set`() {
        val book = spec(692f, 763f, vFold = FoldInfo(346f, separating = true))
        assertEquals(Triple(true, true, NavigationKind.RailIcons), panes(book))
        val family =
            listOf(
                "open, 520 dpi, flat crease" to spec(692f, 763f, vFold = FoldInfo(346f, separating = false)),
                "open, 378 dpi, font 1.35" to spec(951f, 1050f, vFold = FoldInfo(475f, separating = false), fontScale = 1.35f),
                "half-open, 378 dpi, font 1.35" to spec(951f, 1050f, vFold = FoldInfo(475f, separating = true), fontScale = 1.35f),
                "open, no folding feature" to spec(692f, 763f),
                "tablet portrait" to spec(800f, 1280f),
                "tablet portrait, font 2.0" to spec(800f, 1280f, fontScale = 2f),
                "tablet landscape" to spec(1280f, 800f),
                "small tablet landscape" to spec(1024f, 640f),
                "desktop" to spec(1600f, 900f),
            )
        family.forEach { (name, layout) -> assertEquals(panes(book), panes(layout), name) }
    }

    @Test
    fun `half-open splits exactly at the hinge`() {
        val hinge = FoldInfo(346f, separating = true)
        assertEquals(hinge, spec(692f, 763f, vFold = hinge).split)
        val occluding = FoldInfo(475f, separating = true, occludedDp = 10f)
        assertEquals(occluding, spec(951f, 1050f, vFold = occluding).split)
    }

    @Test
    fun `open and tablet split at the fixed proportion`() {
        // railArea 96 dp + 42 % of the rest; the start pane's content is capped at 400 dp (+ gutter + 12 dp clearance).
        val open = line(692f, 763f, vFold = FoldInfo(346f, separating = false))
        assertEquals(96f + (692f - 96f) * SPLIT_SHARE, open.positionDp, 0.01f)
        assertFalse(open.separating)
        assertEquals(0f, open.occludedDp)
        // The open inner screen keeps the split line where the half-open book has its hinge (within 1 dp).
        assertEquals(346f, open.positionDp, 1f)
        assertEquals(96f + (951f - 96f) * SPLIT_SHARE, line(951f, 1050f).positionDp, 0.01f)
        assertEquals(96f + (800f - 96f) * SPLIT_SHARE, line(800f, 1280f).positionDp, 0.01f)
        assertEquals(96f + (1024f - 96f) * SPLIT_SHARE, line(1024f, 640f).positionDp, 0.01f)
        // Tablet landscape and desktop (32 dp gutter): capped at 96 + 32 + 400 + 12.
        assertEquals(540f, line(1280f, 800f).positionDp, 0.01f)
        assertEquals(540f, line(1600f, 900f).positionDp, 0.01f)
    }

    @Test
    fun `phone-like windows and tabletop have no split`() {
        listOf(
            spec(412f, 915f),
            spec(482f, 1107f),
            spec(915f, 412f),
            spec(412f, 430f),
            spec(340f, 352f),
            spec(346f, 763f),
        ).forEach { layout ->
            assertNull(layout.split, layout.mode.name)
            assertFalse(layout.twoPanes, layout.mode.name)
        }
        // Tabletop keeps its own arrangement: the view above the fold, controls and the bar below it.
        val tabletop = spec(763f, 692f, hFold = FoldInfo(346f, separating = true))
        assertEquals(LayoutMode.Tabletop, tabletop.mode)
        assertNull(tabletop.split)
        assertEquals(NavigationKind.Bar, tabletop.navigation)
    }

    @Test
    fun `navigation per mode`() {
        assertEquals(NavigationKind.Bar, resolveLayout(LayoutInputs(412f, 915f)).navigation)
        assertEquals(NavigationKind.RailIcons, resolveLayout(LayoutInputs(915f, 412f)).navigation)
        // One rail for the whole split family (ADR 0013): the icon rail of the half-open book.
        assertEquals(NavigationKind.RailIcons, resolveLayout(LayoutInputs(1280f, 800f)).navigation)
        assertEquals(NavigationKind.RailIcons, resolveLayout(LayoutInputs(800f, 1280f)).navigation)
        assertEquals(NavigationKind.None, resolveLayout(LayoutInputs(340f, 352f)).navigation)
        // Book always shows the (icon) rail, also on the owner's 692 dp inner screen (review round 1, integration).
        assertEquals(NavigationKind.RailIcons, resolveLayout(LayoutInputs(692f, 763f, verticalFold = FoldInfo(346f, true))).navigation)
    }
}
