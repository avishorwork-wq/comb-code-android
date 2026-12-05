# Comb Code Android: handoff (Dec 4 2026, 18:05 IST)

Repo avishorwork-wq/comb-code-android. Local clone ~/android/app (workspace box). PAT file: /home/sandbox/.vault/github-pat-quotes-hub-deploys-avishorwork-wq-f96854/password (no `workflow` scope: cannot push workflow YAML; scripts are fine). Use `curl -m 30` for API calls. Cancel in-flight runs on a branch before pushing to it.

## Standing rules from Avi (via main)
- Nothing handed to Avi until the full app is ready. No Play Console entries (Comb or widget) until his go. Play content rating must be done BEFORE any track upload (Family Link blocks Unrated). No browser emulator services.
- Report only verified facts, label emulator vs real. S24+ and real camera are untested.
- Exposure/focus start fresh each scan; no learned cache. Remote tuning.json = limits only. Adaptation never adds latency to a good read. No parallel decode pool.
- ONE widget only (tap, heads-up reply notification, type, cell-shuffle morph). No other widgets/notifications.
- Hidden WebView is allowed only as invisible compute engine; disclose in release notes.

## Branches
- theme: main line. Gate + watchdog + adaptation + warm spare engine + widget merged (merge 43db8ea) + flat-frame skip (4440e67). CI flags in repo root: none now (default = full parity A and B).
- spare, widget: merged into theme, can be left.
- feat: CodeLike feature probe (FEAT lines). Probe only.
- notes: this file.
- cell-widget-demo (separate repo) main: final widget demo.

## ci-parity.sh flag order
widget.flag (ci-widget.sh), then trackonly.flag (TuneTest, TrackTest, AnimTest), longread.flag, shots.flag (ci-shots.sh), feat.flag / bonly.flag (class selection), default = ParityTest (A: decode only) + ParityTest#scenesProd (B: flat skip, gate, decode with 6 s watchdog) + SmokeTest. Commit message needs [parity]. Artifact: parity-results (parity.log).

## Key verified numbers (emulator, 2 CPUs, synthetic, not a phone)
- 772 scenes, 738 expected reads. Decode-only reads vary by runner: 656, 663, 714, 718. 0 wrong in all. B at 1.5 s cap: 642 (lost 79: 37 slow-valid, 35 cascade after restart, 7 other). B at 4.5 s: 713 (12 lost, all cut at 4.5 s). Cap now 6 s.
- Locator gate returns no box on 716/772 scenes (including 671 of 718 readable), so it only rejects clean junk. Null gate => blind decode (once per 1.5 s).
- Flat frames: luminance-detail rule lum<0.001 (CodeLike.flat); least detailed readable scene 0.0024. Blank/dark/rainbow are 0.000.
- Reader on no-code frames: 6-10 s. Hard restart cancel: engine back in 1.1-1.2 s, spare ready at once.
- Widget in Comb: verified on emulator (pin, tap, notification, type, morph 1.1 s, notification gone); sizes 98-100% fill at 8 sizes x 4 densities. Not verified: S24+ launcher, drag-resize in Comb.

## Latest diagnostics (Dec 4 20:00 IST, run 47381066189, theme b3bf15a, slow runner)
One job, four passes over the same 772 scenes: A decode-only 670 reads; A2 (same again) 672; N (no gate, 6 s cap+restart) 676; B (flat skip + gate + 6 s cap) 664. 0 wrong in all. Flips vs A: A2 lost 4 gained 6 (pure run-to-run variance); N lost 10 gained 16; B lost 16 gained 10. So reader variance alone is about +-5 reads; the cap/restart path can even gain reads (fresh engine) on a slow runner; B is 12 below N, which is the only difference of the gate call + flat check. Inconclusive about a small gate effect (PrismRoi.bbox called in the same engine before decode). Next: run B vs N on a quieter pairing, or call the gate in the spare engine only / skip the gate when the spare is warm, and compare. Join script: parse PARITY/PARITYB/PARITYN/PARITYC lines in parity-results/parity.log by scene name (strip backslashes). Earlier same-run results: cap 6 s run 47368545398: A 725, B 726; flat-skip run 47371731526: A 718, B 716.
CI note: default ci-parity.sh run now executes ALL ParityTest methods (A, B, NoGate, A2) = ~60 min on the runner. Use ParityTest#scenes only for a quick A.

## Open items
1. Reader early-out (authorised by main, overnight, own branch). Reader = assets/engine.html, AsyncPrismReader.read, a chain of ~27 variants (chain0 list). Idea: per-variant instrumentation of whether the locator ever finds a candidate; abort when none after N variants. Ship ONLY if: decode-only 772 loses zero reads vs unmodified reader on the same runner (run A of both in one job), 0 wrong, golden 738/0 bit-exact.
2. Merged-tree full parity and shots (light and dark) once A/B is clean. Restore shots.flag for ci-shots.sh.
3. Create screenshots at 1000/3000 chars. Status bar icon flip and keyboard animation unverified. "Too long for one code" centering not visually confirmed.
4. Release checklist: Play content rating before upload; release notes disclose the hidden engine; no Play entry until Avi's go; S24+ test only on his go.
5. Owed to main: results of the cap-6 A/B run and flat-skip run (wakes 18:22 and 18:45).


## Update Dec 4 22:20 IST (successor)
Gate diagnostic DONE (run 47406140718, theme 20ceed4, emulator, interleaved, same 772): N (no gate) 719 and 722; B (flat skip + gate + 6 s cap) 725 and 718; 0 wrong in all four. So gate cost is not shown: B vs N is within the +-5 variance floor. Gate stays. To rerun: touch gate.flag (runs NoGate, Prod, NoGate2, Prod2).
Next: shots run (shots.flag), then reader early-out branch.

## Update Dec 4 23:55 IST (successor)
Shots verified (emulator): run 47417784883 (theme) light-mode Create, result card, scan, launcher icon OK, 0 crashes. Long Create at 1000 and 3000 chars verified in run 47430725257 (longshots; field_len equals typed; code preview renders; scrolled view OK). longonly.flag runs only LongTest. Dark mode merged-tree shots NOT yet seen. Next: reader early-out on its own branch.

## Update Dec 5 01:00 IST (successor): reader early-out finding
Probe run 47439050723 (branch earlyout, emulator, decode-only, all 772, per-scene trace of locator bbox and each PrismBoundedWorker.read attempt): 676 reads, 0 wrong, 96 unread (62 expected-read, 34 not). Locator bbox found in only 46 of 676 read scenes and 15 of 96 failed scenes, so "no candidate" cannot separate them. Failure-message classes (no verified read within one second, fast budget reached, nonlinear geometry, ...) occur in both read and failed scenes at similar mix. Reads take up to 5.9 s (84 over 1 s, 38 over 2 s, 13 over 4 s); failures all end at about 6.0 s. So no rule on locator, attempt count, error class or elapsed time below ~5.9 s loses zero reads. Conclusion: early-out inside the reader is NOT safe with these signals; not shipped. Production keeps flat-frame skip plus 6 s cap. A future route would need a trained no-code classifier tested on all 772 with zero false rejects, or reader-internal progress signals beyond this probe. Branch earlyout holds the probe (trace script in engine.html, ParityTest#scenesTrace, trace.flag).

## Update Dec 5 02:25 IST (successor): speed reorder finding
Traces (branch earlyout, runs 47449914353 and 47451892558, emulator): 568 of ~734 reads win on the plain first read; each non-plain read pays the first direct attempt (~450-490 ms) and then wasted variant attempts (median 490 ms each). 84 reads exceed 1 s; 58 scenes use the glare-fast path (gl7, cenon, gln, veil). Glare-path features (p98, clip, texture, mean, dark) overlap fully between gl7 winners and gln/veil/unread scenes (e.g. clip 0.046-0.106 vs 0.043-0.101, texture 0.569-0.691 vs 0.583-0.696), and the winning variant on the same scene changes run to run. No safe reorder rule found; not shipped. The 772 set has no true no-code frames, so a no-code classifier can't be validated without a synthetic negative set (not built). Shipped reader unchanged: flat-frame skip + gate + 6 s cap.

## Update Dec 5 04:00 IST (successor): per-variant budget experiment, NOT shipped
Run 47455708156 (branch budget, emulator, one engine, 4 passes, same 772, decode-only): scale 1.0: 664 reads; scale 0.5: 624; scale 0.7: 630; scale 1.0 repeat: 662. 0 wrong in all. Versus first pass: scale 0.5 lost 54 gained 14; 0.7 lost 37 gained 3; repeat lost 7 gained 5 (noise). Reads over 1 s: 80 / 103 / 83 / 83; median about 50 ms in all; p90 1071 / 1604 / 1264 / 1090 ms. Shorter budgets lose valid reads and do not cut slow reads. Budgets stay as they are. Branch budget holds the test-only __budgetScale hook (inert at 1).
Remaining ideas not tried: skipping the first direct 450 ms attempt when a pre-feature predicts failure (no predictor found so far), reader-internal speedups of the variants themselves (needs bit-exact proof).

## Update Dec 5 05:15 IST (successor): chain reorder experiment, NOT shipped
Profiling (traces): failed attempts cost their budgets (~450-490 ms each, gl7 ~300 ms, veil ~1 s); never-winning variants across both 772 traces: zoom/_zoomcrop, gl3, calmedon. Run 47465076082 (branch reorder2, emulator, one engine, 3 passes same 772, decode-only): baseline 666 reads, reordered (those three moved to chain end) 665, baseline repeat 673; 0 wrong; reads over 1 s 81 / 90 / 85; p90 1116 / 1145 / 1136 ms. Reordered lost 11 gained 10 vs first pass (baseline repeat lost 10 gained 17). No gain beyond run-to-run noise; not shipped. Speed levers tried and negative: early-out, feature reorder, budget scaling, chain reorder. Reads over 1 s stay about 80-90 of ~670 on the emulator.

## Update Dec 5 06:10 IST (successor): worker respawn experiment, NOT shipped
Finding: PrismBoundedWorker.read starts its budget timer before setup(); after a timeout dispose() terminates the worker, so the next attempt starts a new Worker inside its own budget. Branch respawn adds respawn() (start next worker right after a timeout, same worker code) behind window.__respawn (default off). Run 47472247395 (emulator, one engine, 3 passes same 772, decode-only, a faster runner than earlier runs): off 725 reads, on 728, off repeat 729; 0 wrong; reads over 1 s 46 / 59 / 59; p90 834 / 911 / 897 ms. No gain beyond noise; not shipped. Runner speed varies a lot between jobs (decode-only baseline 662-729 reads, p90 834-1116 ms across runs), so absolute read counts and >1 s counts are only comparable inside one job.
Levers tried, all negative: reader early-out, feature reorder, budget scale, chain reorder, worker respawn. Untried: speeding up main-thread preprocessing of specific variants (mlw19 ~384 ms, gln ~481 ms, mlg19 ~234 ms) bit-exactly inside the minified engine.html.

## Dec 5 11:05 IST glNorm fast path (shipped to theme, emulator results, not a real phone)
- engine.html: glNormFast (inlined min/max, per-axis precomputed blur weights, same float order) is the default for variant gln; window.__glFast=false restores the original.
- Byte identity: run 47485539360, original vs fast output equal on 772/772 scenes. gln median 575 ms -> 254 ms (p90 597 -> 265).
- Same-job A/B (run 47488140494): reads 683 off / 683 fast / 667 off repeat, 0 wrong; total ms about 886k -> 838k per pass (-5%), median 93 -> 87.5 ms.
- Golden check on the shipped tree (run 47501070400): 738/738 expected reads, 0 wrong.
- Gain is modest: only chains that reach gln benefit. Next: wienerLine/estMotionAngle (mlw/mlg), llBoost.

## Dec 5 13:20 IST FFT twiddle cache for mlw/mlf (shipped to theme, emulator results, not a real phone)
- engine.html: fft1 uses cached twiddle tables built with the same recurrence (values identical). window.__fftFast=false restores the original (fft1o).
- Byte identity: run 47503311942, original vs fast mlw19 and mlw31 output equal on 772/772 scenes. Median 312 -> 248 ms (mlw19), 305 -> 247 ms (mlw31); these include unchanged crop and angle work.
- Same-job A/B (run 47508563418, off/on/off): reads 665 / 673 / 679, 0 wrong (inside runner noise); total ms 940k / 885k / 867k, so the end-to-end time gain is not distinguishable from runner drift.
- Golden bonly run 47505941842: 665/738 reads, 0 wrong, 107 cut at 6 s (slow runner; same-job A/B above is the valid comparison).
- Shipped because output is provably identical and the variant itself is faster; do not claim an end-to-end speedup from it.

## Dec 5 13:30 IST speed lever assessment
- Time is dominated by chains of failed attempts that each run to a fixed budget (~450-490 ms); making a variant faster only helps when it would succeed or finish before its budget. gln (-5% total) was the largest single preprocessing cost; the FFT cache gave no measurable end-to-end gain. estMotionAngle, saliencyCrop and llBoost are each far smaller, so I stopped here. No further reader changes planned unless Avi or main ask.
- Still true: "every read under 1 s" is not demonstrated for hard scenes (about 80-90 of ~670 valid reads exceed 1 s on the emulator). S24+ and real camera unverified.
