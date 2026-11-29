package io.github.alien2003.nightbaseline.ui.metric

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.alien2003.nightbaseline.R
import io.github.alien2003.nightbaseline.ui.components.DASH
import io.github.alien2003.nightbaseline.ui.components.DisclaimerFooter
import io.github.alien2003.nightbaseline.ui.components.GlassSheet
import io.github.alien2003.nightbaseline.ui.components.MetricGlyphIcon
import io.github.alien2003.nightbaseline.ui.components.NbCard
import io.github.alien2003.nightbaseline.ui.components.NbIconButton
import io.github.alien2003.nightbaseline.ui.components.NbIcons
import io.github.alien2003.nightbaseline.ui.components.NbText
import io.github.alien2003.nightbaseline.ui.components.PeriodSelector
import io.github.alien2003.nightbaseline.ui.components.RangeBand
import io.github.alien2003.nightbaseline.ui.components.SecondaryButton
import io.github.alien2003.nightbaseline.ui.components.ShellRoundButton
import io.github.alien2003.nightbaseline.ui.components.ShellTopBar
import io.github.alien2003.nightbaseline.ui.components.TitleColumn
import io.github.alien2003.nightbaseline.ui.components.TopLevel
import io.github.alien2003.nightbaseline.ui.components.chartPoint
import io.github.alien2003.nightbaseline.ui.components.chartSummary
import io.github.alien2003.nightbaseline.ui.components.rememberPaneScrollState
import io.github.alien2003.nightbaseline.ui.components.tone
import io.github.alien2003.nightbaseline.ui.components.withEnd
import io.github.alien2003.nightbaseline.ui.interaction.ModalHost
import io.github.alien2003.nightbaseline.ui.interaction.ModalKind
import io.github.alien2003.nightbaseline.ui.interaction.ModalScope
import io.github.alien2003.nightbaseline.ui.interaction.modalPanel
import io.github.alien2003.nightbaseline.ui.interaction.nbSwapLayer
import io.github.alien2003.nightbaseline.ui.interaction.nbVerticalScroll
import io.github.alien2003.nightbaseline.ui.interaction.rememberNbPanelScrollState
import io.github.alien2003.nightbaseline.ui.interaction.rememberNbScrollState
import io.github.alien2003.nightbaseline.ui.interaction.rememberNbSwap
import io.github.alien2003.nightbaseline.ui.layout.LayoutMode
import io.github.alien2003.nightbaseline.ui.layout.LayoutSpec
import io.github.alien2003.nightbaseline.ui.material.ShellMaterial
import io.github.alien2003.nightbaseline.ui.material.shellSurface
import io.github.alien2003.nightbaseline.ui.model.ChartPeriod
import io.github.alien2003.nightbaseline.ui.model.MetricState
import io.github.alien2003.nightbaseline.ui.model.rememberUiText
import io.github.alien2003.nightbaseline.ui.shell.AppScaffold
import io.github.alien2003.nightbaseline.ui.shell.CountComposition
import io.github.alien2003.nightbaseline.ui.shell.countMeasure
import io.github.alien2003.nightbaseline.ui.theme.NbDataDimens
import io.github.alien2003.nightbaseline.ui.theme.NbDimens
import io.github.alien2003.nightbaseline.ui.theme.NbShapes
import io.github.alien2003.nightbaseline.ui.theme.NbSpace
import io.github.alien2003.nightbaseline.ui.theme.NbTheme
import io.github.alien2003.nightbaseline.ui.theme.ShellDimens
import io.github.alien2003.nightbaseline.ui.theme.ShellTokens
import io.github.alien2003.nightbaseline.ui.theme.dataType

/** Test tag of the top bar (screenshot stitching keeps it once at the top). */
const val METRIC_TOP_BAR_TAG: String = "metric_top_bar"

/**
 * Metric detail (`screens.md` 7.3, `layouts.md` 5.2): how one measurement behaves over time, where its usual range
 * comes from and what moving outside it means. Stateless: [state] in, intents out through [actions].
 *
 * Layout per [layout] mode: Compact and CompactShort a single column; WideShort the chart at the start and a
 * scrolling column at the end; Tabletop the chart (view only) above the fold and every control and explanation below
 * it; every split layout (Book, Medium, Expanded, Large, ExtraLarge; ADR 0013) the header, period and chart in the
 * start pane and the explanations in the end pane, split at the split line; Glance a header line, the 7-night glyph
 * row and the text summary. The range explainer opens as a glass sheet (Compact, CompactShort, Tabletop lower half,
 * Glance) or a glass dialog (WideShort; in the end pane in the split layouts).
 *
 * @param scroll the main scrolling column (the end pane in Book, the lower half in Tabletop).
 */
@Composable
fun MetricDetailScreen(
    state: MetricDetailState,
    layout: LayoutSpec,
    modifier: Modifier = Modifier,
    actions: MetricDetailActions = MetricDetailActions(),
    scroll: ScrollState = rememberNbScrollState(),
    onSelectTab: (TopLevel) -> Unit = {},
) {
    val text = rememberUiText()
    val density = LocalDensity.current
    // The measured bottom edge of the bar (status bar + bar, grown with the font scale); content starts below it.
    var barBottom by remember { mutableStateOf(0.dp) }
    val showTopBar = layout.mode != LayoutMode.Glance && layout.mode != LayoutMode.Tabletop
    AppScaffold(
        layout = layout,
        selected = TopLevel.Home,
        onSelect = onSelectTab,
        modifier = modifier,
        topBar = { padding ->
            if (showTopBar) {
                Box(
                    Modifier
                        .padding(start = padding.calculateStartPadding(LocalLayoutDirection.current))
                        .testTag(METRIC_TOP_BAR_TAG)
                        .onSizeChanged { barBottom = with(density) { it.height.toDp() } },
                ) {
                    ShellTopBar(
                        title = text.name(state.metric.metric),
                        height = topBarHeight(layout.mode),
                        scrollOffset = { with(density) { scroll.value.toDp() } },
                        onBack = actions.onBack,
                        column = titleColumn(layout).withEnd(padding.calculateEndPadding(LocalLayoutDirection.current)),
                        actions = {
                            ShellRoundButton(NbIcons.Info, text.string(R.string.a11y_range_info), onClick = actions.onOpenExplainer)
                        },
                    )
                }
            }
        },
        overlay = { ExplainerOverlay(state, layout, actions) },
    ) { padding ->
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val top = maxOf(barBottom, statusBar + topBarHeight(layout.mode)) + NbSpace.s3
        // Round 8 (item 3): the loading skeleton and the content are two peers of one in-page Swap on the Nav spring:
        // the skeleton fades out, the content in, and they change where both are invisible. The chrome (top bar,
        // title, back and info buttons) is the same in both, so nothing of it moves when the data arrives.
        val swap = rememberNbSwap(state.loading, key = { it }, id = "metric-content")
        val shown = if (swap.shown && !state.loading) state.copy(loading = true) else state
        Box(Modifier.fillMaxSize().nbSwapLayer(swap)) {
            // Every split layout (Book, Medium and up; ADR 0013) is the book arrangement, split at its split line.
            when (layout.mode) {
                LayoutMode.Glance -> GlanceDetail(shown, actions, padding, scroll)
                LayoutMode.Tabletop -> TabletopDetail(shown, layout, actions, padding, scroll)
                LayoutMode.WideShort -> WideShortDetail(shown, layout, actions, padding, top, scroll)
                LayoutMode.Compact, LayoutMode.CompactShort -> SingleColumn(shown, layout, actions, padding, top, scroll)
                else -> BookDetail(shown, layout, actions, padding, top, scroll)
            }
        }
    }
}

/** The card column the title row starts at (review round 4 container rule). */
private fun titleColumn(layout: LayoutSpec): TitleColumn =
    when {
        layout.split != null || layout.mode == LayoutMode.WideShort -> TitleColumn.atStart(layout.gutter)
        layout.mode in setOf(LayoutMode.Compact, LayoutMode.CompactShort) -> TitleColumn.centred(layout.gutter, NbDimens.textMax)
        else -> TitleColumn.centred(layout.gutter, NbDimens.chartMax)
    }

/** Top bar height per mode (`layouts.md` 4.3): 56 dp Compact, 48 dp short windows, 64 dp otherwise. */
private fun topBarHeight(mode: LayoutMode): Dp =
    when (mode) {
        LayoutMode.Compact -> NbDimens.topBarCollapsed
        LayoutMode.CompactShort, LayoutMode.WideShort -> NbDimens.topBarShort
        else -> NbDimens.topBarMedium
    }

/**
 * Chart height (`layouts.md` 5.2): 220 dp Compact, 240 dp Medium, 280 dp Expanded and up, +40 dp when the window is
 * at least 900 dp tall, never taller than 45 % of the window.
 */
internal fun chartHeight(layout: LayoutSpec): Dp {
    val base =
        when (layout.mode) {
            LayoutMode.Glance, LayoutMode.Compact, LayoutMode.CompactShort, LayoutMode.Book, LayoutMode.Tabletop -> 220.dp
            LayoutMode.Medium, LayoutMode.WideShort -> 240.dp
            LayoutMode.Expanded, LayoutMode.Large, LayoutMode.ExtraLarge -> 280.dp
        }
    val tall = if (layout.heightDp >= TALL_WINDOW) base + 40.dp else base
    return minOf(tall, (layout.heightDp * MAX_CHART_SHARE).dp)
}

private const val TALL_WINDOW = 900f
private const val MAX_CHART_SHARE = 0.45f

/** Chart period selector, hidden while nothing can be charted (L0, loading, not recorded and nothing stored). */
@Composable
private fun Period(
    state: MetricDetailState,
    actions: MetricDetailActions,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    if (state.loading || state.series == null || state.storedNights == 0) return
    PeriodSelector(state.period, onSelect = actions.onPeriod, modifier = modifier, fill = fill)
}

@Composable
private fun SingleColumn(
    state: MetricDetailState,
    layout: LayoutSpec,
    actions: MetricDetailActions,
    padding: PaddingValues,
    top: Dp,
    scroll: ScrollState,
) {
    Column(
        Modifier
            .fillMaxSize()
            .nbVerticalScroll(scroll, id = "metric-1")
            .padding(padding)
            .padding(horizontal = layout.gutter)
            .padding(top = top, bottom = NbSpace.s5),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NbDimens.cardGap),
    ) {
        SingleColumnBlocks(state, actions, chartHeight(layout))
    }
}

@Composable
private fun ColumnScope.SingleColumnBlocks(
    state: MetricDetailState,
    actions: MetricDetailActions,
    chartHeight: Dp,
    footer: Boolean = true,
) {
    if (state.loading) {
        LoadingBlocks(chartHeight)
        return
    }
    HeaderCard(state, actions)
    NoticeCard(state, actions)
    Period(state, actions, Modifier.widthIn(max = NbDimens.textMax).fillMaxWidth(), fill = true)
    ChartBlock(state, actions, chartHeight)
    Column(Modifier.widthIn(max = NbDimens.textMax).fillMaxWidth()) { StatsBlock(state) }
    ComputedCard(state)
    MeaningCard()
    SourceLine(state)
    if (footer) DisclaimerFooter(onAbout = actions.onAbout, modifier = Modifier.widthIn(max = NbDimens.textMax))
}

/**
 * Metric detail as the detail pane of another screen (two-pane Home, `layouts.md` 5.1 and 5.2): the same blocks as
 * the standalone screen without its scaffold, top bar or scroll container (the caller's pane scrolls). The pane uses
 * the Medium arrangement from [WIDE_PANE] wide, else the single column. The explainer is the caller's overlay.
 */
@Composable
fun MetricDetailPane(
    state: MetricDetailState,
    layout: LayoutSpec,
    paneWidth: Dp,
    modifier: Modifier = Modifier,
    actions: MetricDetailActions = MetricDetailActions(),
) {
    val text = rememberUiText()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NbDimens.cardGap)) {
        Row(Modifier.widthIn(max = NbDimens.chartMax).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NbText(
                text.name(state.metric.metric),
                style = NbTheme.dataType.title,
                color = NbTheme.colors.textPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            NbIconButton(NbIcons.Info, text.string(R.string.a11y_range_info), onClick = actions.onOpenExplainer)
        }
        if (paneWidth >= WIDE_PANE) {
            Column(
                Modifier.widthIn(max = NbDimens.chartMax).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(NbDimens.groupGap),
            ) {
                WideColumnBlocks(state, actions, chartHeight(layout), footer = false)
            }
        } else {
            SingleColumnBlocks(state, actions, chartHeight(layout), footer = false)
        }
    }
}

/** Whether the period selector's three labels fit on one line each in [width] (the selector's own paddings). */
@Composable
private fun periodFits(width: Dp): Boolean {
    val text = rememberUiText()
    val measurer = rememberTextMeasurer()
    val style = NbTheme.dataType.segment
    val density = LocalDensity.current
    val widest =
        ChartPeriod.entries.maxOf { p ->
            measurer.measure(text.plural(R.plurals.period_nights, p.nights, text.int(p.nights)), style, maxLines = 1).size.width
        }
    val segment = with(density) { widest.toDp() } + NbSpace.s3 * 2
    return width >= segment * ChartPeriod.entries.size + NbDataDimens.periodInset * 2
}

/** From this pane width Metric detail uses the Medium arrangement (`layouts.md` 5.2). */
val WIDE_PANE: Dp = 640.dp

@Composable
private fun ColumnScope.WideColumnBlocks(
    state: MetricDetailState,
    actions: MetricDetailActions,
    chartHeight: Dp,
    footer: Boolean = true,
) {
    if (state.loading) {
        LoadingBlocks(chartHeight)
        return
    }
    // Review round 4: no short block beside a tall one and no header outside a card next to a card. The header card,
    // the notice and the period readout run across the column; only the two explainer cards share a row, at one
    // height.
    HeaderCard(state, actions)
    NoticeCard(state, actions)
    StatsBlock(state)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Period(state, actions) }
    ChartBlock(state, actions, chartHeight, showSummary = false)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NbSpace.s3)) {
        SummaryText(state)
        SourceLine(state)
    }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(NbDimens.cardGap)) {
        ComputedCard(state, Modifier.weight(1f).fillMaxHeight())
        MeaningCard(Modifier.weight(1f).fillMaxHeight())
    }
    if (footer) DisclaimerFooter(onAbout = actions.onAbout)
}

/** Phone landscape: the chart at the start (60 %, full height), a scrolling column at the end. */
@Composable
private fun WideShortDetail(
    state: MetricDetailState,
    layout: LayoutSpec,
    actions: MetricDetailActions,
    padding: PaddingValues,
    top: Dp,
    scroll: ScrollState,
) {
    val direction = LocalLayoutDirection.current
    Row(
        Modifier
            .fillMaxSize()
            .padding(start = padding.calculateStartPadding(direction), end = padding.calculateEndPadding(direction))
            .padding(horizontal = layout.gutter),
        horizontalArrangement = Arrangement.spacedBy(NbDimens.groupGap),
    ) {
        BoxWithConstraints(
            Modifier
                .weight(WIDE_SHORT_CHART_SHARE)
                .fillMaxHeight()
                .padding(top = top, bottom = NbSpace.s5),
        ) {
            ChartBlock(state, actions, (maxHeight - CHART_CARD_CHROME).coerceAtLeast(MIN_CHART), showSummary = false)
        }
        Column(
            Modifier
                .weight(1f - WIDE_SHORT_CHART_SHARE)
                .fillMaxHeight()
                .nbVerticalScroll(scroll, id = "metric-3")
                .padding(top = top, bottom = NbSpace.s5),
            verticalArrangement = Arrangement.spacedBy(NbDimens.cardGap),
        ) {
            HeaderCard(state, actions)
            NoticeCard(state, actions)
            Period(state, actions)
            SummaryText(state)
            StatsBlock(state)
            ComputedCard(state)
            MeaningCard()
            SourceLine(state)
            DisclaimerFooter(onAbout = actions.onAbout)
        }
    }
}

private const val WIDE_SHORT_CHART_SHARE = 0.6f

/** Card padding plus the date axis allowance around the plot. */
private val CHART_CARD_CHROME: Dp = 24.dp
private val MIN_CHART: Dp = 120.dp

/**
 * Tabletop (`layouts.md` 5.2): above the fold the metric name, last night's value and status as a large label and the
 * chart (view only, nothing interactive); below it back, the period selector, Previous / Next night step buttons,
 * the summary, stats, explainers and the bar. Only the lower half scrolls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabletopDetail(
    state: MetricDetailState,
    layout: LayoutSpec,
    actions: MetricDetailActions,
    padding: PaddingValues,
    scroll: ScrollState,
) {
    val text = rememberUiText()
    val fold = layout.horizontalFold?.positionDp?.dp ?: (layout.heightDp / 2).dp
    val hinge = (layout.horizontalFold?.occludedDp ?: 0f).dp
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val direction = LocalLayoutDirection.current
    val sides =
        Modifier
            .padding(start = padding.calculateStartPadding(direction), end = padding.calculateEndPadding(direction))
            .padding(horizontal = layout.gutter)
    Column(Modifier.fillMaxSize()) {
        Column(
            sides
                .fillMaxWidth()
                .height(fold - hinge / 2 - NbDimens.hingeClearance)
                .padding(top = statusBar + NbSpace.s3),
            verticalArrangement = Arrangement.spacedBy(NbSpace.s3),
        ) {
            TabletopLabel(state)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                if (state.loading) {
                    LoadingBlocks(MIN_CHART)
                } else if (state.notProvidedNone) {
                    EmptyChart(
                        text.string(R.string.detail_not_provided_title, state.source, text.name(state.metric.metric)),
                        (maxHeight - CHART_CARD_CHROME).coerceAtLeast(MIN_CHART),
                    )
                } else {
                    ChartBlock(
                        state,
                        actions,
                        (maxHeight - CHART_CARD_CHROME).coerceAtLeast(MIN_CHART),
                        interactive = false,
                        showSummary = false,
                        showNotes = false,
                    )
                }
            }
        }
        Spacer(Modifier.height(hinge + NbDimens.hingeClearance * 2))
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .nbVerticalScroll(scroll, id = "metric-4")
                .then(sides)
                .padding(bottom = padding.calculateBottomPadding() + NbSpace.s5),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NbDimens.cardGap),
        ) {
            Row(Modifier.widthIn(max = NbDimens.chartMax).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ShellRoundButton(NbIcons.ArrowBack, text.string(R.string.a11y_back), onClick = actions.onBack)
                Box(Modifier.weight(1f).padding(horizontal = NbSpace.s3)) { Period(state, actions) }
                ShellRoundButton(NbIcons.Info, text.string(R.string.a11y_range_info), onClick = actions.onOpenExplainer)
            }
            if (state.hasChart && !state.loading) {
                val last = state.shownPoints.lastIndex
                val current = state.selected ?: last
                FlowRow(
                    Modifier.widthIn(max = NbDimens.chartMax).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NbSpace.s3),
                    verticalArrangement = Arrangement.spacedBy(NbSpace.s2),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    SecondaryButton(text.string(R.string.a11y_prev_night), onClick = { actions.onSelect((current - 1).coerceIn(0, last)) })
                    SecondaryButton(text.string(R.string.a11y_next_night), onClick = { actions.onSelect((current + 1).coerceIn(0, last)) })
                }
            }
            if (state.loading) return@Column
            NoticeCard(state, actions)
            if (state.notProvidedNone) ChartBlock(state, actions, MIN_CHART)
            SelectedNightLine(state)
            Column(Modifier.widthIn(max = NbDimens.chartMax).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NbSpace.s3)) {
                SummaryText(state)
                ChartNotes(state)
            }
            if (state.metric.state.let { it == MetricState.Learning || it == MetricState.NotProvided || it == MetricState.AccessOff }) {
                HeaderCard(state, actions)
            }
            Column(Modifier.widthIn(max = NbDimens.chartMax).fillMaxWidth()) { StatsBlock(state) }
            ComputedCard(state)
            MeaningCard()
            SourceLine(state)
            DisclaimerFooter(onAbout = actions.onAbout)
        }
    }
}

/** Tabletop top half: name, last night's value and status as one large, view-only label. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabletopLabel(state: MetricDetailState) {
    val text = rememberUiText()
    val colors = NbTheme.colors
    val metric = state.metric
    val description = text.tileDescription(metric, state.source)
    FlowRow(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(NbSpace.s4),
        verticalArrangement = Arrangement.spacedBy(NbSpace.s2),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        NbText(text.name(metric.metric), style = NbTheme.dataType.title, color = colors.textPrimary)
        NbText(text.value(metric)?.text ?: DASH, style = NbTheme.dataType.title, color = colors.textPrimary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NbSpace.s2)) {
            MetricGlyphIcon(metric.state.glyph, colors.tone(metric.state.tone), size = NbDimens.iconInline)
            NbText(text.status(metric, state.source), style = NbTheme.dataType.title, color = colors.textPrimary)
        }
    }
}

/** Tabletop lower half: the night the step buttons selected, as text (the tooltip lives above the fold). */
@Composable
private fun SelectedNightLine(state: MetricDetailState) {
    val text = rememberUiText()
    val point = state.selected?.let { state.shownPoints.getOrNull(it) } ?: return
    NbText(
        text.chartPoint(state.metric.metric, point, state.source),
        style = NbTheme.dataType.itemTitle,
        color = NbTheme.colors.textPrimary,
        modifier = Modifier.widthIn(max = NbDimens.chartMax).fillMaxWidth(),
    )
}

/**
 * Every split layout (`layouts.md` 5.2, ADR 0013; opened on its own): header, period and chart in the start pane,
 * everything that explains in the end pane; the panes split at the split line (exactly at the fold in Book) with
 * 12 dp clearance on each side.
 */
@Composable
private fun BookDetail(
    state: MetricDetailState,
    layout: LayoutSpec,
    actions: MetricDetailActions,
    padding: PaddingValues,
    top: Dp,
    scroll: ScrollState,
) {
    val direction = LocalLayoutDirection.current
    val start = padding.calculateStartPadding(direction)
    val fold = layout.split
    val foldX = (fold?.positionDp ?: (layout.widthDp / 2)).dp
    val hinge = (fold?.occludedDp ?: 0f).dp
    val startWidth = foldX - hinge / 2 - NbDimens.hingeClearance - start
    // A start pane too narrow for the three period labels on one line (the 692 dp inner screen at large font) shows
    // the period selector at the top of the end pane instead, so no label breaks inside a word.
    val periodAtStart = periodFits(startWidth - layout.gutter)
    Row(Modifier.fillMaxSize().padding(start = start)) {
        Column(
            Modifier
                .width(startWidth)
                .fillMaxHeight()
                .nbVerticalScroll(rememberPaneScrollState(), id = "metric-5")
                .padding(start = layout.gutter, top = top, bottom = padding.calculateBottomPadding() + NbSpace.s5),
            verticalArrangement = Arrangement.spacedBy(NbDimens.cardGap),
        ) {
            if (state.loading) {
                LoadingBlocks(chartHeight(layout))
                return@Column
            }
            HeaderCard(state, actions)
            NoticeCard(state, actions)
            if (periodAtStart) Period(state, actions, Modifier.fillMaxWidth(), fill = true)
            ChartBlock(state, actions, chartHeight(layout), showSummary = false)
        }
        Spacer(Modifier.width(hinge + NbDimens.hingeClearance * 2))
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .nbVerticalScroll(scroll, id = "metric-6")
                .padding(end = layout.gutter + padding.calculateEndPadding(direction), top = top)
                .padding(bottom = padding.calculateBottomPadding() + NbSpace.s5),
            verticalArrangement = Arrangement.spacedBy(NbDimens.cardGap),
        ) {
            if (state.loading) return@Column
            if (!periodAtStart) Period(state, actions, Modifier.fillMaxWidth(), fill = true)
            SummaryText(state)
            StatsBlock(state)
            ComputedCard(state)
            MeaningCard()
            SourceLine(state)
            DisclaimerFooter(onAbout = actions.onAbout)
        }
    }
}

/**
 * Glance (flip cover, tiny windows): back and info row, value with glyph and label, a thin band, the usual range in
 * words, the 7-night glyph row and the text summary of those nights; no period selector, no footer. Scrolls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlanceDetail(
    state: MetricDetailState,
    actions: MetricDetailActions,
    padding: PaddingValues,
    scroll: ScrollState,
) {
    val text = rememberUiText()
    val colors = NbTheme.colors
    val metric = state.metric
    Column(
        Modifier
            .fillMaxSize()
            .nbVerticalScroll(scroll, id = "metric-7")
            .padding(padding)
            .padding(WindowInsets.statusBars.asPaddingValues())
            .padding(horizontal = NbDimens.gutterGlance, vertical = NbSpace.s3),
        verticalArrangement = Arrangement.spacedBy(NbSpace.s3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShellRoundButton(NbIcons.ArrowBack, text.string(R.string.a11y_back), onClick = actions.onBack)
            NbText(
                text.name(metric.metric),
                style = NbTheme.dataType.itemTitle,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            ShellRoundButton(NbIcons.Info, text.string(R.string.a11y_range_info), onClick = actions.onOpenExplainer)
        }
        if (state.loading) {
            NbText(text.string(R.string.state_loading_body), style = NbTheme.typography.body, color = colors.textSecondary)
            return@Column
        }
        val description = text.tileDescription(metric, state.source)
        Column(
            Modifier.clearAndSetSemantics { contentDescription = description },
            verticalArrangement = Arrangement.spacedBy(NbSpace.s3),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NbSpace.s3),
                verticalArrangement = Arrangement.spacedBy(NbSpace.s2),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (metric.state != MetricState.NotProvided && metric.state != MetricState.AccessOff) HeaderValue(metric, large = false)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NbSpace.s2)) {
                    MetricGlyphIcon(metric.state.glyph, colors.tone(metric.state.tone))
                    NbText(text.status(metric, state.source), style = NbTheme.dataType.segment, color = colors.textPrimary)
                }
            }
            if (metric.range != null && metric.value != null) RangeBand(metric.range, metric.value, metric.state, height = 10.dp)
            text.usualRange(metric)?.let { NbText(it, style = NbTheme.typography.bodySmall, color = colors.textSecondary) }
            if (!metric.state.compared) {
                NbText(text.headerSentence(metric, state.source), style = NbTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
        NoticeLine(state)
        GlanceNights(state)
        state.series
            ?.let { it.copy(points = it.points.takeLast(GLANCE_NIGHTS)) }
            ?.takeIf { it.points.isNotEmpty() }
            ?.let { week ->
                val summary = text.chartSummary(week, state.source, state.metric.learnedNights)
                NbText(
                    summary,
                    style = NbTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.semantics { contentDescription = summary },
                )
            }
    }
}

/** Glance: a screen-level problem as one line (the full state card does not fit a cover screen). */
@Composable
private fun NoticeLine(state: MetricDetailState) {
    val text = rememberUiText()
    val line =
        when (state.notice) {
            MetricNotice.WaitingSync -> text.string(R.string.detail_waiting_sync, state.source)
            MetricNotice.SourceGone -> text.string(R.string.state_source_gone_title, state.source)
            MetricNotice.AccessOff -> text.string(R.string.state_perm_title)
            MetricNotice.HealthConnectUpdate -> text.string(R.string.state_hc_update_title)
            null -> null
        } ?: return
    NbText(line, style = NbTheme.typography.body, color = NbTheme.colors.textPrimary)
}

/**
 * The range explainer (`states.md` 8): a glass sheet in Compact, CompactShort, Tabletop (lower half only) and Glance;
 * a glass dialog from Medium up, placed in the end pane in Book. The text sits on a solid card inside the glass.
 */
@Composable
private fun ExplainerOverlay(
    state: MetricDetailState,
    layout: LayoutSpec,
    actions: MetricDetailActions,
) {
    val text = rememberUiText()
    // Round 9: the page's own explainer is parked once the page has settled, like the app's (another host: the
    // first open on a Metric page composed, measured and drew the whole sheet for the first time in its open frame).
    ModalHost(
        state.explainerOpen.takeIf { it },
        onDismiss = actions.onCloseExplainer,
        kind = infoModalKind(layout),
        prewarm = true,
    ) {
        RangeExplainerPanel(layout, sideLine = text.sideLine(state))
    }
}

/**
 * "How your usual range works" (`states.md` 8) for any screen, inside a [ModalHost] of [infoModalKind]: a glass sheet
 * in Compact, CompactShort, Tabletop (lower half only) and Glance, a glass dialog from Medium up (in the end pane in
 * Book). [sideLine] is the metric-specific line ("Only lower values of SpO2 count"), null outside Metric detail.
 */
@Composable
fun ModalScope.RangeExplainerPanel(
    layout: LayoutSpec,
    sideLine: String?,
) {
    CountComposition("RangeExplainerPanel")
    val text = rememberUiText()
    // A parked panel (the app's prewarmed explainer, round 8) stays composed between opens: it opens at its top.
    val scroll = rememberNbPanelScrollState()
    InfoPanel(layout, text.string(R.string.explainer_title)) { modifier, inner ->
        ExplainerBody(sideLine, inner, modifier.countMeasure("RangeExplainerBody"), scroll)
    }
}

/** The [ModalKind] of an [InfoPanel] in [layout]: a sheet on phone-like windows, a centred dialog from Medium up. */
fun infoModalKind(layout: LayoutSpec): ModalKind =
    if (layout.mode in setOf(LayoutMode.Compact, LayoutMode.CompactShort, LayoutMode.Tabletop, LayoutMode.Glance)) {
        ModalKind.Sheet
    } else {
        ModalKind.Dialog
    }

/**
 * A titled sheet or dialog (`layouts.md` 4.4) inside a [ModalHost] of [infoModalKind]: a glass sheet in Compact,
 * CompactShort, Tabletop (lower half only) and Glance, a centred glass dialog from Medium up, placed in the end pane
 * in Book. [body] gets the modifier that lets it scroll inside the available height.
 */
@Composable
fun ModalScope.InfoPanel(
    layout: LayoutSpec,
    title: String,
    body: @Composable ColumnScope.(Modifier, PaddingValues) -> Unit,
) {
    val maxHeight =
        when (layout.mode) {
            LayoutMode.Tabletop -> {
                val fold = layout.horizontalFold?.positionDp ?: (layout.heightDp / 2)
                (layout.heightDp - fold).dp - NbDimens.hingeClearance * 2
            }

            LayoutMode.Glance -> {
                layout.heightDp.dp
            }

            else -> {
                (layout.heightDp * SHEET_SHARE).dp
            }
        }
    if (state.kind == ModalKind.Sheet) {
        // The body's scroll container spans the panel edge to edge, its side margin inside it (V2-7: a flick that
        // started in the margin did not scroll).
        GlassSheet(title, modifier = Modifier.heightIn(max = maxHeight), edgeToEdge = true) {
            body(Modifier.weight(1f, fill = false), PaddingValues(horizontal = ShellDimens.toolbarMargin))
        }
    } else {
        val fold = layout.split
        val startPad = fold?.let { (it.positionDp + it.occludedDp / 2).dp + NbDimens.hingeClearance } ?: 0.dp
        Box(Modifier.fillMaxSize().padding(start = startPad).padding(NbSpace.s7), contentAlignment = Alignment.Center) {
            InfoDialog(title, maxHeight, body)
        }
    }
}

private const val SHEET_SHARE = 0.85f

@Composable
private fun ModalScope.InfoDialog(
    title: String,
    maxHeight: Dp,
    body: @Composable ColumnScope.(Modifier, PaddingValues) -> Unit,
) {
    val text = rememberUiText()
    val colors = NbTheme.colors
    Column(
        Modifier
            .widthIn(max = NbDimens.dialogMaxWidthWide)
            .heightIn(max = maxHeight)
            .modalPanel(state)
            .shellSurface(ShellMaterial.Dialog, NbShapes.dialog)
            .semantics { paneTitle = title }
            .padding(vertical = NbSpace.s7),
        verticalArrangement = Arrangement.spacedBy(NbSpace.s4),
    ) {
        // Centred dialog title (conformance H1 / T7) with the round close button; the leading spacer keeps it centred.
        Row(Modifier.padding(horizontal = NbSpace.s7), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(NbDimens.targetMin))
            NbText(
                title,
                style = ShellTokens.type.dialogTitle,
                color = colors.onGlassPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            ShellRoundButton(NbIcons.Close, text.string(R.string.a11y_close), onClick = { dismiss() })
        }
        // The body scrolls edge to edge, its side margin inside the scroll container (V2-7).
        body(Modifier.weight(1f, fill = false), PaddingValues(horizontal = NbSpace.s7))
    }
}

/** Paragraphs on a solid card inside an [InfoPanel]. */
@Composable
fun InfoParagraphs(
    paragraphs: List<String>,
    inner: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val colors = NbTheme.colors
    Column(modifier.nbVerticalScroll(rememberNbScrollState(), id = "metric-8", contentPadding = inner)) {
        NbCard(Modifier.fillMaxWidth()) {
            paragraphs.forEach { NbText(it, style = NbTheme.typography.body, color = colors.textPrimary) }
        }
    }
}

/** The explainer copy on a solid card: range, learning, outside, side line, meaning, care, full disclaimer. */
@Composable
private fun ExplainerBody(
    sideLine: String?,
    inner: PaddingValues,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberNbScrollState(),
) {
    val text = rememberUiText()
    val colors = NbTheme.colors
    Column(modifier.nbVerticalScroll(scroll, id = "metric-9", contentPadding = inner)) {
        NbCard(Modifier.fillMaxWidth()) {
            listOfNotNull(
                text.string(R.string.explainer_range),
                text.string(R.string.explainer_learning),
                text.string(R.string.explainer_outside),
                sideLine,
            ).forEach { NbText(it, style = NbTheme.typography.body, color = colors.textPrimary) }
            NbText(
                text.string(R.string.explainer_meaning_title),
                style = NbTheme.dataType.itemTitle,
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            NbText(text.string(R.string.explainer_meaning), style = NbTheme.typography.body, color = colors.textPrimary)
            NbText(text.string(R.string.explainer_care), style = NbTheme.typography.body, color = colors.textPrimary)
            NbText(text.string(R.string.disclaimer_full), style = NbTheme.typography.bodySmall, color = colors.textSecondary)
        }
    }
}
