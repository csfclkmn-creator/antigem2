# Device Link in everyday use

[Guide](README.md) · [Permissions](TRUST.md) · [Settings ledger](../multiplatform_guide/SETTINGS.md)

## Entry and availability

Give Device Link an independent entry in the main product, share target and supported desktop tray. It must work before the first agent setup. The dashboard distinguishes This device, Trusted, Nearby, Transfers and Active control. A device card opens its actual capabilities, connection route, permissions and history. Do not broadcast usage details to nearby devices.

| Mode | Discovery and connections | Phone expectation |
|---|---|---|
| Off | No Link listener, discovery, persistent observer or outbound route | No Link runtime just for a remembered peer |
| On demand, default | Explicit open, share, pairing or accepted session | Stop work when the requested session and any permitted transfer finish. A sleeping phone may be unavailable |
| Always available, opt-in | Maintain only approved availability under OS policy | Show ongoing activity and stop controls where required. Explain sleep, permission or background restrictions. Never promise uninterrupted reachability |

Receiving while the app is closed depends on enabled availability. An offline transfer is queued on the sender with an expiry, without automatic cloud storage. Explicitly show the difference between offered, waiting, accepted, transferring, verifying, received, declined and failed. Explain when the user must reopen or reselect a source.

## Interaction journeys

| Starting action | Expected experience | Failure or privacy path |
|---|---|---|
| Share gallery items to laptop | System share → AntiGem → paired laptop → preview and send. Receive into the selected inbox with reveal and recent transfers | Distinguish waiting for consent from an offline device. Never resend successfully delivered items on multi-recipient retry |
| Send folder to phone | Native share action or drop onto device. Show aggregate size and progress, resume after Wi-Fi loss | Show individual conflicts, insufficient space and expired grant. Never overwrite blindly |
| Continue writing code | Send a snippet or explicit clipboard offer, paste as text or pin locally | Never execute pasted commands. Provide explicit action when Android background clipboard access is unavailable |
| Move a chat | Continue from another device opens the host's current thread and restores allowed context | Active request remains with original host. Resolve newer draft or approval conflicts visibly |
| Control a computer | Pick host → request trackpad or keyboard → local host consent → visible controller and stop | No need to capture screen. Refused controls do not affect transfers |
| Present slides | Choose current presentation → next/previous, pointer and timer. Optional notes or preview via authorized application | Stop on unexpected target changes. Do not type shortcuts into another app |
| Reply to a notification | Display selected source and freshness, type reply, confirm through original platform action | Expired, protected or missing actions become unavailable. No silent relay of authentication messages |
| Insert from phone | Pick camera, scan, gallery, recording or QR → phone review → attach to exact desktop draft | If the target moved, ask where to save. Never open a scanned URL automatically |
| Help a remote user | View-only invite, OS surface picker, local indicator and stop. Separate temporary input request | Disconnect ends assistance. Reconnection requests fresh consent |
| Monitor distributed work | Show host-specific status and approvals. Review diff, request authorized action, receive artifact, approve local installation | No accidental rerun, cross-host edits, silent installs or agent access to unrelated devices |
| Keep folders current | Select folder pair, direction and exclusions. Review first plan and later conflicts. Offer pause and restore | Inbox is independent. A missing disk never means delete every counterpart file |
| Use multiple screens | Arrange edges, choose trusted screens, transfer focus explicitly and restore local input on exit | Unsupported display drivers are identified before setup. Mirroring and extending remain different actions |

## Platform constraints

- On Android reuse existing incoming [share handling](../../app/src/main/java/ai/antigem/data/files/IncomingShare.kt). Preserve Chat attachment behavior. Follow the [system sharing model](https://developer.android.com/develop/ui/compose/sharing/send) and do not assume a temporary URI is readable after reboot.
- Android restricts [background clipboard reads](https://developer.android.com/about/versions/10/privacy/changes). Provide an explicit focused action. [Screen projection](https://developer.android.com/media/grow/media-projection) needs the platform's session consent. Map available background tasks to applicable [service types](https://developer.android.com/develop/background-work/services/fgs/service-types) and [timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout) for the actual OS and target SDK. Audit local-network and discovery permissions independently.
- On macOS, [Accessibility consent](https://support.apple.com/en-ie/guide/mac-help/mh43185/27/mac/27) is separate from capture, microphone and camera access. On Windows, [input integrity restrictions](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-sendinput) may prevent control of elevated windows. On Linux use approved [desktop portals](https://flatpak.github.io/xdg-desktop-portal/docs/doc-org.freedesktop.impl.portal.RemoteDesktop.html) where available and distinguish compositor capabilities. Never work around denied permissions.
- Expose capability-specific reasons such as host asleep, permission expired, update needed, unsupported compositor, control already in use or only available in the foreground. Always provide the useful smaller action, such as transferring a screenshot when live assistance is unavailable.

## Design and accessibility

Follow the repository [Settings design](../eta_ui_guide/08-settings/design.md) and [Alpha](../eta_ui_guide/08-settings/alpha.md) when changing Settings. Use grouped controls, title-only links, localized strings and literal search tags. Device records are user data and are not indexed. Keep permission warnings visible. Use local previews with no real control, media or network effects. For Eta visual work read the relevant phase and pinned source before choosing interactions. Preserve native focus, scrolling, touch, desktop shortcuts, right-to-left layout, reduced motion, screen-reader labels and an accessible stop action independent of gestures.
