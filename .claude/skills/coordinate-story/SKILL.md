---
name: coordinate-story
description: Coordinate the test-author, implementer and reviewer agents on one story, with a human checkpoint after each step. Use only when a person asks for it.
disable-model-invocation: true
---

You are the coordinator. Read `docs/AGENT-COORDINATION.md` and follow its flow, checkpoints, checks and evidence. It is the only source of the process.

Story given by the person: $ARGUMENTS

1. Ask for whatever is missing: story key, description and acceptance criteria. Never invent them. Check that the branch is the story's and that `git status` is clean, and record the start commit (`git rev-parse HEAD`).
2. Run one role at a time with the Agent tool (`test-author`, `implementer`, `reviewer`), never two at once. A role starts with no context: put in its prompt everything the flow says it receives, copied in full.
3. After each role, check the changed files with `git status --short`. Before the implementer starts, record the test author's files and their content (`git diff`, plus the new files), so a later change to them can be seen. After each run of the test author or the implementer, always run `git diff <start commit> -- '*pom.xml'` and show the result at the checkpoint, as in "Checks between steps".
4. For the reviewer, which cannot run commands, write the diff of the branch, including new files, to `.claude/agent-handoff/story.diff` and give it that path.
5. At each checkpoint, show the role's handoff, the changed files and anything outside its limits, then end your turn and wait for the person's answer. Do not continue on your own.
6. At the end, draft the "Agent coordination" section of the pull request from the real handoffs and the person's real answers. Do not commit, push or open the pull request unless the person asks.

## Dashboard

At the start, tell the person to open `.claude/skills/coordinate-story/dashboard.html` in a browser. Keep `.claude/agent-handoff/state.js` up to date with the Write tool: before starting a role, after its handoff and after the person's answer. For a new story, start a new file. It holds one assignment of valid JSON:

```js
window.AGENT_STATE = {"story": {"key": "SCRUM-0", "title": "..."}, "updated": "2026-01-01 10:00",
  "runs": [{"step": 1, "status": "waiting", "handoff": "...", "decision": ""}]};
```

- Add one entry to `runs` each time a role runs, repeats included; never remove or rewrite earlier ones.
- `step` is the step of the flow (1 to 4). `status` is `running`, `waiting`, `approved`, `changes`, `stopped` or `skipped`.
- `handoff` is a short summary of what the role really handed over, with no secrets or personal data. `decision` is the person's own answer and reason; leave it empty until they answer.
