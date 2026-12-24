# Android performance and compatibility protocol

[Guide](README.md) · [Baseline phase](00.md) · [Final comparison](39.md)

Phone performance has priority over reuse. Apply this document at every phase affecting the Android dependency graph, data path, lifecycle or UI. Measurements are future work subject to [the repository rules](../../AGENTS.md). No measurement in this document is a claim about the new architecture.

## Existing evidence

Read [chat measurements](../chat_fixes/PROGRESS.md), [measurement plan](../chat_fixes/03-phase0-measure.md), [memory issues](../chat_fixes/OOM_PROGRESS.md), [Eta progress](../eta_ui_guide/PROGRESS.md) and [ChatPerf](../../app/src/main/java/ai/antigem/ui/chat/ChatPerf.kt). Historic cold versus reopened results were collected before later optimizations. They help identify slow stages but cannot be used as today's baseline. Existing untested changes and the Termux X11 restore issue in notes.md stay separate.

ChatPerf is debug-only. Its CHAT_PERF messages cover tap, request, bytes, conversion, emission, rows, first frame, periodic parse and heap summaries. Use that for attribution. Compare user-facing frame and startup performance using equivalent optimized evidence where available. Debug timings and optimized timings cannot be substituted for one another. [Android benchmark metrics](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics) describe relevant startup and frame metrics.

## Comparison design

1. Identify a stable pre-change input and a candidate. Record revision plus any local changes, application ID, channel, build type, R8, ABI, minification, profile compilation state, device, OS, memory tier, refresh rate, thermal and charging state, font scale, motion and glass settings. Keep them matched.
2. Prefer physical devices. Include a constrained-memory phone, current Android hardware and an older supported API where available. Do not treat desktop emulation as phone evidence. Record gaps by device. Preserve the user's installed data and never wipe it for a measurement.
3. Prepare matching private synthetic fixtures. Include an empty chat, mixed tools and media, a long paged history and a sustained high-rate stream. Capture counts, payload sizes, cache state and IDs without retaining private content. Repeat with the same server and model or a deterministic event source. Separate network wait from client work.
4. Compare cold process launch separately from warm chat reopen and already-parsed tails. Alternate reference and candidate order. As an initial sampling plan use at least five matched runs per short case, more for variable results. Keep raw samples, median and range. Use enough frames for p95/p99 statistics, never estimate p99 from five opens. Repeat sustained runs for retention and thermal comparisons.
5. Establish natural variation by repeating the reference before interpreting the candidate. Record a case-specific noise band and any agreed limits before comparison. For lower-is-better metrics compute 100 × (candidate − reference) / reference. For a zero reference report absolute change. For throughput report the rate and its direction.
6. Any reproducible slowdown outside the reference variation, new visible jank, unbounded growth, duplicate work, additional idle service, crash, data loss or desktop binary in Android blocks acceptance. If results overlap inconclusively, gather more evidence when authorized and mark pending. Never average away a regression on a slower device.

## Workload matrix

| ID | Exercise | Record and protect | Repeat after |
|---|---|---|---|
| A1 | cold launch, warm resume, process recreation, locale switch | first usable frame, time to chat, early I/O, process count and idle footprint | 01–08, 11, 24, 37 |
| A2 | open identical long chats on each real backend, cold then kept tail | tap to content, bytes, decode, conversion, first emit, row builds, parses, first drawn frame | 03–10, 12, 16–20 |
| A3 | fast scroll, prepend, trim, jump, text select, tool expand, account switch | anchor, frame overrun distribution, slow frames, stale rows, parse count and cache hits | 11–19, 23 |
| A4 | fixed stream while typing, attachment paste, approval, interruption and queue | latency to visible text, events per second, rebuild cost, duplicate delivery and main-thread stalls | 05–20, 25, 32 |
| A5 | inline image, huge Base64, gallery, LaTeX, diagram, HTML, video, Mini App, fullscreen and return | Java and native heap, PSS, renderer process footprint, paused view recovery, eviction and IO | 05, 11–14, 27 |
| A6 | glass, blur, keyboard, header, drawer, page overview, Settings, pet and motion disabled | frame time vs display deadline, layers, allocations, GPU work and hidden animation | 11–15, 24, 36 |
| A7 | large editor file, rapid typing, syntax, diff, high-output PTY and Run | typing delay, memory, throughput, resize, background continuity | 27–31 |
| A8 | offline Local model, first inference, second turn, cancel, compact and idle unload | first token, tokens/s, cache reuse, GPU fallback, retained memory after idle | 20, 37 |
| A9 | sustained streaming and repeated chat switches, then background and return | heap trend and PSS at steady state, peak, post-close and idle, GC, threads, sockets, CPU, wakeups and battery | 07–20, 22, 33–37 |
| A10 | upgrade, locale and theme, search, deep link, rotation, service recovery, phone-only actions | restored drafts, vault lock, no lost settings, ANR/crash, scheduler and notification counts | 02, 06, 15, 24, 33–38 |
| A11 | comparable packaged Android artifacts per ABI and channel | installed/download delta, native libraries, methods, resources, startup profile, shrinker behavior and transitive dependency changes | every build boundary, 39 |

For A9 record a fixed observation schedule such as start, 5, 15 and 30 minutes, then after closure and an idle interval. Use consistent device conditions. Attribute subprocess memory separately. Battery percentages from a brief run alone are not reliable evidence.

## Regression isolation

- Increased time before first request suggests startup, profile decryption, account lookup or dispatcher ownership. Longer transfer with unchanged bytes needs network isolation. Larger bytes suggest broken windows or eager detail fetch.
- Stable transfer but slower first emit points to message conversion, duplicated serialization or lost identity caches. Increased parses or row builds points to unstable keys, module boundaries or recreating snapshots. Check [Compose stability](https://developer.android.com/develop/ui/compose/performance/stability).
- Smooth text-only transcripts with heavy media jank suggest image decoding, backdrop cost, re-created WebViews or missing eviction. Preserve the existing Android adapter first.
- Rising memory across switches suggests detached collectors, stale tails, active browser surfaces, model slots or hidden animations. Inspect who owns each lifetime before increasing any cache limit.
- Reproduce with the original Android implementation on the same shared core, then with the same UI on the prior core. Change a single variable. Restore the narrowest affected path and record evidence. Never discard user data or undo unrelated work.

## Evidence sheet

Copy per device and change into a dated handoff. A dash means unmeasured.

| Case, fixture, device, build | Reference samples | Reference variation | Candidate samples | Delta | Result and evidence |
|---|---|---|---|---|---|
| — | — | — | — | — | Pending |

Record all outstanding gaps including hardware or authorization. Every migration phase records relevant case IDs or a concrete reason it has no Android impact.

## Device Link changes

Apply [the additional workloads](../device_link_guide/ACCEPTANCE.md) at each DL phase. Include the bridge process, optional codec or OS components and secondary Android processes. Compare Link off against the original application, then separately measure the cost of enabling each feature. Do not attribute savings to one executable until both installed and runtime figures exist.

At 00 and DL00 retain matched cold/warm references, legacy SSH tunnel measurements where available, size per ABI and remote-only access. At 39 repeat with the integrated artifact and no old transport dependency. DL30 must reassess any packaging changes. No production switch while a supported phone has unexplained loss of connectivity, including the 32-bit remote-only case.
