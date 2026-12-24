# Contribution triage

The [workflow](../workflows/contribution-triage.yml) runs from `main`. It reads GitHub metadata and uses the repository token. Never load contributor code, actions or artifacts into this workflow. Keep the form headings, dropdown answers and PR checkbox in sync with [rules.cjs](rules.cjs).

## Set up

After the workflow lands on `main`, use **Actions → Contribution triage → Run workflow** to initialize the labels and run the daily checks immediately. New reports and the daily run also initialize labels. The first sweep starts a fresh checklist for existing open PRs and fresh timers for older requests for details. It leaves unrelated existing issues alone.

For a merge requirement, add **AntiGem / PR requirements** to the required status checks for `main` after its first run. The workflow publishes the status on the PR’s head commit. It cannot change the branch rule itself. Review the linked issue and device testing evidence even when the check succeeds.

## Maintainer labels

Apply a decision label only when ready to close. The bot explains the decision publicly. Remove the label before reopening if the decision changes.

| Label | Action |
| --- | --- |
| `untested` | Close a PR whose author did not run the app on their own device. |
| `feature-paused` | Close a new feature or integration request during the pause. |
| `experience-required` | Close an improvement request if the experience claim is insufficient and the exception does not apply. |
| `out-of-scope` | Close with a link to project priorities. |
| `duplicate` | Link the original in the thread first, then add this label to close. |
| `needs-reproduction` | Ask for reproduction steps, expected behavior and actual behavior. |
| `needs-info` | Ask for missing details. Mention the specific information you need in the thread. The older `needs info` spelling also works. |
| `awaiting-author` | Start a 14-day PR review response timer. Use after leaving review feedback. |

The bot sets `review-exception` for a requested exception to the three-month rule. Remove it if the simple change benefits many people, or apply `experience-required` to decline. The feature pause still applies. The bot cannot verify personal experience, device testing or whether a change is appropriate.

## Timing

- The bot rechecks PRs when opened, edited, reopened, marked ready for review or updated with commits. It edits one checklist. The daily sweep also catches changes to linked issues.
- `incomplete-pr` tracks a seven-day deadline for missing PR fields. Complete the checklist to clear it. Replies alone don’t clear it.
- Requests for details and reproduction steps allow seven days. An author reply in the conversation, description update or new PR commit clears the request. To cancel a request, remove its label.
- The daily sweep runs around 04:30 UTC. Reminders go out two days before closure. Independent deadlines can overlap. The earliest deadline applies.
- An author can edit a report closed for a missing version or experience answer to correct it, or reply to a timed-out issue. The bot leaves manually closed issues and closed PRs alone.
