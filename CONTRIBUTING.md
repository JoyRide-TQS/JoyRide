# Contributing to JoyRide

## Commit messages

We follow [Conventional Commits](https://www.conventionalcommits.org/), with the Jira story key as scope so Jira links the commit to the story:

```
<type>(<JIRA-KEY>): <short summary>
```

Examples:

```
feat(SCRUM-12): add booking endpoint
test(SCRUM-12): add BookingServiceTest edge cases
docs: add AI policy
```

| Type | Use it for |
|---|---|
| `feat` | A new feature |
| `fix` | A bug fix |
| `test` | Adding or changing tests only |
| `refactor` | Code changes with no behaviour change |
| `docs` | Documentation only |
| `ci` | CI/CD pipeline (GitHub Actions) |
| `build` | Build system, Docker, dependencies |
| `chore` | Other maintenance |

Rules:
- Write the summary in imperative mood, lowercase, with no final period, in about 72 characters at most.
- Use the same format for pull request titles.
- The scope is the Jira project key, `SCRUM`; it must match the Jira board so that Jira links the commit to the story.
- Changes not tied to a story (e.g. repository setup) may omit the scope: `docs: add AI policy`.

## Branches

- One branch per Jira story, named `<JIRA-KEY>-<short-description>` in kebab-case, e.g. `SCRUM-12-book-vehicle`.
- Branch from `dev`. Never push directly to `dev` or `main`.

## Pull requests and review

- Story branches are merged into `dev` through a pull request, titled with the commit convention above. `dev` is merged into `main` through a pull request as well.
- CI runs on every pull request to `dev` or `main`.
- Fill in the pull request template ([`.github/PULL_REQUEST_TEMPLATE.md`](.github/PULL_REQUEST_TEMPLATE.md)), including whether the change was AI-generated (mostly / partly / no) and which tool was used.
- CI must be green and the quality gate must pass before merging.
- At least one teammate who is not the author approves the pull request.
- An AI review runs automatically on non-draft pull requests from this repository that a bot did not open, on opening and on each push (`ai-pr.yml`). A reviewer may also ask for one on demand. It is advisory: the reviewer records each AI finding as accepted or rejected, with a reason, in the "AI review findings" section of the pull request.
- Agents never approve or merge; a human approval decides.
