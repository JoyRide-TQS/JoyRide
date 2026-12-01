<!--
Title: <type>(<JIRA-KEY>): <short summary>, e.g. feat(SCRUM-12): add booking endpoint
See CONTRIBUTING.md and section 3.2 of the QA Manual.
-->

## Story

SCRUM-

## What changed

<!-- A short summary of the change and why it was made. -->

## How it was tested

<!-- Unit, integration, Cucumber or end-to-end tests added or changed, and how to run them. -->

## AI use

- [ ] Mostly AI-generated
- [ ] Partly AI-generated
- [ ] Not AI-generated

Tool and model:

## Agent coordination

<!--
Only if the story used several agents (docs/AGENT-COORDINATION.md); otherwise write "Not used".
One row per checkpoint, repeated ones included.

| Checkpoint | What the agent handed over | Decision (approve / change / stop) and reason | Decided by |
|---|---|---|---|
-->

## Review checklist

- [ ] The change meets the acceptance criteria of the story
- [ ] Edge cases and error handling are covered
- [ ] Tests are meaningful, not there only for coverage; none were deleted, disabled or weakened
- [ ] CI is green and the quality gate passes
- [ ] No secrets or personal data; test data is synthetic
- [ ] For AI-generated code: no invented APIs or business rules, and the author can explain every line

## AI review findings

<!--
The AI review runs automatically on non-draft pull requests (ai-pr.yml); the reviewer may also ask for
one on demand (for example, Claude Code /code-review on this branch). Record each finding with the
decision and a short reason, or write "No findings". For example:
F1: missing test for a null vehicleId - Accepted: test added in abc1234
F2: suggests an extra null check in BookingService - Rejected: already validated by @NotNull in the DTO
-->
