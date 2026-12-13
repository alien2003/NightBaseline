# ADR 0013: One split layout family for half-open, open and tablet

- Status: accepted
- Date: 2026-11-29

## Context

The owner uses an OPPO book foldable. Their feedback: the half-open inner screen (book posture, vertical hinge,
`FoldingFeature` HALF_OPENED, `isSeparating = true`) is "more functional and informative than fully open". Fully open
and half-open should look the same, the half-open way, and differ only in where the split line is, the way the Claude
app does it. The tablet ("iPad mode") was never tried by the owner and should follow the same rules.

What the app did before (`layouts.md` 3.2, 3.3; the full table is in `layouts.md` 3.4):

- **Book** (separating vertical fold, `w >= 600`) always used two panes, split exactly at the hinge, with the icon
  rail: Home with last night's summary, tiles and recent nights at the start and the selected measurement's detail at
  the end; History with the list or calendar at the start and the selected night at the end; Night detail and Metric
  detail split into a summary half and an explanation half; Settings with the sections at the start and the
  section's content at the end.
- **Medium, Expanded, Large, ExtraLarge** (no separating fold) used two panes only when the two-pane rule held:
  `w - railArea - 2 * gutter - paneSpacer >= (320 + 360) * clamp(fontScale, 1, 1.5)`. On the owner's open inner
  screen (692 x 763 dp at 520 dpi) it never holds (532 < 680), and at the 378 dpi override (951 dp) it fails at the
  owner's font scale 1.35 (783 < 918). So the open screen showed one centred column: no detail pane on Home, a single
  History list, Settings as one column, and a labelled rail. A tablet in portrait (800 dp) fell back to one pane the
  same way; a tablet in landscape got list + detail (+ a "Recent nights" supporting pane on Home) and a wide labelled
  rail, while a pushed Night or Metric detail stayed one wide column.

So the same app showed less on the larger, flat screen than on the half-open one: the forced split of Book was the
only path into the two-pane screens on the owner's device.

## Decision

1. **One family.** Book, Medium, Expanded, Large and ExtraLarge (`SPLIT_MODES`: every window at least 600 dp wide and
   480 dp tall that is not tabletop, plus Book) are one layout family with the half-open arrangement: the same two
   panes on every screen, the same content in each pane, the same icon rail. `LayoutSpec.split` carries the split line
   and `twoPanes` is true exactly when it is set. The two-pane width and font rule is gone; the modes stay as width
   tiers for gutters (24 / 32 dp), chart heights and the top bar.
2. **The split line.** With a separating vertical fold the split is the hinge (`FoldingFeature.bounds`: centre and,
   when occluding, its width), exactly as before. Without one (open and flat, tablets, desktop windows) it is at
   `railArea + 0.42 * (w - railArea)`, capped so that the start pane's content is at most 400 dp
   (`railArea + gutter + 400 + 12`). On the owner's open inner screen this puts the line at 346 dp, where the hinge of
   the half-open book is (692 dp at 520 dpi: 96 + 0.42 * 596 = 346.3), so opening the phone flat does not move a pane;
   at 951 dp it is 455 dp (hinge: 475 dp); a tablet in portrait 392 dp; a tablet in landscape and wider windows 540 dp.
   The 12 dp clearance on both sides of the line and "no control on the line" apply to the fixed split as to a hinge,
   so the panes never move when the posture changes between half-open and open beyond the shift of the line itself.
   A FLAT (non-separating) crease is not a split line: on the open screen the proportion decides (the owner asked for
   the Claude-app split), and the crease is flat and readable (`layouts.md` 6.3).
3. **Navigation.** The whole family uses the floating icon rail of the half-open book (labels as content description
   and tooltip). The labelled rail of Medium / Expanded and the wide labelled rail of Large / ExtraLarge are removed:
   a labelled rail grows with its labels (about 94 dp at font 1.0, more at 2.0) and would make the start pane of the
   692 dp screen narrower than on the half-open book, which is exactly the difference the owner does not want.
4. **Same panes on the tablet.** The supporting "Recent nights" pane of Large / ExtraLarge Home is removed: the start
   pane already shows the recent-nights strip, and a third pane would make the tablet differ from the fold. A pushed
   Night detail or Metric detail uses the book arrangement on every member of the family (summary half / explanation
   half), instead of one wide column.
5. **Tabletop stays as it is.** A separating horizontal fold keeps its top/bottom arrangement (view above the hinge,
   controls, lists and the floating bar below it): the halves are stacked, the lower half is the one under the
   fingers on a table, and a left/right split of a landscape tabletop would put controls on both halves and the bar
   across the hinge. WideShort (`h < 480`, phone landscape) keeps its own side-by-side arrangement and the icon rail;
   Compact, CompactShort and Glance are unchanged.
6. **State across the change.** Nothing about destinations, selection or scroll changes: every saveable state was
   already hoisted above the layout switch (`layouts.md` 8.2), and Book <-> open now keeps the same composables, so
   the fold / unfold preservation of ADR 0011 (FoldBack, the parked pages) is unchanged. The interaction framework is
   untouched (no animation or scroll API outside `ui/interaction`; `tools/check-interaction.sh`).
7. **Both halves start at one height (amendment, 0.1.6).** The owner saw on 0.1.6-beta.1 that the two halves did not
   line up: the start pane's title is in the top bar's toolbar row, while the end pane put its own title (Home's
   metric, History's night, the Settings section) first in the pane, below the bar, so everything on the right sat
   one title row lower. Now the end pane's title sits in a band of the toolbar row (`PaneSection`): as tall as the
   bar's resting toolbar row, the toolbar title style, on the row's centre line, with the pane's own actions (Home's
   range info button, the Licenses back button) in the band. The content follows 8 dp below, at the same top as the
   start pane's first block. The band belongs to the pane, not to the shared bar: it moves with the pane's switcher
   and stack (another metric, night or section changes the title with its content; predictive back and the Pager
   drag carry it), the bar keeps one height whatever is selected, and a pane without a title (the range explainer,
   the Night detail measurements, Learning's "Already visible") keeps the content top by starting with its first
   block, whose section header drops its 12 dp gap above. History's two-pane list drops the 12 dp gap above its
   first block for the same reason. The shared top bar (with its glass) covers the start pane only, as History's
   already did, so its material never lies over the end pane's band; the end pane is clipped below the status bar.
   Like the bar title, the band's title is never clipped (ADR 0005): when it does not fit one line at a large font it
   wraps and the band grows, as the bar does, and only then the end pane starts lower; under a bar subtitle (Home's learning and state cards) it keeps the room of one subtitle line,
   so its top stays level with the bar title. Without a large title the bar's height is re-measured at every size
   change, so unfolding a scrolled screen never keeps the Compact value. Putting the titles into the shared top bar was rejected: the bar would have to
   follow each pane's transition, and its height would depend on the selection. `CardAlignmentTest` checks the rule
   on the split devices at font 1.0 and 1.35: every end pane title level with the bar title, an end pane
   title on every list-detail screen, and the first content of both panes at one top.

### ColorOS 17 grounding

The canon (`docs/design/reference-analysis.md`) has no captured two-pane, rail or inner-screen references yet (only
the outer screen), so this decision cannot quote measured values. What it keeps from the canon: the floating glass
rail and its pill shape (`layouts.md` 4.2), solid cards on the window background, list rows and grouped cards of the
system apps, and the 12 dp hinge clearance. The master list at the start and the detail at the end, with the list
taking well under half of a wide window, is how ColorOS system apps such as Settings arrange a large window
**[hypothesis: not captured on the owner's device; to check against inner-screen references when they exist]**; it
is also the arrangement of the Claude app the owner named.

## Consequences

- The owner's open inner screen shows what the half-open book shows; the split line is the only difference, and at
  520 dpi it is within 1 dp of the hinge.
- Tablets in portrait and landscape show the same two panes; very wide windows give the extra width to the detail
  pane (the list stays at most 400 dp).
- At large font scales the start pane can be narrow (about 214 dp of content on the 692 dp screen, the same as the
  half-open book); its content already reflows for the half-open book (one tile column, the compact calendar gutter).
  Two places broke words there (also on the half-open book before): the "This period" readouts now stack the value
  below the label when a word would not fit its share of the row, and Metric detail puts the period selector at the
  top of the end pane when the start pane cannot hold its three labels on one line.
- Tests: `LayoutResolverTest` asserts the same pane set for half-open, open, tablet portrait / landscape and desktop,
  the split at the hinge and at the fixed proportion; `LargeScreenScreenshotsTest` renders Home, History, Night detail,
  Metric detail and Settings on phone, fold closed, half-open, open, tablet landscape and tablet portrait and checks
  that no control sits on the split line. The previous resolver assertions that the 692 dp open screen and the 951 dp
  screen at font 1.35 have one pane, and that a tablet in landscape has the labelled rail, described the old rule and
  were replaced by the new ones.
