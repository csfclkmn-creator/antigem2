# Standalone Linux server

[Device Link](README.md) · [DL08 handoff](DL08.md#source-handoff) · [Trust](TRUST.md) · [Migration](MIGRATION.md)

**DL08–DL09 source instructions for an operator-controlled trial.** Existing installations still use the [current server guide](../remote-server.md). Keep the original profiles and recovery access. Packaged app navigation, live VPS acceptance and independent security review are pending.

The matching Linux `agy_ide_bridge` runs without a desktop, Kotlin process, VS Code, SSH daemon or account service. A phone can use the lightweight Link client without local agents or a hub. After pairing, connectivity probes are available. Connection diagnostics and [named reads](#grant-a-named-read) require separate grants. Agent execution, arbitrary forwarding, maintenance, terminal, transfer, screen, clipboard, microphone and camera remain unavailable over Link. Project updates return only to the requesting peer. No hardware or browser callbacks are registered. Future callbacks require a named, currently authorized companion. Never give an agent the operator account as a remote tool.

## Prepare the host

1. Keep an independent recovery channel such as the provider console. Verify the operator-approved Linux artifact for the host CPU against a trusted signature or digest. Use a dedicated unprivileged account, a stable working directory, trusted executable paths and a private writable absolute HOME owned by that account. Keep the program and supervisor configuration outside writable workspaces. Use a synchronized clock.
2. Choose a fresh canonical lowercase profile UUID. Create separate canonical absolute directories for state and installation keys, each owned by the service account with mode 0700. Keep them short enough for the Unix socket at `STATE/PROFILE.admin` (at most 107 path bytes). Keep both outside workspace trees. Exclude keys from ordinary exports and protect backups. The P-256 file is unencrypted at rest and relies on OS access controls. A copied key and matching state can impersonate the installation.
3. Stop the service before provisioning. As the service user on a private unrecorded terminal, use the offline command below with the chosen paths and UUID. Enter `create` once, then a local display name. Record the public fingerprint privately, then `quit`. Use `load` for later inspection. The daemon never creates a missing signing identity.
4. Retain the existing local bridge credential separately. The service creates a missing token exclusively in `$HOME/.antigem_bridge/csrf_token.txt`. It expects an owner-only 0700 directory, regular single-link 0600 file and 12 ASCII letters, digits, hyphens or underscores. Fix a bad owner, mode or damaged credential offline. Never supply secrets in argv or copy the token to a Link client. The operator key, pin and policy files also require regular single-link 0600 storage.
5. For selected agents, provision the CLI and complete the provider's supported headless login separately under the service account. Keep provider credentials in its protected store. Check backend sandboxing and tool approval settings independently. An executable on disk says nothing about account validity or the reach of its tools.

```sh
/opt/antigem/agy_ide_bridge --link-console /var/lib/antigem/state /var/lib/antigem/keys "$PROFILE"
```

## Supervisor and configuration

Example [systemd service](https://man7.org/linux/man-pages/man5/systemd.service.5.html) for a private interface. Substitute the assigned address, local UUID and approved paths. Set memory, task and file ceilings for the workload and choose private journal retention with the operator. The values here are examples pending VPS measurements. There is one service owner per profile and an exclusive lease on the installation key.

```ini
[Unit]
Description=AntiGem Device Link
After=network-online.target
Wants=network-online.target
StartLimitIntervalSec=120
StartLimitBurst=4

[Service]
Type=exec
User=antigem
WorkingDirectory=/var/lib/antigem
Environment=HOME=/var/lib/antigem
Environment=PATH=/usr/local/bin:/usr/bin:/bin
UMask=0077
NoNewPrivileges=yes
LimitCORE=0
MemoryMax=1G
TasksMax=128
LimitNOFILE=1024
StandardInput=null
StandardOutput=journal
StandardError=journal
ExecStart=/opt/antigem/agy_ide_bridge --headless --headless-agents=none --link-state /var/lib/antigem/state --link-identity /var/lib/antigem/keys --link-profile 56389884-2ef9-41cd-8ef2-bd14a3210823 --link-bind 10.20.0.7:4242 --bind 127.0.0.1 --tz UTC
Restart=on-failure
RestartSec=15s
RestartPreventExitStatus=2
TimeoutStopSec=30s
KillMode=mixed

[Install]
WantedBy=multi-user.target
```

- The operator registers and enables the service with the host supervisor. Use supervisor stop or restart for process administration. SIGTERM and interrupt drain Link and HTTP, stop the selected managers and owned hub, then release the leases. A crashed process loses sessions and tickets. A new owner can reclaim its stale operator socket under the lock. Never delete a busy lock.
- Require a literal unicast or loopback `--link-bind` and nonzero port. Bracket IPv6 and include a zone for link-local IPv6. No wildcard, DNS bind, unsolicited discovery or firewall changes. The bridge uses a literal loopback `--bind` and `--port` (defaults 127.0.0.1 and 1234). Explicit values override BIND and PORT. A wildcard inherited without an override fails. Keep the hub port (default 1235) and bridge and Link numbers distinct. Omitting `--link-identity` retains the earlier UDP reservation only, with no pairing, live console or peer service.
- `--headless-agents=none` requires no workspace. For local agents choose a comma-separated subset of `agy,claude,codex,opencode,dsh`. Use absolute `--bin` for agy or `--claude-bin`, `--codex-bin`, `--opencode-bin`, `--dsh-bin` for the other selected agents. Otherwise resolution uses PATH then `$HOME/.local/bin`. Only a selected, present agy starts automatically, with patching disabled. It refuses to adopt an occupied port. Use `--no-telemetry` for the existing hub Clearcut proxy. Other local managers start work on demand. Keep all agent ports private.
- Repeat `--headless-root=rw:/srv/work` or `--headless-root=ro:/srv/reference` for up to 16 existing accessible, canonical, non-overlapping roots. `--dir /srv/work` is a single writable root and cannot be combined with those flags. Selected agents need a writable default, the first rw root. No cwd or WORKSPACE_DIR discovery. Exclude HOME itself, private state, keys and credential directories. These declarations bound the linked project list. They confer no peer access and cannot sandbox a local CLI. Use OS isolation for untrusted content.
- Set one location with `--tz` or a seconds offset with `--tz-offset` within ±14 hours. Otherwise use TZ or TZ_OFFSET, default UTC. Ambiguous or invalid settings fail. No token display, runlog file, payload recorder, interactive login or hub prompt. Service diagnostics are limited to startup JSON and safe errors. The local operator can inspect the latest 32 permission outcomes in memory until the listener closes. Treat supervisor and third-party agent logs as private.

### Readiness and failures

Supervisor execution alone does not establish peer readiness. Wait for the JSON startup line with `ready` and `peerReady` true, check the actual route from an enrolled client, then use the live console for current status. The local HTTP health endpoint reports only bridge readiness. `GET /api/status` and selected local manager routes require the existing framed token header. Never publish or proxy these ports. The dedicated service mux omits terminal, debug, file explorer, web proxy and shutdown handlers.

| Health | Operator action |
|---|---|
| `healthy` | Bridge and peer listener ready with no detected agent problem. Check actual agent authentication before use |
| `degraded` | Check `peerReady`, the offline hold, hub startup, process exit and port conflict. Recheck after startup |
| `agent_missing` | Check selected executable paths and permissions. Provision separately and restart deliberately. Link can remain available |
| `incompatible` | The optional `--headless-version` exact bridge version differs. Startup exits 2 before token or listener activation. Check the approved artifact and protocol range |

Invalid launch settings and local credential errors exit 2. Listener, lease, operator and renewal failures exit 1 with bounded retries under the example unit. Stop retrying while repairing private storage or a hold. The short-lived TLS delegation renews after draining sessions at expiry. A changed or inaccessible key interrupts service. Check the fingerprint independently before restarting.

## Connectivity options

| Deployment | Reachability | Operator responsibility |
|---|---|---|
| Private LAN or private VPN | Peer can route to the selected private host | Bind that interface. Restrict inbound policy and enter the manual address |
| Direct headless endpoint | One configured UDP port for QUIC | Review exposure first. Restrict source networks, security groups, firewall, NAT and IPv4/IPv6. Keep internal endpoints local |
| UDP blocked | Add `--link-tcp` and permit fallback on the client | Allow TCP separately on the same numeric port. Only a silent UDP handshake qualifies. Keep TLS, pins and permissions unchanged |
| Unreachable network | No reachable direct route | Use a private VPN or arrange an explicit reachable endpoint. Relay and rendezvous remain future work |

## Enroll and inspect

Run the following as the same unprivileged service account on a private terminal with no recording. The live control socket is mode 0600 and checks [Linux peer credentials](https://man7.org/linux/man-pages/man7/unix.7.html) at both ends. Any program with the same OS authority must be trusted. One operator session at a time, five minutes maximum. Reopen to refresh effective configuration.

```sh
/opt/antigem/agy_ide_bridge --link-admin /var/lib/antigem/state "$PROFILE"
```

1. Check the profile, effective listeners, versions, agents and roots. Enter the server display name and match the local fingerprint. Use `list`, `sessions` and `permissions` to inspect known devices, active connections and grants.
2. Enter `invite` for one 120-second window. Optionally append a Unix guest expiration within 24 hours. Transfer the full signed offer privately to the requester. Follow the [DL03 review](DL03.md#enrollment-contract), return the signed request through `review CODE`, compare both full fingerprints independently and enter `approve ID` with the requester fingerprint. Return the signed receipt for requester completion. Use `cancel` or close the console to abandon an incomplete exchange. Keep all codes off shell commands, logs and screenshots. Enrollment travels out of band. There is no public pairing endpoint.
3. Connect to the manual address with the verified pin. Confirm a probe, then verify denial of the connection diagnostic. For a permanent peer, `allow-status ID` grants only connection age and TLS resume state. Check that read before considering anything else. Each client needs separate enrollment and authorization. `deny-status ID` withdraws the read. `revoke ID` cancels that connection and invalidates future access. A disconnected phone needs no network notification for this to take effect.
4. Use `offline` to drain all Link traffic while keeping local HTTP and agents alive. It places a durable profile hold. Stop the service for recovery. With `--link-console`, `load` the original identity, check `list` and `permissions`, reapply any unconfirmed revocation, then enter `enable-link` and `quit` before a deliberate restart. A failed disk write can prevent even the hold from persisting. Keep the supervisor stopped and inbound traffic blocked until storage and revocation are verified.

## Grant a named read

Use the live console with a connected, permanent v1.1 peer. Check the peer fingerprint with `sessions` and inspect `services` locally. Each line shows the operation, numeric slot, quoted local target and resource ID. Check the exact target again after any configuration change. A slot alone grants nothing.

- `allow-service ID device.metadata 0` allows runtime role, OS and bridge version. Each permitted service also supplies its build version for compatibility.
- `allow-service ID agent.status SLOT` allows the running flag of that manager. Only configured managers with an available binary at startup are eligible. No process start, login, conversation data or agent command.
- `allow-service ID project.list 1` allows the names and opaque IDs of immediate project directories under the first configured root. Use the desired slot from `services`. Either ro or rw roots can be listed. Even rw conveys no write authority. For a server with agents disabled, explicitly configure a root before expecting a project service.
- `allow-service ID project.watch 1` independently authorizes the same snapshot and subsequent changes on refresh. Treat this as ongoing disclosure of project names. The subscriber may unsubscribe and reopen while the grant remains active.

Substitute the full peer fingerprint and the exact operation and slot. Inspect `permissions` and match the resource ID against `services`. Use `deny-service ID OP SLOT` to remove that grant immediately. Verify denial from the same client. These grants end on disconnect, restart or credential renewal. Recheck the peer and root before granting again. `deny-status` affects only the separately persisted diagnostic. To end everything for that peer use `revoke ID`. Use `offline` if the result is uncertain.

## Migration, update and rollback

- Stage a separate private profile and endpoint. Retain old SSH and independent terminal profiles, credentials, roots, journals and queued work. No automatic bind, pairing import, public proxy, app install or tmux takeover. Do not run two owners of the same agent state. Keep using the existing path for workflows without linked handlers.
- Drain work and stop the affected owner. Capture a consistent protected snapshot of data and journals, record the current revocations and keep the signing key separate. Verify the approved replacement and compare its `--mode-json` build version with the intended version and its documented [v1.0–1.1 range](PROTOCOL.md#scheduled-streams-v11) with the clients. Update the supervisor path and version requirement deliberately. Recheck identity, denial, permitted read and current state after reconnect. Reconcile uncertain operations before restoring subscriptions. Never replay a command on timeout.
- For rollback stop the new owner, select the last compatible verified binary and restore only compatible data while preserving subsequent user work. Keep the newest trust decisions, holds and revocations. An older binary may ignore a hold. Block inbound access independently before rollback. Never restore a stale roster over newer denials. Restart with fresh session keys. If trust is uncertain, keep Link closed and pair afresh.
- For a lost or compromised identity, stop the service and revoke the old fingerprint at every peer. Recover a known-good protected original only if safe. Otherwise use the offline console's explicit `RESET` for an existing key, or `create` for a missing key. Verify the new fingerprint and enroll again. Old pin and grant files remain separate. A stopped host needs the independent operator channel.

## Operational acceptance

See [DL08 evidence](DL08.md#evidence-to-record). A fresh supervised VPS, reboot, real clients, adverse networks, credential and disk failures, signed update and rollback remain open. Carry simultaneous project writes and transfer interruption to the phases with those handlers. Keep the old guide until migration acceptance.
