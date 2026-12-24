# Kotlin, Go and platform boundaries

[Guide](README.md) · [Source map](SOURCES.md) · [Scope](SCOPE.md)

## Device Link runtime

Read the [bridge design](../device_link_guide/ARCHITECTURE.md), [protocol](../device_link_guide/PROTOCOL.md) and [trust policy](../device_link_guide/TRUST.md). The bridge now includes pkg/devicelink. One binary per platform provides a local agent host, a lightweight Link runtime or a standalone service. Kotlin exposes platform capabilities through a private adapter. The headless service never starts Kotlin. Preserve local agent contracts and implement named remote operations. Do not mirror the entire HTTP mux or forward arbitrary ports.

## Direction of dependencies

Names below are proposed roles, not a requirement to split every role into a new Gradle project. Keep existing useful module names. Add a module only when both consumers or a real isolation need justify it.

```mermaid
flowchart TD
    A[Android app] --> U[Shared Compose presentation]
    D[Desktop JVM app] --> U
    A --> K[Shared Kotlin JVM sessions and services]
    D --> K
    U --> P[Portable presentation state and commands]
    K --> P
    K --> E[chat-engine]
    E --> M[chat-models]
    M --> W[wire-proto]
    E --> L[i18n-core]
    M --> L
    A --> N[Android Views, services and JNI]
    D --> H[Desktop OS integrations]
    K --> B[Local agent contracts]
    K --> I[Private Device Link adapter]
    I --> G[Go bridge with pkg/devicelink]
    B --> G
    G <-->|Authenticated QUIC or TLS fallback| R[Paired bridge]
```

- Keep [app](../../app/build.gradle.kts) as the Android application and composition root. Own Activity, AndroidViewModel, system integrations, Android startup, render effects and platform UI there. Keep Android-only dependencies including Termux, Sora and native libraries out of desktop configuration.
- Add desktopApp as a JVM application using Compose Desktop for all three OSes. OS adapters supply data roots, file dialogs, native host IPC, key storage, notifications, external URLs, shell execution and optional hardware APIs. Prefer one JVM implementation where behavior matches. Keep OS detection centralized.
- Shared Kotlin JVM libraries can be consumed by Android and desktop when they use the Android-supported subset of JDK APIs. Language toolchain and available runtime APIs are distinct. Check minSdk 24 and existing desugaring. Never introduce java.awt, Swing, java.desktop or unrestricted newer JDK APIs into phone code.
- Use Android and desktop targets in a shared UI library where the pinned build permits. Common Compose code can see only dependencies offering compatible common metadata. A JVM JAR is **not** automatically visible in commonMain. Do not import generated JVM Wire classes, java.io.File or java.util.UUID there.
- Choose the smallest viable boundary per component. Share portable UI models in common metadata when genuinely portable. For a JVM-heavy composable that consumes existing objects, a single physical Kotlin source directory can be compiled in both Android and desktop platform source sets with appropriate target dependencies. Include it once per target, explicitly declare its Gradle inputs and avoid duplicate class owners. This allows sharing without rewriting the whole model layer.
- Another option is small presentation interfaces implemented by existing objects, or stable UI snapshots cached at the actual update boundary. Avoid copying an entire history on each emission. Do not create two persistent forks of ChatScreen or one giant platform interface.
- Keep shared logic independent of UI. When a repository imports MainActivity, ui.browser, BuildConfig, L, R, Toast, a static singleton or Context, identify the actual need first. Move pure helpers down, supply values or callbacks at construction and keep privileged effects in the host. Keep constructor and package compatibility while old callers remain.

## Build facts and decisions

The following is a source snapshot, not a resolved dependency graph. Review [catalog](../../gradle/libs.versions.toml), [root settings](../../settings.gradle.kts), [wrapper](../../gradle/wrapper/gradle-wrapper.properties), [Wire](../../wire-proto/build.gradle.kts) and [strings](../../i18n-core/build.gradle.kts) at phase 01.

| Existing input | Decision before sharing |
|---|---|
| Kotlin 2.5.0, AGP 9.5.1, Gradle 9.6.1 | Kotlin's [KMP compatibility table](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html) reviewed during planning listed AGP through 9.4.1 for this Kotlin line. Outside the range means unconfirmed. Do not downgrade Android solely for desktop. Isolate JVM work until a compatible combination is established. |
| Android app and library plugins, Java 17 compatibility and JDK 21 toolchains in library modules | Preserve existing bytecode targets and AGP Kotlin behavior. Use the [Android KMP library plugin](https://developer.android.com/kotlin/multiplatform/plugin) only for actual multiplatform libraries. It does not replace the application or NDK build. |
| Compose BOM 2026.11.01, Material 3, icons, UI tooling | Keep Android BOM and compiler behavior. Check [Google artifacts selected by CMP](https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html) against the actual Android resolution. Keep previews, Android instrumentation and debug-only tooling separate. |
| Miuix 0.9.5-rc06, seven explicit -android dependencies | Retain the Android variants. Confirm exact desktop artifacts and matching APIs for core, UI, symbol icons, squircle, material, glass and blur. [Upstream Miuix](https://github.com/compose-miuix-ui/miuix) support alone cannot prove pinned version parity. |
| Lifecycle 2.10.0, Navigation 3 1.0.1, NavigationEvent 1.2.0 | Use compatible [ViewModel](https://kotlinlang.org/docs/multiplatform/compose-viewmodel.html) and [Navigation 3](https://kotlinlang.org/docs/multiplatform/compose-navigation-3.html) APIs only where needed. Existing WindowHistory is meaningful application behavior. Retain it. AndroidViewModel, Activity Compose, SavedState view tree, Core KTX and SwipeRefreshLayout remain platform integrations. |
| Coroutines 1.10.2, serialization JSON 1.7.3, DataStore 1.1.1 | Share supported primitives. Supply a desktop main dispatcher. Separate DataStore file creation from Context delegates. Preserve Android's persisted keys. Review [KMP DataStore](https://developer.android.com/kotlin/multiplatform/datastore). |
| Wire 7.0.4, OkHttp and SSE 4.12.0, Okio | Use JVM-compatible service libraries. Keep schema and both existing version forces under review. Resolve transitive mismatches before exposing a JVM binary. Avoid changing transport libraries in the same move. |
| JSch, Bouncy Castle, Jsoup, Commons Compress, XZ, ListenableFuture | Retain JVM APIs where used. Check provider ordering, duplicate crypto implementations, native path assumptions, archive limits and desugaring. Android org.json behavior needs fixture comparison against a desktop implementation, particularly null, coercion and numeric precision. |
| Coil 2.7.0 and SVG | Keep Android loader. [Coil 3](https://coil-kt.github.io/coil/upgrading_to_coil3/) is a desktop candidate, with explicit network support and cache policy. Never load both into Android as a side effect. |
| Markwon ext-latex and Android JLaTeXMath | Keep Android drawables. Evaluate JVM math rendering, font coverage and license. Raw math source remains available on failure. |
| Sora 0.23.7, TextMate, Java, Termux module and terminal View | Android only. Evaluate JVM editor and terminal components independently. Preserve actual editing and terminal input rather than substituting external links. |
| LiteRT-LM Android 0.18.1 | Android deliberately excludes its JNI library for on-demand loading. Confirm [JVM distributions](https://github.com/google-ai-edge/LiteRT-LM/blob/main/docs/api/kotlin/getting_started.md), hardware and native artifacts per OS. |
| WebKit, Shizuku, WorkManager, Glance, AndroidX test, Espresso and desugar runtime | Retain Android-only source and test classpaths. Reuse JUnit and coroutine fixtures in compatible JVM modules. No desktop rendering engine in the APK. |

## Build details easy to miss

1. Android preBuild chains into version sync, ABI-specific bridge assets, script copying, Netcap, browser extensions and Mini App docs. Desktop must consume target-specific integrated bridge artifacts without triggering any of these tasks or writing into bridge sources. The existing Android hooks remain Android-owned.
2. ReleaseConfig reads version.json and derives app IDs and version channels. Do not reuse APK version codes as desktop installer versions without an explicit mapping. Preserve stable, prerelease, debug and x86 side-by-side behavior.
3. Keep one input for English strings and one schema tree. Retain app task aliases. Generated changelog uses version history. Handle shallow or archive checkouts explicitly. Never copy Android build outputs into desktop source.
4. Search scans Kotlin text. Change source roots before moving rows. Keep stable row IDs, literal parser conventions and generated type visibility. Resolve module cycles between generated index, SettingsSection and app-only labels before extraction.
5. Keep Kotlin internal visibility, opt-ins, extension imports, package-qualified reflection, serialized names, proguard rules, resource IDs and manifest class references in the move plan. Tests in app may depend on module-private symbols. Move fixtures with the owning code where needed.
6. Do not copy all Android assets to desktop. Inventory icons, fonts, localization and licenses individually. Keep resource lookup stable in packaged JARs and read-only installation folders. Check case-sensitive resource names.
7. Preserve preview, debug, unit and instrumented source sets. A source-only move does not establish generated-source, compiler, R8 or runtime compatibility.

## Ownership contract

| Lifetime | Owns | Ends when |
|---|---|---|
| Process | bootstrap, app resources, shared connection registry, bounded pools | actual application exit |
| Profile | credentials, trusted peer identity, connection generation, project identity, tool grants | profile changes or disconnect |
| Chat owner | store, backend scope, subscriptions, queues, memory and drafts | real session release, not recomposition |
| Window | navigation, focus, layout, overlays, dialog state | actual window disposal |
| Visible content | animation, viewport observers, input, active selection | screen disappears or item leaves composition |
| Background job | run, task, model request or transfer and progress | confirmed completion, explicit stop or policy-driven shutdown |

For each boundary specify who creates it, who cancels it and whether it can outlive the screen. Reuse the phone's process-scoped ChatViewModelHolder. Do not let a window rebind an agent mid-turn. Retain lightweight immutable identifiers across process restoration. Reconcile pending state with the actual owner before replaying anything.

## External browser

The Kotlin desktop app supplies the peer currently provided by the existing desktop integration. The user-installed extension talks to the registered com.antigem.browser_bridge native messaging host. The host relays messages over a per-user Unix socket on macOS/Linux or a named pipe on Windows. Kotlin speaks the host-side application protocol on that endpoint. Do not send browser-native framing directly to the local socket. Respect existing message framing and chunk boundaries.

Preserve the native host and extension contract. Confirm endpoint naming, ownership, protocol version, chunk assembly and timeout behavior from the existing contract before implementation. Support clean native-host registration without VS Code and handle stale registrations on migration. When routing is exclusive, show a visible busy status instead of hijacking the session. Keep host registration ownership separate from client selection. Never silently open a TCP fallback. The normal system URL launcher needs no extension.

## Reuse rule for future work

Add a domain operation once, then expose one UI action. Implement the smallest platform effect only where it differs. A new agent needs capabilities, a client, a backend, transcript fixtures, queue and tool behavior, preferences, settings search, lifecycle and rollback. A new rendered block must define Android, desktop, accessibility, copy and unsupported cases before registration. Log any platform fork and why retaining it protects users.
