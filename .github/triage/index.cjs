const { issueProblem, pullProblems } = require('./rules.cjs')

const day = 86_400_000
const statusName = 'AntiGem / PR requirements'
const reports = ['needs-info', 'needs info', 'needs-reproduction', 'awaiting-author']
const labels = {
  'incomplete-pr': ['fbca04', 'The automated PR checklist needs attention'],
  'needs-info': ['fbca04', 'Request missing details from the author within seven days'],
  'needs-reproduction': ['fbca04', 'Request steps to reproduce within seven days'],
  'awaiting-author': ['fbca04', 'Wait up to fourteen days for a PR author to reply'],
  'feature-paused': ['c5def5', 'Close a new feature request during the pause'],
  'out-of-scope': ['c5def5', 'Close a contribution outside the project scope'],
  'untested': ['d93f0b', 'Close a PR without a real device test'],
  'duplicate': ['cfd3d7', 'Close a duplicate after linking the original'],
  'experience-required': ['c5def5', 'Close a request that does not meet the experience rule'],
  'review-exception': ['d4c5f9', 'Maintainer review of a simple change with broad benefit'],
}

const query = `query($owner: String!, $repo: String!, $number: Int!) {
  repository(owner: $owner, name: $repo) {
    id
    pullRequest(number: $number) {
      headRefOid baseRefName body
      closingIssuesReferences(first: 2) {
        totalCount
        nodes { number state repository { id } }
      }
    }
  }
}`

module.exports = async ({ github, context, core }) => {
  const { issues, pulls, repos } = github.rest
  const repo = context.repo
  const event = context.payload
  const daily = ['schedule', 'workflow_dispatch'].includes(context.eventName)
  const url = 'https://github.com/' + repo.owner + '/' + repo.repo
  const guide = url + '/blob/main/ISSUE_GUIDE.md'
  const contributing = url + '/blob/main/CONTRIBUTING.md'
  const versionHelp = 'Please include your **AntiGem app version** from Settings → About & Info, the crash report or the release you tried to install. Edit the description to include a line like `App version: 2.0.9 (169)` with your actual version. “Latest” is not a version.'
  const experienceHelp = 'Please describe where you personally used this behavior for **more than three months** and give an example. The only exception is a simple change that helps many people. Explain who benefits and why the change is simple. This rule applies to improvements, never to bug reports.'
  const decisions = {
    'untested': 'Every PR requires testing the modified app on your own real device, including small fixes. Please share your approach and risks on the issue, or open a tested PR after verifying the change.',
    'feature-paused': 'We’re pausing new features and integrations for a few months to fix bugs and finish PC and server support. We still welcome reports of broken behavior and very small improvements to existing features.',
    'out-of-scope': 'This change falls outside AntiGem’s current priorities. We’re focusing on reliability, existing features and multiplatform support. Please see [what we focus on](' + contributing + '#what-we-focus-on).',
    'duplicate': 'We’re keeping the discussion in one place. Please follow the original issue or PR linked in the discussion and add any new details there.',
    'experience-required': experienceHelp,
  }

  // Bootstrap custom labels without overwriting the repository's existing colors or descriptions.
  let initialized = false
  async function ensureLabels() {
    if (initialized) return
    const current = await github.paginate(issues.listLabelsForRepo, { ...repo, per_page: 100 })
    for (const [name, [color, description]] of Object.entries(labels)) {
      if (current.some(label => label.name === name)) continue
      try {
        await issues.createLabel({ ...repo, name, color, description })
      } catch (error) {
        if (!error.errors?.some(detail => detail.code === 'already_exists')) throw error
      }
    }
    initialized = true
  }

  async function triage(number) {
    const item = { ...repo, issue_number: number }
    const { data: issue } = await issues.get(item)
    const pr = Boolean(issue.pull_request)
    const names = new Set(issue.labels.map(label => label.name))
    const action = daily ? null : event.action
    const reply = !daily && context.eventName === 'issue_comment' && event.comment.user.id === issue.user.id
    const edit = action === 'edited' && event.changes?.body && event.sender.id === issue.user.id
    const authorUpdate = reply || edit || action === 'synchronize'
    const reopened = action === 'reopened'
    const isBot = user => user?.login === 'github-actions[bot]'
    const help = pr ? '[PR guide](' + contributing + '#test-it)' : '[Issue guide](' + guide + ')'
    const signature = '\n\n_Automated by AntiGem · ' + help + '_'
    let comments
    async function thread() {
      comments ??= await github.paginate(issues.listComments, { ...item, per_page: 100 })
      return comments
    }
    // Only our bot can start a timer. Never trust a marker pasted by a contributor.
    async function find(key) {
      return (await thread()).find(c => isBot(c.user) && c.body?.startsWith('<!-- antigem:' + key + ':'))
    }
    function started(comment) {
      return Number(comment?.body.match(/^<!-- antigem:[\w-]+:(\d+) -->/)?.[1]) || 0
    }
    async function note(key, message, since = 0) {
      const old = await find(key)
      const body = '<!-- antigem:' + key + ':' + since + ' -->\n' + message + signature
      if (old?.body === body) return old
      if (old) {
        await issues.updateComment({ ...repo, comment_id: old.id, body })
        old.body = body
        return old
      }
      const { data } = await issues.createComment({ ...item, body })
      comments.push(data)
      return data
    }
    async function add(label) {
      if (names.has(label)) return
      await ensureLabels()
      await issues.addLabels({ ...item, labels: [label] })
      names.add(label)
    }
    async function remove(label) {
      if (!names.has(label)) return
      await issues.removeLabel({ ...item, name: label })
      names.delete(label)
    }
    async function close(key, message) {
      // Avoid closing against a stale snapshot while someone is correcting the report.
      const { data: current } = await issues.get(item)
      if (current.state !== 'open' || current.body !== issue.body) return
      if (decisions[key] && !current.labels.some(label => label.name === key)) return
      if (key === 'expired' && !current.labels.some(label => waiting.includes(label.name))) return
      if (daily && current.comments !== issue.comments) return
      // Each closure is a separate event. Keep the reason of the most recent
      // one so a later correction cannot undo an unrelated decision.
      await issues.createComment({
        ...item, body: '<!-- antigem:closed-' + key + ':0 -->\n**Closed automatically**\n\n' + message + signature,
      })
      if (pr) {
        await pulls.update({ ...repo, pull_number: number, state: 'closed' })
      } else {
        await issues.update({ ...item, state: 'closed', state_reason: 'not_planned' })
      }
    }

    const waiting = reports.filter(name => names.has(name) && (pr || name !== 'awaiting-author'))
    const problem = !pr && issueProblem(issue)
    if (issue.state !== 'open') {
      // Never undo a maintainer's closure. Only recover our own corrected issue reports.
      if (pr || !isBot(issue.closed_by) || !(reply || edit)) return
      const resolution = (await thread()).filter(c => isBot(c.user) &&
        c.body?.startsWith('<!-- antigem:closed-')).at(-1)
      const corrected = edit && !['version', 'experience'].includes(problem) &&
        /^<!-- antigem:closed-(version|experience):/.test(resolution?.body)
      const answered = waiting.length && (resolution?.body.startsWith('<!-- antigem:closed-expired:') ||
        (!resolution && names.has('stale')))
      if (!corrected && !answered) return
      if (Object.keys(decisions).some(name => names.has(name))) return
      await issues.update({ ...item, state: 'open' })
      await issues.createComment({ ...item, body: 'Thanks for the update. This report is open again for review.' + signature })
    }

    if (action === 'labeled' || action === 'reopened') {
      const decision = Object.keys(decisions).find(key => names.has(key) && (key !== 'untested' || pr))
      if (decision) return close(decision, decisions[decision])
    }

    // Do not apply new form requirements retroactively to old issues during a timer sweep.
    if (!pr && (['opened', 'reopened'].includes(action) || (action === 'edited' && event.changes?.body))) {
      if (problem === 'version') return close('version', versionHelp)
      if (problem === 'experience') return close('experience', experienceHelp)
      if (problem === 'exception') await add('review-exception')
      else await remove('review-exception')
    }

    if (pr) {
      const { repository } = await github.graphql(query, { ...repo, number })
      const pull = repository.pullRequest
      const problems = pullProblems(pull, repository.id)
      const state = problems.length ? 'failure' : 'success'
      const previous = await find('checklist')
      const since = problems.length ? (!reopened && started(previous)) || Date.now() : 0
      const checklist = problems.length
        ? '**Before review**\n\nThanks for contributing! Please edit the PR description to address these items. I’ll check again automatically.\n\n' +
          problems.map(problem => '- ' + problem).join('\n') +
          '\n\nIncomplete PRs close after seven days. [Open the template](' + url + '/blob/main/.github/PULL_REQUEST_TEMPLATE.md).'
        : '**PR details complete**\n\nThanks! The branch, issue link and test report are ready for a maintainer to review.'
      const comment = await note('checklist', checklist, since)
      const sha = pull.headRefOid
      const { data: statuses } = await repos.listCommitStatusesForRef({ ...repo, ref: sha, per_page: 100 })
      const last = statuses.find(status => status.context === statusName)
      if (last?.state !== state || last.target_url !== comment.html_url) {
        await repos.createCommitStatus({
          ...repo, sha, state, context: statusName, target_url: comment.html_url,
          description: problems.length ? 'Review the missing details in the automated checklist' : 'Issue link and test report supplied',
        })
      }
      if (problems.length) {
        await add('incomplete-pr')
        if (daily && Date.now() - since >= 7 * day) {
          return close('incomplete', 'The PR checklist was still incomplete after seven days. Please complete it before reopening.')
        }
        if (daily && Date.now() - since >= 5 * day) {
          await note('check-reminder-' + since, 'Please finish the [PR checklist](' + comment.html_url + '). Incomplete PRs close seven days after the first request.')
        }
      } else {
        await remove('incomplete-pr')
      }
    }

    if (!waiting.length && action !== 'unlabeled') return
    const prior = await find('request')
    if (!waiting.length) {
      if (started(prior)) await note('request', 'The request for details has been cleared.')
      return
    }
    const days = pr && waiting.every(label => label === 'awaiting-author') ? 14 : 7
    const request = waiting.includes('needs-reproduction')
      ? 'Please list the steps to reproduce the problem, what you expected and what happened. Remove private data from any logs or screenshots.'
      : days === 14 ? 'Please reply to the review feedback or push your changes.'
        : 'Please add the missing information requested by the maintainer. Include the steps you tried and what happened.'
    const since = (!reopened && started(prior)) || Date.now()
    let answered = authorUpdate || (daily && prior && (await thread()).some(c =>
      c.user?.id === issue.user.id && Date.parse(c.created_at) > since))
    // Inline review replies are separate from the main PR conversation.
    if (!answered && daily && pr && prior) {
      const replies = await github.paginate(pulls.listReviewComments, {
        ...repo, pull_number: number, since: new Date(since).toISOString(), per_page: 100,
      })
      answered = replies.some(c => c.user?.id === issue.user.id && Date.parse(c.created_at) > since)
    }
    if (answered) {
      for (const label of [...waiting, 'stale']) await remove(label)
      await note('request', 'Thanks for the update. This is back with the maintainers for review.')
      return
    }
    await note('request', '**Waiting for the author**\n\n' + request +
      '\n\nReply here within ' + days + ' days to keep this open.', since)
    if (!daily) return
    const age = Date.now() - since
    if (age >= days * day) {
      return close('expired', 'There was no response within ' + days + ' days. ' +
        (pr ? 'Please address the feedback before reopening.' : 'Reply here with the details to reopen this report.'))
    }
    if (age >= (days - 2) * day) {
      await note('reminder-' + since, 'A reminder for the author — ' + request + ' This closes in about two days without a reply.')
    }
  }

  if (daily || event.action === 'opened') await ensureLabels()
  if (!daily) return triage(context.issue.number)

  const open = await github.paginate(issues.listForRepo, { ...repo, state: 'open', per_page: 100 })
  for (const issue of open) {
    if (!issue.pull_request && !issue.labels.some(label => reports.includes(label.name))) continue
    try {
      await triage(issue.number)
    } catch (error) {
      core.setFailed('Could not process #' + issue.number + ' (' + (error.status || error.name) + ')')
    }
  }
}
