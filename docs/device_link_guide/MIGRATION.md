# Transition from SSH and VS Code connectivity

[Guide](README.md) · [DL29](DL29.md) · [Standalone server](SERVER.md)

**Release decision** — the new AntiGem release requires the integrated Device Link protocol for app-to-app and app-to-server connections. Retire the VS Code extension connectivity path and old transport rather than maintaining two permanent systems. Do not delete the VS Code project, uninstall user software or publish a retirement announcement as part of the migration code change. The browser extension is a distinct product dependency and continues to operate independently.

## Responsibility map

Use the [DL00 source inventory](DL00-inventory.md) for the current endpoint defaults, profile overrides, queue hazards, identity scopes and 32-bit delivery decision.

Paths under data and ui are relative to [the Android Kotlin source root](../../app/src/main/java/ai/antigem). Study the current [PC pairing](../connect-to-pc-protocol.md) and [server guide](../remote-server.md) for prior behavior. Their claims do not describe the new protocol.

| Existing owner | Destination and required decision |
|---|---|
| data/pc/PcConnect, PcPairingCrypto and ui/pc/ConnectPcScreen | Replace legacy discovery, one-way pairing and PC override with the paired-device dashboard. Old names and addresses are untrusted suggestions |
| AuthPreferences, ServerDraft, ServerApply, ServerProfiles and ServerProbes | Version the profile store. Keep the previous configuration readable for migration. Validate a new peer separately and switch only after confirmation |
| RemoteServerManager local forwarding of bridge and hub | Named remote operations, scoped to authenticated resources. Keep local clients and server-owned tokens private |
| Reverse forwarding to AndroidLocalBridgeServer | Explicitly authorized device callbacks, tied to a companion and active grant. A server cannot assume an always-on phone |
| Custom forwards and legacy direct server URLs | Present what is changing and any unsupported uses. Do not translate generic tunnels to privileged capabilities or expose raw servers |
| Remote setup, SFTP, start, update and shutdown | Owner-directed install and signed update, service supervision and separate operator recovery. No implicit remote administrative grant |
| SshSessionFactory, SshSessionManager and standalone terminal settings | Remove app transport use. Audit independent SSH terminal, device and administrative consumers before removing a dependency. Preserve user-managed SSH configuration and unrelated credentials |
| Android local server, chroot and app asset tasks | Deliver integrated artifacts per ABI, preserve Termux and existing script behavior. Support remote-only clients without full environment setup |
| ChatSessionStore, QueueFiles, hidden/pinned chats, tails, project settings, checkpoints and uploads | Map to a verified resource owner and workspace. Separate duplicate IDs, hold uncertain sends, keep the original draft and preserve unresolved mappings |
| Browser native-host registration and existing extension | Provide standalone per-user registration and native messaging from the integrated executable. Detect stale ownership and request repair without overwriting unrelated registrations |
| SettingsSection, SettingsAvailability and generated search index | Change old destinations, routes, onboarding, links, diagnostics and search together. Preserve old IDs only to redirect safely. New static controls use literal searchable tags |
| Current server docs, pairing guide, app help and setup screens | Publish accurate upgrade, refusal and recovery guidance at the actual release. Clearly label any retained historical instructions. Do not advertise new flags before implementation |

## Sequence and data safety

1. **Inventory.** Capture the existing operating mode, currently effective host including overrides, saved inactive server values, project roots, custom routes, pending mutations, independent SSH uses, 32-bit clients and owner of every long-lived task. Never put credentials in the log.
2. **Provision.** Prepare trusted integrated binaries and a rollback bundle for each operating system. For VPS upgrades keep an operator access path independent of the application. Confirm the service can restart without an existing Link connection.
3. **Enroll.** User pairs each host afresh. Confirm new identity, profile and workspace mapping. Do not infer equivalence from IP address, port, nickname or remembered SSH credentials. If two candidates match, preserve both until resolved.
4. **Stage.** Copy only mapped non-secret settings and versioned references into a reversible staging area. Pause outbound queues, finish or suspend verified transfers, flush notes and preserve dirty editors. Keep old data intact. Keep pending approvals inactive until the host confirms them.
5. **Switch.** After read-only validation, atomically select the new profile generation. Cancel old listeners and callbacks first. Ensure a failed activation cannot leave two owners of the same turn. Keep original histories visible if a peer is offline and label their age.
6. **Retire.** Remove automatic SSH bootstrap, app port forwarding, legacy PC overrides, dependency on VS Code installation and active old transport UI. Stop exposing obsolete search and MCP entries. A new client confronted by an old server explains the required upgrade. No silent fallback, automatic remote installs or permanent compatibility proxy.
7. **Clean up deliberately.** Explain leftover SSH authorizations and old credentials to the operator. Never delete unrelated authorized keys, registered hosts, backups or projects. Make destructive cleanup explicit and separately scoped. Uninstalling one component must not break another owner's installation.
8. **Recover.** On interruption use the last committed generation. An ambiguous mutation stays paused until reconciled. For a rollout reversal restore the previous compatible app and profile snapshot through the release owner. Retain the newest revocations and protect any newly created user work.

## Cutover checkpoints

DL29 prepares and implements retirement in the release candidate. DL30 validates the packaged upgrade, including an old VS Code registration and a fresh device. Phase 43 records the decision. No automatic publication or deletion follows. A blocked architecture, unresolved mapping or inaccessible headless operator recovery remains a release issue until resolved.
