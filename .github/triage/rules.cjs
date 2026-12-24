// GitHub renders issue form labels as H3 headings. Keep these names in sync
// with ISSUE_TEMPLATE and PULL_REQUEST_TEMPLATE.md.
function visible(body) {
  return (body || '').replace(/<!--[^]*?(?:-->|$)/g, '').replace(/\r/g, '')
}

function sections(body) {
  const values = new Map()
  let key
  for (const line of body.split('\n')) {
    const heading = line.match(/^#{1,6}\s+(.+?)\s*$/)
    if (heading) {
      key = heading[1].toLowerCase()
      values.set(key, [])
    } else if (key) values.get(key).push(line)
  }
  return name => (values.get(name) || []).join('\n').trim()
}

function filled(value) {
  return /[\p{L}\p{N}]/u.test(value) &&
    !/^(?:_?no response_?|none|tbd|todo|n\/?a|unknown|not (?:yet )?tested|test|placeholder)[.!]?$/i.test(value.trim())
}

function issueProblem(issue) {
  const body = visible(issue.body)
  const field = sections(body)
  // The in-app crash reporter embeds "App: 2.0.9 (169) ai.antigem release".
  const version = field('app version').split('\n')[0]
  const reported = body.match(/^(?:\*\*)?(?:AntiGem(?: version)?|App version|App):(?:\*\*)?[ \t]*(.+)$/im)?.[1]
  const appVersion = /^(?:[\s*`]*(?:AntiGem[ -]*)?v?)\d+\.\d+(?:\.\d+)*(?=$|[\s+(*`-])/i
  if (![version, reported].some(value => value && appVersion.test(value))) return 'version'

  const experience = field('personal experience')
  if (issue.labels.some(label => label.name === 'enhancement') ||
      /^\[improvement\]/i.test(issue.title) || experience) {
    const exception = experience === 'I request an exception for a simple change that helps many people'
    const experienced = experience === 'I have used this behavior for more than three months'
    if (!(exception || experienced) || !filled(field('experience or exception details'))) return 'experience'
    if (exception) return 'exception'
  }
}

function pullProblems(pr, repositoryId) {
  const problems = []
  if (pr.baseRefName !== 'main') problems.push('Change the base branch to **main**.')
  const body = visible(pr.body)
  const linked = pr.closingIssuesReferences
  const issue = linked?.nodes?.[0]
  const numbers = [...body.matchAll(/\b(?:close[sd]?|fix(?:es|ed)?|resolve[sd]?):?[ \t]+#(\d+)\b/gi)]
  if (numbers.length !== 1 || linked?.totalCount !== 1 || !issue || issue.repository.id !== repositoryId ||
      String(issue.number) !== numbers[0][1] || issue.state !== 'OPEN') {
    problems.push('Link exactly one open issue in this repository. Write `Closes #123` in the description using your issue number. GitHub recognizes this link when the base is main.')
  }

  const field = sections(body)
  if (!filled(field('what changed and why').replace(/^\s*(?:closes|fixes|resolves) #\d+\s*$/gim, ''))) {
    problems.push('Fill in **What changed and why** with the problem and your fix.')
  }
  const testing = field('how i tested it')
  for (const label of ['Device and OS version', 'Steps I tried', 'Result I observed']) {
    const line = testing.split('\n').find(line => line.includes('**' + label + '**'))
    const value = line?.split('**' + label + '**')[1]?.replace(/^[\s:–—-]+/, '') || ''
    if (!filled(value)) problems.push('Complete **' + label + '** on the same line under **How I tested it**.')
  }
  if (!/^- \[x\] I built and tested the modified app on my own real device before opening this PR\.\s*$/im.test(testing)) {
    problems.push('Confirm the device test using the checkbox in the PR template. If you haven’t tested the app, please close this PR and share the proposed fix on the issue.')
  }
  return problems
}

module.exports = { issueProblem, pullProblems }
