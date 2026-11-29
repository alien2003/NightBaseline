// detekt treats only src/test as tests; this is the test source set of the debug variant (CatalogFrame is debug-only).
@file:Suppress("FunctionNaming", "MagicNumber", "LongMethod")

package io.github.alien2003.nightbaseline.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import io.github.alien2003.nightbaseline.catalog.CatalogConfig
import io.github.alien2003.nightbaseline.catalog.CatalogFrame
import io.github.alien2003.nightbaseline.nav.AppNavHost
import io.github.alien2003.nightbaseline.nav.LocalViewModelFactory
import io.github.alien2003.nightbaseline.nav.MetricRoute
import io.github.alien2003.nightbaseline.nav.NightRoute
import io.github.alien2003.nightbaseline.nav.SystemActions
import io.github.alien2003.nightbaseline.nav.toTop
import io.github.alien2003.nightbaseline.testing.TestApp
import io.github.alien2003.nightbaseline.ui.components.TopLevel
import io.github.alien2003.nightbaseline.ui.layout.FoldInfo
import io.github.alien2003.nightbaseline.ui.layout.LayoutInputs
import io.github.alien2003.nightbaseline.ui.layout.LayoutSpec
import io.github.alien2003.nightbaseline.ui.layout.resolveLayout
import io.github.alien2003.nightbaseline.ui.sample.SampleData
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
import androidx.compose.ui.geometry.Rect as ComposeRect

/**
 * The large-screen layout family of ADR 0013 next to the phone windows: the integrated app (navigation graph,
 * ViewModels, fake repositories with the synthetic [SampleData] nights) shows Home, History, Night detail, Metric
 * detail and Settings on the phone, the folded owner phone, the half-open book, the open inner screen (flat crease,
 * not separating), tablet landscape and tablet portrait, light theme with glass, at font 1.0 and the owner's 1.35.
 * Each render checks: no unfilled placeholder, no clipped text, no clickable node within the split line (a hinge, or
 * the fixed-proportion split) +- 12 dp, and that the split layouts have the same pane set (two panes, one icon rail).
 * Output: `family-{screen}-{device}-font{scale}.png` in build/screenshots.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class)
class LargeScreenScreenshotsTest(
    private val device: Device,
    private val fontScale: Float,
) {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val outputDir = File(System.getProperty("nightbaseline.screenshots.dir") ?: "build/screenshots")
    private lateinit var nav: NavHostController
    private lateinit var defaultLocale: Locale
    private lateinit var defaultZone: TimeZone

    @Before
    fun setUp() {
        defaultLocale = Locale.getDefault()
        defaultZone = TimeZone.getDefault()
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("GMT+03:00"))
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
    fun renderFamily() {
        val app = TestApp()
        val layout =
            resolveLayout(
                LayoutInputs(
                    device.widthDp.toFloat(),
                    device.heightDp.toFloat(),
                    fontScale = fontScale,
                    verticalFold = device.verticalFold,
                ),
            )
        assertEquals("${device.id}: split layout", device.id in SPLIT_DEVICES, layout.split != null)
        if (device.id in SPLIT_DEVICES) assertTrue("${device.id}: two panes", layout.twoPanes)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            nav = rememberNavController()
            CompositionLocalProvider(LocalViewModelFactory provides app.factory) {
                CatalogFrame(CatalogConfig(dark = false, glass = true), Modifier.fillMaxSize()) {
                    AppNavHost(
                        layout = layout,
                        onboardingDone = true,
                        system = SystemActions.None,
                        newestNight = SampleData.LAST_WAKE.toString(),
                        navController = nav,
                    )
                }
            }
        }
        idle()
        val night = SampleData.LAST_WAKE.minusDays(3).toString()
        val screens =
            listOf<Pair<String, () -> Unit>>(
                "home" to { nav.toTop(TopLevel.Home) },
                "history" to { nav.toTop(TopLevel.History) },
                "settings" to { nav.toTop(TopLevel.Settings) },
                "night" to {
                    nav.toTop(TopLevel.Home)
                    nav.navigate(NightRoute(night, TopLevel.Home.name))
                },
                "metric" to {
                    nav.toTop(TopLevel.Home)
                    nav.navigate(MetricRoute("respiratory_rate", SampleData.LAST_WAKE.toString(), TopLevel.Home.name))
                },
            )
        for ((screen, open) in screens) {
            compose.runOnIdle { open() }
            idle()
            val name = listOf("family", screen, device.id, "font%.2f".format(Locale.US, fontScale)).joinToString("-")
            check(name, layout)
            write(name, compose.onRoot().captureToImage().asAndroidBitmap())
        }
        activity.finish()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private fun nodes(): List<SemanticsNode> =
        compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap { it.descendants() }

    private fun SemanticsNode.descendants(): List<SemanticsNode> = listOf(this) + children.flatMap { it.descendants() }

    private fun check(
        where: String,
        layout: LayoutSpec,
    ) {
        val nodes = nodes()
        val texts =
            nodes.flatMap { n ->
                n.config
                    .getOrNull(SemanticsProperties.Text)
                    .orEmpty()
                    .map { it.text }
            }
        assertEquals("$where: unfilled placeholders", emptyList<String>(), texts.filter { PLACEHOLDER.containsMatchIn(it) })
        val clipped =
            nodes.mapNotNull { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config
                    .getOrNull(SemanticsActions.GetTextLayoutResult)
                    ?.action
                    ?.invoke(layouts)
                layouts
                    .firstOrNull()
                    ?.takeIf { r -> r.didOverflowHeight || (0 until r.lineCount).any { r.isLineEllipsized(it) } }
                    ?.layoutInput
                    ?.text
                    ?.text
            }
        assertEquals("$where: clipped text", emptyList<String>(), clipped)
        val split = layout.split ?: return
        val density =
            RuntimeEnvironment
                .getApplication()
                .resources.displayMetrics.density
        val c = split.positionDp * density
        val half = (split.occludedDp / 2 + CLEARANCE_DP) * density
        val band = ComposeRect(c - half, Float.NEGATIVE_INFINITY, c + half, Float.POSITIVE_INFINITY)
        val onSplit =
            nodes
                .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
                // Pages parked below the top of a stack are composed but not placed.
                .filter { it.layoutInfo.isPlaced }
                .filter { node -> band.overlaps(node.boundsInRoot.deflate(1f)) }
                .map { n ->
                    n.config
                        .getOrNull(SemanticsProperties.Text)
                        .orEmpty()
                        .joinToString { it.text } + " " + n.boundsInRoot
                }
        assertEquals("$where: controls on the split line", emptyList<String>(), onSplit)
    }

    private fun write(
        name: String,
        bitmap: Bitmap,
    ) {
        outputDir.mkdirs()
        val file = File(outputDir, "$name.png")
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    /** The matrix. */
    companion object {
        private const val CLEARANCE_DP = 12f
        private val PLACEHOLDER = Regex("""%(\d+\$)?[-#+0,(]*\d*(\.\d+)?[a-zA-Z]""")

        /** The windows that must resolve to the split family. */
        private val SPLIT_DEVICES = setOf("owner-book", "owner-inner", "tablet-land", "tablet-portrait")

        /** Phone, fold closed, fold half-open (book), fold open, tablet landscape, tablet portrait. */
        val DEVICES: List<Device> =
            listOf(
                Device("phone", 412, 915, 420),
                Device("owner-outer", 482, 1107, 378),
                Device("owner-book", 692, 763, 520, verticalFold = FoldInfo(346f, separating = true)),
                Device("owner-inner", 692, 763, 520, verticalFold = FoldInfo(346f, separating = false)),
                Device("tablet-land", 1280, 800, 320),
                Device("tablet-portrait", 800, 1280, 320),
            )

        /** Parameters: device x font scale (1.0 and the owner's 1.35). */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} font {1}")
        fun parameters(): List<Array<Any>> = DEVICES.flatMap { d -> listOf(1f, 1.35f).map { arrayOf<Any>(d, it) } }
    }
}
