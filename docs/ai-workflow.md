<!-- Co-authored-by: Claude Code <noreply@anthropic.com> -->

# How we work with AI

Most of oncompanion's code is written with a coding agent. This page explains how we use one, from the
first Figma frame to the merged pull request, so that a newcomer (a person or an agent) works the same way.
The rules themselves are in [AGENTS.md](../AGENTS.md); this page is the workflow around them. Where it goes
further than AGENTS.md, it describes our habits, not rules.

One principle comes before everything else: **the developer owns every line they merge**. An agent can
write the code, the tests and the pull request description, but the author must be able to explain every
choice in it to a reviewer or a coach, as if they had typed it themselves. Every step below exists to keep
that true.

## Tools

| Tool | What we use it for |
|---|---|
| [Claude Code](https://claude.com/claude-code), [Codex](https://openai.com/codex/), [Gemini in Android Studio](https://developer.android.com/studio/gemini/overview) | Coding agents, in a terminal or in the IDE (Android Studio, or Cursor with Claude Code's extension): plan, write code and tests, run Gradle, read CI failures, draft and review pull requests through `gh`. All of them read [AGENTS.md](../AGENTS.md). |
| ChatGPT, Gemini, Claude | Questions and explanations outside the repository: an API, an error message, a concept. Gemini also makes quick previews of a screen. |
| Figma MCP server | Lets the agent read and draw frames in our Figma file, so screens are designed before they are coded. |
| Agent skills | Instructions the agent loads for one kind of task (see [Skills](#skills)). |

We don't use agents that work on their own from an issue, like GitHub Copilot's coding agent. On the tasks
we tried, its branches skipped formatting, tests and the pull request template, and taking one over cost
more than doing the task in a developer's session. A branch such an agent already opened is taken over like
any other before a review: the person who started it runs `./gradlew ktfmtFormat check`, fills in the
template, and owns the pull request like one they wrote.

## What the agent reads

An agent knows only what is written down. Before a task it reads, in this order:

1. [AGENTS.md](../AGENTS.md): every convention (architecture, tests, documentation, commits, pull requests,
   reviews). It is loaded automatically at the start of each session.
2. [docs/architecture.md](architecture.md) and the relevant sections of the
   [agent reference](architecture-agent-reference.md): layers, contracts and the Firestore layout.
3. The issue: its definition of done is the spec.
4. For UI work, [DESIGN.md](../DESIGN.md) (tokens and components) and [PRODUCT.md](../PRODUCT.md)
   (who the app is for, its tone).

**Team rules and personal preferences live in different places.** A rule everyone follows goes in
AGENTS.md, through a pull request the team agrees on. A preference that is only yours (for example "ask me
before each commit") goes in your agent's own memory or settings (`~/.claude/` for Claude Code), never in
the repository.

### Skills

- `.claude/skills/` and `.agents/skills/` (the same skills, for Claude Code and for other agents): the
  official Firebase skills, pinned in [skills-lock.json](../skills-lock.json). The ones we use most are
  `firestore-rules-creation` to write rules and `firebase-security-rules-auditor` to check them before a
  review.
- Design work uses the [impeccable](https://github.com/pbakaus/impeccable) and Material 3 skills, installed
  by each person. Impeccable reads PRODUCT.md and DESIGN.md, so a proposal grows out of our "Morning on the
  lake" identity instead of a generic Material screen.
- Claude Code's built-in `/code-review` and `/simplify` commands check a diff for bugs and for clean-ups.
- Some of us also install personal skills in `~/.claude/`, for example
  [mattpocock-skills](https://github.com/mattpocock/skills) (`code-review` against our standards and the
  issue, `grilling` to stress-test a plan). They add to AGENTS.md; they never replace it.

## The workflow, step by step

### 1. Design first

A new screen is drawn in Figma before it is coded, on the M3 page, in its feature's section, with all its
states (loading, empty, error, landscape, large text). The agent draws through the Figma MCP server, with
impeccable, from the issue's definition of done. The developer picks between the directions it proposes;
the agent never decides the design alone.

### 2. Plan before code

The agent drafts the plan from the issue and AGENTS.md; the developer corrects it and approves it. Nothing
is coded until the developer has read and agreed to the plan. It covers:

- which files change, which data and states, which edge cases and failure paths;
- the list of test cases, which becomes the spec the code is written against;
- how the closest existing feature already does it (the agent looks it up, so the new code follows the same
  pattern);
- how the work splits into pull requests.

Key design decisions (a new collection, a state model, a rule) are the developer's. For the hardest part
(security rules, parsing, tricky logic), writing it yourself first and asking the agent to review it is the
best way to own it.

### 3. Implement in small steps

- Each agent session works in its own git worktree (`git worktree add`, Claude Code's worktrees in
  `.claude/worktrees/`, or an app that runs several agent sessions side by side), so several tasks can run
  in parallel without touching your checkout.
- The agent works one layer at a time (model, repository and rules, ViewModel, screen), each step with its
  tests, following [Commits](../AGENTS.md#commits).
- For a larger task, a second agent can review the first one's work before you do: one implements, the other
  checks the diff against AGENTS.md, [docs/architecture.md](architecture.md) and the issue, and they go back
  and forth until nothing blocking is left.
- The developer reads each commit's diff and asks the agent "why this and not X?" about anything unclear.
- The agent runs only the tests it touches while working
  (`./gradlew testDebugUnitTest --tests '*Symptom*'`), and the full checks before pushing.

### 4. Tests that can fail

An agent writes tests that pass easily; we check that they can also fail. The rules are in
[Tests](../AGENTS.md#tests) (virtual time, never real delays); our habits on top of them:

- For each new test, break the code on purpose (or ask the agent to) and check that the test fails.
- A test never depends on today's date: it passes a fixed `Clock` instead of calling `LocalDate.now()`, the
  way the screens share "now" in tests ([agent reference](architecture-agent-reference.md#appointment-form)).
- A fake is tested through the production code that uses it, such as a ViewModel or use case, never on its
  own; the real repository is tested on the Firestore emulator.
- Aim for every new line and branch covered: in a small pull request, one uncovered `?:` can drop it below
  SonarCloud's quality gate. Checking partly covered branches is a good job for the agent.

### 5. Before opening the pull request

The agent runs this checklist with the developer:

- **Size**: fetch the PR's actual base branch and set `base` to its remote-tracking ref (`origin/main`
  for a normal PR, or the parent branch for a stacked PR). Use
  `git diff --stat "$base"...HEAD -- app/src/main/java functions/src firestore.rules` for production
  code, and `git diff --stat "$base"...HEAD` for the full diff. Check both the approximate 400 production
  lines and 1,000 total changed lines, tests included, applying the generated-file and fixture exclusions
  in [Pull requests](../AGENTS.md#pull-requests). Above those limits, propose a split or explain the exception.
- **Run the app** on the flows the change touches, in portrait and landscape, and note what was tried.
- **Screenshots** for any change to what the user sees: before and after, and landscape when relevant. The
  agent can take them from the emulator with `adb exec-out screencap -p > shot.png`.
- **Diagrams**: a new screen, use case or repository updates its feature diagram in `docs/`; the agent edits
  the `.excalidraw` JSON as described in the
  [agent reference](architecture-agent-reference.md#editing-diagrams), and the developer looks at the
  exported SVG.

### 6. The pull request

The agent drafts the description from the [template](../.github/PULL_REQUEST_TEMPLATE.md), kept short: a
one-sentence summary, one line per change, the definition of done ticked, a one-line test summary and the
screenshots. The **AI usage** section says which AI was used and that the author reviewed it; that is the
only AI disclosure the body needs.

When CI or SonarCloud fails, the agent reads the failed job's log (`gh run view --log-failed`) and
SonarCloud's new issues, then proposes a fix.

### 7. Reviewing with AI

An agent is a good first reader of a pull request, but its findings are leads, not verdicts. The rules are in
[Reviews](../AGENTS.md#reviews): *Request changes* for bugs, missing tests and broken conventions, *Comment*
for suggestions. Our habits on top of them:

1. Ask the agent for a first review, with `/code-review` or in your own words. Whatever the prompt, ask it to:
   - check the diff against the issue's definition of done, AGENTS.md, [docs/architecture.md](architecture.md),
     [DESIGN.md](../DESIGN.md) for a screen, and the [pull request template](../.github/PULL_REQUEST_TEMPLATE.md);
   - compare it with current industry practice for what the pull request does, and how it does it, not only
     with our docs;
   - check that the tests can fail: break the code they cover on a scratch copy, one change at a time, and list
     what no test catches;
   - say for each finding whether it blocks the merge or is a suggestion.
2. **Check every finding yourself** against the code, the issue's definition of done and the matching
   existing feature. Many "bugs" turn out to be what the issue asked for or the pattern the app already
   uses. Post only what survives.
3. Run the branch and try the flows it changes: running the app finds the bugs that reading doesn't.
4. Post each finding as an inline comment on its line, so the author can answer on its thread. Keep
   `suggestion` blocks for small fixes (wording, a constant); describe a logic fix in words and let the
   author write it.
5. Say in the approval what was checked: which flows were run, in which orientation, which tests were read,
   rather than a bare "LGTM".

## Credit

An AI that writes code is a contributor. Credit it at the top of every file it wrote or changed, with one
`Co-authored-by` line per AI ([Code style](../AGENTS.md#code-style)). A missing line counts as plagiarism
for the course. The pull request's AI usage section says the same at the pull request level.

## What an agent must not do

- Push to `main`, merge a pull request, bypass a required check or add a coverage exclusion.
- See real personal data: never paste a real patient's data, a real prescription, an invite code, a token or
  a key into a prompt. Tests use the fictional prescriptions in `ScannedSheets`.
- Write medical content: the app is an organizational tool, not a medical device
  ([Project context](../AGENTS.md#project-context)). Anything drafted automatically is confirmed by the user
  before it's saved.
- Add a dependency or change the build, CI or AGENTS.md without the team's agreement.

## When the agent gets it wrong

When a reviewer or a coach points out a problem an agent made (a test that can't fail, a screen without
screenshots, two flags that can contradict each other), we turn it into a rule so it doesn't happen
twice: in AGENTS.md when it applies to everyone (through a pull request), in your agent's memory when it's a
personal habit. The agent then checks it every time.

## Prompts that work

- "Draft a plan for this issue from AGENTS.md and the way the appointments feature does it: files, states,
  edge cases, tests and the pull request split. Don't write code until I approve it."
- "Implement only the repository and its emulator tests."
- "Break this function on purpose and run its tests: which test fails?"
- "Which new lines and branches of this branch aren't covered?"
- "Review this pull request against its issue's definition of done, AGENTS.md and the template, and check
  that its tests can fail. Check each finding against the existing feature before showing it to me, and
  say whether it blocks the merge."

## Tips

- With an older `gh`, `gh pr edit --body-file` fails (GitHub's Projects classic deprecation): update `gh`, or
  update the body with `gh api -X PATCH repos/Oncompanion/oncompanion/pulls/<n> -F body=@body.md`.
- SonarCloud's coverage of one file in a pull request:
  `https://sonarcloud.io/api/sources/lines?key=Oncompanion_Oncompanion:src/main/java/<path>&pullRequest=<n>`
  (the path starts at `src/`, not `app/src/`). The gate's status:
  `https://sonarcloud.io/api/qualitygates/project_status?projectKey=Oncompanion_Oncompanion&pullRequest=<n>`.
- A long task (a full `connectedCheck`, a review of several pull requests) can run as a background agent
  session in its own worktree while you keep working.
