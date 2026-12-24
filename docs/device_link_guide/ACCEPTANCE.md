# Device Link evidence and release decisions

[Single progress ledger](../multiplatform_guide/PROGRESS.md) · [Phone measurements](../multiplatform_guide/ANDROID.md) · [Client acceptance](../multiplatform_guide/RELEASE.md)

**All cases pending.** This is the evidence design. No tests or measurements were performed for the documentation change. Follow the [command rules](../../AGENTS.md). Evidence for a phase is recorded when specifically authorized. Leave unsupported claims, missing hardware and unavailable checks visible.

## Interoperability

Rows identify the initiating client, columns identify the resource owner. P means pending. A same-platform cell requires two distinct installations. Exercise reverse operations over the same authenticated connection as well as a fresh connection initiated in the opposite direction. A VPS can emit events and invoke authorized companion callbacks, but it does not acquire a GUI or human permissions.

| Client to host | Android | macOS | Windows | Linux desktop | Headless VPS |
|---|---|---|---|---|---|
| Android | P | P | P | P | P |
| macOS | P | P | P | P | P |
| Windows | P | P | P | P | P |
| Linux desktop | P | P | P | P | P |

For each supported combination retain platform and CPU, client and bridge versions, build identifier, actual endpoint role, OS permissions, capabilities, network route, transport, status and evidence link. Exercise at least one guest, two simultaneous controllers, two observers and three connected hosts with overlapping resource names. Record pair-specific limitations explicitly.

## Common cases and expected results

| ID | Scenario | Decisive evidence |
|---|---|---|
| L01 | Off, on-demand, link-only, full, headless and special native-host/relocation launch | Right owner and services only. No extra Link executable, early agent setup, signature mismatch, leaked listeners or native host stdout contamination |
| L02 | QR, short-code pairing, manual address, repeated attempt, wrong peer, changed credential, guest expiry | No operational grant before consent, no reused invitation, mismatches visible and offline revocation enforced |
| L03 | Same LAN without internet, hotspot, wired, USB network, private VPN, blocked multicast, IPv6, changed interface | Manual path works where reachable, old generation canceled, no duplicate session and no public agent port |
| L04 | UDP unavailable, TLS fallback, direct internet, relay-only, relay failure, packet loss, high latency | Security and feature policy preserved. No silent downgrade or undisclosed relay traffic |
| L05 | Multiple peers, identical project IDs, lost send receipt, stale approval and switch mid-stream | Correct host owns every effect. No replay, duplicate terminal action or cross-device data |
| L06 | One backend per agent, cloud, tools, queues and headless restart | Required workflows work without VS Code or an SSH daemon. Local-only capabilities remain local |
| L07 | Empty and large files, folders, Unicode, reserved names, insufficient space, source changed or disconnected, resume and fan-out | Verified contents, source preserved, no path escape, correct progress and no accidental overwrite |
| L08 | Native file send, offline queue, three-way clipboard loop, sensitive content, lock screen, notification reply expiry | Target selected explicitly, no loop or stale action and no protected content in metadata |
| L09 | High-rate pointer, click ordering, different keyboards, IME, dragging across screens, remote disconnect and host emergency stop | No stuck inputs or unintended application focus. Host can stop control immediately |
| L10 | Handoff, unsaved editor, competing writers, terminal, developer action, approved artifact and diagnostics | Correct original host, one writer and separately authorized actions. No autonomous execution |
| L11 | Photo, scan, screen view, assistance, camera, microphone, remote audio, display hotplug and thermal fallback | Explicit local consent, useful permitted output, teardown and no stale media on reconnect |
| L12 | Folder conflicts, missing volume, cross-device drops, duplicated rule triggers, revoked destination | Independent inbox unaffected, no accidental deletions, one intended action and recoverable journals |
| L13 | Stale VS Code host registration, existing SSH profile, missing previous host, rollback, old client and offline headless service | Clear migration or upgrade path, preserved data, no invalidated trust revived and independent operator access |
| L14 | Interrupted write, full disk, malformed frame, unsupported major version, stalled consumer and resource exhaustion | Bounded work, no crash or unrelated session starvation and no private fields in diagnostics |
| L15 | Independent browser extension after VS Code retirement, Android browser and Mini Apps | Browser extension works standalone. Desktop contains no internal web runtime and phone features still work |

## Phone cost matrix

Use comparable physical hardware, matched fixtures and the reference protocol in ANDROID.md. Include the original no-Link build, new build with Link off, one on-demand session, opt-in paired idle, link-only and full roles. Repeat on the constrained device and all claimed ABI classes. Record the actual change, including regressions, rather than inferring speed from protocol names.

| Case | What to record |
|---|---|
| Size | Raw Go executable, xz asset, APK and installed copies, chroot variants, optional downloadable media, desktop bundle, native libraries and JNI changes |
| Off | App launch and chat first frame, heap/PSS, CPU, goroutines, threads, timers and listener count. No active Link work |
| Paired idle | Identical screen-off interval with and without availability, wakeups, traffic, service lifetime, battery, thermal state and reconnects |
| Direct transfer | Identical incompressible and compressible fixtures, verified bytes/s, CPU time per GiB and peak PSS. Compare the old path, TLS/TCP and QUIC on matching networks where available |
| Mixed load | Long chat streaming plus a large transfer and interactive input. Record latency distribution, dropped samples, scroll jank, approvals and stop latency |
| Media active | First frame, encode/decode latency, render lag, A/V sync, dropped frames, bitrate, heat, power and adaptation. Include concurrent chat |
| Post-stop | Release of held input, media devices, callbacks, temporary files, sockets, buffers, workers, retained PSS and return to expected idle state |

Exploratory healthy-LAN goals from the discussion are pointer delivery under 15 ms, key delivery under 30 ms, clipboard text under 100 ms and notification delivery under 200 ms. Treat them as proposed p95 targets, not measured results or guarantees. Define each measurement boundary before comparing. One-way measurements require a clock-offset estimate with error bounds or a common observer. Otherwise report round-trip and local stage times explicitly. Compare p50, p95 and p99 with adequate samples, small-packet loss and actual bandwidth. Include end-to-visible latency separately from transport delivery.

## Decision log format

For every record include phase, case, paired targets and direction, application and bridge builds, permissions, fixture and network, sample count, reference and variation, candidate, delta, failure or limitation, evidence location and rollback. Never use real secrets or third-party personal data.

No release when an Android regression is unexplained, a supported remote-only user loses access, a dangerous action lacks host consent, a credential crosses a forbidden boundary, revocation fails, a required feature is silently absent or an advertised platform lacks evidence. Keep optional high-cost capabilities off by default. Disabling a failed feature contains the risk but does not complete its phase.
