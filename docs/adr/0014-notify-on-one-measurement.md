# ADR 0014: Optional note on one measurement

- Status: accepted
- Date: 2026-12-13

## Context

Since the first release a night sends a note only when two or more measurements moved outside the usual range
(`AlgoParams.minDeviatingMetrics = 2`, ALGORITHM.md section 6). The rule was fixed for every sensitivity preset;
`minDeviatingMetrics` was a parameter of the algorithm (accepted range 1..6) but not a setting. The owner asked for a
choice: keep two, or get a note when any one measurement moves.

Two is the better default and stays the default: one measurement on its own moves often (a late meal, alcohol, a
loose band), so one-measurement notes are noisier. Some people still prefer to hear about every change and look
themselves; the app already shows single changes on Home and in History without a note.

## Decision

- A new setting **"Notify when"** on the Sensitivity screen, a grouped card of two single-choice rows under its own
  section header (the same pattern as Theme and Glass effects in Appearance, `coloros-conformance.md` L8):
  "Two or more measurements move" (default, recommended) and "Any measurement moves".
- Stored as `AppSettings.notifyThreshold` (`NotifyThreshold.TWO` / `ONE`, DataStore key `notify_threshold`; unknown
  or missing values read as `TWO`). `AppSettings.algoParams()` maps it onto `minDeviatingMetrics`, so every consumer
  (daily processing, history backfill, Home, History, Night and Metric detail, the preview line) follows it without
  extra wiring.
- Independent of the sensitivity preset: the preset keeps changing only z. The preset descriptions no longer say
  "Two measurements need to move".
- The algorithm is unchanged. With a threshold of one, sleep duration on its own still never notifies: it counts only
  together with a physiological measurement (ALGORITHM.md section 6), so the "Any measurement" summary says so and the
  quiet state of such a night explains it (`state_some_body_alone`).
- Changing the setting changes the parameter fingerprint, so stored nights are re-evaluated silently, like a
  sensitivity change: no notes for past nights. The preview line ("{k} of your last {n} nights would have sent a
  note", n up to 30) counts with both choices.
- Texts that stated "two or more" as a fact now say "by default" where they are shown regardless of the setting
  (the "What it means" explainer, onboarding); the notification channel description drops the number. The History
  legend and row labels name the quiet state "Moved, no note" when the threshold is one (otherwise both would read
  "1 moved"). Lines that state the rule on screens that know the setting follow it: the "Night results" switch
  summary, the Sensitivity row and two-pane section summary, and the last "What to expect" step while learning.
- The sleep-only explanation is chosen from the night itself (nothing counted, `deviating == 0`) as well as the
  threshold, so a stored evaluation from before a switch never gets a false sentence.

## Consequences

- More notes for people who choose one; the default behaviour and the validation of ALGORITHM.md section 7 (made for
  two) are unchanged. A false-alarm estimate for one is not part of the validation.
- `CLAUDE.md`'s product scope ("tells them when several measurements are outside it") describes the default; the
  owner's request makes one measurement an opt-in, not a new default.
