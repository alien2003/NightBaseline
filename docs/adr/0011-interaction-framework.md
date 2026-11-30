# ADR 0011: One interaction framework

- Status: accepted
- Date: 2026-11-27 (round 5, the navigation state machine: 2026-11-28)
- Supersedes: the page pose, the Leave / InPlace settles and the 1 s safety timeout of
  [ADR 0009](0009-predictive-back.md); ADR 0009's decision to preview every back level stays.

## Context

The owner on the release build (OPPO book foldable, Android 17, ColorOS 17), all four at once:

- (a) a back gesture from a night opened from History is slow, the page seems stuck halfway, then disappears;
- (b) "See all" opens without animation while everything else animates;
- (c) gesture slide-outs run at a different speed from the bar and the round top-bar buttons;
- (d) scrolling: Settings is "tight and heavy and the fling works every other time", Home is similar, Night is the
  lightest.

And the requirement: consistency must not be a matter of feel; it must be guaranteed mathematically and
algorithmically, by one framework, not by patches in different places.

The inventory at 76c812a found four press systems, three back / switch motions, two predictive-back systems, four
top-bar wrappers, about 15 inline spec literals and ten unused tokens. The root causes, reproduced in Robolectric:

- (a) `NbSpring.spec()` had no visibility threshold, so the 1.0 / 220 page slide settled to Compose's 0.01 px and
  lasted about 1 s; a back gesture inside that window did not seek NavHost, which then played the push transitions
  on commit (the leaving page slid to -W/3 under a frozen 0.92 preview pose for about 900 ms, then vanished in one
  frame). Every commit restarted the pop from rest (navigation-compose calls `animateTo` with a null spec), dropping
  the finger's velocity.
- (b, c) a tab change was a 150 ms alpha crossfade, a back gesture to Home a spring plus that crossfade, a pushed
  page a 1.0 / 220 slide, the shell press a 0.6 / 400 release with no tap timeout.
- (d) the overscroll threw away a fling whenever an offset was left (`applyToFling` returned without
  `performFling`), so a flick within 150 to 300 ms of an edge bounce scrolled 0 px.

## Decision

`io.github.alien2003.nightbaseline.ui.interaction` is the only package allowed to use Compose animation, gesture,
scroll, overscroll, indication, key, back or navigation APIs. Screens state what changed; the framework moves it.

### The principle

Every animated change is one scalar **p** in [0, 1] of the host the state lives in:

- p is driven by **one spring of one registry** (`Physics.kt`: `NbPhysics`), with one settle tolerance
  `P_EPS = 1e-3` of the travel;
- a pure pose function of the **kind** turns p into what is drawn (`NbPoses`);
- the kind is a **total function of the relation** between the two states (`kindOf`), and the relation is derived by
  the host from the state change itself: a stack compares depths (Page), the section host compares bar order (Tab),
  a switcher with an order compares values (Pager), one without an order has peers (Swap), overlays are Sheet,
  Dialog or DockedDialog, an element that appears in place is a Reveal.

So the same change has the same motion whatever triggered it: a tap, a link, the bar, a round button, a key, 3-button
Back and a gesture all change the same state and meet the same host. There is no "none" kind; reduced motion is a
rendering of every kind (a snap).

### Hosts

- `NbStackHost` (Page): app routes (navigation-compose keeps the back stack, entries, ViewModels and saved state; a
  framework navigator records which entries are in a change; `NbNavStack` draws them instead of NavHost, whose commit
  cannot be continued), Settings sub-pages in every layout (single pane, Glance, Tabletop, the two-pane detail pane's
  own About -> Licenses stack), onboarding steps and the debug catalog. A pushed Settings route starts its stack at
  the page it opened, so one Back leaves it (inventory B11).
- `NbSectionHost` (Tab): the top-level sections stay composed (ADR 0006); the bar and rail stay in place while the
  pages move under them.
- `NbSwitcher` (Pager, Swap), `NbReveal` (Reveal), `ModalHost` (Sheet, Dialog, DockedDialog).
- All of them run on one class, `NbTransition`, so they share the clock, the release rule, the reversal and the end.

### Rules

- **R0 release.** A back gesture writes p (the leaving page stays under the finger) and its velocity is measured on
  p. The release continues on the same spring from (p, v). Towards a state that leaves the screen (commit, hide) the
  velocity is not capped and the motion ends at its first crossing of the target (the driver is bounded to [0, 1]);
  towards a visible rest (cancel, a sheet returning) it is capped at the crossing velocity
  `omega (zeta + sqrt(zeta^2 - 1)) a`. Framework-decided gestures (sheet drag, step swipes) project the travel with
  the platform fling decay, the same physics as scrolling.
- **R1 reversal.** A change back to the state being left runs from (1 - p, -v) on the same layers, which draws the
  same frame; a back gesture that catches a running push takes it over from where it is.
- **R2.** Any other new change while one runs snaps the running one to its end. Hosts are independent.
  (Round 5: a change to either of the motion's two states is a new target of the same motion, N3.)
- **R3 lifecycle.** The leaving state is dropped in the first frame after p settles; its navigation entry is marked
  complete only then (its ViewModel is cleared then, and a pushed entry is resumed then, so a double tap pushes once).
  No timeout, no pose held after the end. During a gesture both layers swallow input; during a tap-driven change
  the leaving one does.
- **R4 back routing.** One back callback at the root (`OnBackPressedCallback`), enabled only while some target can
  go back (so at the root the system's back-to-home plays). The target of a gesture is chosen at its start event:
  the deepest enabled target of the shown branch (modal above everything; a sub-page stack above the page stack above
  the section host; each layer of a swap is its own branch, so a leaving layer is no target). Esc, Alt+Left,
  3-button Back and TalkBack take the same targets without a gesture. The finger's travel is the touch position's
  distance from the start event over the host's width, not the platform's progress (shaped on Android 14+).
- **R5 reduced motion**, one rule at the root: animations removed (animator scale 0) or battery saver on
  [decision: battery saver also removes decoration, as before]. Every p snaps; press scale, glow and overscroll are
  off; a back gesture goes back at once. Fling stays (content physics). Other duration scales come from the
  platform's `MotionDurationScale` and are not applied again.
- **R6 layout is not navigation.** A fold or unfold that re-projects the pages (`FoldBack`) snaps, and drops a
  running back gesture; the rest of that gesture does nothing.
- **R7 time origin (round 4).** Without stalls a run is a pure function of time: every frame draws the spring at
  `frame time - origin`. The origin of a tap-driven change is its request (the composition that set it up); the
  origin of a release is the frame that drew the finger's last sample while the finger was still moving (no sample
  arrives between the last move and the lift), or the release itself once the finger had rested longer than the
  platform's stopped-pointer time (`POINTER_STOPPED_MS`, 40 ms), which then also has no velocity; the origin of a
  reversal or a retarget is the last frame the motion drew. Two bounds (`NbPlayClock`): a run **from rest** (no start
  velocity) is at most one display frame into the spring in its first frame, so the time a slow set-up frame took is
  never caught up as a jump (the screen showed the start pose until then); and no frame advances any run by more than
  `FRAME_STALL_MS` (50 ms): a stalled frame slows the motion instead of jumping it (round 7: replaced by time-true
  frames after a run's first, see Round 7 S3; `FRAME_STALL_MS` is gone). Compose's `Animatable` starts its
  clock at its first frame and draws its start value there, so every spring of the framework runs on one frame loop
  (`nbRunSpring` on `TargetBasedAnimation`): the hosts' p, the reveal and the overscroll return.
- **R8 a change moves only what is drawn** (round 5: modal panels only; pages, sections and switchers move in
  their first frame, N4). A change from rest whose entering layer has no content yet (the page was
  just composed and its state is still loading; a panel not measured yet) holds p at its start, which draws exactly
  the frame before the change, until that layer has content, at most `ENTER_WAIT_MS` (300 ms) after the request; its
  first frame of motion is then at most one display frame into the spring (R7). A layer reports content when it
  emitted and measured some, and no content once it leaves the composition (`NbLayer`).
- **R9 a Back moves first** (superseded in round 5 by N2 and N7: the machine changes at once, the entries stay in
  transition until the motion settles). A Back of a stack or section host, by gesture or not (button, Esc, Alt+Left, 3-button,
  TalkBack), runs its motion to the end and applies its state change (the pop, the section) when the motion has
  settled; the host's next composition completes the change. The cost of the state change (lifecycles, the page
  below becoming the shown one, its flows resuming) falls after the last moving frame. During the motion no layer
  takes input; a second Back without a gesture waits for the first to settle and then runs; a back gesture that
  starts during it lands the first Back at once (its state change applied, its motion at its end) and goes back from
  there, as two Backs do. A Back that catches a cancel or a held gesture of the same change continues it from (p, v),
  and so does a state change that arrives while a cancel runs (V2-2). Modals keep their own close: the caller's state
  change comes first and the panel leaves on its spring.
- **P1 the press comes first** (round 5: the press runs in parallel and the click in the lift event, N4). A click runs after the frame that shows its press: the tap's frame draws the press
  (a press released before any frame drew it, as a quick tap in a scroll container, is drawn lit for one frame), and
  the click runs at the start of the next frame. A Back or a navigation key that comes before a waiting click runs
  that click first and is handled once its state change is composed, so input keeps its order.

### The two lemmas (proved in `NbPhysicsTest` by closed form and frame by frame)

Write d = p - target, a = |d0| and let the spring have natural frequency omega and damping zeta >= 1, roots
r1 = -omega (zeta - sqrt(zeta^2 - 1)) and r2 = -omega (zeta + sqrt(zeta^2 - 1)).

1. *No crossing.* From (d0 = -a, v0 >= 0), d(t) = c1 e^(r1 t) + c2 e^(r2 t) has a zero for t > 0 iff
   v0 > -r2 a = omega (zeta + sqrt(zeta^2 - 1)) a. Below it, p rises monotonically to the target.
2. *Never slower than a tap.* By linearity d(t) = -a phi(t) + v0 psi(t), with phi the response to a unit
   displacement and psi to a unit velocity, both positive for t > 0 when zeta >= 1. With 0 <= v0 below the crossing
   velocity and a <= 1: |d(t)| = a phi(t) - v0 psi(t) <= phi(t), the tap from rest, for every t. So with the same
   tolerance a release settles no later than a tap. Above the crossing velocity (the uncapped commit) the bound
   stops the motion at the crossing, which is earlier still.

The per-frame step of a release is bounded by the exact supremum of the speed of the closed form (the review showed
the earlier hand bound `max(v0, omega a / e)` to be false); the test samples it.

### Values

- `Nav` = damping 1.2, stiffness 860, with the page pose `upper tx = e W (1 - s^2.2)`, `lower tx = -e W/3 s`,
  dim `0.3 s` (dark theme). Fitted by `tools/design/fit-spring.py` to the per-frame offsets of the ColorOS Settings
  back recording (`reference-analysis.md` 8.1) with a free start offset and free damping: rms 2.7 px (incoming page)
  and 1.7 px (outgoing page). A linear coupling of the two layers fits only at 15.4 px, so the layers are two pure
  functions of the one p. A cubic-bezier control fits at 4.6 / 1.1 px. The earlier 1.0 / 220 page spring is gone.
  **HYPOTHESIS** until the offsets are re-measured at pixel level from the frames (the fit uses the table, which
  was read from them).
- The Tab kind uses the Page geometry [decision: no OPPO tab-switch recording exists; with it, a bar tap and a back
  gesture to Home are one motion by construction]. If OPPO crossfades tabs, it is one pose function to change, and
  the gesture back to Home follows.
- Overscroll: pull `0.5 (1 - |o| / 240 dp)`, return on `Overscroll` (1.0 / 150) seeded 1:1 with the leftover fling
  velocity [estimate; the old 0.24-0.34 follow felt heavy].

All values are mirrored in `tokens.md` 9 and compared with the registry by `MotionTokensDocTest`.

### Round 2 (2026-11-27): measured violations and their root causes

Emulator measurements of the first round (frame-by-frame, injected input) and a review found these; each fix is in the
framework and each has a test that fails without it.

- **V1 bump after every fling.** Compose's `OverscrollEffect.applyToFling` hands a `performFling` that returns the
  velocity the content **consumed**; the effect took it as the leftover, so every fling threw the content about
  40 px past its rest and back (measured on every page, absent in the sheet). Fix: leftover = velocity - consumed
  (`OverscrollFlingTest`; `InteractionSweep*`: no overscroll frame during a fling that rests inside the content).
- **V2 dropped flings.** Measured with logging on the emulator: every dropped flick had a gap of 56-59 ms before its
  last sample, every kept flick at most 39 ms. The platform's velocity tracker takes a pointer that reports nothing
  for 40 ms as stopped (velocity 0). The gaps come from `adb shell input swipe` injecting each event after the busy
  emulator handled the previous one; a real touchscreen timestamps samples in hardware. The fling itself was never
  lost. [decision: the platform's stop rule stays; a pause before lifting is not a fling] `FrameworkHostsTest`
  reproduces both cases; the first round's scroll test counted a fling at velocity 0 as a fling, and
  `InteractionSweep*` now require a release velocity above 1000 px/s, at rest, 50 and 150 ms after a bounce, and from
  a pressable, at three window sizes.
- **V3 a swipe became a tap.** The tap rule is now part of the press model: once the finger moves beyond the touch
  slop, the press is cancelled. The night step area is the whole page (one rule for every sequence), and Page Up /
  Down and the arrows step it with or without focus through the router's key path. Observed on the emulator: after
  a tap the first `DPAD_LEFT` changes nothing and every following arrow or Page key steps; the platform spends the
  first navigation key in touch mode on leaving touch mode before the activity sees it (the same in every app), which
  is what the first round measured as "DPAD does not step".
- **V5 / review 4 first gesture frame stalls.** The page below the top of a stack is composed and measured ahead,
  parked (not placed, not drawn, no semantics, no input); a gesture or pop only places it.
- **V7 broken back after a fold.** A fold dropped a running push and the settle of that drop completed every entry in
  transition, including the page the fold's snap was still showing; its ViewModel store was destroyed while it was
  drawn (reproduced deterministically by opening a night in two panes). Fix: entries are completed only when the host
  is at rest.
- **Review 1** the bar of a leaving section showed the old section: every section's fixed elements read the host's
  selection (`nbShownSection`). **Review 3** the page followed the platform's progress, not the finger. **Review 6**
  shell controls pressed on another spring: one press model (`NbPressModel`). **Review 9** keys: screens get decoded
  intents (`NbKeyIntent`) only; scroll commands, `VelocityTracker`, `PointerEventPass`, `Modifier.indication`,
  `BackEventCompat` and `NbSpring(` (now an internal constructor) are forbidden outside the framework. **Review 10**
  `go()` writes snapshot state only (a discarded composition rolls it back); the reprojection flag lives on the app's
  router, not in a global. **Review 11** overscroll in-progress is a count. **Review 13** the night pager spans the
  window width.
- Registries: `AppScreens` (every destination with every page argument; a test fails for an unregistered
  destination), `NbScrollContainer` (the id is required and unique per screen) and `NbPressable` (set by every
  framework pressable). The sweep enumerates screens, containers and pressables from them.

### Round 3 (2026-11-27): the second measurement and review

Emulator measurements of round 2 (frame by frame, hardware-like evdev input) and a second review found these. Each
fix is in the framework; each has a test that fails without it (checked by undoing the fix).

- **R1-1 the back gesture held, then jumped (report a).** Logged on the emulator: the platform calls back 10-20 ms
  after the last progress event; the release launched its spring dispatched, and `Animatable` drew its start value in
  its first frame, so the page showed the last finger pose for one or two more frames and then moved by all the time
  it had lost in one frame (69-175 ms holds at the emulator's slow frames). Fix: R7 (`NbDriver` frame loop, origin =
  the frame that drew the last sample, the stopped-pointer rule at the release, the release set up undispatched).
  Logged after the fix: the first frame after the platform's call is 19 ms of spring. The commit frame still performs
  the navigation pop (one recomposition); on the emulator that frame was once 33 ms, and the next frame shows the
  elapsed time exactly. Tests: `NbPhysicsTest` R7 (every frame on the closed form at its time since the release,
  release 1, 8 or 15 ms before the first frame; stopped finger), `PredictiveBackTest` (no frame after the release
  repeats the release pose; the first is one frame of the spring from the finger's (p, v)).
- **R1-2 a pushed page entered empty.** The Metric page renders nothing until its `ViewModel` has computed its state
  on a background thread; the push moved an empty layer for 3-4 frames, then the content appeared in one step at
  p = 0.83. Fix: R8. Logged after the fix: the push holds 150 ms on the emulator, then runs from the spring's first
  frame with the page drawn. Test: `FrameworkRound2Test` (no motion while the entering page is empty; the first moving
  frame is an early frame of the spring).
- **R1-3 / review the first gesture frame after a push stalled; the section host laid out its target in the first
  frame.** A parked page was measured but not placed, so its first gesture frame placed and recorded the whole page.
  Fix: parked layers (the page below the top of a stack and every visited section) are placed and drawn ahead in an
  invisible layer (alpha 0: the renderer skips it, its display lists exist), with no semantics, no input and no focus
  (`Hidden` cancels focus entering it). Tests: `FrameworkRound2Test`, `PredictiveBackTest` (the parked layer is
  reported before the gesture).
- **R1-4 a flick right after an edge bounce went 10-28 % farther.** The return spring kept running under the next
  drag, and after the drag the remaining offset relaxed on its own spring on top of the fling's full distance. Fix:
  a finger landing stops the spring at the down event; a fling towards the edge of a translated content takes the
  offset back first with its own distance, 1:1, as a drag does, then scrolls the rest; a touch that did not scroll
  lets the content return at the lift. The one remaining difference is the platform's catch: a finger on moving
  content takes it at once, while at rest the first touch slop of the travel only decides that it is a drag.
  Tests: `OverscrollFlingTest` (nothing but the finger moves the content), `InteractionSweep*` (the same flick 50 and
  150 ms after a bounce moves the content on screen exactly the rest distance plus the touch slop, within 2 px, in
  every container of every registered screen at three sizes).
- **R1-5 the first sheet open stalled, later ones skipped frames.** The sheet's spring ran while its content was
  composed and measured. Fix: R8 for modals (an opening panel waits until it is measured). Test:
  `FrameworkRound2Test`.
- **R1-6 dropped flings with `adb shell input swipe`.** Unchanged: an input-path artifact (V2), 10/10 with evdev input
  in the same cells.
- **R1-7 13-16 px hysteresis on a reversing finger.** Logged on the emulator: the platform's own `touchX` lags on a
  reversal (it reported 291.7 px for a finger back at 300 px, 302.5 px going forwards); the pose is a pure function of
  `touchX`. Test: `PredictiveBackTest` (forwards and back to the same touch position draw the same pose).
- **R1-8 the bar crossfaded its selection.** The selected icon now changes in one step with the selection, so the bar
  shows the target from the first frame of a change; the `Quick` spring and `NbCrossfade` are gone. During a back
  gesture between tabs the bar keeps the shown section until the commit (the gesture may still be cancelled)
  [decision].
- **R1-9 the sheet's fling looked faster.** The sheet content uses the same `nbVerticalScroll` and the same decay; the
  difference measured is rendering (sheet frames are about 80 ms on the emulator) [hypothesis, not changed].
- **R1-10 Home showed "Checking..." for minutes.** Outside the framework; not changed in this round.
- **Review.** A modal's back target is enabled only while its branch is shown (it ignored it, so a modal left open in
  a parked page took Back from the shown page); one routing rule for keys: an open modal takes the step keys too.
  A back gesture moves a modal by the finger's travel, as a page. Shell controls derive their press scale from their
  measured size (`nbPressScale`, as a clickable); under reduced motion every press light switches to the same full
  light and off (the shell had a static 0.6, the primary button's light never lit); the primary button's light is in
  the press model (leave rule, probe samples). A batched move and lift beyond the slop is no tap (the up is consumed
  before the clickable sees it). A step swipe counts its travel from the down and its lift sample, and hands its
  release velocity to the Pager change it makes (the pages still do not follow the finger while it drags: the
  neighbour is composed only once the step is made). A gesture that catches a running pop moves the page 1:1 with the
  finger from where it is. Host memory is written after a composition is applied (`SideEffect`). `AppScreens` is
  checked both ways (every route is opened by a registered screen) and has the Learning state. The boundary forbids
  any use of `androidx.compose.animation.`, fully qualified names included.

### Round 4 (2026-11-27): the third measurement and review

Emulator measurements of round 3 (V2-x, frame by frame, evdev input, two emulators running) and a review (Vx). Each
fix is in the framework; the tests named fail without it (checked by undoing the fixes together and running them:
15 of the round's 22 new tests failed, the others are guards or new API). Logged on one emulator (nb-phone, alone)
with a temporary trace of the back events and the drawn pose, not committed.

- **V2-1 the back gesture held, then jumped.** Two causes. The commit frame applied the pop (the History entry
  resumed, its page became the shown one, a recomposition of the host), so the release's first frame was long
  (70-190 ms with two emulators running), and R7 then caught the whole stall up in one frame. Fix: R9 (the pop after
  the motion) and the stall bound of R7. Logged after the fix, a fast gesture: the last finger pose at 549 px, then
  703, 843, 940, 1033 px on the next frames, the pop composed 16 ms after the last moving frame. The release's velocity
  is now measured on the finger's travel (linear in the finger) and mapped by the slope of the page's gesture map
  (`NbGestureMap.stackPopSlope`); measured on p it read up to 6 % low for fast flicks near the end of the travel. The
  first frames after a release still move faster than the finger: that is the Nav spring's pull towards the end
  (about 640 p/s^2 at p = 0.3), the same spring that starts every pop. Tests: `FrameworkRound3Test` (no state change
  composes while the page moves; the pop exactly once, at the end), `NbClockLawTest` (a stalled frame advances by at
  most `FRAME_STALL_MS`; without stalls every frame is the closed form; the release velocity is the finger's within
  1 %).
- **V2-2 a Back after a cancelled gesture made the page vanish in one frame.** A state change from the shown page to
  the page below found "this change already runs" (its cancel, heading to 0) and set up nothing: the cancel ran on to
  0 and the next frame showed the page below at rest. On the emulator the second gesture worked when it started after
  the cancel; the measured failure is the platform committing a gesture it never started (no start, a commit while the
  cancel returns). Fix: a state change or a Back that meets a cancel or a held gesture of the same change continues
  it to the end from (p, v) (`retarget`, `goBack`). Test: `FrameworkRound3Test` (a Back and a direct pop during a
  cancel's return: p rises monotonically from where the cancel was to the end).
- **V2-3 / V2-4 / review V2 slow first frames.** A run's origin was its request; a set-up frame of 150-450 ms (a first
  sheet open, a tab or page change) was caught up in its first frame (first visible p 0.2 to 0.95). R8 only covered an
  entering layer without content. Fix: R7's first-frame bound for every run from rest (one display frame, from the
  window's refresh rate). Tests: `NbClockLawTest`, `FrameworkRound3Test` (a push whose set-up frame took 200 ms starts
  at the spring's first frame; the same for a reveal). The first-open frames of the explainer sheet themselves stay
  long on the emulator (glass rendering on swiftshader) [not changed: rendering cost].
- **V2-5 pushes started late, with no press feedback.** The click ran in the lift's event, so the frame that composed
  the new page was the first frame after the tap; the R8 wait counted from its own first frame. Fix: P1, and R8's wait
  counted from the request. Tests: `FrameworkRound3Test` (a quick tap in a scroll container has its press drawn before
  its click runs; a push asked for 250 ms before its composition starts within 6 frames instead of 21).
- **V2-6 hysteresis of 6-12 px.** Not the framework: logged on the emulator for the same injected gesture (1 -> 200,
  hold, -> 400, hold, -> 200, hold), the platform delivered `touchX` 202.05 going forwards and 194.46 coming back for
  the finger held at 200 (input resampling: the last delivered position of a moving finger is interpolated or
  extrapolated, and nothing is delivered while it rests); the drawn pose was exactly the map of the delivered value
  both times. Test: `FrameworkRound3Test` (the same delivered position draws the same p on any path, exactly).
- **V2-7 the sheet did not scroll from its side padding.** The scroll container sat inside the panel's padding. Fix:
  `nbVerticalScroll(contentPadding)` applies a margin inside the container; info sheets and dialogs scroll edge to
  edge. Tests: `FrameworkRound3Test` (a margin inside the container scrolls), `ExplainerSheetScrollTest` (the real
  explainer sheet flings from its side margin as from its middle), `InteractionReachTest` (every scrollable container
  of a sheet or dialog reached one tap deep flings from the panel's margin).
- **V2-8 keyboard steps on Night did nothing.** Not the framework: the platform spends the first navigation key after
  a touch on leaving touch mode (it focuses the window), in every app. Logged on the emulator: the first Page Down
  after a tap did nothing, the second stepped, and the arrows stepped. Each measured trial pressed one key after a tap
  [not changed].
- **V2-9 occasional weak flings** (6 of about 620) and **V2-11 frame stalls** in most transition trials: injection and
  rendering on loaded emulators [hypothesis, not changed]; the stall bound of R7 keeps a stalled frame from showing as
  a jump.
- **V2-10 after a bounce a flick went up to 55 px farther** than the rest distance plus the touch slop on the
  emulator. The Robolectric sweep measures the same cells within 2 px [not reproduced; open].
- **V2-12 a swipe in the two-pane Night pane once changed the night but not the list's selection.** The pane's step
  and the list's selection are one value (`vm.select`); the one trial started from another state [hypothesis, not
  reproduced].
- **V1** a modal closed by its caller ran from its open request: every open and every close now takes its origin.
  **V3** the reveal runs on `NbDriver` (frames reported, kind Reveal) and the overscroll return on `nbRunSpring`.
  **V4** a step's hand-over is read in composition and consumed once it is applied; the transition's request time,
  the hosts' values, visited sections and targets' sides, and the modal's retained value are snapshot state or written
  after the composition is applied. **V5** a back gesture moves a modal by the finger's travel from wherever it is
  (`NbGestureMap.linear` = `p0 + g`). **V6** a layer that stops being shown gives up the focus it holds, and a step
  area of a branch not shown steps nothing. **V7** a layer that leaves reports no content. **V8** the parked page
  stays composed through a push, and a pop composes the page that will be below ahead. **V9** the parked probe runs
  in the layer's draw (Robolectric draws the window on request in the tests). **V10** `InteractionReachTest` goes one
  tap deeper (every pressable of every screen at three sizes; sheets, dialogs, toggles and panes), opens every screen
  in every other layout mode (Glance, CompactShort, WideShort, Tabletop, Medium, Expanded, Large) and the permission
  rationale, and checks that every scroll container id of the sources is reached, except a reviewed list that may only
  shrink: the not-recorded sheet (the sample data never opens it) and the two panes of a night opened from Home in Book
  (the registry opens nights from History, which fold into History's pane; registering that state made the fold-open
  pressable sweep report a swipe that changed a selection on it, not investigated in this round [open]); the boundary
  check requires a literal, unique id on every scroll container. **V11** pagers, staggered and horizontal grids, marquees, `android.view.animation` and raw motion events
  are forbidden outside the framework. **V12** a fold drops a modal's back gesture. **V13** the default indication and
  the clickable's highlight report their samples (`NbPressSample.Highlight`). Tests: `FrameworkRound3Test` (one per
  item), `InteractionBoundaryTest`, `InteractionReachTest`.
- A Back right after a modal opened found the root handler still disabled (it followed the targets one composition
  late); it now follows them at once.

### Round 5 (2026-11-28): one navigation state machine

Three rounds of fixes did not converge on navigation: each added logic for races between a gesture and a Back
(deferred Backs, queued Backs, landed Backs, a retarget of a running cancel), and the measurements and the review of
round 4 found new defects in exactly that logic (R3-1 the page under a second gesture sat still and then vanished,
R3-2 the bar showed target, old, target, R9-2 to R9-4 lost and replayed Backs) and in the delays it introduced (R3-3
a tap's push started 250 to 680 ms after the tap, a Back after 50 to 170 ms). The navigation part of the framework is
replaced by **one state machine per host**; the scroll, fling, overscroll and press models, the springs and tokens,
the boundary check and the invariant tests stay.

**N1 one source of truth.** Each host (the app's pages, the top-level sections, the Settings sub-pages in every
layout, the onboarding steps, the debug catalog, every in-place switcher) holds an `NbNavState`: its logical stack
(the stack every input has already been applied to; its top is what the host shows at rest, what Back leaves and
what fixed elements show) and **one** motion `NbMotion(from, to, p, v, drive, target)`, drive in {Finger, Spring}
(no motion = idle). `NbNavReducer.reduce(state, event)` is a pure function: there is no deferred, queued or replayed
input, no token and no abort bookkeeping. `NbTransition` only holds the state as snapshot state, applies events,
pumps display frames into the reducer while a motion exists and draws the two layers as pure functions of p.

**N2 every input is an event, applied at once.** A tap, a link, a round button, the bar, the rail, a key, a view
model's step (`Go`), the back gesture (`GestureStart`, `GestureMove`, `GestureEnd(commit)`), a display frame
(`Frame`) and a layout change (`Abort`). A Back changes the machine first and is then reported to the host's caller
(`onBack`: the controller pops, the view model steps back) in the same event; the caller's change then meets a
machine that already shows it (a no-op). The app's pages change only through the framework's calls (`nbPush`,
`nbGo`, `nbReset`, `nbPopTo`, `nbPop`), which apply the controller's new stack to the machine in the same input
event, and through the router's Back. A caller whose state disagrees with the machine at rest for two frames (its
Back did nothing) is followed by the machine.

**N3 a new event catches the running motion.** A `Go` whose new top is one of the motion's two states only changes
its target, from the current (p, v): a reversal, a retarget, a Back during a held gesture or during a cancel's return.
The layers, the pose functions and p stay, so every catch is C1-continuous by construction (the reducer never swaps
the layers and never maps p to 1 - p). Velocity follows R0 (kept towards the target, dropped away from it, capped
towards a visible rest) and the stopped-pointer rule (a finger that rested 40 ms has none; review R0-1). A gesture
start on a motion between the logical top and the page Back leads to (a cancel still returning, a push still
entering) takes it over at its current p: the finger's offset is the upper layer's current edge, nothing jumps
(R3-1). A commit is a spring to the commit side from (p, v), a cancel a spring back; a commit the platform sends
without a start, or after a voided gesture, is a Back: a `Go` that catches the motion where it is (R3-1). A third
state (neither of the two) ends the running motion at its target (R2) and starts the new one from rest: the only
discontinuity, and only between two different changes.

**N4 one kind, one spring, one pose, whatever the trigger; the first frame moves.** A motion from rest is set up
pre-advanced by one display frame (R7's first-frame bound, now exact): the frame that first draws a tap's push, a
Back, a bar tap or a key already shows the spring one frame in, and the next frames follow the R7 clock (at most
`FRAME_STALL_MS` per frame). Clicks run in the lift event (P1, round 5: the press is drawn in the same frame; round 4
ran the click two frames later). The entering page is composed in that first frame; R8's wait for its content is gone
for pages, sections and switchers (it delayed every push by up to 300 ms and differed by trigger, R3-3, R3-4): an
entering page shows what it has. Modals keep R8 for their own panel, and the explainer sheet is composed and drawn
once, invisibly, shortly after launch (`ModalHost(prewarm)`, R3-5).

**N5 the gesture maps the finger linearly.** The upper layer's edge is its edge at the gesture's start plus the
finger's travel (touch x minus its x at the start, along the motion's side, over the host width): `u = u0 + g`, with
u the upper layer's travel share `1 - s^2.2` and p its inverse. It is a pure function of the touch x, so the same x
draws the same edge in both directions (R3-8; the remaining difference measured on the emulator is the platform's
own resampling of `touchX`, V2-6). Its velocity comes from the platform's least-squares tracker on u, times dp/du.

**N6 the bar shows the logical section.** The fixed elements of the section host (the bar, the rail) show its
logical top: the target of a spring from its first frame (a tap, a key, Back), and during a back gesture the section
it started from until the release commits; a cancel never changes it. One value, so no third state (R3-2).

**N7 one path for every Back.** Every Back control goes through the router: the shell's round Back button routes
itself (`ShellRoundButton` with the Back glyph), so the Settings sub-page bars, the two-pane and tabletop back rows
and the onboarding Back (button and text button) are the same event as Esc, Alt+Left, 3-button Back, TalkBack and the
gesture (R9-1). The router decides on the machines' logical stacks, so a second Back right after a first one goes to
the next level at once (R9-2 to R9-4 cannot occur: there is nothing deferred to land, queue or replay). Night stepping
(buttons, swipe, keys) changes the night pager's value: a `Go` of the same reducer.

**N8 in-place results.** History's list / calendar toggle and its filters (including "Show all nights") are a Swap of
the same machine (`rememberNbSwap`): the old results fade out over the first half, the new ones in over the second;
the items change at p = 1/2, where both are invisible (MIG-1). The modal scrim takes taps through the framework's tap
(`nbTap`: tap slop, the same click path; P1-1). A reveal's reversal follows R0 (REV-1).

Superseded by N1 to N8: R2's snap of a reversal (a reversal is a new target), R3's "the leaving state is dropped and
its entry completed in the first frame after p settles" stays, R8 for pages, R9 (the state change no longer waits for
the motion: the machine changes at once and the controller's entries stay in transition, the leaving page alive and
the page below not resumed, until the motion settles) and P1 (the click no longer waits for its press frame).

Tests (`NavMachineTest`, `NavFramesTest`; each fails on round 4, as stated per test): random sequences of 80 events
(taps, Backs, gesture start, moves, cancel and commit, frames at random intervals with 220 ms stalls, layout changes)
over 400 seeds: the logical stack equals the instant model's after every event; the motion rests on the logical top;
p is unchanged and v kept or reduced (never reversed) at every catch; a motion from rest starts exactly one frame in;
no frame advances a spring by more than the stall bound; every sequence settles within 3 s. Frames: R3-1 (a second
gesture during a cancel's return, with moves, without moves, without a start: the edge follows the finger and the
commit runs monotonically over at least 6 frames, never a jump); R3-2 (the bar changes once per committed change);
R3-3 / R3-4 (a tap, a Back, a bar change, a gesture commit and a pager step move in the first frame after the input,
at most one spring frame in); R3-8 (the edge equals the finger's travel within 1 px both ways, from any start); R3-5 /
R3-7 (the first sheet open and the first gesture frames within twice the median frame).

### Round 6 (2026-11-28): one position over a path

The review of round 5 found that the third-state rule of N3 is reached by normal use (a double Back in a three-deep
stack, paging faster than the spring, a tab then a back swipe, a deep link while on a page): the running upper layer
disappeared in one frame (H1). The emulator measured the gesture on Metric freezing 0.2 to 0.9 s in its first frames,
a hold then a jump at every release, the Back key on a different curve, and pages sliding in empty.

**P1 path-position model (H1).** A host's motion is one scalar q over an ordered path of its states (stack: bottom
up; pager: sequence order; tab: the pair in bar order; swap: the two peers). Layer i draws `f(kind, i - q)`: the round
5 two-layer pose for `|i - q| <= 1`, nothing beyond, so at most two path layers are visible by construction. A Go to a
state on the path, or one that extends it (a deeper page of the same stack, a page further down, the next value
beyond the one a pager heads to), only moves the target of q from the current (q, v): a double Back, a double push and
multi-step paging are retargets, C1 in q. The pose is Lipschitz in q (2.2 W per index for the stack pair), so no layer
can move without q moving; the property test asserts exactly that bound. A layer changes role at an integer q (lower
to upper): the pose is continuous there but its slope is not (the canon's page geometry), a decision, not a defect.
Swap substitution: a third peer replaces the value that is invisible now (q < 1/2: the one being reached, else the
one being left); q and v stay. A change off the path (a reset, a replaced top, a third section) keeps the interrupted
motion as a visual-only residual group that runs on to its own target in the place (slot) of its target state; its
layers draw the residual's pose composed with the slot's pose and are clipped to the slot's bounds (a member beside
the group never shows beside it). A third change off the path while a residual still runs snaps that older residual
to its end: the one remaining discontinuity, counted by the property test. Composite navigations of one input (a
deep link: back to a section, then a page) are one change (`nbBatch`).

**P2 nothing heavy in a commit or a gesture's first frame (H2).** The two pages below the top are parked (composed,
measured, drawn invisibly) at rest; a motion never adds a parked page (round 5 composed the page two below in every
motion's first frame, the likely cause of the Metric freeze [HYPOTHESIS until a frame trace on the emulator]). Every
page that was composed before the motion and is not the page it leaves is held at `min(entry, CREATED)` through
`LocalLifecycleOwner` while its host moves, released when it is at rest: Navigation raises the revealed entry to
STARTED at the commit of a pop, and its flows restarted while it moved (shown by `NavRound6Test`, which fails without
the cap). A page that enters in the motion is not capped: it must load its state. The first frame of a continuation
(a release, a catch) is at most one display frame from its origin and every later frame at most two display frames
(`NbClock.stepCap`): a long release frame holds the pose and never jumps by 50 ms of spring.

**P3 velocity and finger (M2, M3).** A catch keeps v even away from the target (a reversal), capped so that the closed
form excursion never passes the far end of the pair q lies in; a release still drops velocity away from its side (R0).
The finger maps in screen space, `u = u0 + e (x - x0) / W` with e the side the upper layer lies at: the page never
moves against the finger, from either edge, fresh or caught. A gesture that starts while the motion is more than one
page from the held top does not take it; its commit is a Back. L3: a gesture's start sets v = 0 (the page is under
the finger from then on), so a catch by a finger is continuous in q but not C1; N3 said C1, which held only for Go.

**P4 one rule for input during motion (M1, L2, M4, L1, measurement 5).** `nbPush` has no lifecycle gate: the machine
catches a tap like any input; the leaving layer takes no taps. A gesture has an id; a commit of a gesture that was
resolved otherwise (a key Back while the finger held) does nothing. Every Back of the machine expects its caller to
follow; a caller that does not within 500 ms is reported (`NbMotionProbe.unfollowedBack`, tests fail on it) and then
followed; the two-frame resync is gone. A Back that no target takes reaches the system's Back. A back sequence that
does not start at a swipe edge (`BackEventCompat.swipeEdge` neither left nor right: the 3-button Back key that the
platform sends as a predictive sequence with synthetic progress) drives no finger: its commit is the app's own Back,
the same spring as Esc [HYPOTHESIS: the emulator's Back key carries EDGE_NONE; not re-measured in this round].

**P5 boundary (M5).** The forbidden list also catches `navigate(`, `popBackStack(`, `navigateUp(`, `clearBackStack(`,
`handleDeepLink(` without a receiver, the back dispatcher, `addCallback`, `onBackPressed`, the platform Dialog and
Popup windows, `.animate(` and raw key and touch dispatch. The activity's two dispatch overrides moved into the
framework (`NbActivity`); the allowlist stays empty. `AppScreens` opens screens with `nbGo`.

Open after round 6 (not done in its time box): measurement 1 (a shared in-memory state cache with a synchronous seed,
prefetch in nbPush and final-geometry skeletons), R3-5 (the explainer sheet kept composed and drawn parked; the R3-5
frame test still compares worst frames), measurement 6 (an edge stroke must belong to Back, not to the night pager),
measurement 8 (the bar in cancel-then-gesture), R3-9 (the first key after a touch, emulator diagnosis), the frame
tests through every production trigger against the closed-form curve (M6 beyond the reducer), and a re-measure on
the emulator.

### Round 7 (2026-11-28): the release on the finger's side, a take-over after a cancel, time-true frames

Three findings of the round 6 measurement: (1) after a back swipe from the right edge the leaving page vanished in one
frame at release, on every posture; (2) a second swipe started while a cancel still returned did not follow the
finger and then went from its edge to the end in one frame (owner bug a, R3-1 again); (3) every motion settled 15 to
60 % later in wall time than its spring and a release held 100 to 400 ms.

**S1 the page leaves to the side the finger moves it (finding 1).** Since P3 the finger maps in screen space, so a
right-edge finger slides the page left. Three paths made a release leave elsewhere or at once. (a) A section kept its
bar-order side (e = +1) whatever the edge: a right-edge finger could not move it (the map clamps at its rest) and the
commit then left to the right. (b) A gesture that caught a motion entering from the other side (the tail of a push,
which lasts until the spring's 1e-3 threshold) kept that motion's side, with the same result. (c) Moves that the
platform delivers in one pass share their receipt time where it gives no frame time (the platform before API 36, a
busy main thread); round 6 spaced such samples 1 ms apart, the tracker then reported tens of times the finger's speed,
and the commit crossed its whole distance in its first frame (lemma 2 ends a pop at its first crossing): the page
vanished at release. Fixes: every host's gesture takes the finger's side (`e = dir`, sections too); a caught upper
layer on the other side is moved by the finger to its rest and then on to the finger's side, the side changing where
the upper layer covers the lower one (u = 0, nothing jumps; the motion keeps `dir`); a sample at the time of the last
one replaces it; a release never covers its distance in fewer than two display frames (`MIN_RELEASE_FRAMES`, a cap on
an absurd tracker value only: a real fling is far below it). Commit and cancel continue from the released (q, v) on
the side the page is on, for e = +1 and e = -1.

**S2 the take-over after a cancel (finding 2).** Both hypotheses were checked with a test: P3's rule (the motion more
than one page from the held top) does not stop a take-over whose pair contains the gesture's target, also on a path
over three pages; the P4 gesture id never lets a stale release resolve the finger that took over (`NavRound7Test`, P3
and P4). Neither reproduces the bug on the reducer or in the hosts; what does is S1: on a section from the right edge
the first gesture never moved, and after a take-over the commit's velocity came from bunched samples (S1 c), which is
the measured "from its edge to the end in one frame". The take-over rule itself is unchanged (N3, P3).

**S3 time-true frames, nothing drawn while hidden (finding 3).** The two measured causes are removed. (a) Round 6
parked the two pages below the top and drew both, invisibly, in every frame. Now one page below is parked, composed,
measured and placed but not drawn (its layer records nothing until it is shown; the modifier chain is the same parked
or shown, so showing it at a gesture's start only changes layer properties); a motion does not park a new page (a pop
composes nothing in its commit, H2), the new page below is parked once the host is at rest, and a path over more pages
(a double Back) composes the next one when q reaches it. Visited sections are parked the same way. (b)
`NbClock.stepCap` stretched every slow frame to two display frames (and `FRAME_STALL_MS`): a motion with slow frames
settled late in wall time. Now every frame after a run's first advances by the time it took (a slow frame skips
time), so a run ends at the first frame at or after its closed form's duration. The first frame of a run stays
bounded: from rest one display frame in (R7), a continuation (a release, a take-over) at most one display frame from
its origin, so a slow release frame never jumps; the run then follows its spring's own law from there.
`FRAME_STALL_MS` and `stepCap` are gone; the reducer and `NbPlayClock` share the law.

Superseded: P2's two parked pages and their invisible draw; P3's section side (a section now leaves to the finger's
side like a page); round 6's step cap and round 4's 50 ms stall bound (R7's first-frame bounds stay).

Tests (`NavRound7Test`; each fails on its mutation): a back gesture from both edges, committed and cancelled, timed
and untimed, on a stack, on the app's page stack (`NbNavStack`), on a section host and on a stack nested in a section
(the Settings sub-pages): the page follows the finger, no frame moves it by more than 0.3 W, it never shows on the
other side, it is drawn over at least four frames after the release and a commit ends out on the finger's side
(fails with the round 6 section side and without the side change at rest); a right-edge gesture on the tail of a push
(fails without the side change); moves sharing one time stamp (fails with 1 ms spacing: a 317 px first frame); a
release faster than its distance (fails without the cap: the page is out in its first frame); a second gesture 1, 2,
4 and 8 frames into a cancel's return, from both edges, on a stack and a section: the start holds the page, its edge
follows the finger within 1.5 px, no frame step above 0.3 W, a single pop (fails on the section without S1); P3 and P4
as above; a parked page is composed ahead but never drawn, at rest and while a push runs, and only one page below is
composed (fails when the parked layer draws its content, and when two pages are parked); with slow frames of 80 to
200 ms a tap settles at its closed form's duration and a release whose first frame took 250 ms moves at most one
display frame in it and then settles on its spring's duration (fails with the round 6 step cap: 767 ms against 460).
Updated to the new law: `NbClockLawTest` (a stall is time-true), `NavMachineTest` (each later frame advances by its
interval exactly; the M3 case of a section from the right edge now follows the finger), `PredictiveBackTest` (a
right-edge swipe on a section follows the finger), `FrameworkRound3Test` V8 and V9, `FrameworkRound2Test` R1-3 and
`NavRound6Test` (one page below).

Not verified on a device: the platform's event order on the owner's phone (finding 2 was not reproduced through the
reducer's take-over rule, only through S1) and the wall-time gain (finding 3) need a re-measure on the emulator and
the phone.

### Round 8 (2026-11-29): the owner's feedback on 0.1.2 and the open items of round 7

**T1 a Settings sub-page's back gesture (owner: "lags a little").** Diagnosed with a counting test on the owner's
outer screen (`SettingsGestureCostTest`, `PerfProbe` composition and measure hooks on the Settings rows, solid and
glass): the gesture's start and move frames already composed and measured nothing (the list below is parked like the
page below of every stack, round 7), but the commit recomposed and re-measured the list (`SettingsMainGroups` and two
rows): the page was part of the state every page read (`SettingsState.page`), and `SettingsDestination` rebuilt
`SettingsActions` (a new Back lambda) on every page change. The pages now read a page-independent state, the actions
are remembered and Back reads the shown page when it runs. Test: start, four move frames and the commit to the
settle compose and measure nothing of the pages (fails on the old code: `{SettingsMainGroups=1, SettingsRow=2,
measure:SettingsRow=2}`). [HYPOTHESIS: the felt lag is this commit work plus the parked list's first draw at the
gesture's start (its layer records nothing while parked, round 7); the draw is not measured on a device yet.]

**T2 tabs are symmetric (owner: the speed looks different left and right).** Confirmed: the Tab kind drew the higher
bar index as the upper layer, so a change to a later section slid the new one over the old one on the push curve
(`tx = W (1 - p^2.2)`, slow at first in p) and the change back slid the old one off on the pop curve (fast at first):
different layers on different curves. Now the section being left is always the upper layer and leaves away from the
new section's bar side (`tabSide`: e = -side towards a later section, +side towards an earlier one); the new section
comes in from a third of the width under it. Both directions are the pop geometry on the same spring, mirrored; the
gesture back to the first section is unchanged (it was already this pose). Test (`NavRound8Test` item 2): every frame
of 0 -> 1 against 1 -> 0 and of 1 -> 2 against 2 -> 1, dark and light: entering and leaving tx mirrored within
0.5 px, alpha and dim equal, the same layer on top (`NbFrame.upper`); fails with the round 7 rule at frame 0
(1077 px against 333 px).

**T3 pages never slide in empty (measurement 1).** Every ViewModel that builds a pushed page's state (Metric, Night,
Settings) writes it into an in-memory `ScreenStateCache` (`AppData.screens`, process lifetime) and opens with it
synchronously. `NbNavStack(prefetch)` is called by `nbGo` / `nbPush` in the tap's input event before the controller
navigates; the app starts the Metric state's build there on the compute dispatcher (`AppRootViewModel.prefetch`), so
the page's first frame usually finds it. On a miss a page shows its final chrome: Metric its loading skeleton
(`MetricDetailState.loading`: top bar, title, buttons, skeleton blocks), Settings its page chrome without rows
(`SettingsState.loading`), Night its loading card; Metric and the single-pane Settings pages fade the content in
through an in-page Swap on the Nav spring (`metric-content`, `settings-content`). Test (`PageSeedTest`): every pushed
screen of `AppScreens` with a database whose reads never complete (`TestApp(nightsGate)`): the push moves in its
first frame, the page shows its title, and when the reads complete every top bar title keeps its bounds within
1 px; Metric and Settings fade in over at least three Swap frames. Fails on the old code for all seven pushed pages
("the page is empty while its data loads"). Not done: the shared cache does not yet hold Home's two-pane metric pane
state (it builds its own), Night has no fade (its loading card is replaced in one frame), the onboarding steps are
not covered (they read no stored nights).

**T4 the first sheet open after launch (R3-5).** `ModalHost(prewarm)` composed the prewarm panel for two frames and
dropped it, so the first open composed and measured the whole sheet in its open frame. Now the prewarm panel is
parked: composed shortly after launch at the same call site the open panel uses (`ModalPanel`, a skippable function
of its value), drawn for two frames in its rest pose at alpha 1/100 (render paths warmed where it will be drawn), then
not drawn and placed outside the window (no hit test reaches it), with no semantics; its measured height stays, so
its open also skips R8's wait. A parked panel stays composed between opens; `rememberNbPanelScrollState` returns its
content to the top once it is hidden. The weakened R3-5 check of `NavFramesTest` (worst frame within twice a warm
open's) is replaced by the strict `NavRound8Test` item 4: zero compositions and zero measure passes of the sheet in
the open frame and while it opens, also on the second open; parked: no semantics, no draw after the warm-up. Fails
with round 5's drop after the warm-up (2 compositions against 1).

**T5 small items.** (a) Measurement 6: the platform takes an edge stroke for the back gesture after the app has seen
its first moves and cancels the pointer; Compose delivers the cancel as an up that is already consumed, and the
horizontal gesture took it as a lift, so a stroke past the touch slop stepped the night pager. A consumed up now
ends the gesture as a cancel (`NavRound8Test` item 5: ten cancelled edge strokes step nothing, a lifted one steps;
fails without the fix at the first stroke). [HYPOTHESIS: that the phone's 2 of 10 are this path; not re-measured.]
(b) Unfold during a push (measurement 9): not reproduced through `AppNavHost` in Robolectric; `UnfoldDuringPushTest`
unfolds 0 to 24 frames into the push of a Metric page and of a night and ends in the same back stack, titles and
detail pane as an unfold after the push (it passes on the round 7 code too). The emulator's case stays open. (c) A
deep link starts its page's data first (it goes through `nbGo`), but its page is still composed in the motion's first
frame (measurement 10 open).

**T6 CI.** ADR 0012 (Gradle's network retries, a retried first invocation, the cache scope).

### Round 9 (2026-11-29): what is still cold after launch

Measured on the emulator at round 8 (nb-phone, debug build, 6 fresh processes): the first "How the range works"
sheet on a Metric page opened in 237 ms against 80 warm (second app frame 156 to 208 ms, worst 215 to 354 ms); the
first Metric push after launch slid in as the skeleton, its content about 250 ms after the settle; the Settings
sub-pages' back gesture drew its first frames slower than Night's. Diagnosed this round with `dumpsys gfxinfo
framestats` and `atrace` (gfx, view) on nb-phone, debug build, 5 fresh processes per number.

**Item 1, the first sheet.** Two causes. (a) The sheet that was measured is the Metric page's own explainer host, which
round 8 did not park (only the app's host was): its first open composed, measured and drew the whole sheet in the open
frame. The Metric host now parks its panel too, once the page's own push has settled (`NbLayerCap.hostMoving`: the
warm-up never lands in a frame of the push), and `rememberNbPanelScrollState` reads the open in its effect, not in the
composition (keyed on `target`, the parked panel recomposed in its open frame). (b) With the panel parked the user
interface thread did almost nothing in the open frame, but the render thread compiled shader programs in the open's
frames (`shader_compile` under TextureOp, FillRectOp, FillRRectOp and EllipticalRRectOp, about 240 ms): the round 8
warm-up drew two frames of the rest pose into an offscreen buffer at 1/100 alpha, which takes other draw paths than the
open's frames (the scrim below full alpha, the glass composited on screen, the page behind the glass scaled down
unevenly so its round corners become elliptical). The warm-up now draws an open's pose on the way and its rest, each
offscreen and on screen through a one-pixel rectangular clip (a scissor changes no program; one pixel for two frames is
not visible), plus a few elliptical, scaled and top-only rounded rectangles, opaque and translucent, with a solid
colour and a gradient, in the offscreen frames (`PREWARM_POSES`, `warmRoundRects`). Trace of the first open after the
fix: one FillRectOp (3 ms) and one EllipticalRRectOp (8 ms) compile left, against TextureOp 71 ms, FillRectOp 42 ms,
FillRRectOp 7 ms and EllipticalRRectOp 117 ms before. Frames (5 fresh processes): first three frames of the open 22 to
35 ms (round 8: 50, then 183 to 218); worst frame 114 to 134 ms against a warm open's 84 to 134 ms in the same
processes (round 8: 199 to 322 ms). The criterion "worst first-open frame within max(1.5 x warm worst, 2 frame
periods)" holds in 4 of 5 processes paired with their own warm open (the fifth: 134 against 1.5 x 84 = 126) and in
5 of 5 against the median warm worst (100 ms). Tests (`NavRound9Test`): the first open on a Metric page composes and
measures nothing of the sheet and nothing is composed in a frame of the push (fails without the Metric prewarm: "the
Metric page parks its explainer once at rest"; without the effect change: 3 compositions against 2 in the open frame;
without the wait for the settle: a composition in frame 14 of the push); the warm-up draws an open's pose on screen
(fails with round 8's poses: `[offscreen 1.0, offscreen 1.0]`). The rounded-rectangle warm-up is verified on the
emulator only (the trace above). [HYPOTHESIS: on the phone these compiles happen once per install, not per process:
the emulator's GL driver keeps no shader cache (`code_cache` stays empty), a phone's driver normally does.]

**Item 2, the first Metric push.** Home now builds the states of the Metric pages its rows open whenever it shows new
data (`MetricDetailViewModel.prefetchHome`, on the compute dispatcher, one night evaluation shared by all metrics), so
the first push finds its state in `AppData.screens` instead of waiting for the tap's own prefetch. Test
(`NavRound9Test`): after Home is shown and with every later read held, the first push shows the page's content (the
period selector) in its first frame; fails without the call ("Home built the state of its row's Metric page ahead").
The Metric screen code was already in the baseline profile (`io/github/alien2003/nightbaseline/**`); the debug build
measured here does not use it (debuggable). Not fixed: the first push still compiles its own shader programs on the
emulator (TextureOp, three FillRectOp, two CircularRRectOp, about 150 ms on the render thread over its first frames:
first frames 225 to 284 ms against about 200 before). [HYPOTHESIS: as above, once per install on a phone.]

**Item 3, the Settings sub-pages' back gesture.** Not fixed. The gesture's first two frames are render-thread bound:
`Choreographer#doFrame` waits in `postAndWait` for the previous frame (UI 21 to 37 ms, of which 15 to 32 ms waiting),
the render thread takes 33 to 38 ms against 15 to 17 ms for Night's pop, and in About's case it spends 17 to 19 ms in
the first op's `onPrepare` (AtlasTextOp or CircularRRectOp: glyphs and software path masks of the revealed Settings
list prepared again) plus about 80 texture uploads per frame. The composition and measure of the gesture stay at zero
(`SettingsGestureCostTest`). Rejected: snapping page translations to whole pixels (no change in the same trace). The
cost repeats on every About pop that follows a scroll of the list, not only the first. [HYPOTHESIS: the About and
Sensitivity pages' text evicts the list's glyphs and masks from Skia's atlases; a fix would keep the list's draws
cheaper (fewer path-drawn shapes) rather than warm them.]

### Round 10 (2026-11-29): the glass of a moving page

Measured on the owner's phone (0.1.4, 120 Hz, `dumpsys gfxinfo framestats`, last 120 frames of 5 back gestures): from
Sensitivity and About the gesture's frames take 8.6 to 8.7 ms at the median with 68 to 69 of 120 over the 8.3 ms
budget, against 5.9 ms and 19 of 120 from a Night page; GPU 4 against 2 ms at the median, issue-draw-commands 4 to 6
against 1 to 4 ms, the UI thread 1 to 1.5 ms in both. So the cost is in the render thread and the GPU, not in
composition or layout (which `SettingsGestureCostTest` already holds at zero).

**Diagnosis.** A test (`GestureDrawCostTest`, Robolectric native graphics) records the window into a hardware
`RenderNode` after every frame, so only invalidated layers record their content again, and counts the recordings of
the page sources and of the shell glass (`Modifier.countDraw`, inert without a test sink). In every back gesture
(Settings Sensitivity and About, Night from Home and from History, light and dark) the pages themselves record nothing
(they only change layer properties), but the glass bar of the moving page below records its Haze blur again in every
move frame (one recording per frame, two on About in the dark theme): Haze follows the position of its effect and its
source on screen, and a page that moves as a whole changes both. Each recording renders the blur again on the GPU and
replays the page content under the bar into it. The Compose-level count is the same for Settings and Night; what makes
Settings dearer on the phone is not visible here. [HYPOTHESIS: the blur replays the Settings list (many text rows and
rounded cards under the bar) at the blur's input scale in every frame, which is the glyph and path-mask preparation and
the about 80 texture uploads per frame that round 9 traced in the Settings gesture (AtlasTextOp, CircularRRectOp
`onPrepare`); Home under a Night page has less of that under its bar.]

**Fix (framework).** Every layer of a stack host gets an `NbLayerMotion` (`LocalNbLayerMotion`, nested: a layer moves
when its own host or a host around it moves it; derived state, so a draw that reads it is invalidated only when it
flips, not with every frame of p). `Modifier.nbFrozenWhileMoving` (ui/interaction) draws its element directly at rest
and, while the layer moves, into a `GraphicsLayer` recorded once in the motion's first frame, which every later frame
of the motion draws as it is: the Haze node is not drawn again, so nothing it holds is recorded again. The page moves
as one piece, so that recording is exactly what each later frame would draw (the ColorOS look of the gesture is
unchanged); a size change or a change of the surface's style (the top bar's strength) records it again. The shell
surfaces (`shellSurface`: bar, rail, top bar, sheet, dialog) wrap their blur in it. At rest nothing is added, so the
screenshots at rest are unchanged. Only stack hosts freeze: in a section change the bar and the rail stay fixed while
the sections slide under them (`nbFixedInSection`), so their backdrop really changes in every frame and is blurred
live. Known trade-off: the bar's press glow on a page that is still settling (after the
release of a pop) shows once the page is at rest. Test: `GestureDrawCostTest` asserts that from the second move frame
on no glass surface records (fails without the fix: `draw:glass-Bar=1` in every frame of all four gestures).
[HYPOTHESIS until measured on the phone: the Settings gesture's frames drop to the Night gesture's cost or below.]

### Round 11 (2026-11-30): the freeze is reverted; Haze's Performance mode instead

Measured on the owner's phone (0.1.5-beta.1, 5 back gestures from Sensitivity, last 120 frames): the median frame
fell from 8.7 to 7.2 ms and the frames over budget from 68 to 20 of 120, but the worst frame rose from 13.4 to 19.5 ms
(its issue-draw-commands 12.4 ms: the frozen layer recorded in the motion's first frame), and the owner felt every
motion as jerky: each push, pop and back gesture started with a hitch. An average win does not pay for a visible hitch
at the start of the motion.

**Decision.** `Modifier.nbFrozenWhileMoving` and `LocalNbLayerMotion` are removed; the shell glass blurs live again in
every frame of a motion, as in 0.1.4. Recording the frozen layer ahead at rest was considered and rejected (owner: keep
to the guidelines; a custom layer-recording mechanism is the complexity that broke it). The cost of the live blur is
cut with the glass library's own documented knob instead: `shellSurface` passes
`performanceMode = HazePerformanceMode.Performance` to `hazeBlur` (Haze 2.1 performance guide, "If frames are slow",
step 3; Android's RenderEffect guidance likewise blurs a downscaled input). Haze resolves it to an input scale of 0.5
(`sqrt(0.25 + 0.75 * qualityFraction)`, Performance = 0) instead of the default Balanced ~0.79, so the blur processes
about 40 % of the pixels it did. The shell radii are 12 to 40 dp, far wider than the half-resolution sampling step, so
the look at rest is visually equivalent. Checked against the CI screenshot matrix of 0.1.4's pixels (run 46316172740):
279 of 1675 images differ, all of them glass variants (no solid image changed), only inside the glass surfaces; on the
app's screens the largest channel difference is 1 to 2 of 255 in the bar, up to 21 of 255 in a few strips about 40 px
high; on the stripe stress catalog (`shell-flip-cover-square`) 17 of 255, and a side-by-side crop of its top bar shows
no visible difference. The six README images with glass (`docs/screenshots/{home,history,settings}-{light,dark}.png`)
are taken from the new matrix. The progressive top bar already used the gradient-mask path below full resolution, so
its look does not change in kind.

**Test.** `GestureDrawCostTest` now holds the worst-frame criterion: in five back gestures (Settings Sensitivity and
About, light and dark; Night from Home and History) no frame, the gesture's first frames included, records more glass
blurs than the median frame. On 0.1.5-beta.1 all five fail: the gesture's first frame records every glass surface into
the frozen layer (`draw:glass-Bar=1, draw:glass-TopBar=1` on About dark) and every later frame records none (median 0).
The first frame also records the page below once (`page-source`, `page-content`) as it is drawn again after being
parked; that is the same in 0.1.4 and is not counted. [HYPOTHESIS until measured on the phone: the worst frame is back at 0.1.4's or below
and the median below 0.1.4's.]

### Enforcement

- Navigation: `NavMachineTest` (reducer properties over random event sequences), `NavFramesTest` (frames of the open
  items of round 4), `NavRound6Test`, `NavRound7Test`, `NavRound8Test`, `SettingsGestureCostTest`, `PageSeedTest` and
  `UnfoldDuringPushTest`; the boundary forbids the controller's `navigate` and `popBackStack`, `composable<`,
  NavHost and its transition parameters outside the framework, so every navigation is an event of a machine.
- `tools/check-interaction.sh` (pre-commit hook and the CI checks job) and `InteractionBoundaryTest` (`./gradlew
  test`) read one list of forbidden APIs (`tools/interaction-forbidden.txt`) and one allowlist
  (`tools/interaction-allowlist.txt`, empty; it may only shrink). They also forbid spring or tween literals outside
  `Physics.kt` and imports of screen packages inside the framework.
- `NbPhysicsTest` (I1, I2, I3, R1, I12), `InteractionCatalogTest` (I1, I7, I8 on the real app: every trigger of the
  inventory's table 2 that changes what is shown runs its kind with >= 3 frames on the one spring object and
  settles; bar / "See all" / Ctrl+2 and round Back / Esc / 3-button Back draw identical p sequences),
  `InteractionSweepPhoneTest` / `FoldClosedTest` / `FoldOpenTest` (every registered screen, container and pressable
  at 412, 380 and 749 dp in two panes: fling occurrence, equal fling distance within 1 px, no bump, flings after a
  bounce and from a pressable, a swipe is never a click, and every trigger of one kind draws the identical p curve on
  the Nav spring), `PredictiveBackTest` (every level under the finger, also with a shaped progress; cancel, commit,
  release velocity continuity, the page below composed ahead, R1 during a push, R6, reduced motion),
  `FrameworkHostsTest` (section bar, swap back scope, one press model, tap slop, the pointer-stop rule, the key
  decoder), `OverscrollFlingTest` (no bump, exact throw).

## Consequences

- (a) is fixed by construction: the gesture and the commit are one motion on one spring, a gesture during a push
  reverses it, and nothing outlives its spring. (b, c) every section change, from any trigger, and every page change
  run the same kind on the same spring object. (d) the fling can no longer be dropped and the same flick scrolls the
  same on every screen; every press follows the same rules (tap timeout, cancel on scroll).
- The page underneath the top of a stack and every visited section are composed, placed and drawn ahead in an
  invisible layer (round 3): no focus can enter them, they have no semantics and take no input; the page's navigation
  entry stays in its lifecycle state (CREATED), so its flows keep the last values they collected while it was shown.
  They are laid out when their content changes, a cost paid while they are hidden instead of in a gesture's frame.
- A pushed page enters at once (N4, round 5) and shows what it has; R8's wait is gone for pages (round 6, L3: this
  line used to say it enters up to 300 ms later). Since round 8 (T3) it opens with the state its screen last built or
  its loading skeleton in the final chrome, never empty.
- Night and month pagers step on a release decided by the fling projection and start with the swipe's velocity; the
  neighbouring page is not dragged under the finger (the view models have no neighbour content) [not changed].
- Item placement animations of the History list, the shared-bounds morphs and pane resize animations do not exist;
  their tokens are gone.
- A detekt type-resolved rule and a public API snapshot of the package are not set up; the source scan is
  regex-based (fully qualified names or type aliases could slip past it) [open].
- On-device confirmation of (a) to (d) needs the owner's phone (ask first).
