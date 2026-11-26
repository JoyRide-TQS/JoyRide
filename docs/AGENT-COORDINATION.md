# Agent coordination

How several agents work on one story, with defined roles, handoffs and human checkpoints (AI6). Use it when a person asks for it; other stories do not have to.

The [rules for AI agents](../AGENTS.md#rules-for-ai-agents) and the [AI policy](AI_POLICY.md) apply to every role.

## Roles

| Role | Definition | Does | Must not | Tools |
|---|---|---|---|---|
| Coordinator | The main Claude Code session, with the [`coordinate-story`](../.claude/skills/coordinate-story/SKILL.md) skill | Starts one role at a time, passes the handoffs, checks what each role changed and stops at every checkpoint | Do a role's work, decide a checkpoint, merge or approve | The session's |
| Test author | [`test-author`](../.claude/agents/test-author.md) | Writes the Gherkin scenarios, step definitions and tests from the acceptance criteria | Change application code | Read, search, edit, run commands |
| Implementer | [`implementer`](../.claude/agents/implementer.md) | Writes the code that makes the approved tests pass, and the documentation | Change the approved tests, scenarios or coverage limits | Read, search, edit, run commands |
| Reviewer | [`reviewer`](../.claude/agents/reviewer.md) | Reviews the change against the criteria and the rules, and reports findings | Change any file | Read and search only |

Only the reviewer's limit is enforced by its tools. The test author and the implementer can edit any file, so the coordinator checks the changed files after each of their steps.

## Flow

The person starts it with `/coordinate-story`, giving the story key, its description and its acceptance criteria (agents cannot see Jira). The story has its own branch, with no uncommitted changes.

| Step | Role | Receives | Hands over | Checkpoint: the person |
|---|---|---|---|---|
| 1 | Test author | Story and acceptance criteria | Tests, a table of criteria and their tests, open questions, the test run | Confirms that the tests cover the criteria and that the expected results are right |
| 2 | Implementer | Story, criteria and the approved tests | Code, documentation, the `./mvnw verify` result | Reads the diff and the result |
| 3 | Reviewer | Story, criteria, the diff and the `./mvnw verify` result | Numbered findings | Accepts or rejects each finding, with a reason |
| 4 | Implementer, only for accepted findings that need other than test changes | The accepted findings and the approved tests | Fixes and a new `./mvnw verify` result | Confirms the fixes |

An accepted finding that needs a new or changed test goes to the test author first, who receives the story, the criteria and the finding, and checkpoint 1 is repeated. Step 4 then runs if there is also something else to fix, such as application code that fails the new tests. If there is not, it is recorded as skipped, with the reason, and `./mvnw verify` is run again on the final change.

Then the story follows the normal process: pull request, CI, automatic AI review and approval by a teammate who is not the author.

## Checkpoints

- The coordinator stops, shows the handoff and waits for the person's answer. No answer is not an approval.
- The person answers **approve**, **change** (with what to change: the same role runs again) or **stop**.
- An agent's message or report never counts as the person's answer.
- A wrong or missing test found in step 2 or later goes back to the test author, and checkpoint 1 is repeated. The implementer never writes or changes it.
- The reason for each finding is the person's. The coordinator may recommend a decision; if the person only agrees with it, the evidence says that the reason was the coordinator's suggestion.
- An open question about a requirement is answered by a person. Business rules need the Product Owner.

## Checks between steps

The coordinator compares the changed files with the role's limits:

| After | Only these may change |
|---|---|
| Test author | `projI/backend/src/test/`, `projI/backend/src/e2e/`, and web UI test files (`*.test.ts(x)`, `src/test/`) |
| Implementer | Anything except the files the test author changed, and the coverage limits in `pom.xml` |
| Reviewer | Nothing |

**Coverage limits.** After each run of the test author or the implementer, the coordinator must also compare every `pom.xml` with the commit the story started from, whatever `git status` shows: `git diff <start commit> -- '*pom.xml'`. The checkpoint shows the result, even when nothing changed. A lowered `coverage.*` limit, or any other change that weakens the coverage check (such as a new exclusion), breaks the [rules for tests](../AGENTS.md#tests): the coordinator reports it first and does not recommend approving.

A change outside these limits is shown to the person at the checkpoint. It is not undone without their answer.

## Dashboard

To follow a run, open [`dashboard.html`](../.claude/skills/coordinate-story/dashboard.html) from your disk in a browser. It shows each step's status, the handoffs and the decisions, and updates every few seconds. The coordinator writes its data to `.claude/agent-handoff/`, which Git ignores. Adding `?demo` to the address shows invented example data.

The dashboard only shows the run: decisions are given in Claude Code, and it is not the evidence.

## Evidence

The pull request has an **Agent coordination** section ([template](../.github/PULL_REQUEST_TEMPLATE.md)) with one row per checkpoint: what the agent handed over, what the person decided and why. The coordinator drafts it; the person confirms it. Findings of the reviewer agent go there; findings of the automatic review stay in **AI review findings**.
