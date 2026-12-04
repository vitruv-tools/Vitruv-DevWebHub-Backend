# Contributing

## Branches

- `develop` is the default branch. All pull requests target it.
- `main` only receives releases and hotfixes.
- Work on a short-lived branch from `develop`, e.g. `feat/…`, `fix/…`, `chore/…`, `docs/…`.

## Pull requests

- One kind of change per pull request: behaviour, removal, restructuring, move, rename, documentation or configuration. Reviewers can then check each change against its kind.
- Behaviour changes start with a commit that adds a failing test; the change follows in the next commit.
- Name the requirements the change touches. Behaviour that spans frontend and backend is specified in `vitruv-tools/vitruv-devwebhub-specs`.
- CI must pass: build and tests, Checkstyle, JavaDoc and the SonarQube quality gate. Locally, run `./mvnw verify` with JDK 21.
- Pull requests are merged through the merge queue of `develop` with **rebase and merge**, never squashed, so each commit stays visible on `develop`.
- A pull request based on another pull request's branch: once the base is merged, rebase onto `develop` before queueing, otherwise the merge queue fails with a merge conflict:

  ```shell
  git fetch origin
  git rebase --onto origin/develop <last commit of the merged base>
  git push --force-with-lease
  ```

## Releases

1. Open a pull request from `develop` to `main`, titled "Release <version>".
2. Merge it with a **merge commit**, not rebase or squash. `main` then contains the commits of `develop` unchanged, and the next release pull request has no conflicts.
3. Publish a GitHub release from `main`. The workflow `release.yml` verifies the build and attaches the JAR to the release.

## Hotfixes

1. Branch `hotfix/<name>` from `main`.
2. Open a pull request into `main` and merge it with a merge commit; release as above if needed.
3. Open a second pull request from the hotfix branch into `develop`, so the fix is not lost with the next release.
