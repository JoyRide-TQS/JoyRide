# JoyRide: AI Policy

## 1. Course rules (guidelines, section 6.2)

The course-wide rules on AI presented in the first lecture apply. In addition:

- AI assistants and agents may be used for production code, tests, documentation and reviews, within the team's AI policy (AI1).
- The team is accountable for every merged change, whoever or whatever wrote it. Any member may be asked at a checkpoint to explain any merged code.
- Agents never merge: a human approves every pull request.
- Do not give AI services secrets, credentials or personal data; use synthetic test data.
- Declare AI use once, in the QA Manual (AI1).

## 2. Team policy

**Principle:** AI is a tool, not an author. The team member who opens a pull request owns every line in it and must be able to explain it at a checkpoint.

### Allowed
- Generating production code, tests, Gherkin step definitions and documentation drafts.
- Generating a story's implementation from its Gherkin scenarios or specification (AI4), delivered as a pull request.
- AI-assisted code review on pull requests (AI3), as a complement to human review. It runs automatically on non-draft pull requests from this repository that a bot did not open, on opening and on each push (`ai-pr.yml`); a reviewer may also ask for one on demand. It is advisory: it never approves or merges.
- AI triage of CI runs of pull requests that fail or have flaky tests (AI7, `ai-triage.yml`, active once it is on `main`). It only comments.
- Coordinating several agents on a story, with human checkpoints between them (AI6), as in [AGENT-COORDINATION.md](AGENT-COORDINATION.md).
- Explaining errors, CI failures and unfamiliar APIs.

### Not allowed
- Merging or approving pull requests with an agent; a human approval always decides.
- Sharing secrets, tokens, credentials or personal data with any AI service. Test data is always synthetic.
- Deleting, disabling or weakening tests, or lowering coverage limits, to make AI output pass.
- Committing AI output you have not read, run and understood.
- Letting AI define business rules or acceptance criteria without Product Owner review.

### Practices
- Agents follow [`AGENTS.md`](../AGENTS.md). The QA Engineer maintains it and keeps it consistent with the QA Manual; changes to it go through a pull request.
- Every pull request states in the [pull request template](../.github/PULL_REQUEST_TEMPLATE.md) whether it was AI-generated (mostly / partly / no) and which tool was used.
- The reviewer marks each finding of an AI review as accepted or rejected, with a reason, in the pull request.
- AI-generated code meets the same Definition of Done: tests, coverage and quality gate.

### Advice for newcomers
- Give the agent the story, its acceptance criteria and `AGENTS.md`; ask for tests first.
- Review AI changes as strictly as a teammate's: check edge cases, invented APIs and missing tests.
- If an AI suggestion conflicts with the QA Manual, the manual wins.

## 3. AI Models

| Tool or agent (and model) | Used for | How the output was verified |
|---|---|---|
| Claude Opus 5.5 | Backend, complex logic, story generation from specs (AI4) | Human PR review, CI, quality gate, mandatory tests |
| Claude Sonnet 5.5 | Unit/integration tests, Gherkin steps, refactoring, docs, AI-assisted PR review (AI3) | Tests run locally and in CI, coverage check; review findings marked accepted/rejected in the PR; human approval decides |
| Gemini 4 Carbon | Long and complex analysis (architecture options, hard debugging, cross-module reasoning) | Human PR review, CI, quality gate, mandatory tests |
| Gemini 4 Neon | Code generation and analysis, second opinion on tests and refactoring | Tests run locally and in CI, coverage check; human PR review and approval decides |
| Gemini 4 Hydrogen | Brainstorming, non-code work (ideas, personas and scenarios drafts, report wording) | Human review; Product Owner validates anything that affects requirements |

