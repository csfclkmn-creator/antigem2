# Before you open an issue

Issues are how we find and fix real problems in AntiGem. A small team reads every one, so we can only work on issues that give us what we need. **Please read this page before you open an issue.** Every issue form asks you to confirm that you did.

**Every issue needs an exact AntiGem app version.** The bot closes reports without one immediately. Enter the version from **Settings → About & Info**, your crash report or the release you tried to install. For example, write `2.0.9 (169)` in the **App version** field. “Latest”, a phone’s Android version or an agent version won’t work. If the bot closes your report, edit the description to add your version and it will reopen once the requirements are met.

## Feature requests are paused

**For the next few months, we won’t accept requests for new features or integrations.** Too many bugs still affect the features people use every day. We’re focusing on making AntiGem more stable and finishing multiplatform support so it can run on PCs and servers too.

### What you can still report

- **Bugs and unexpected behavior.** If an existing feature doesn’t work as expected, choose the matching report form. Tell us what you expected and what happened instead.
- **Very small changes to existing features.** Use **✨ Improve an existing feature** for a change like making a confusing button label clearer.

**For improvements only**, you must have personally used the requested behavior in an app or tool for **more than three months**. Name the tool, say how long you’ve used it and give a real example. Requests that don’t meet this rule will be closed. The only exception is a simple change that helps many people. Select the exception in the form and explain who benefits. Maintainers decide whether it qualifies. You can report a bug on your first day.

Please don’t use another form to request a new feature. Thanks for helping us make AntiGem more stable.

## 1. Is it really an issue?

- **A question** ("How do I…?", "Why does…?") is not an issue. Ask on [Discord](https://discord.gg/pJvvTDTc6G) or in the [WhatsApp community](https://chat.whatsapp.com/IGQX8q9zSVV0RarG70sclV): you get an answer faster there.
- **Read the docs first.** The [guides on the website](https://antigem.github.io/docs/) explain every screen and setting, and [Troubleshooting](https://antigem.github.io/docs/help/troubleshooting/) and the [FAQ](https://antigem.github.io/docs/help/faq/) answer the common problems.
- **File and permission bugs** usually belong in a normal issue. If someone could use the details to access private data or act without permission, [report it privately](SECURITY.md). The guide gives examples of both.
- **A translation** goes to [AntiGem Languages](https://github.com/antigem/antigem_languages). A **plugin, mini app or pet** goes to its own repository.

## 2. Check before you write

- **Update first.** Install the [latest release](https://github.com/antigem/antigem/releases/latest) and try again. Many problems are already fixed.
- **Search the [existing issues](https://github.com/antigem/antigem/issues?q=is%3Aissue)**, open and closed. If yours is there, add a 👍 to it, or a comment with **new** details (your phone, your version, what you found). Don't open a second issue, and don't comment only "same here".
- **One problem per issue.** Two problems are two issues.

## 3. Give us what we need

Pick the form that fits and fill in **every field with real information**. Our main question is always: **can we make it happen on our phone?** For that we need:

- **The app version** (Settings → About & Info), **your phone and its Android version**, and **where the agents run** (this phone, a server, a PC).
- **What you did, step by step**, what you expected, and what happened instead.
- **The exact error text.** Copy it, don't retype it from memory, and don't describe it.
- **A screenshot or a short screen recording.** It helps more than anything else.
- **Logs** for crashes and agent problems (Settings → Diagnostics). Paste them as text.
- **What you already tried.**

If you have a fix in mind but can’t test it on your device, describe it here. Explain what could go wrong and how a maintainer could implement and verify the fix safely. That’s enough to help without opening an untested pull request.

> [!WARNING]
> Remove API keys, tokens, passwords and personal data from everything you post. An issue is public, and anyone can read it.

**Write in English if you can.** A translation tool is fine.

## 4. Stay in the conversation

- **Answer our questions.** If a maintainer adds `needs-info` or `needs-reproduction`, reply with the details. The bot reminds you after five days and closes the issue after seven days without a response. Reply to a timed-out issue with the missing details to reopen it.
- **Test the fix** when we ask you to. We often can't reproduce your phone or setup ourselves.
- **Don't bump.** Comments like "any update?" don't make a fix come faster.

## What happens next

A maintainer reads the issue, adds labels and may ask questions. A confirmed bug is fixed when we can, by order of how many people it affects and how serious it is. We may close an issue as a duplicate, as "won't fix" when it doesn't fit AntiGem, or as invalid when it doesn't follow this guide. You can reply on a closed issue if you think we got it wrong.

Be respectful. Everyone here, maintainers included, gives their own time.
