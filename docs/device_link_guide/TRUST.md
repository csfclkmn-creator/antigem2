# Consent, privacy and recovery

[Pairing](DL03.md) · [Host enforcement](DL06.md) · [Assurance](DL28.md)

Treat the LAN, discovery replies, relay and received documents as untrusted. Defend against a lost phone, malicious or outdated peer, a compromised tool session, misleading file metadata, replay, accidental exposure of a headless service and local users sharing a computer. Do not promise protection after complete compromise of the owning OS.

## Enrollment

1. Require a user or local operator to open a short pairing window. No persistent default pairing code. Display only minimal public discovery metadata.
2. Use a reviewed QR invitation protocol with single-use randomness and authenticated host binding. For short typed codes choose a maintained, reviewed PAKE implementation and explicit confirmation. Limit lifetime, attempts, concurrent invitations and retries. No homegrown cryptography or raw PIN-derived long-term key. Document library compatibility and review before shipping.
3. Confirm the intended two identities on trusted local surfaces or through the headless operator flow. Show meaningful device names and verification information, including mismatches. Do not copy the legacy SSH trust store.
4. Persist long-term peer identity separately from grants, addresses, session tickets and device display names. Protect private keys with platform facilities and explicit headless access controls. Make secure storage failure visible. Never silently substitute public files or opaque logging.
5. Establish a mutually authenticated session over the approved transport. Bind actions to the verified identity and session. Disable early application data. Recheck revocation before allowing a resumed session.
6. Changing identity, restoring a clone or losing a key requires explicit recovery or a new pairing. Rename is harmless. Guest relationships expire even while offline. Do not export usable credentials through ordinary profile backups.

## Authorization model

A request is allowed only when the host supports the operation, the peer is authenticated, the specific actor has a current scoped grant, the resource belongs to the selected host, OS permission is active and any required live consent is present. Apply this on every path, including local IPC, remote streams, reconnects, deep links, notification actions and agent tools. A denied request reveals no additional private inventory.

| Capability | Grant scope and default |
|---|---|
| Device status | Basic connectivity after pairing. Detailed diagnostics and activity opt-in |
| Chat | Separate read, write, attach, manage and approve. Scope to account, agent, workspace and session. Reading a conversation never authorizes tools |
| File delivery | Ask for each receipt by default. Optional bounded auto-accept into a chosen inbox per peer and type. No listing permission |
| Files and sync | Separate list, read, write, replacement, deletion and sync per root. Confirm conflicts and destructive changes. No raw path authority |
| Clipboard and links | Explicit offer first. Separate sync and history. No protected content by default. Opening a URL requires intent |
| Notifications | Separate selected app, preview, dismiss and reply. Never transfer raw action handles, password or OTP content deliberately |
| Terminal and development | Separate scoped live PTY, command, build, deployment, agent, Git and restore actions. Show the actual target. Agent commands do not inherit a human's terminal grant |
| Mouse and keyboard | Active receiving user, explicit time-limited lease, visible indicator, cancel and local override. No unattended remote input |
| Screen and media | Independent view, control, camera, microphone, playback and screenshot decisions. Reconfirm capture and surface changes. No invisible recording |
| Power and system actions | Separate allowlist. Explicit confirmation for consequential operations. No unrestricted remote system administration |
| Rules and agents | Per-rule and per-tool actor identity, owner, budget and expiry. No hidden relay, access to private vault, blanket clipboard or approval inheritance |
| Browser | Independent user-installed extension consent. Device Link never exposes its native host socket or all browser tabs to peers |

Some agents can themselves run commands. A grant to prompt a powerful agent can indirectly authorize actions. Treat this as a privileged capability, preserve backend sandboxing and approval policy, display the agent's effective reach, and withhold remote access if the requested boundary cannot be enforced.

## Enforcement points

- Screen and input require both host-side authorization and the relevant OS adapter's consent. A disconnected phone UI cannot approve a pending request. A headless host advertises only actions with a real policy owner.
- Use nontransferable resource handles and resolve paths against a current root grant at the point of use. Check link traversal, drive aliases, normalization, archives, conflicts, free space, source changes and permissions. Keep partially received bytes outside public folders until validated.
- Keep transport credentials, local bridge token, OAuth credentials, hub CSRF, legacy SSH identities and one-time pairing evidence separate. Never expose raw internal endpoints, arbitrary port forwarding, debug reporting, admin shutdown or secret-bearing logs through the Link protocol.
- Provide visible active sessions and an emergency stop independent of the network. Release held input and hardware, cancel pending prompts, remove subscriptions and invalidate session generations locally. Recheck authorization at the commit boundary for delayed jobs. Report already committed work honestly.
- Revoking a peer does not automatically delete files it already received. Explain the difference between disconnect, pause, revoke, erase local history and delete user data. Do not erase another device remotely as a side effect.
- Keep redacted metadata only for a documented retention period. Logs may include peer alias, capability, timestamps and outcome. Omit clipboard contents, messages, notification bodies, input, pairing data, transfers, file paths and raw tokens. Review crash and network diagnostic paths independently.
- Require explicit review of pairing, authentication, migration, OS permissions and internet-facing modes. Keep unsupported sensitive paths unavailable until their consent and teardown behavior is demonstrated.
