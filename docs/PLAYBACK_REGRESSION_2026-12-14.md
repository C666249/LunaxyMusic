# Playback resolver investigation
- Stable base: V163 / 1632, `afac3e2346f9de081cc03c3e2e9b78a328f032bf`.
- Baseline Android 16 QA: [49301586197](https://github.com/C666249/LunaxyMusic/actions/runs/49301586197). This branch is debug QA, not a release or update.
- The reported screen is a candidate-resolution failure: obtaining a cover/title and obtaining a playable stream are separate. Captured logs explicitly separate catalog search, source init, resolving a stream, Media3 READY and advancement.
- Check cached exact tracks in each supported tier before external network; do not treat a missing or invalid high-bitrate URL as a decision on another quality. Cooling/excluded/unsupported cells do not consume requestable cells. Report typed reasons; avoid confusing source line numbers or media bitrate with HTTP rate limiting. Failed initialization instances are recovered only when the route is eligible again.
- The specific upstream `lx` script was [retired over a host security concern](https://github.com/pdone/lx-music-source/commit/07dca9589e3734b140ec4ef396ee29dfe63687a2). Disable it in both runtime entry points and refuse old pins; this does not remove the LX protocol support. No new providers or third-party binaries. This change is separate from the exact-match gate, which remains intact.
- Historical lock retained in `tests/playback-chain-lock-v163-original.json`; refresh only verified changed files, keep the player service and matching logic locked, and add the affected song-download routing registry to the lock (APK updater untouched).
- Test: `python3 tests/PlaybackChainLockTest.py`; Android CI compiles debug and checks that synthetic offline WAV and previously verified 128k loopback HTTP WAV reach READY and keep advancing. These two checks do **not** prove external providers; named external probes log their real outcomes separately.

## Isolated QA: cache admission and online coverage

- A READY cache hit now requires a currently registered provider, no route/platform/global cooldown, and a nonfuture timestamp within the existing 10-minute READY window. This is a conservative local bound, not a promise that signed URLs are valid for 10 minutes. No history, audio, credentials, or old cache files are deleted.
- `python3 tests/PlaybackRecoveryTest.py` (JDK 25, production coordinator/hub with controlled LX/HTTP and test preferences): 12/24 on V163, 21/24 at `402bede7`, 24/24 with the new cache fence. Prior failures included a retired provider URL, a rate-limited provider URL and an ancient low-bitrate link ahead of a fresh high-bitrate lookup. The tests cover preferred and alternate paths, including a clock set in the future. These are not device or internet success counts.
- [First candidate run](https://github.com/C666249/LunaxyMusic/actions/runs/49302460807) verified both controls, but **neither** 夏天的风 nor 平凡之路 reached verified online playback before its deadline. Initialization timeouts and HTTP 404/410 were observed, and some responses landed after switching tracks. A successful workflow alone is not music playback.
- The next Android 16 run collects separate traces for the two original tracks plus 孙燕姿 (遇见、天黑黑), 王力宏 (唯一、需要人陪) and 周杰伦 (晴天、稻香). One bounded instrumentation process per track prevents callbacks from another song; stored cooldowns are not cleared. Search uses the existing four catalog adapters and production merge/identity checks. Only an exact selected title/artist/key with positive expected duration, a Media3 playback-ok event, playing state and at least 900 ms of actual progress counts. A catalog match, a successful HTTP probe, or a different version/artist does not. No acoustic fingerprint check, whole-track guarantee or physical handset claim. Review `results/playback-*.log` and the `Online evidence` count independently of CI status.

## QA-only scheduling comparison

- Compare the same eight live probes with [b9915baf](https://github.com/C666249/LunaxyMusic/actions/runs/49303909291). They are observations on separate cloud emulators; network, catalog and provider conditions may differ. Do not attribute a difference in live results solely to code.
- The serialized matrix now prefers an initialized script over a cold default by 32 priority points, never in place of the permission/health checks. This is much smaller than the strong affinity from recent successful playback. A 404/410 advances to the next eligible cell without fetching the same script and URL again. Reducing same-cell retries risks missing transient recoveries. A single 404 is not proof that the other bitrate is unavailable.
- Playback waits at most 3.5 s for script startup and 7 s for a direct or 15 s for an aggregate LX callback, additionally capped to remaining time in the 20 s per-quality scheduling window. It is possible to pass over a slow but usable route. An expired wait is a local deferral, not a persistent provider failure. Unfinished script initialization can complete and be reused. No fresh parallel audio requests, new providers, authentication changes or cancellation of server-side work. Existing HTTP candidate validation, Media3 buffering, search and cross-catalog enrichment are separate. The scheduler window is **not** an end-to-end guarantee. Each QA search has a 24 s observation budget, playback 82 s, and the test process 145 s. Earlier provider-reported failures, 403/429 and their restrictions still apply. Song downloads retain their original waits.
- Same expanded deterministic suite, `python3 tests/PlaybackRecoveryTest.py`: 25/31 at b9915baf, 31/31 on this candidate. New cases cover duplicate expired URLs, script initialization order, preserving strong affinity, direct/aggregate wait policy, and all providers starting cold followed by reuse without failure/cooldown. The fixture simulates engine responses. `python3 tests/PlaybackChainLockTest.py` passes; only four changed routing classes have refreshed entries. The separate Android WebView clock control uses an isolated synthetic delayed script (no network) after all online probes to check cold startup, registration of a new request and rejection of a late result. Inspect `results/clock.log` for its actual result.

## Isolated QA: distinct catalogs and an optional deferred URL refresh

- [Android 16 run 49305886345](https://github.com/C666249/LunaxyMusic/actions/runs/49305886345) at `7164ca8`: same 8 title/artist queries, 8 exact catalog hits, 6 verified (same key/title/artist, Media3 READY, playing, ≥900 ms movement), 0 harness errors. 夏天的风 41.624 s, 平凡之路 10.409 s, 天黑黑 18.292 s, 需要人陪 12.495 s, 晴天 11.563 s, 稻香 6.272 s. 遇见 timed out at 82.054 s (404/410 observed); 唯一 failed at 41.110 s (three 128k 网易 IDs returned 404, leaving 1.726 s for 酷我). PCM and HTTP loopback controls passed. The real WebView deferred the synthetic script and URL at 253 ms and 251 ms and correctly isolated the next request. No physical phone, acoustic fingerprint, or guarantee of future upstream availability is implied.
- Preserve every provider's ranked positions; within a provider, try an eligible ID from each catalog before its second. The production sanitizer still rejects artist, version or duration mismatches. A confirmed aggregate URL 404/410 retains failure telemetry without penalizing unrelated songs' 14-day route scores. Other failure, access and cooldown behavior stays in place.
- On the first eligible quality tier only, defer at most one fresh URL request for an exact ID with confirmed 404/410. Require another ID actually attempted on that provider, any available alternatives first, and no provider access/rate denial, failed-route exclusion, cancellation or cooldown. The original attempt limit and 20 s matrix budget apply, with a 7 s maximum refresh URL wait and a new 2xx check before handoff. No script reset. DNS, transport and Media3 work can take longer than the matrix budget; a late refresh is not accepted as success.
- Expanded local test: `python3 tests/PlaybackRecoveryTest.py`, JDK 25, controlled LX/HTTP/preferences: 37/49 at 7164 with only the deterministic clock seam added, 49/49 on the isolated candidate. Repeated-ID coverage, blocked routes, recovery order, late results, inconclusive probes and non-penalization are included. The two modified production classes and the instrumentation also compiled against API 36 and converted to DEX.
- Measurement caveat: the earlier synthetic 128k HTTP cache check trained a QDY/网易 route before online cases. That affects ordering, not whether the six actual songs reached READY. The updated preflight still obtains the probe count, but resets synthetic learning only on a fresh disposable debug emulator **before** the first online case, preserving cooldowns. No reset occurs between real observations. The fixture now samples the 36-line live diagnostic window during each test, retaining first-seen lines and the final window. Times include resolution, buffering and observed advancement, not catalog search. These network samples are not single-variable A/B tests.


## Isolated QA: authorization and rate-limit status across Media3 and cached playback

- [Android 16 run 49308199754](https://github.com/C666249/LunaxyMusic/actions/runs/49308199754), `8f62f56`: 8 exact catalog matches, 7/8 verified (6 at 320k and 1 at 128k), 0 harness errors. Synthetic preflight learning removed as intended; WebView control 251/253 ms. 夏天的风 54.846 s, 平凡之路 18.009 s, 天黑黑 10.530 s, 唯一 9.348 s, 需要人陪 10.730 s, 晴天 6.768 s, 稻香 9.358 s. 遇见 failed at 40.655 s: QQ requested login, 酷我 candidate 410 on both quality tiers, 网易 404, 320k budget exhausted on further IDs before a possible refresh. No substituted recording. All seven playable results used QDY × 酷我; this concentration and the first-song latency still limit reliability.
- Reproduced an independent error path with the actual service's failure callback compiled in a controlled host. A cached Media3 401/403/429 could trigger a fresh request. Fresh 401/403 could retry a different bitrate on the same route. A Range-probe 401/403 could lose its platform cooldown before the next song. These were not established as the cause of the observed 410.
- Preserve the HTTP code through the service and coordinator. Respect the provider/platform cooldown for 401/403 and provider-wide 429, and do not disguise them as an expired cache. Media3's [default load policy](https://developer.android.com/reference/androidx/media3/exoplayer/upstream/DefaultLoadErrorHandlingPolicy) does not exempt these response codes from a retry; use the same default media source factory with only those retry delays set to TIME_UNSET. Continue using the original policy for other errors. Keep normal expired cache refresh for 404/410.
- Local JDK 25: `python3 tests/PlaybackRecoveryTest.py` 55/62 at 8f62 with expanded tests, 62/62 after the fix (controlled callback exceptions, LX and HTTP; not Android). `python3 tests/PlaybackChainLockTest.py` and offline Gradle `:app:compileDebugJavaWithJavac` passed. Only PlaybackService, SourceCoordinator and AudioProviderHub lock entries updated; archived V163 hashes retained. Five obsolete V121/122/124/125/127 checks have unchanged failures at hardcoded historical version assertions on both the base and candidate; no historical checks were edited.
- The additional Android control runs **after** all attempted live stages. It uses independent disposable preferences, synthetic IDs and a loopback server. It counts denied HTTP requests, checks cooldown scope, and expects a different permitted loopback candidate to advance. None of these controls count toward a live gate; see `results/clock.log` for actual outcomes.

## Frozen cumulative release-qualification sample (QA only; no publication)

- See `tests/android/playback_gate.py` and the instrument's independent copy of the ordered 20 slots. 王力宏's track uses [大城小愛](https://music.apple.com/us/song/457235597) in simplified characters. Previous eight-song measurements are diagnostic only.
- Use one clean emulator per run, retaining preferences across all attempted songs. Attempt every slot in each open stage once. Stop below 9/10, 14/15 or 18/20, or if any observation is malformed. Preserve all failures as measured, including catalog misses. Emit reviewed totals, per-slot results, actual player timings, logs and `results/gate-N.json`. Stage 15 and 20 append five each, never reselecting the first ten.
- Positive evidence: exact catalog title, artist, canonical key and recording checks, an online LX route reporting Media3 READY, native player still READY and playing with a known duration within tolerance (not PlaybackSnapshot's catalog fallback), and at least 900 ms same-song advancement. No cache/PCM/control counts, no rate or access denial treated as success. This tests startup, not listening to an entire song, audio fingerprinting, or physical-speaker output.
- Host integrity can be exercised offline via `python3 tests/android/playback_gate.py --self-test`. Corrections to the QA adapter or production logic always require a fresh run from slot one.

## First fixed ten and follow-up QA candidate

[Android 16 run 49310984733](https://github.com/C666249/LunaxyMusic/actions/runs/49310984733) at `c7df612`: **4/10**, stopped before slots 11–20. All ten matched a catalog entry. 稻香、开始懂了、爱错、小镇姑娘 met the live gate. 我不配、轨迹、遇见、大城小爱、普通朋友、江南 did not. All six failures had at least one HTTP 410 on QDY × 酷我; other probes included 网易 404 and QQ 403. This does not establish the upstream reason for HTTP 410 or a permanent outage. Synthetic WebView and HTTP 401/403/429 controls passed and are excluded.

- 遇见: after a 410 on a route previously observed READY, duplicate IDs on a second catalog consumed the 320k budget. Move the existing optional 410 refresh (same ID, one attempt, first tier only, no more than 7 s inside the original 20 s) before redundant IDs **only** after distinct supported catalogs on that provider have had their first chance and there was READY evidence in the prior ten minutes. Leave 404, access denial, cooldown, match gates and lower-tier retry restrictions intact. A short discretionary timeout cannot suppress another ID's first attempt. A second 410 remains a failure.
- 江南: 3.7 s remained for a last 320k URL request. Its timeout disqualified a different bitrate that had never been tried. If and only if a URL wait received under seven seconds and actually consumed the remaining tier budget, do not carry that timeout across qualities. A normal timeout, authorization failure, rate limit or early exception does not get this exception. No new tier or extra time budget.
- Fast track changes: superseded normal requests used to keep a serial queue busy. A per-selection cancellation token and future now invalidate queued work and ignore late results without counting them against a source. Pause/resume while the same request is pending must not resubmit it. The independent delayed-failure/last-selection Android control runs on synthetic tracks **after** the online sequence and never counts as song coverage.
- Isolated behavioral tests exposed four missed refresh/scope cases, stale queue execution and redundant resume, plus two lower-tier starvation failures (1.3 and 6.1 s residual windows). Combined JDK 25 run: `python3 tests/PlaybackRecoveryTest.py` 86/86 after changes. Playback chain lock (62 checks), offline debug Java build, instrumentation compilation and D8 passed locally. These are not an Android online result. A new emulator run must restart from slot one.

## QA correction: isolate the complete live cohort from all fixtures

The earlier synthetic cache control played before online slot 1. Its in-process reset looked clean but could not prove a cold start in the subsequent process. At [49308199754](https://github.com/C666249/LunaxyMusic/actions/runs/49308199754) and [49310984733](https://github.com/C666249/LunaxyMusic/actions/runs/49310984733), QDY × 网易 128k's first live priority was respectively 1569 and 1572 despite no earlier live READY on that route. The synthetic cache route's 333 ms and 260 ms READY observations predict exactly those scores: base 162 + round((1.20 + 0.55 × ln(2)) × 900) − floor((READY ms + 1)/20). This is evidence of potential carry-over, not proof of a specific OS write race. Prior native READY and advancement observations remain playback evidence for those runs; do not treat the ordering or timings as a clean cold-start comparison.

- Start the first live slot with a debug-only empty-store check for route health, per-track affinity, cached URLs and catalog variants. The independent host rejects missing/duplicate start evidence or the wrong cohort size. No reset, fixture or loopback precedes the real cohort. Preserve state, cooldowns and this run's failures across its live slots.
- Run synthetic PCM, WebView callback timing, 128k HTTP playback, 401/403/429 and rapid selection controls only after the last eligible gate. All loopback playback uses an isolated coordinator, synthetic preferences and local assets. The gate and controls must both pass; a successful control never changes the song denominator.
- Export per-slot actual Range-probe HTTP rejections and counts of deferrals, routes, budget exhaustion and optional refresh attempts separately from the binary score. A probe denial is not a classification of account, license or geography.
- Offline: host integrity tests including invalid first-slot evidence; shell simulations of 10/15/20 stop, all gates pass and mismatched artist; API 36 debug compilation and instrumentation D8 passed. This change concerns test isolation only; the online outcome must be read from the corresponding new Android run.

[Second fixed ten, 49314193179](https://github.com/C666249/LunaxyMusic/actions/runs/49314193179), `6b423ae`: **4/10**, the same four verified recordings; stopped without expansion. All synthetic controls including fast switching passed. The first live QDY × 网易 128k score was again 1573 vs 1573 predicted by the preceding synthetic 258 ms READY. 大城小爱 returned HTTP 200 twice via 酷狗 but both candidates failed Media3 with ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED. 遇见 advanced and reached READY on 酷我 128k, but its actual player duration remained C.TIME_UNSET at the sampled instant; the UI's displayed 210,000 ms was not independent proof. It did **not** count.

The next instrument waits up to five seconds inside the unchanged 82-second slot observation when native duration has not yet arrived. No replay or change to required proof. It still rejects a known mismatched duration immediately and never substitutes the catalog duration. A pending-only fixture is explicitly rejected by the independent host.

## QA: distinguish playback proof from pending metadata; isolate dead IDs

[Clean-start Android 16 run 49316911822](https://github.com/C666249/LunaxyMusic/actions/runs/49316911822), e82fcbf: **5/10, STOP**. No harness error. Same first ten keys as the previous two runs. The first live process confirmed empty health, route, URL and variant stores. All controls ran afterwards (offline PCM, WebView clock, loopback, scoped HTTP denials and stale selection); the first real QDY × 网易 128k score was 162 instead of 1573. Start conditions and upstream responses both differed. Do not attribute one additional success to a production change; this run changed only the harness.

| Fixed slot | Original artist / title | Native Media3 proof or observed negative evidence |
|---|---|---|
| 1 | 周杰伦 · 我不配 | 酷我 320k · 288809 ms duration · +1114 ms |
| 2 | 周杰伦 · 轨迹 | Not verified · 酷我 410, QQ 403 |
| 3 | 周杰伦 · 稻香 | 酷我 320k · 223561 ms · +1031 ms |
| 4 | 孙燕姿 · 遇见 | Decoding started on 酷我 128k, duration still C.TIME_UNSET after the observation wait. Not counted |
| 5 | 孙燕姿 · 开始懂了 | 酷我 128k · 271557 ms · +1030 ms |
| 6 | 王力宏 · 爱错 | 酷我 128k · 238886 ms · +986 ms |
| 7 | 王力宏 · 大城小爱 | Not verified · 酷我 410 |
| 8 | 陶喆 · 小镇姑娘 | 酷我 128k · 295666 ms · +1026 ms |
| 9 | 陶喆 · 普通朋友 | Not verified · 酷我 410, 网易 404 |
| 10 | 林俊杰 · 江南 | Not verified · 酷我 410, 网易 404, QQ 403 |

All five surviving routes used QDY. A probe response describes that candidate at that moment, not the account, region or license status. These observations are neither full-song tests nor audio fingerprints.

Next isolated candidate (not a release):

- A READY callback for a normal-length track can arrive before its timeline. Do not mark that route proven, learn its success or cache its URL using the catalog duration. Keep listening, recheck on a real timeline update and apply exactly the same mismatch protection. The test's progress counter restarts on actual proof; pending-only traces remain failures.
- In 49314193179, 大城小爱 received five 酷我 410s for one selected 酷我 ID over two qualities as two 酷狗 HTTP 200s failed decoding. Remember a 404/410 only for the same selection, provider, catalog, quality **and native ID** across renderer fallback. Do not persist it, spend a new retry on it, or suppress a different ID, lower tier or deliberate reselection. The bounded in-matrix refresh is unchanged. A declared media type is now logged as an allowlisted category only, not trusted as body/decoder proof.
- Two coordinators sharing health state can race. A late READY or shorter error must not remove or shorten a live breaker. Scope and durations are unchanged; no altered provider, endpoint, permission, denial recovery, identity threshold or test cohort.
- Deterministic JVM tests reproduced six handoff failures, seven overlapping cooldown failures and four duration failures before the individual fixes. After integration: 106/106 including positive controls and safe type reporting. The historical Stable lock is unchanged; the candidate lock also protects ResolutionAttempt. These tests use controlled inputs and do not establish an online pass rate.
- Offline before push: all eight existing Stable regression commands, PlaybackRecoveryTest.py, 63 lock entries, host gate self-test, API 36 Gradle debug Java compilation and instrumentation D8 passed. Live threshold still required.

## Fixed gate 4: [49319536418](https://github.com/C666249/LunaxyMusic/actions/runs/49319536418) · 58d042b

Clean start, no synthetic route evidence. Android 16 emulator, same ten titles, 8/10. The first gate failed. No test of positions 11–20 and no release. All controls passed separately. The first three gates were 4/10, 4/10 and 5/10. Five of the latest eight successes used QDY × 网易 320k; source availability varies, so the change is not a controlled estimate of the effect of the patch.

| # | Artist · title | Online source · native duration · observed progress |
| --- | --- | --- |
| 1 | 周杰伦 · 我不配 | 全豆要 QDY 酷我/320k · 288809 ms · +1182 ms |
| 2 | 周杰伦 · 轨迹 | Not verified · 酷我 410, QQ 403 |
| 3 | 周杰伦 · 稻香 | 全豆要 QDY 酷我/320k · 223561 ms · +1105 ms |
| 4 | 孙燕姿 · 遇见 | 全豆要 QDY 网易/320k · 209789 ms · +1224 ms |
| 5 | 孙燕姿 · 开始懂了 | 全豆要 QDY 网易/320k · 271542 ms · +1043 ms |
| 6 | 王力宏 · 爱错 | 全豆要 QDY 酷我/128k · 238886 ms · +1169 ms |
| 7 | 王力宏 · 大城小爱 | Not verified · 酷我 410 |
| 8 | 陶喆 · 小镇姑娘 | 全豆要 QDY 网易/320k · 295706 ms · +1105 ms |
| 9 | 陶喆 · 普通朋友 | 全豆要 QDY 网易/320k · 255164 ms · +924 ms |
| 10 | 林俊杰 · 江南 | 全豆要 QDY 网易/320k · 267990 ms · +1112 ms |

Next QA candidate, not a release:

- In run 49316911822 江南 spent most of the tier retrying the same 酷我 ID after 410, leaving less than a second for another exact ID on that platform. Keep the distinct-platform first pass. Before the existing bounded 410 refresh of a recently verified route, allow one unseen exact ID on that platform to have its first chance. No increase to retries or time budget. No change to 404 or denial policy.
- In 49319536418 the terminal errors for 轨迹 and 大城小爱 hid the earlier actual HTTP statuses. Carry only observed 401/403/404/410/429 from typed rejected probes within this one active selection. Don't expose URLs or infer licensing, location, account status or a successful switch. Do not mistake a 429 substring inside an ID for a rate-limit response.
- JVM behavioral checks: five failures reproduced for variant ordering and eight for terminal evidence before their respective fixes; 123/123 integrated checks now pass. All eight existing Stable regression commands, 63 candidate lock entries, host gate and stage self-tests, API 36 Gradle debug Java compilation, and instrumentation D8 passed locally. None count as online evidence. These changes cannot create missing catalog entries or guarantee remote server availability.

## Fixed gate 5: [49321689018](https://github.com/C666249/LunaxyMusic/actions/runs/49321689018) · 3911472

Isolated Android 16 cold start, same ten recordings with no replacement/cached or fixture successes: 7/10; first gate failed, remaining slots did not start, no instrumentation errors, and independent WebView/Media3/HTTP/selection controls passed. The previous 8/10 was not stable across this repeat.

| # | Artist · title | Online source · native duration · observed progress |
| --- | --- | --- |
| 1 | 周杰伦 · 我不配 | 全豆要 QDY 酷我/320k · 288809 ms · +1087 ms |
| 2 | 周杰伦 · 轨迹 | Not verified · 酷我 410, QQ 403 |
| 3 | 周杰伦 · 稻香 | Not verified · 酷我 410 |
| 4 | 孙燕姿 · 遇见 | 全豆要 QDY 网易/320k · 209789 ms · +1078 ms |
| 5 | 孙燕姿 · 开始懂了 | 全豆要 QDY 网易/320k · 271542 ms · +1058 ms |
| 6 | 王力宏 · 爱错 | 全豆要 QDY 酷我/128k · 238886 ms · +1190 ms |
| 7 | 王力宏 · 大城小爱 | Not verified · 酷我 410 |
| 8 | 陶喆 · 小镇姑娘 | 全豆要 QDY 网易/320k · 295706 ms · +1111 ms |
| 9 | 陶喆 · 普通朋友 | 全豆要 QDY 网易/320k · 255164 ms · +1161 ms |
| 10 | 林俊杰 · 江南 | 全豆要 QDY 网易/320k · 267990 ms · +1024 ms |

Five successes came through QDY × 网易 320k and two through QDY × 酷我. 稻香 had previously reached native READY on 酷我 320k and advanced; this time that route returned 410 at both tiers and the same selected track was not verifiably playable. This is evidence of changing external results, not evidence for a track-specific code change. Two consistently failing recordings still lack exact 网易 metadata in the first ten search results recorded by the Android test; the official references for the exact target titles and album versions are [Apple Music: 轨迹 (5:26)](https://music.apple.com/cn/playlist/2025-%E5%B9%B4%E5%BA%A6%E6%9C%80%E7%83%AD%E6%AD%8C%E6%9B%B2-%E4%B8%AD%E5%9B%BD%E5%A4%A7%E9%99%86/pl.134996c706dd4dddaea911a68b10241a) and [Apple Music: 大城小爱 (3:44)](https://music.apple.com/cn/playlist/%E6%BC%94%E5%87%BA%E6%9B%B2%E7%9B%AE%E5%8D%95-%E7%8E%8B%E5%8A%9B%E5%AE%8F-%E6%9C%80%E5%A5%BD%E7%9A%84%E5%9C%B0%E6%96%B9-%E5%B7%A1%E6%BC%94/pl.e5b17bee764d4956a23ed7b74ae7d1e9). These are independent metadata references, **not** playback sources added to the app.

## Dot-only hypothesis: keep exact catalog candidates for the matrix

In the old TrackVariantEnricher, the first page was capped at 12, the method chose exactly one normalized best-scoring song, and only later trusted/sanitized its native ID. In controlled testing that loses a match at position 17, picks a row whose raw supplier identity disagrees with displayed metadata, drops the second verified native ID or merges an ID from the wrong catalog. This does not establish that any fixed live failure necessarily has these causes.

- Preserve exactly the existing provider list, one request per already eligible missing catalog, two workers, seven seconds total, existing cooldown/cache, and no new retries. Read one 20-record page (same requested page size as ordinary app search); require both canonical and raw per-catalog evidence before ranking. Keep at most two distinct matching IDs on an eligible catalog with strictly stronger evidence for the backup. Prior fairness still gives distinct catalogs their chance before a same-ID 410 revisit. No song names, bands or aliases added to production matching. Does not infer authorization from catalog entries or HTTP 200.
- Export the separate facts (catalog count and metadata matches, timed-out enrichment, chosen backend, Media3 decoder codes and HTTP status) in the test result without URIs, URL queries, audio, or credentials. Only observed exact-track native playback still qualifies. Preserve the same locked cohort and cumulative 9/10 → 14/15 → 18/20 gates.
- Offline replay: 18 of 27 new adversarial catalog cases reproduced wrong selection or missing safe diagnostic before the production change with matching/socket-side substitutes; 150/150 integrated cases afterward, including missing, raw artist mismatch, duplicate, second-ID limit, version/length mismatch, genuine simulated denial, cache-first and privacy controls. The local Android Gradle API 36 and instrumentation D8 compilation passed. No real model/handset claims; no Stable modification.

- Live Android trigger now goes through the actual MainActivity single-song entry (agentPlaySong and a search result tap share playPickedSong, then PlaybackService.insertAndPlay). The test still ranks real app catalog responses and observes real Media3; this is not a scripted visual tap/search-form UI test. Prior snapshots used direct PlaybackService.playQueue with a one-track list; label this difference when comparing timing or route choices. Offline fixtures are unchanged and still run only after online scoring.


## Later acceptance schedule: observation at 10, then 12/15 and 17/20

User updated acceptance after starting run 49323808585. Keep that run's original 9/10 gate and evidence unchanged. Any next Dot-only run logs its first ten as observations and continues to all fifteen fixed slots, then extends the same fresh run to all twenty only if the first fifteen verify at least twelve. Final gate is seventeen of twenty. Changes are confined to the harness gate, not production playback, title selection, identity, allowed providers, retries, checks or playback tolerances. No repicks. Fresh app installs and earlier slot state are preserved across all in-run boundaries. Failed candidates, unverified timeline, instrumentation errors, synthetic controls and missing logs still do not count as observed successes.

The old-gate final observation [49323808585](https://github.com/C666249/LunaxyMusic/actions/runs/49323808585) at 0fbb179 ended 7/10, no old-gate expansion. Cold start and the MainActivity production single-song entry are recorded for all ten. Confirmed breakdown: 轨迹 returned 酷我 410 and QQ 403, 稻香 and 大城小爱 returned 酷我 410. Production catalog diagnostics returned 20 网易 metadata rows but zero verified IDs for each of those failures; 酷狗 returned zero rows. This does not prove there is no authorized recording anywhere. The seven successful exact matches all used QDY (five 网易 320k, one 酷我 320k, one 酷我 128k). No harness errors, and independent decoder/cache, declining 401/403/429, WebView budget and supersession controls passed. These control results are not playback score.

The subsequent run preserves the exact 0fbb179 production code and plays a fresh cumulative cohort under the new schedule. Offline gate validation includes: seven of the first ten still reaches fifteen, twelve of fifteen reaches twenty, eleven of fifteen stops, sixteen of twenty fails, and wrong performer evidence fails. No previously captured run is rewritten or re-scored as a new live pass.
