# Using AntiGem for Android

## Getting around
Open the sidebar from chat to see conversation history. The gear opens Settings. Use search there to find a page or jump to a particular control. Search follows the app language. The reference uses English. A result may point to a prerequisite when a feature is off.
Use the navigation pills, bottom bar or page overview to switch between chat and tools. Back follows the pages you actually visited. In a floating chat, a shortcut opens in that window.

## Try the side handle
Open Settings → Chat & navigation → Navigation pills → Main pill & icons. Choose Right edge handle, then pick Half-moon or another shape under Handle design.
With Page icons only or Two pills selected under Tap action & overview, tap Try handle to open the sample. Tap an icon to highlight it without leaving Settings. Tap Collapse Switcher to see the handle again.

## Bottom navigation
Open Settings → Chat & navigation → Bottom navigation. Set Navigation style to Bottom bar or Both. Choose Floating pills to turn the bar off and return to your saved pills. This setting controls the main Android window.
Under Pinned pages and chats, choose at least three pages. You can pin every available page. Drag the handles to change their order. Try the bottom bar is a local preview.
Tap an icon to open a page. Swipe sideways to see more icons. To select by dragging, hold an icon first, slide across the row and release on the page you want.
In chat, the icons share the message box. The sidebar slides over them. Tap outside the three-dot menu to dismiss it before switching pages.
In Browser, use the upper row for browser controls and the lower row to switch app pages. Tap the tab count to see open web pages. The app icons stay below the tab overview controls.
Settings uses the full screen and hides both the bar and floating pills. Use Back to return.
To reach unpinned tools, tap with two fingers to open Pages. With TalkBack, focus a tab and choose Pages from its actions. To enable the gesture, open Settings → Chat & navigation → Navigation pills → Tap action & overview → Two-finger tap. Drag a page in the overview to change its order independently of the bar.
Turn off Hide with keyboard to keep the bar above the keyboard when space permits. Glass effects and Liquid glass follow Settings → Appearance → Glass & motion. The bar stays solid over private content and native editors, terminals and browser pages.

## Pin a chat to the bottom bar
With Bottom bar or Both enabled, long-press a conversation in the sidebar or open its three-dot menu. Tap **Pin to bottom navigation bar**, select an icon or **Choose picture**, then tap **Save**. Pictures are cropped to a square. Tap the new icon to open that conversation. Switch between pinned chats, then tap **Chat** to return to your last regular conversation or unsent draft. If there’s no regular conversation to return to, Chat opens a new draft. **Pin to top** only changes the sidebar order.

To remove a shortcut, long-press the chat in the sidebar or open its three-dot menu and tap **Unpin from bottom navigation bar**. The conversation and its sidebar pin stay in place.

Open Settings → Chat & navigation → Bottom navigation → Pinned pages and chats. Drag a handle to move a shortcut among the pages. Tap its icon to change it. Uncheck the chat to remove just the shortcut. Chats do not count toward the three required pages.

## Battery and background work
During setup, **Allow unrestricted battery use** is optional. Later, open Settings → Battery & background → Manage battery optimization. Approve Android’s request or select AntiGem in the system list. To undo it, return there, select AntiGem and enable optimization. Device administrator protection is separate.
If a reply stalls when you switch apps, also check AntiGem’s app info under Battery or Background power. On vivo, look for **Allow high background power consumption**. Settings → About & help → Troubleshoot offers the battery request when agents run on this phone. A connection abort can also come from a VPN or network change.

**Keep working with the screen off** gives agent replies, Teams work, on-device generation, Jarvis tasks and Read Aloud a CPU wake lock when you switch apps or lock the phone. **Keep the screen on during work** controls the visible display separately. Automatic timeout defaults to 10 minutes. The display timer starts when work begins. The background timer starts the first time you leave or lock the screen. Returning to the same work does not reset either timer. Finishing work or pausing reading releases its request.
For longer work, use **Hold a manual CPU wake lock**, **Acquire wakelock** in the ongoing notification or `termux-wake-lock`. Release it there or use `termux-wake-unlock`. The manual timeout defaults to one hour. Releasing a manual lock leaves independent work running. Both timeouts allow 1 minute to 24 hours. Use the minus and plus buttons for exact minutes. Confirm the battery cost above two hours.
The Wi-Fi performance lock can increase battery use. On Android 10 and later, low latency requires a Wi-Fi connection, a visible app and the screen on. Battery access and wake locks cannot guarantee that a phone will keep a process or network connection alive.

## Android stops child processes
If terminal programs or X11 are killed, open Settings → Battery & background → Open Developer options. If needed, enable Developer options by tapping Build number seven times in About phone. Look for **Disable child process restrictions** and turn it on if available. Turn the same switch off to undo it. This affects all apps and addresses process limits separately from background pauses.
For ADB, use **Device access** to connect to this phone, return and tap **Check ADB tools**. Choose **Turn off the limit** and confirm the device. The same action appears under X11. **Remove the ADB override** clears the relevant setting, including a custom value. It does not undo other DeviceConfig changes. Some phones may ignore or reset the override.

## Running commands
A counter above the composer shows commands running for at least five seconds in the selected chat. Tap it to see elapsed time and whether each command is in the foreground or background. When available, Stop targets that command. Stop turn interrupts the assistant and can affect other commands in the turn. A background command may keep running. Review the confirmation before proceeding.

## Checking command exits
Tap the tool count in chat to show the steps. Tap a command to inspect its output. **Ran command** with an amber exit code means the command returned a non-zero code. A search can return `exit 1` when it finds no matches. The **non-zero** count includes commands the agent moved past, even if it never retried them.

Check **Failed** for tool errors and commands left unresolved at the end of a reply. For long results, tap **Open full output** to read the complete result.

## Chat wallpaper
Chat starts with no wallpaper. Open Settings → Appearance → Chat wallpaper and scroll below Fade. Tap a scene to apply it immediately. The selected scene has a checkmark. Choose None for a plain chat or Follow light and dark mode for Mountain Mist in light mode and Nebula in dark mode.
Use Choose picture to pick a photo. AntiGem keeps a local copy that you can select again with My picture. Adjust Fade below the preview to make text easier to read. Photos and built-in scenes have separate fade settings. Soften the picture blurs the whole photo. For blur behind the chat controls, use Settings → Appearance → Glass & motion → Glass effects on a supported device.

## Preview pet actions

Open Settings → Appearance → Pets → Customize. Under **Try action**, tap any button to preview a reaction. Tap it again to replay it, or tap another button to switch reactions. For imported pets, **What it does while agents work** also lets you preview each animation state.

## New chat, agent and project
Start a new chat with the new conversation button or the sidebar. Choose the agent before sending the first message. A conversation keeps its agent. To enable a missing one, open Settings → Agents → Manage agents. Open Settings → Chat & navigation → Agent picker. Choose **Compact** for a menu or **Icon row** to switch agents directly. Swipe the row sideways for more agents. **Icon row colors** defaults to **Monochrome icons**. Choose **Color icons** to restore agent colors. The examples show both layouts without switching your chat. Status dots keep their colors in either style.
Choose the project from the header before starting. In an existing chat the project row can show status instead. Changing a folder in the editor does not move a running conversation. Check the project and execution host before suggesting file paths.

## Sidebar filters and chat details
Open Settings → Chat & navigation → Sidebar. Turn on **Show agent filter row** to tap an agent directly. Swipe the row to see more agents. The first icon restores **All chats** and keeps the current project filter. The dropdown still includes workspace grouping and archived chats.

**Show agent icons on chats** adds a monochrome icon beside each title. Agent names, project names and time since last activity have separate switches. Project names are omitted when the workspace is already selected or chats are grouped by workspace. **Icons in the All chats menu** affects only the dropdown.

## Quick chat controls
Open Settings → Chat & navigation → Agent picker and turn on **Show control chips above the message box**. Swipe the chips sideways to see more. Tap a level to choose another, a switch such as Thinking to toggle it, or Context to inspect usage. Available chips depend on the agent and model. The sliders beside the model still open the full menu.

## Model, thinking, permissions and context
Tap the model name in the composer to search models, filter providers and see usage when the provider reports it. A missing model can mean the wrong agent, provider, account or an unfinished download. If an agent is busy, it may require waiting for the reply to finish before switching.
Tap the sliders beside the model name for thinking, effort, mode, permissions, context or prompts. Available controls depend on the agent and model. A two-way choice may be a switch. For agent setup use Settings at the bottom of this menu, equivalent to Settings → Agents → the current agent. Back returns to chat.
Approvals apply to the requested operation. Read the target and scope before allowing anything. A model's context window is the amount of conversation it can use. A provider's usage quota is a separate limit. Compact summarizes earlier messages and can lose detail. Preserve important instructions before compacting.

## Variables in global context
Open Settings → Agents → Global context. Under Your context, tap Add or open an entry. Place the cursor in the title or instructions, then tap Insert variable to see built-in examples and saved variables. Tap a name to insert it or replace selected text. You can also type `{{` and start a name for suggestions.
Choose Add variable in the picker to create text or a Bash script reference. Save and insert saves the variable for all entries, even if you later discard the draft. Edit or delete saved variables under Context variables.
Fill context variables applies to all regular chats. With it off, placeholders stay as written. Jarvis keeps placeholders. Tap Preview draft to see current values before saving the entry. Scripts run on send when enabled. To include a script’s output in the preview, tap Run script preview only for a script you trust. Tap Close, then Save to keep the entry.

## Which agent to configure
Antigravity uses the agy hub. Check the account, CLI and connection. Its cloud chats run on a separate machine. A phone file path alone cannot give that machine a file.
Claude Code uses the Claude CLI. Check sign-in or provider credentials, chat defaults, permission rules and memory in its own settings.
Codex has account, usage, providers and permission settings. Plan mode and reasoning effort, when offered, are in the sliders menu.
OpenCode uses its own server and providers. Build and Plan are modes inside OpenCode. They do not switch the chat to a different coding agent.
DeepSeek Harness uses dsh and its own installation, providers and permissions. It is unavailable on x86_64 builds.
On-device runs downloaded models locally. Check the runtime and installed model first. Chat settings in the sliders menu opens generation controls. Settings opens the full On-device page. On-device lacks coding-agent tools, shell access and live account information.

## Environment variables
Open Settings → Agents → Environment variables → Add variable. Choose Global for local terminals, runs and agents or select one agent under Scope. Enter the name and value, choose whether to keep Private on and tap Save. Tap an existing name to edit or delete it. An agent’s value overrides a global variable with the same name. These settings stay on this phone.
Private is on by default. It encrypts the saved value and hides it in Settings. A running program can read its variables and may pass them to child processes. To change a private value, enter a replacement. Leave it blank to keep it private and unchanged.

## Use a saved variable in an MCP server
Open the agent’s MCP servers page on this phone and tap **Use saved variable** in the server editor. Private entries are locked because saving the server creates a plain-text copy. Copying from another agent asks for confirmation.
- For Stdio, choose a variable under Environment to add its name and value.
- For SSE or HTTP, enter the server URL first. Under Headers, choose a variable and select Authorization, X-API-Key or enter a custom Header name. For Authorization, leave Add Bearer prefix on if the server expects a bearer token. Check the destination before tapping Copy into form.
- In Antigravity’s Raw editor, start with a valid JSON server object. A nonempty `serverUrl` puts the value in `headers`. A command server uses `env`. Review the result before saving.

Changing, deleting or making the original variable private leaves saved MCP copies unchanged. To refresh a copy, choose the variable again, select the same header if applicable, tap Replace and save the server. To remove a copy, delete its line or JSON entry and save. Repeat for every server that uses it.

## When environment changes take effect
Running processes keep their old values. Open a new terminal, start a new run or restart the affected agent. For an MCP server, first update the copied value in its configuration and save. Restart the MCP server if it still uses the old value.
If old values persist, finish active work first. In the chat sidebar, tap Options → Exit App. If shown, select Also stop the Ubuntu chroot so its agents stop too. Confirm Exit App and reopen AntiGem. Switching apps leaves background processes running.

## Codex cannot find OpenSSL on this phone
If Codex runs in Termux and reports a missing `libssl.so.4` or `libcrypto.so.4`, open Settings → Agents → Codex → Account & CLI and tap Check for updates. This requests both OpenSSL and Codex even if Codex is already current. You can also run `pkg install openssl codex` in the phone's Termux terminal.

## Sending and revisiting work
Tap + and choose Camera to take a picture or Photo to pick one. Document copies a file from your phone to the agent’s machine. Wait for the upload to finish. From Files shares a reference to the original file, which the agent can read or change if it has access. You can also type @ to find a project file.
While an answer is running, queue controls can hold a follow-up. Sending now can interrupt the current turn depending on the agent. Stop affects the running work. Review the queue separately. Use the prompt list to revisit earlier questions.
Conversation history, model context, agent memory and project files are separate. For persistent instructions look under Settings → Agents → Global context. Agent memory and Teams member knowledge have their own scopes. Project checkpoints concern files. Before restoring one, review the affected files and preserve later work.

## Skills, slash commands, plugins and MCP
A skill supplies instructions. An MCP server exposes tools. A plugin can bundle capabilities. Installing a skill alone cannot grant camera, filesystem, browser or shell access.
Type / at the start of a message. For help with the app, tap /antigem at the top of the list and enter your question. Browse the sections below for the active agent's commands, skills and app shortcuts, or continue typing a name to search across sections. Exact names appear first. Use /plu: to browse enabled AntiGem plugins and their skills. Manage text expansions under Settings → Extensions → Custom commands.
If a tool is missing, check the active agent's MCP page, whether the server is enabled and connected, and any required Android permission. Refresh tools or start a fresh chat after setup if needed. A browser tool controls the supported browser. Android Automation controls the phone through separate permissions.
Settings → Extensions → Agent tools groups shortcuts by enabled agent. Use it to compare MCP servers, skills and supported plugins across agents. Configuring one agent does not automatically configure the rest.

## Examples of common requests
“Where can I change Codex approvals?” For the current chat use the sliders menu and look for Permissions. For new chats open Settings → Agents → Codex → Permissions → Approvals.
“How can I get a different default answer style?” For shared instructions see Settings → Agents → Global context. For one tool or agent, check its own instructions and defaults first. For a reusable prompt you choose when to run, create a custom command.
“Where do I change the icons above chat?” Open Settings → Chat & navigation → Header shortcuts. To change the floating handles instead, open Navigation pills in that same category.
“Why is Thinking missing?” Check the model and agent first. Compatible controls can be called Thinking or Effort. Check the sliders menu, then look for a model that supports the desired option.

## Startup commands
Open Settings → Terminal → Startup commands → Add command, or tap Edit on an existing command. Check where new tabs open. Enter the command as you would type it in Terminal and optionally name the tab. Set Start after (seconds), leave Run on startup on and tap Save. Use environment variables for secrets. Commands follow the current terminal connection, including SSH.
Each delay counts from the next fresh app launch. The default is 3 seconds. Enter 0 to open a tab immediately. With delays of 3 and 10 seconds, the second tab is due 10 seconds after startup. Shell setup or SSH can take additional time.
Each enabled command gets its own interactive tab. Returning to the app or rotating the phone does not start another copy. Open Terminal to see the output, answer a prompt or press Ctrl+C. Turning a command off or deleting it leaves an open tab alone.
An SSH startup tab can survive in tmux. AntiGem reconnects to an existing tab without sending the command again. Close that tab in Terminal to allow a fresh run on the next start.

## Files, IDE, terminal and Run
Use Files to browse folders and the IDE to edit a project, search files and review Git changes. Save editor buffers before comparing them with on-disk results. Run keeps a folder's commands and output together. For an interactive shell use Terminal.
Check where agents run under Settings → Connections → Where agents run. The phone's Termux environment, an Ubuntu chroot, a connected PC and a remote server can have different home directories, packages and file paths. The terminal connection can also differ from the chat host. Installing a tool on one machine does not install it on another.
To work with an existing PC session, use Settings → Connections → Connect to PC. For terminal-only access, look for Terminal connection. For keyboard layout, extra keys and shortcuts use Settings → Terminal → Keyboard & shortcuts.
Check Git identity and account sign-in separately. A successful sign-in does not select a repository, branch or commit author. Review the diff before committing, especially when the agent and editor have both modified a file.

## Termux package configuration prompts
In AntiGem’s built-in Termux environment, an agent or script running `pkg install -y` without terminal input uses dpkg’s default for changed configuration files. If there is no default, it keeps the current file. Explicit configuration choices take precedence.
To review a configuration change yourself, run the install in **Terminal**. If dpkg asks which version to keep, press Enter to accept the displayed default.

## Storage Analyzer
Open Files → Places → Storage Analyzer or Settings → Data & recovery → Storage Analyzer. Check the selected machine before starting. Files → More → Analyze this folder follows the current tab. Pick AntiGem · Termux, Internal storage or a mounted SD card to inspect this phone. Grant All files access when Android asks for shared storage.
When using Ubuntu, a connected PC or a server, select that host to inspect its storage. Ubuntu skips virtual filesystems and mounted phone folders. PC and server scans start in the host’s home folder. You can also analyze a configured project or workspace. Only unprotected items in the host’s home folder can be removed. If the bridge is outdated, update and restart it on that machine. After switching machines or reconnecting, refresh Files and select the items again.
Tap a category, a folder or a block in Storage map. Largest files, Largest folders and the map show ranked subsets. Show in Files opens the folder. Space on disk counts linked copies once. Inaccessible folders can make a scan partial. Cancel stops the scan. Refresh starts a new one.
Open What grew after another complete scan of the same location. To collect daily comparisons on this phone, turn on Scan this location daily while idle and charging in that location’s Overview. Review Cleanup suggestions before selecting files. Dependencies and caches can require downloads or a rebuild.
For Termux, open Installed packages. Clear package downloads removes cached archives. Select a package and choose Preview removal before Uninstall. Required packages and removals that would change other packages are blocked. Both package actions bypass the Recycle bin.

## Recycle bin
Long press an item in Files or Storage Analyzer, select items and tap Delete. Save open edits and stop work using the files. Move to Recycle bin keeps the items on the same drive. It does not free space. Tap Undo after the move or open Files → Places → Recycle bin and select items to Restore. If the original folder is missing or a name is taken, use Restore to… and pick another folder on the same drive.
Ubuntu, each connected PC and each server have separate bins. Reconnect to the same machine and open its Recycle bin to recover files. Items there stay until you restore them or empty that bin.
For phone storage, reconnect removable drives to access their items. The phone bin defaults to 30 days. Choose 7, 15 or 30 days or Never. The choice applies to existing items too. Empty Recycle bin affects all listed items in the current bin. Restore shared files before clearing AntiGem data or uninstalling. Delete permanently skips recovery. A failed move never switches to permanent deletion. Files removed by terminal commands, remote tools or other apps bypass this bin.

## Android device tools
Open Settings → Device tools for ADB Connect, Android Automation, Android Development, Network Interceptor and REA. Availability depends on the build and device. ADB Connect concerns shell access. Android Automation has its own permission and setup steps. Prefer the least access required for the task.
Android Development concerns building apps. REA handles inspection of app packages. Network Interceptor concerns traffic inspection. Captures can contain private data. Avoid asking for unredacted captures, tokens or logs.

## Network Interceptor after an update
If you see “Unknown option: serve”, update AntiGem and open Settings → Device tools → Network Interceptor. Tap Download, Start engine or Try again, whichever appears. At startup AntiGem checks the engine and replaces an outdated or damaged copy. A download may require internet access. You can keep your app data.
In AntiGem's terminal, the engine command is `antigem-netcap`. Another package can provide `netcap`.

## Browser, notes, private data and mini apps
Use Browser for websites and previews. For a quick interactive result in a chat, use a playground. For a reusable installable experience, open Mini Apps from the chat drawer. A mini app, an app plugin and a web page in a chat have different permissions.
Notes and to-dos are for everyday material. Private Space has separate protection. Never request passwords, API keys, recovery phrases or one-time codes in a chat. Direct the user to the relevant credential field.

## Voice, Jarvis and Teams
Read aloud plays an answer. Dictation turns speech into a draft. Live calls depend on agent and account support. Jarvis has separate voice, listening, wake and task preferences. When audio is missing check the relevant voice profile, quiet mode, microphone permission and playback route.
Teams groups AI members with roles, tasks and their own conversations. Member preferences and knowledge can differ from an ordinary chat. Jarvis can coordinate tasks when its tools are configured. Never assume a task finished without a result.

## Listen to a team member’s reply
In a group, team or side chat, tap the play icon (**Read aloud**) beside the time under a member’s reply. Use the player above the message box to pause, resume, change speed or stop. Tap the text preview to open the full-screen reader.

## Inspect a team member’s work
In a group, team or side chat, tap the activity row above the composer to follow the current member. Tap the work summary under a new reply to see the steps recorded for that reply. Expand a tool to see its command and result. Thinking appears only when the agent provides it.
Choose Open full chat for a read-only view of the member’s session. Expand the group in the chat drawer to open a member directly or revisit Earlier sessions. Use Older messages, Newer messages and Latest to move through history. Previous steps and Next steps move within long pages. For a large result, use View output when available. Older replies without a work link can still be explored through the drawer.

## Missing options, errors and recovery
First identify the agent, model, connection and exact message. Check whether the relevant agent or feature is enabled. Some controls depend on installed components, the CPU architecture, release channel, account, permissions or server mode.
For display issues check Appearance for themes, fonts, text size and glass effects. Chat & navigation controls message details, shortcuts and layout. A solid menu can be a device fallback.
For recovery, open Settings → Data & recovery. Project checkpoints help restore project files. Backups concern the supported environment. Protection contains safeguards against accidental data loss. Confirm which data and which host are involved before choosing a recovery method.
For connection problems distinguish the IDE bridge, the agent process and the provider. A working terminal does not establish that the model is authenticated. Check About & help for app information, updates and troubleshooting. Avoid recommending a reset or reinstall as a first step. Check what a backup includes before removing any data.

## Default slash commands
Users can edit or delete these presets. Some require an MCP server for the active agent.
- /custom_plugin — Create a custom AntiGem plugin with the plugin developer MCP
- /mini_app — Build a mini app (an app inside AntiGem) with the Mini App Developer MCP
- /playground — Build a live, interactive web page (HTML/CSS/JS) that runs right in the chat
- /browser_mcp — Do a task in AntiGem's built-in browser with the Browser Automation MCP
- /automation — Control this phone (read the screen, tap, type, open apps) with the Android Automation MCP
