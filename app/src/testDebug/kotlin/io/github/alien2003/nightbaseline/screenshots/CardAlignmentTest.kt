// detekt treats only src/test as tests; this is the test source set of the debug variant (CatalogFrame is debug-only).
@file:Suppress("FunctionNaming", "MagicNumber")

package io.github.alien2003.nightbaseline.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import io.github.alien2003.nightbaseline.catalog.CatalogConfig
import io.github.alien2003.nightbaseline.catalog.CatalogFrame
import io.github.alien2003.nightbaseline.ui.components.CARD_TAG
import io.github.alien2003.nightbaseline.ui.components.PANE_TITLE_TAG
import io.github.alien2003.nightbaseline.ui.components.ROW_TAG
import io.github.alien2003.nightbaseline.ui.components.TOP_BAR_TITLE_TAG
import io.github.alien2003.nightbaseline.ui.history.HistoryAccess
import io.github.alien2003.nightbaseline.ui.history.HistorySamples
import io.github.alien2003.nightbaseline.ui.history.HistoryScreen
import io.github.alien2003.nightbaseline.ui.home.HomeSample
import io.github.alien2003.nightbaseline.ui.home.HomeSamples
import io.github.alien2003.nightbaseline.ui.home.HomeScreen
import io.github.alien2003.nightbaseline.ui.layout.FoldInfo
import io.github.alien2003.nightbaseline.ui.layout.LayoutInputs
import io.github.alien2003.nightbaseline.ui.layout.LayoutSpec
import io.github.alien2003.nightbaseline.ui.layout.resolveLayout
import io.github.alien2003.nightbaseline.ui.learning.LearningSamples
import io.github.alien2003.nightbaseline.ui.learning.LearningScreen
import io.github.alien2003.nightbaseline.ui.metric.MetricDetailSamples
import io.github.alien2003.nightbaseline.ui.metric.MetricDetailScreen
import io.github.alien2003.nightbaseline.ui.metric.MetricSample
import io.github.alien2003.nightbaseline.ui.night.NightDetailSamples
import io.github.alien2003.nightbaseline.ui.night.NightDetailScreen
import io.github.alien2003.nightbaseline.ui.night.NightSample
import io.github.alien2003.nightbaseline.ui.onboarding.OnboardingSamples
import io.github.alien2003.nightbaseline.ui.onboarding.OnboardingScreen
import io.github.alien2003.nightbaseline.ui.settings.SettingsPage
import io.github.alien2003.nightbaseline.ui.settings.SettingsSamples
import io.github.alien2003.nightbaseline.ui.settings.SettingsScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * The container rule of review round 4 (owner's unfolded-screen feedback): on every screen the content cards
 * ([CARD_TAG]) of one column share one start edge and one width (within 1 dp), so no card is narrower or shifted
 * against its neighbours. Cards are grouped into columns by horizontal overlap; cards nested in another card are
 * ignored.
 * - Book (`owner-book`): every column is a single column of cards, so the rule is strict.
 * - Other wide windows (the owner's unfolded inner screen, tabletop, tablets): a column may hold a tile grid, so each
 *   card either spans the whole column or is a grid cell flush with one of its edges next to a sibling on its row.
 *
 * The split rule (owner's feedback on 0.1.6-beta.1, ADR 0013 decision 7): in a split layout the two halves start at
 * the same height. Every end-pane title ([PANE_TITLE_TAG]) shares its top with the top bar title (1 dp, also under a
 * bar subtitle), every list-detail screen has one, and the first content of each pane (a card, a row, a control or a
 * text below the titles) starts at the same top (1 dp; a Settings section intro carries its own 8 dp gap). Metric
 * detail is exempt from the content rule: its end column leads with drawn text hidden from semantics.
 *
 * Covers Home, Night detail, Metric detail, History (list, calendar, access banner), Settings (main and sub-pages),
 * Learning and Onboarding. Writes the window at rest as `align-{screen}-{device}-font{scale}.png` for review.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class)
class CardAlignmentTest(
    private val screen: ScreenDevice,
    private val fontScale: Float,
) {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val device get() = screen.device
    private val outputDir = File(System.getProperty("nightbaseline.screenshots.dir") ?: "build/screenshots")
    private val shot = mutableStateOf<(@Composable () -> Unit)?>(null)
    private lateinit var defaultLocale: Locale
    private lateinit var defaultZone: TimeZone

    @Before
    fun setUp() {
        defaultLocale = Locale.getDefault()
        defaultZone = TimeZone.getDefault()
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val orientation = if (device.widthDp > device.heightDp) "land" else "port"
        RuntimeEnvironment.setQualifiers("en-rUS-w${device.widthDp}dp-h${device.heightDp}dp-$orientation-${device.dpi}dpi")
        RuntimeEnvironment.setFontScale(fontScale)
    }

    @After
    fun tearDown() {
        Locale.setDefault(defaultLocale)
        TimeZone.setDefault(defaultZone)
    }

    @Test
    fun cardsOfAColumnShareStartAndWidth() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { shot.value?.invoke() }
        val layout = layout()
        val failures = mutableListOf<String>()
        screens(layout).forEach { (id, content) ->
            show { CatalogFrame(CatalogConfig(dark = true, glass = false), Modifier.fillMaxSize()) { content() } }
            write("align-$id-${device.id}-font%.1f".format(Locale.US, fontScale))
            failures += check(id, layout)
            failures += checkTitle(id)
            failures += checkSplit(id, layout)
        }
        activity.finish()
        assertEquals("cards out of line on ${device.id} at font $fontScale", emptyList<String>(), failures)
    }

    private fun layout(): LayoutSpec =
        resolveLayout(
            LayoutInputs(
                device.widthDp.toFloat(),
                device.heightDp.toFloat(),
                fontScale = fontScale,
                verticalFold = device.verticalFold,
                horizontalFold = screen.horizontalFold,
            ),
        )

    private fun screens(layout: LayoutSpec): List<Pair<String, @Composable () -> Unit>> =
        buildList {
            listOf(HomeSample.Deviations, HomeSample.SomeOne, HomeSample.L3Short, HomeSample.Permission).forEach { sample ->
                add("home-${sample.id}" to { HomeScreen(HomeSamples.state(sample), layout, scrollState = ScrollState(0)) })
            }
            listOf(NightSample.Deviations, NightSample.Learning).forEach { sample ->
                add("night-${sample.id}" to { NightDetailScreen(NightDetailSamples.state(sample), layout, scrollState = ScrollState(0)) })
            }
            listOf(MetricSample.Within, MetricSample.Higher).forEach { sample ->
                add(
                    "metric-${sample.name.lowercase(Locale.US)}" to
                        { MetricDetailScreen(MetricDetailSamples.state(sample), layout, scroll = ScrollState(0)) },
                )
            }
            add("history-list" to { HistoryScreen(HistorySamples.feed(), layout, listState = LazyListState()) })
            add("history-calendar" to { HistoryScreen(HistorySamples.calendar(), layout, listState = LazyListState()) })
            add("history-perm" to { HistoryScreen(HistorySamples.access(HistoryAccess.Permission), layout, listState = LazyListState()) })
            linkedMapOf(
                "main" to SettingsSamples.default,
                "sensitivity" to SettingsSamples.sensitivityFewer,
                "source" to SettingsSamples.page(SettingsPage.SourcePicker),
                "about" to SettingsSamples.page(SettingsPage.About),
                "licenses" to SettingsSamples.page(SettingsPage.Licenses),
                "privacy" to SettingsSamples.page(SettingsPage.Privacy),
            ).forEach { (id, state) -> add("settings-$id" to { SettingsScreen(state, layout, scroll = ScrollState(0)) }) }
            LearningSamples.all.forEach { (id, state) -> add("learning-$id" to { LearningScreen(state, layout, scroll = ScrollState(0)) }) }
            OnboardingSamples.all
                .filterKeys { it in OnboardingSamples.key }
                .forEach { (id, state) -> add("onboarding-$id" to { OnboardingScreen(state, layout, scroll = ScrollState(0)) }) }
        }

    private fun show(content: @Composable () -> Unit) {
        compose.runOnIdle { shot.value = null }
        idle()
        compose.runOnIdle { shot.value = content }
        idle()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    /** The failures of one screen: every column of cards whose members disagree on start or width. */
    private fun check(
        id: String,
        layout: LayoutSpec,
    ): List<String> {
        val density =
            RuntimeEnvironment
                .getApplication()
                .resources.displayMetrics.density
        val window = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val all =
            compose
                .onAllNodes(hasTestTag(CARD_TAG), useUnmergedTree = true)
                .fetchSemanticsNodes()
                // On screen only: the page below the top of a stack is composed and measured ahead but not placed, and
                // a parked modal panel (ModalHost prewarm, round 9: the Metric page's explainer) stays placed with its
                // layers but far outside the window, undrawn and without semantics. Cards below the fold of a scroll
                // container are already clipped to nothing by the container.
                .filter { it.layoutInfo.isPlaced && it.boundsInRoot.overlaps(window) }
                .map { it.boundsInRoot.let { r -> Rect(r.left / density, r.top / density, r.right / density, r.bottom / density) } }
                .filter { it.width > 1f && it.height > 1f }
        // Cards drawn inside another card (a summary inside a preview card, ...) are not part of the column.
        val cards = all.filter { inner -> all.none { outer -> outer != inner && outer.encloses(inner) } }
        val strict = layout.split != null
        return columns(cards).mapNotNull { column ->
            val start = column.minOf { it.left }
            val end = column.maxOf { it.right }
            val bad =
                column.filterNot { card ->
                    val full = near(card.left, start) && near(card.right, end)
                    val cell =
                        (near(card.left, start) || near(card.right, end)) &&
                            column.any { other -> other != card && near(other.top, card.top) && !other.overlapsHorizontally(card) }
                    full || (!strict && cell)
                }
            bad.takeIf { it.isNotEmpty() }?.let {
                "$id: column ${fmt(start)}..${fmt(end)} dp has ${it.joinToString { r -> "${fmt(r.left)}..${fmt(r.right)}@${fmt(r.top)}" }}"
            }
        }
    }

    /**
     * The title rule (owner's unfolded-screen feedback): on top-level pages the page title in the top bar starts at the
     * start edge of the first card column (or of History's grouped night rows), the same container rule as the cards.
     */
    private fun checkTitle(id: String): List<String> {
        if (TOP_LEVEL.none { id.startsWith(it) }) return emptyList()
        val density =
            RuntimeEnvironment
                .getApplication()
                .resources.displayMetrics.density
        // No title without a top bar (Tabletop, Glance); no column without cards.
        val titles =
            compose
                .onAllNodes(hasTestTag(TOP_BAR_TITLE_TAG), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .map { it.boundsInRoot.left / density }
        val start =
            listOf(CARD_TAG, ROW_TAG)
                .flatMap { tag -> compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes() }
                .map { it.boundsInRoot }
                .filter { it.width > 1f && it.height > 1f }
                .minOfOrNull { it.left / density }
        return if (start == null) {
            emptyList()
        } else {
            titles.filterNot { near(it, start) }.map { "$id: title at ${fmt(it)} dp, cards start at ${fmt(start)} dp" }
        }
    }

    /** The failures of the split rule on one screen (nothing outside a split layout). */
    private fun checkSplit(
        id: String,
        layout: LayoutSpec,
    ): List<String> {
        val line = layout.split?.positionDp ?: return emptyList()
        val barTitles = shownDp(hasTestTag(TOP_BAR_TITLE_TAG))
        val paneTitles = shownDp(hasTestTag(PANE_TITLE_TAG))
        val failures = mutableListOf<String>()
        // List-detail screens title their end pane in the toolbar band, not at the content top (0.1.6-beta.1 had it there).
        if (PANE_TITLED.any { id.startsWith(it) } && paneTitles.isEmpty()) failures += "$id: no end pane title in the toolbar band"
        // A pane title is level with the bar title.
        paneTitles.filter { t -> barTitles.none { near(it.top, t.top) } }.forEach { t ->
            failures += "$id: pane title at ${fmt(t.top)} dp, top bar title at ${barTitles.joinToString { fmt(it.top) }} dp"
        }
        // Metric detail leads its end column with the chart summary, drawn text hidden from semantics (TalkBack reads
        // the chart's description), so the first end node found is lower than what is drawn; its tops are reviewed
        // on the written screenshots instead.
        val below = (barTitles + paneTitles).maxOfOrNull { it.bottom } ?: 0f
        if (SPLIT_PANES.any { id.startsWith(it) }) {
            val (startTop, endTop) = paneContentTops(line, below)
            val tolerance = if (id.startsWith("settings-")) SECTION_INTRO_TOLERANCE_DP else TOLERANCE_DP
            when {
                startTop == null || endTop == null -> {
                    failures += "$id: no content found in a pane (start $startTop, end $endTop)"
                }

                abs(startTop - endTop) > tolerance -> {
                    failures += "$id: start pane content at ${fmt(startTop)} dp, end pane content at ${fmt(endTop)} dp"
                }
            }
        }
        return failures
    }

    /**
     * The top of the first content (a card, a row, a text, a described or clickable node) of the start and the end
     * pane, below the title rows ([below]). Without a hinge the columns need not meet at the split [line]: a node
     * belongs to the half its centre is in. The start pane begins at its first card column; a navigation rail (no
     * cards) sits before it.
     */
    private fun paneContentTops(
        line: Float,
        below: Float,
    ): Pair<Float?, Float?> {
        val content =
            shownDp(
                SemanticsMatcher("content") { n ->
                    val tag = n.config.getOrNull(SemanticsProperties.TestTag)
                    val titled = tag == TOP_BAR_TITLE_TAG || tag == PANE_TITLE_TAG
                    val tagged = tag == CARD_TAG || tag == ROW_TAG
                    val described = SemanticsProperties.Text in n.config || SemanticsProperties.ContentDescription in n.config
                    !titled && (tagged || described || SemanticsActions.OnClick in n.config)
                },
            )
                // A subtitle hangs right under the bar title; the content starts 8 dp under the row.
                .filter { it.top >= below + TITLE_ROW_SLACK_DP }
        val start =
            shownDp(hasTestTag(CARD_TAG) or hasTestTag(ROW_TAG)).filter { it.center.x < line }.minOfOrNull { it.left }
                ?: return null to null
        val startTop = content.filter { it.left >= start - TOLERANCE_DP && it.center.x < line }.minOfOrNull { it.top }
        val endTop = content.filter { it.center.x >= line }.minOfOrNull { it.top }
        return startTop to endTop
    }

    /** Bounds in dp of the placed, visible, non-empty nodes [matcher] finds. */
    private fun shownDp(matcher: SemanticsMatcher): List<Rect> {
        val density =
            RuntimeEnvironment
                .getApplication()
                .resources.displayMetrics.density
        val window = compose.onRoot().fetchSemanticsNode().boundsInRoot
        return compose
            .onAllNodes(matcher, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .filter { it.layoutInfo.isPlaced && it.boundsInRoot.overlaps(window) }
            .map { it.boundsInRoot.let { r -> Rect(r.left / density, r.top / density, r.right / density, r.bottom / density) } }
            .filter { it.width > 1f && it.height > 1f }
    }

    /** Groups cards whose horizontal extents overlap (more than 1 dp) into columns. */
    private fun columns(cards: List<Rect>): List<List<Rect>> {
        val groups = mutableListOf<MutableList<Rect>>()
        cards.forEach { card ->
            val touching = groups.filter { g -> g.any { it.overlapsHorizontally(card) } }
            val merged = mutableListOf(card)
            touching.forEach { merged += it }
            groups.removeAll(touching)
            groups += merged
        }
        return groups
    }

    private fun Rect.encloses(other: Rect): Boolean =
        left <= other.left + TOLERANCE_DP && right >= other.right - TOLERANCE_DP &&
            top <= other.top + TOLERANCE_DP && bottom >= other.bottom - TOLERANCE_DP

    private fun Rect.overlapsHorizontally(other: Rect): Boolean = minOf(right, other.right) - maxOf(left, other.left) > TOLERANCE_DP

    private fun near(
        a: Float,
        b: Float,
    ): Boolean = abs(a - b) <= TOLERANCE_DP

    private fun fmt(v: Float): String = "%.1f".format(Locale.US, v)

    private fun write(name: String) {
        val bitmap: Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        outputDir.mkdirs()
        File(outputDir, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    /** The matrix. */
    companion object {
        private const val TOLERANCE_DP = 1f

        /** A Settings section may lead with its intro text, which keeps its own 8 dp gap above. */
        private const val SECTION_INTRO_TOLERANCE_DP = 9f

        /** Content starts at least this far below the lowest title (the 52 dp row leaves 14 dp, then 8 dp). */
        private const val TITLE_ROW_SLACK_DP = 4f

        /** Screens with two panes in a split layout (Metric detail exempt, see the class comment; Onboarding has one). */
        private val SPLIT_PANES = listOf("home-", "night-", "history-", "settings-", "learning-")

        /** List-detail screens whose end pane has its own title in a split layout. */
        private val PANE_TITLED = listOf("home-", "history-", "settings-")

        /** Screens with a top-level page title (pushed pages lead with the back button instead). */
        private val TOP_LEVEL = listOf("home-", "history-", "settings-main", "learning-")

        /**
         * The owner's book posture (strict rule) and the wide windows of the round-4 audit, including the owner's
         * unfolded inner screen as it reports itself (2248 x 2480 px at about 378 dpi: 952 x 1050 dp, Expanded).
         */
        val DEVICES: List<ScreenDevice> =
            listOf(
                ScreenDevice(Device("owner-book", 692, 763, 520, verticalFold = FoldInfo(346f, separating = true))),
                ScreenDevice(Device("owner-unfolded", 952, 1050, 378)),
                ScreenDevice(Device("owner-tabletop", 763, 692, 520), horizontalFold = FoldInfo(346f, separating = true)),
                ScreenDevice(Device("tablet-land", 1280, 800, 320)),
                ScreenDevice(Device("tablet-portrait", 800, 1280, 320)),
            )

        /** Parameters: device x font scale (1.0, and the owner's 1.35). */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} font {1}")
        fun parameters(): List<Array<Any>> = DEVICES.flatMap { d -> listOf(1f, 1.35f).map { arrayOf<Any>(d, it) } }
    }
}
