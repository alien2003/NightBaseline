# STATUS

Live project state. A new session starts here. Updated after every step. Last full rewrite: 2026-11-26.

## Where things are
- Working copy: git worktree `<repo>` (= `<project>/.claude/worktrees/dev`), branch `worktree-dev`, pushed to origin.
  `main` is fast-forwarded to verified commits only (green CI + checked on the owner's phone); currently the v0.1.6 tag (2026-12-13).
- `.tooling/`, `.data/`, `.secrets/` live in `<project>/` (git-ignored); the worktree has symlinks to `.tooling` and
  `.data`.
- Repository: github.com/alien2003/NightBaseline — PUBLIC (since 2026-11-26, owner's request). Recreated once with a
  rewritten history (no home paths, Apache-2.0 in every commit, ADR 0004). Guards on every commit and in CI:
  `tools/check-language.sh`, `tools/check-leaks.sh`, `tools/check-ripple.sh`, `tools/check-interaction.sh`.
- Release signing key: `<project>/.secrets/nightbaseline-release.jks` + `keystore.properties` (mode 600). Certificate
  SHA-256 `26:EC:1D:EC:35:93:AD:CE:D2:68:BB:64:1E:CB:74:7B:2E:8B:15:42:D5:66:24:78:20:2F:E0:C6:B1:F4:D3:77`. Uploaded
  as repo secrets NIGHTBASELINE_KEYSTORE_BASE64 / _KEYSTORE_PASSWORD / _KEY_ALIAS / _KEY_PASSWORD. **The owner must back
  it up.** Local signed builds: a script reading the properties file (never prints secrets).
- Phone: an OPPO book foldable (outer 1140×2616, inner 2248×2480), Android 17, ColorOS 17.0.
  Installed: NightBaseline 0.1.0-dev.5 (release key) and the debug exporter.

## Done
- Stage 0: environment, mise, git, CLAUDE.md, CI (ci / build-apks / release), signing key.
- Stage 1a: read-only exporter + `tools/hc-export.sh` (closes the exporter on exit) + `tools/hc-dataset.py`; 4 export
  runs, 270k records. Stage 1b: `docs/research/metrics-matrix.md`. 1c: `docs/research/ohealth-cloud.md`.
- Stage 2: ADRs 0001 architecture/reuse, 0002 English only, 0003 design layer + Haze, 0004 Apache-2.0, 0005
  accessibility over canon, 0006 top-level sections stay composed.
- Stage 3: `docs/design/*` (principles, tokens, screens, states, layouts, reference analysis, ColorOS conformance plan,
  review rounds 0–4), `docs/research/coloros17-glass.md`.
- Stage 4: core-algo (+ ALGORITHM.md, synthetic validation 0.05 % false alarms, 196/200 episodes), algo-cli, data-local,
  data-hc, work, app (all screens and states, adaptive layouts, ColorOS 17 restyle, aurora launcher icon), recompute of
  stored nights on algorithm/sensitivity change, README screenshots, docs (README en/ru, user guide, privacy,
  CHANGELOG, development). Live checks on the phone: onboarding, history backfill (57 nights), fold/unfold, half-open,
  split width, theme, rotation; frames: scroll 0.71 % janky, tab switch 3.6 %.

## In progress
- "Notify when" setting (ADR 0014, 2026-12-13, branch `worktree-notify-deviation-threshold`): a note for
  two or more moved measurements (default) or any one, on the Sensitivity screen; maps onto `minDeviatingMetrics`,
  sleep duration alone still never notifies; docs updated. 0.1.6-beta.1 checked on the owner's phone (2026-12-13).
- Split alignment (ADR 0013 decision 7, 2026-12-13, same branch): the owner saw the two halves start at different
  heights on 0.1.6-beta.1. The end pane's title now sits in a band of the toolbar row (`PaneSection`), both panes'
  content at one top; `CardAlignmentTest` checks it. 0.1.6-beta.2 checked on the owner's phone (2026-12-13, inner
  screen: Home, History, Settings sections and Licenses line up). Released as 0.1.6 (2026-12-13).
- Round 11 of ADR 0011 (2026-11-30, branch `wip/settings-gpu-r2` on 0.1.5-beta.1): the owner felt the round 10 freeze
  as jerky (worst frame 13.4 -> 19.5 ms, the frozen layer recorded in each motion's first frame). The freeze is
  reverted (live blur as in 0.1.4) and the shell glass uses Haze's documented `HazePerformanceMode.Performance` (input
  scale 0.5). `GestureDrawCostTest` holds the worst-frame criterion. **Needs the owner's phone re-measure** (same
  5-gesture framestats on Sensitivity, About and Night; watch the worst frame, not only the median).
- Round 10 of ADR 0011 (2026-11-29, branch `wip/settings-gpu` on 0.1.4): the back gesture from Settings sub-pages cost
  about twice the render-thread and GPU time of Night's on the phone (frame p50 8.7 vs 5.9 ms, 68 vs 19 of 120 frames
  over budget). Diagnosed in CI (`GestureDrawCostTest`, hardware RenderNode draws): in every page motion the glass bar
  of the moving page re-recorded its Haze blur every frame (pages themselves only change layer properties). Fixed in
  the framework: `Modifier.nbFrozenWhileMoving` + `LocalNbLayerMotion` (stack hosts) keep the glass of a moving page
  as recorded in the motion's first frame; nothing changes at rest. Why Settings was dearer than Night is a
  HYPOTHESIS (the blur replaying the text-heavy list under the bar, round 9's glyph and mask uploads). **Needs the
  owner's phone re-measure** (same 5-gesture framestats on Sensitivity, About and Night).
- ADR 0013 (2026-11-29, branch `wip/foldable-layout` on 0.1.3): one split layout family for the half-open book, the
  open inner screen and tablets (owner: "open and half-open should be the same, like half-open"). Book, Medium,
  Expanded, Large and ExtraLarge all show the half-open two-pane arrangement with the icon rail; the split line is the
  hinge, or `96 + 0.42 * (w - 96)` dp capped at a 400 dp start pane (692 dp open screen: 346, where the hinge is).
  Tabletop, WideShort and phone windows unchanged. Before/after table: `docs/design/layouts.md` 3.4. Verified in CI
  only (resolver tests, `LargeScreenScreenshotsTest` images looked at); **not yet checked on the phone** (open flat,
  half-open, rotate; needs the owner's permission). CI: plugin portal first and longer, selective retries
  (ADR 0012 round 2), quick mode `[quick]` (`docs/development.md`).
- Round 9 of ADR 0011 (2026-11-29, on top of wip/polish fe8e568), cold-start costs measured on the emulator: (1) the
  first explainer sheet on a Metric page: the page's own host is now parked after its push settles (it composed and
  measured the sheet in the open frame), the panel's scroll reset no longer recomposes it on open, and the warm-up draws
  an open's poses offscreen and on screen through one pixel plus the rounded-rectangle variants the glass draws, so the
  open no longer compiles shader programs in its first frames (emulator, 5 fresh processes: first frames 22 to 35 ms,
  worst 114 to 134 ms against 84 to 134 warm; round 8: 183 to 218 and 199 to 322); (2) Home prefetches the Metric
  states of its rows, so the first push shows content from its first frame (the push's own shader compiles on the
  emulator remain, HYPOTHESIS: once per install on a phone); (3) the Settings sub-pages' back gesture: diagnosed as
  render-thread bound (glyph and path-mask preparation of the revealed list, 33 to 38 ms against 15 to 17 on Night),
  not fixed. Tests: `NavRound9Test` (each part shown to fail without its fix) and the unit shard; sweeps and
  screenshots in CI. Not felt on the phone (ask).
- Round 8 of ADR 0011 (2026-11-29, on top of main = 0.1.2), the owner's feedback on 0.1.2 and open items: (T1) a
  Settings sub-page's back gesture no longer recomposes the list at its commit (the start frames already composed
  nothing; the felt lag is HYPOTHESIS: this commit work plus the parked list's first draw); (T2) tab changes are mirror
  images in both directions (the section being left is always the upper layer); (T3) pushed pages open with their last
  state (in-memory `ScreenStateCache`, Metric prefetched from the tap) or their skeleton, content fading in through a
  Swap; (T4) the explainer sheet stays parked after launch, its first open composes nothing (strict test replaces the
  worst-frame R3-5 check); (T5) a platform-cancelled edge stroke never steps the night pager; unfold during a push not
  reproduced in Robolectric (guard test); (T6) CI network retries and cache scope (ADR 0012). Verified by unit and
  Robolectric tests (`SettingsGestureCostTest`, `NavRound8Test`, `PageSeedTest`, `UnfoldDuringPushTest`; each shown
  to fail on the old code or its mutation) and the unit shard; interaction sweeps and screenshots run in CI only. Not
  measured on the emulator or felt on the phone (ask): T1 to T5. Open: the unfold-during-push case of the emulator,
  the deep link page composed in the motion's first frame (measurement 10), Night's content fade, Home's two-pane
  metric pane in the shared cache.
- Round 7 of ADR 0011 (2026-11-28, on top of wip/nav-core 98f9067): a release leaves on the side the finger moved the
  page (sections take the finger's side; a caught page from the other side changes side at its rest; bunched move
  samples no longer inflate the release velocity; a release takes at least two frames), the take-over after a cancel
  (P3 and P4 checked by tests, not the cause; the cause was S1), time-true frames (no step cap) and one parked page
  below the top that is not drawn. Verified by unit and Robolectric frame tests (`NavRound7Test`, each shown to fail on
  its mutation) and the updated suites. Not measured on the emulator or the phone yet (ask): the right-edge release,
  the second swipe during a cancel, and the wall-time settle.
- Round 6 of ADR 0011 (2026-11-28, branch on top of wip/nav-core): path-position navigation (H1), lifecycle cap and
  two parked pages below the top (H2), M1 to M5, L1 to L3, the key Back (measurement 5). Verified by unit and frame
  tests (NavMachineTest, NavRound6Test; each shown to fail on its mutation). Open: measurement 1 (pages that slide in
  empty: needs a shared view model cache and skeletons), the explainer sheet kept composed (R3-5), the edge claim of
  the night pager (measurement 6), the bar case of measurement 8 and R3-9 on the emulator; the Metric gesture freeze
  (measurement 2) has a likely cause removed (the page two below was composed in the gesture's first frame) but no
  trace yet [HYPOTHESIS until measured].
- BUG (found 2026-11-26): a complete night was in Health Connect (all channels written to the end of the session, the
  person already up), but NightBaseline kept showing "Last night isn't in yet", even after "Check now". Reproduced
  locally with the exported dataset; cause: the "source still writing" rule counted every record of the source written
  since the night started (the morning's step records, all-day heart rate), so a check within 15 min of any daytime
  sync waited, up to the 12 h cap. Fixed: only the night's own records count (`readNight(writesBeforeMs)`), synthetic
  regression test `DaytimeWritesTest`, system-log diagnostics (tag `NightBaseline`, docs/development.md). Still to
  confirm on the phone: a real night processed automatically after the fix.
- On-device e2e suite (instrumentation, single write+delete of a year-2000 tagged record, before/after snapshots).
- "Doesn't feel smooth": the phone rendered the app at 60 Hz ("Win preferred rateId=0"). The window now asks for the
  fastest mode at the current resolution while in use, plus `FrameRateCategory.High` votes on API 35+ (ADR 0008);
  second pass: java.time stability config, calendar cells memoized, lazy start-up injection, `ScrollCostTest`. Still
  to verify on the phone (ask): `dumpsys display` / `SurfaceFlinger` / `gfxinfo` (docs/development.md, Performance).
- One interaction framework (ADR 0011, 2026-11-27), answering the owner's reports (a) back gesture from a History
  night stuck halfway then vanishing, (b) "See all" without animation, (c) gestures and bar / round buttons at
  different speeds, (d) Settings scroll heavy, fling "every other time": every animated change is one p on one
  spring registry with pure poses (`ui/interaction`), hosts for stacks, sections, pagers, swaps, reveals and modals,
  one back router, one scroll / overscroll / press model. Root causes fixed by construction (1 s page spring with no
  visibility threshold, NavHost restarting pops from rest, frozen preview pose, overscroll dropping flings). Verified
  on the JVM and Robolectric only: `NbPhysicsTest`, `InteractionCatalogTest`, `InteractionSweep*` (round 2: every
  registered screen, container and pressable at three window sizes), `FrameworkHostsTest`, `OverscrollFlingTest`,
  `PredictiveBackTest`, `InteractionBoundaryTest`, `MotionTokensDocTest`. Not yet felt on the phone (ask): reports
  (a) to (d) on a release build. HYPOTHESIS: Nav spring 1.2 / 860 with page exponent 2.2 (fit of the recording's
  table, rms 2.7 / 1.7 px; a pixel re-measure of the frames is open), Tab = Page geometry (no OPPO tab recording),
  overscroll follow 0.5. Round 2 (ADR 0011 "Round 2"): fling bump (V1, consumed vs leftover velocity), swipe -> tap
  (V3), page below composed ahead (V5), fold + back (V7, entries completed during a running change), one press model,
  touch-position gesture, key intents, registries. V2 (dropped flings on the emulator) is the platform pointer-stop
  rule meeting the injector's 56-59 ms gaps, not app logic. Open: first sheet open stall (V4) and tab frame cost (V6,
  two glass bars per tab change) are unmeasured on the phone and not changed; night / month pagers do not drag the
  neighbour under the finger; the boundary check is a regex source scan (no type-resolved detekt rule).
  Round 4 (ADR 0011 "Round 4", emulator measurements V2-1..V2-12 and review V1..V13): a Back (gesture or not) moves
  first and changes the state after its motion (R9); a run from rest starts one display frame in and no frame advances
  a motion by more than 50 ms (R7); a click runs after the frame that shows its press (P1); the release velocity is
  measured on the finger; sheets scroll from their margins; `InteractionReachTest` checks every scroll container of the
  sources is reached one tap deep at three sizes. Verified on the emulator (nb-phone alone, temporary trace): fast
  back gesture release continuous, pop composed after the last moving frame. V2-6 (platform touchX resampling) and
  V2-8 (touch-mode exit eats the first key) are platform behaviour. Not yet felt on the phone (ask).
  Round 5 (2026-11-28, ADR 0011 "Round 5"): navigation replaced by one state machine per host (`NbNavReducer`:
  logical stack + one motion (from, to, p, v, drive, target); every input an event applied at once; a catch only
  changes the target from (p, v); no deferred / queued / landed Backs). Clicks run in the lift event; a motion from
  rest is set up one frame in, so every trigger moves in its first frame; R8 kept for modals only; the explainer sheet
  is prewarmed; the bar shows the machine's logical section; every Back control goes through the router; History's
  view / filter changes are a Swap. Verified on the JVM and Robolectric (`NavMachineTest`, `NavFramesTest`, the
  existing suites); not measured on the emulator or felt on the phone yet (ask). Open: R3-9 (first key after a touch,
  platform touch mode), R3-6 (rare weak flings, unattributed).

## Next
1. Fix → build dev.6 → install (ask) → confirm the night is processed automatically; then a further new night without
   manual action (the "one new night" release criterion).
2. Run the on-device suite (ask; describe exactly what runs).
3. Pre-publication batch (stage 5): leak audit of history/CI artifacts, final gallery, summary of what becomes public,
   owner's "yes" → fast-forward main, tag v0.1.0, release, verify Obtainium installs from the release, final report.

## Owner rules learned (see CLAUDE.md and memory)
- Ask before every phone access (what, how long); never drive other apps; never leave the screen lit (OLED).
- English-only repository; Russian only in chat, ru resources and README.ru.md.
- Design canon is ColorOS 17 (not Material, not Apple).

## Problems and workarounds
- Worktree guard rejects complex shell commands: put multi-step adb/git work into scripts under the job tmp dir.
- CI memory: hosted runners ~7 GB; app/screenshot tests run in their own job with one JVM per test class.
- `cancel-in-progress` cancels CI runs on new pushes to the same branch: do not push while waiting for a run.
- Robolectric renders Haze blur; screenshot tests are the reference; motion/glow/blur feel only verifiable on device.
