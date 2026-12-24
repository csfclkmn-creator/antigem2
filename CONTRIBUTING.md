# Contributing to AntiGem

**Every PR must target `main`, link one open AntiGem issue and include your own real-device test of the app.** This applies to everyone, including maintainers, and to every change, however small. Untested PRs will be closed.

If you can’t run the app yourself, a detailed [issue](ISSUE_GUIDE.md) is the best way to help. Explain the problem, the proposed fix, what could go wrong and how a maintainer could safely implement and test it.

## Ways to help without code

- **Report a bug or a crash:** read the [issue guide](ISSUE_GUIDE.md), then [open an issue](https://github.com/antigem/antigem/issues/new/choose) with the matching template, and include what the template asks for (phone, Android version, app version, steps, logs).
- **Translate the app:** translations live in [AntiGem Languages](https://github.com/antigem/antigem_languages), not here.
- **Make a plugin, a mini app or a pet:** keep it in your own repository and list it in [antigem_plugins](https://github.com/antigem/antigem_plugins), [antigem_mini_apps](https://github.com/antigem/antigem_mini_apps) or [antigem_pets](https://github.com/antigem/antigem_pets) (each has a `community/README.md`).
- **Improve the docs:** every page on the [website](https://antigem.github.io/docs/) has an *Edit this page* link.
- **Help other people** on [Discord](https://discord.gg/pJvvTDTc6G).

## What we focus on

When we decide what goes in, these come first, in this order:

1. **Performance.** The app must stay fast and smooth, start quickly, and use little memory and battery, also on cheap and older phones (AntiGem supports Android 7 and newer).
2. **Security and privacy.** Your code, keys, chats and phone must stay safe. A change must not open new ways in for other apps, websites or untrusted content.
3. **Usability.** Every task should be possible in the app, and clear to do: fewer steps, better errors, nothing that only works in one setup. Accessibility (TalkBack, text size) belongs here.

Bug and crash fixes are always welcome. Include the **exact AntiGem version** in every issue. The bot closes issues without it immediately.

**New features and integrations are paused.** We accept very small changes to existing behavior. For an improvement, you must have personally used the requested behavior in some app or tool for **more than three months**. Give the name, duration and a real example. We close requests that don’t qualify unless maintainers agree the change is simple and helps many people. Bug reports require no prior usage period.

**Lowest priority, usually declined:**

- Visual restyles and redesigns: new looks, animations, colors or layout changes that don't make a task easier.
- Features that aren't closely related to AntiGem's purpose: coding with AI agents on your phone.
- Anything that can be a **plugin, a mini app, a skill or an MCP server** instead. Make it one.
- Large refactors, renames or reformatting without a measured benefit.
- New libraries, permissions or services that make the app bigger or slower, without a strong reason agreed in the issue.

## Before you write code: issue first

1. **Find or open an issue.** Every pull request must be linked to an issue. Search the [issues](https://github.com/antigem/antigem/issues) first. While [feature requests are paused](ISSUE_GUIDE.md#feature-requests-are-paused), open new issues only for bugs or very small changes to existing features. Use the matching template **before you write the code**.
2. **Claim it.** Comment on the issue that you are working on it. For anything bigger than a small fix, add a short plan: what you will change and where. If someone else already claimed it, talk to them there instead of starting your own. A claim with no progress for 14 days can go to someone else.
3. **Wait for a maintainer's approval.** A maintainer replies on the issue when the change is wanted and the plan looks right. Only then start the pull request. A clear bug fix (a crash, a wrong result) can start right after you claim it.

Link the issue even for a clear bug fix. Approval to work on a change never waives the testing requirement.

## Making the change

- **Branch from `main`** and open the pull request against `main`.
- **One issue per pull request.** Keep it small and focused. Don't mix in unrelated fixes, renames or formatting.
- **Follow the code around you.** The app is Kotlin with Jetpack Compose (`app/`); the bridge is Go (`agy_ide_bridge/`). Use the same style, names and patterns as the existing code.
- **Every text on screen must be translatable.** Add it to `app/src/main/assets/i18n/en.json` and use it through `L` (`scripts/i18n/add_text.py` does both). Never hard-code UI text.
- **Agree on new dependencies and permissions in the issue first.**
- **Never commit secrets,** API keys, personal data, signing keys or build outputs.

## Using AI

You are free to use AI to write your code. Most of AntiGem itself is written with AI. What matters is the result, so one of these must be true:

- **The model is strong enough** to understand AntiGem's code around your change (how the app, the bridge and the agents fit together), not just the file it edits, **or**
- **you understand the code yourself,** and you direct the model: you tell it what to do, check what it wrote, and fix what it got wrong.

Either way, you are the author. Read every line before you submit it, and be ready to explain any of it in the review. Code that shows nobody checked it (invented APIs, copies of code that already exists, changes nobody asked for, broken edge cases) is closed. Repeated low-quality pull requests also affect how your future ones are treated.

## Test it

**Build your branch, install it and run AntiGem on your own physical device before opening a PR. No exceptions.** This includes draft PRs, one-line fixes and documentation changes. A build, an emulator run, an automated test or someone else’s test alone cannot satisfy this requirement.

- Build and install a debug build (see *Building from source* in the [README](README.md#building-from-source)): `./gradlew installDebug`. It installs as **AntiGem Dev** (`ai.antidev`), next to the release app.
- **Test on a real phone,** with the agent, setting or screen you changed, and the normal use around it. Say in the pull request which phone and Android version you used and what you tried.
- **Bridge changes:** also run `go vet ./...` and `go test ./...` in `agy_ide_bridge/`.
- **Check you didn't make things slower:** app start, chat scrolling, long chats.
- **Screen changes:** add before and after screenshots.
- **Documentation changes:** also preview the rendered page, check changed links and try the instructions in the app.
- **After further changes:** retest the affected behavior and update your results before requesting another review.

## What gets rejected

Even with an approved issue, a pull request is closed if it has:

- **Low code quality:** hard to read, copied code instead of reusing what exists, missing error handling, or leftovers (debug code, unused code, unrelated changes).
- **Security not handled properly:** unchecked input, secrets in logs, new ways in for other apps, websites or untrusted content, or permissions it doesn't need.
- **A design that conflicts with the existing one:** its own way of doing something the app already does, or code in the wrong place.
- **A cost for people who don't use it:** a new feature or a fix that makes the app slower, heavier, or worse to use for everyone, including people who never touch that feature.
- **No real test** on a device (see above).

## Opening the pull request

- **Title:** a short sentence that says what it does.
- **Description:** Use the [PR template](.github/PULL_REQUEST_TEMPLATE.md). Keep its headings. Link one open issue in this repository with `Closes #123` using the real number. Explain what changed, why and any risks. Fill in each test field on its own line and check the box only after testing. Attach before and after screenshots for screen changes.
- **Automated checks:** The bot checks the branch, issue link, summary, device and OS, steps, results and confirmation. Edit the description to correct omissions. You’ll get a reminder after five days and the PR closes after seven days if still incomplete. A complete checklist does not establish that testing took place. Maintainers can close an untested PR immediately.
- **Review:** Keep your branch up to date with `main`. Reply in the PR conversation or push your changes when a maintainer marks it `awaiting-author`. The bot reminds you after 12 days and closes after 14 days without a response. A separate request for missing details or reproduction steps has a seven-day deadline.
- Maintainers may ask for changes, or close a pull request that doesn't fit the priorities above, even with an issue. You can always discuss it on the issue.

## Security problems

Use a normal issue for ordinary in-app bugs, including file and permission problems. If publishing the details could help someone access private data or act without permission, [report it privately](SECURITY.md#private-reports) and keep the details out of public issues and pull requests.

## Maintainer tools

See the [triage guide](.github/triage/README.md) for the labels that request details, start a review timer or close a contribution with an automated explanation.

## License

By contributing, you agree that your contribution is licensed under the [GNU General Public License v3.0 or later](LICENSE), like the rest of AntiGem. Only submit work you wrote yourself, or that you may share under that license.

## Be kind

Be respectful and patient with everyone: other contributors, people asking for help, and maintainers. Harassment or abuse gets you removed from the project's spaces. The full rules, and how to report a problem privately, are in our [Code of Conduct](https://github.com/antigem/.github/blob/main/CODE_OF_CONDUCT.md).
