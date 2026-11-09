# Contributing to JoyRide

## Commit messages

We follow [Conventional Commits](https://www.conventionalcommits.org/), with the Jira story key as scope so Jira links the commit to the story:

```
<type>(<JIRA-KEY>): <short summary>
```

Examples:

```
feat(JR-12): add booking endpoint
fix(JR-15): reject booking when battery is low
test(JR-12): add BookingServiceTest edge cases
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
- Changes not tied to a story (e.g. repository setup) may omit the scope: `docs: add AI policy`.
