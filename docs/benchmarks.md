<!--
     SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
     SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Benchmarks

Numbers from `:benchmarks` (release build, not debuggable) on a phone, against the budgets in the
1.0 roadmap. Each line is p50 / p99 over the run, after a two-second warm-up, with bytes allocated per
operation.

## How to run

```sh
adb push <Veya-model export>/. /data/local/tmp/veya-model/   # model benchmarks only; skipped without it
./gradlew :benchmarks:assembleReleaseAndroidTest
adb install -r -t benchmarks/build/outputs/apk/androidTest/release/benchmarks-release-androidTest.apk
adb shell am instrument -w -r org.prauga.assistant.benchmarks.test/androidx.test.runner.AndroidJUnitRunner \
  | grep latency=
adb uninstall org.prauga.assistant.benchmarks.test
adb shell rm -rf /data/local/tmp/veya-model
```

## 2026-12-11 — Pixel 10a, Android 17 (CP3A.261005.005), model phase 2.4

| Benchmark | p50 | p99 | bytes/op | Budget (p99) | Status |
| --- | ---: | ---: | ---: | ---: | --- |
| `intent.matched` (rules) | 62 µs | 110 µs | 4 885 | 500 µs | within |
| `intent.matchedWithEntity` | 74 µs | 134 µs | 5 804 | 500 µs | within |
| `intent.unmatched` | 87 µs | 136 µs | 5 195 | 500 µs | within |
| `intent.command` (full lexicon) | 104 µs | 168 µs | 6 938 | 500 µs | within |
| `intent.event` (full lexicon) | 122 µs | 185 µs | 8 033 | 500 µs | within |
| `intent.unmatchedAllCommands` | 123 µs | 182 µs | 5 994 | 500 µs | within |
| `model.request.t1` (request → action) | 2.51 ms | 2.59 ms | 835 | 3 ms | within, 14 % headroom |
| `model.request.t2` | 2.51 ms | 2.58 ms | 835 | 3 ms | within |
| `model.abstain.t1` | 2.49 ms | 2.56 ms | 589 | 3 ms | within |
| `model.tokenize` | 1.4 µs | 1.4 µs | 0 | — | |
| `model.card` (per new action card, cached after) | 4.9 ms | 5.0 ms | 655 | — | |
| `context.cached5x200` | 134 µs | 175 µs | 0 | — | |
| `context.uncached5x200` | 178 µs | 232 µs | 16 652 | — | |
| `parse.time` | 7.8 µs | 18.9 µs | 1 046 | — | |
| `parse.duration` | 17 µs | 46 µs | 2 180 | — | |
| `summary.extract` | 52 µs | 85 µs | 13 579 | — | |
| `lexicon.load` | 1.7 ms | 2.3 ms | 783 032 | — | |
| `engine.build` | 8.9 ms | 27.5 ms | 2 105 487 | — | |
| `capabilities.fullScan` (all installed apps) | 41.6 ms | 53.8 ms | 397 967 | — | off the request path |

A second run on the same day, with the phone at thermal status 2 (moderate throttling), came out
about 2.8 times slower across every line, the tokenizer included (1.4 µs → 3.9 µs), with the same
bytes per operation: rules p99 297–518 µs, model request p99 7.4 ms. Run cool, on a phone nobody is
using, and check `adb shell dumpsys thermalservice` reads status 0 before trusting a run.

Not measured here: command → app on screen (≤ 150 ms) and cold start → typing (≤ 400 ms) need a
macrobenchmark; the roadmap's reference phone is a Pixel 7, so these Pixel 10a numbers are not the
published ones.
