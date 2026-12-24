# Four-platform acceptance record

[Guide](README.md) · [Phone protocol](ANDROID.md) · [Phase log](PROGRESS.md) · [Scope](SCOPE.md)

This is a blank evidence ledger. The plan does not authorize building, installing, testing, deploying, signing or publishing anything. Where required evidence is unavailable, leave the cells pending. Plan for separate host-specific packages using the [Compose Desktop distribution guide](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html).

## Device Link release requirement

[DL28](../device_link_guide/DL28.md), [DL29](../device_link_guide/DL29.md) and [DL30](../device_link_guide/DL30.md) are required. The [interoperability matrix](../device_link_guide/ACCEPTANCE.md) extends these client columns with standalone headless server evidence, both directions for eligible peers and the no-SSH upgrade journey. Qualify each integrated binary per OS and CPU. Record the cost of optional media and OS components separately.

## Target policy

| Target | Distribution proposal | Required distinctions |
|---|---|---|
| Existing Android | Existing APK variants and channels | Preserve app IDs, data upgrades, SDK, arm64, existing 32-bit support boundaries, x86_64, optional chroot, download vs bundle choices and native libraries |
| macOS | App bundle with DMG or PKG | Record Apple silicon and Intel separately if supported, GUI PATH, signed nested components, Gatekeeper, permissions, Keychain, application relocation and native host ownership |
| Windows | MSI or EXE | Record CPU, OS version, signed installer, named pipes, browser registration scope, file locks, Defender or enterprise restrictions and saved documents |
| Linux | DEB and/or RPM by supported distribution | Record CPU, libc, desktop service availability, Wayland and X11 behavior, browser packaging, permissions and writable directories |

The goal includes all three desktop operating systems. Never infer support for an OS or CPU from successful packaging on another. Record explicit supported minimums from the selected JVM, Compose runtime, renderer, integrated bridge artifact and optional native dependencies. A claimed CPU needs a matching full dependency set. Treat optional inference hardware separately.

## Packaged artifact record

Copy per OS, CPU and release candidate. Keep private signing material, credentials and machine identifiers out of this record.

| Item | Evidence |
|---|---|
| Source snapshot, internal ID, display version, channel and installer upgrade identity | Pending |
| Host OS, supported minimum, CPU, runtime distribution, bundled JVM modules, graphics backend | Pending |
| Kotlin, AGP where relevant, Compose, Wire, OkHttp, Miuix and resolved runtime dependency versions | Pending |
| Integrated bridge version, Device Link protocol and native-host mode, origin, architecture, integrity and compatibility | Pending |
| Native dependencies, optional inference, editor, terminal and driver architectures | Pending |
| Resource, font, third-party notices and redistribution review | Pending |
| Package name, checksum, signature, size, installed footprint and startup measurements | Pending |
| Installed data roots, existing-profile upgrade, backup and rollback result | Pending |
| Evidence location, limitations, reviewer and date | Pending |

The desktop runtime image must include modules actually required by graphics, networking, TLS, service providers, databases, editor, clipboard and accessibility. A development IDE launch does not demonstrate packaged behavior. Never ship developer absolute paths, test profiles, desktop debug logs, API tokens, APK signing configuration, Android bootstrap, Android browser assets or Mini App bundles in a desktop package.

## Product journeys

Replace P with a dated evidence link or a reason for a documented exclusion. A means existing Android behavior must be preserved, including phone-only functionality. Neither letter indicates a pass.

| Journey | Android | macOS | Windows | Linux |
|---|---|---|---|---|
| Clean profile, startup offline, error recovery and restart | A | P | P | P |
| Upgrade populated profile, rollback and uninstall without project loss | A | P | P | P |
| Local owned bridge, borrowed attach, wrong version, host conflict and shutdown | A | P | P | P |
| Device identity, peer authentication, old SSH profile migration, reconnect | A | P | P | P |
| Each of the five bridge agents, real stream, stop, reconnect and history | A | P | P | P |
| Local agent offline chat, model unavailable and hardware limits | A | P | P | P |
| Login, sign-out, profile change, model selectors and no stale state | A | P | P | P |
| Queue adoption, restore, ambiguous delivery, tool confirmation and rejection | A | P | P | P |
| Paging, old links, attachments, media, source fallback and exports | A | P | P | P |
| External browser, permission denial, extension missing, clean registration and stale VS Code ownership and reconnect | Android browser | P | P | P |
| Built-in browser, Mini Apps, WebView extensions, rich chat and memory recovery | A | Excluded | Excluded | Excluded |
| Settings destinations, localized search, RTL, font scaling and theme restore | A | P | P | P |
| Plugins, repositories, language tools, commands, skills and authorized MCP handlers | A | P | P | P |
| Files, interrupted transfer, editor conflict, Git diff and checkpoint preview | A | P | P | P |
| Terminal input/resize, Run, job survival and safe quit | A | P | P | P |
| Notes, memory, context, Teams, Jarvis, voice, attention and pets | A | P | P | P |
| Vault lock, protected credentials, encrypted recovery, permission loss and secret redaction | A | P | P | P |
| Supported network tools, diagnostics, backups, updates and profile reset | A | P | P | P |
| Device services, widgets, automation, phone pairing, VPN, X11, Termux and chroot | A | Phone only | Phone only | Phone only |
| Keyboard, accessibility, high contrast, reduced motion, IME and clipboard | A | P | P | P |
| Sleep, low memory, abrupt close, repeated launch and session isolation | A | P | P | P |
| Long transcript, streaming under load, resident memory, idle behavior and package size | A | P | P | P |

### Critical negative cases

1. A user opens a borrowed local bridge, exits one client while the other streams and reconnects. No owned-process cleanup touches the borrowed process or foreign browser registration.
2. A send is accepted remotely but the acknowledgement is lost. Reopening and restoring the queue does not send a second copy automatically. A late approval cannot approve another turn.
3. An old conversation includes Android WebView blocks, video, a multi-file Mini App and a system link. Desktop shows safe representations without executing anything. Opening ordinary chat does not require an extension.
4. A remote workspace contains paths that resemble local files. Switching profile while a save, tool result or checkpoint is pending cannot write to the wrong host.
5. The OS denies microphone, keychain, file, browser or notification access. No silent substitute weakens protection. Unrelated chat stays available.
6. An update is interrupted during a database migration. The previous reader remains recoverable with its matching original profile copy. An older program never writes a newer schema without compatibility evidence.
7. A packaged desktop client starts with no Android SDK, IDE, independently installed JDK or VS Code. Missing optional agents produce actionable setup guidance. Each artifact contains the integrated bridge. No user-side Go compiler is needed.
8. An Android installation upgrades with long chats, customized Settings, hidden chats, private data, scheduled actions and Mini Apps. No persisted key, searchable row, provider grant or device-only destination disappears.

## Completion decision

- All user-required workflows and platform boundaries have owners and outcome evidence, including OS-specific limitations. Missing required hardware or missing verification keeps acceptance pending.
- All four applicable product columns and standalone headless results are resolved. Major security, stability, data-loss, phone performance and permission regressions block completion. No missing desktop portable functionality is concealed by a capability flag.
- Packaging ownership and rollback have been reviewed. Client and integrated bridge versions must be compatible. No VS Code installation or simultaneous Android publication is required. No publication is implied by marking a phase complete.
- The closing handoff records what changed, what deliberately stayed platform-specific, what was measured and what remains unknown.
