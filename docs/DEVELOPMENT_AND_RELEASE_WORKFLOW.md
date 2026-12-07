# Development and release workflow

`uat` is the development and acceptance branch. `main` is the production release source. UAT was created from the deployed main commit `c853de4fc84cdaa05720ecd8c9fc5821c1991064`.

## Develop and test on UAT

Start on `uat`, fetch remote updates and retain any unrelated local changes:

```bash
git switch uat
git pull --ff-only origin uat
```

Make the fix, run the relevant checks and commit only the intended files. Push with:

```bash
git push origin uat
```

The existing backend and frontend verification workflows run for applicable changes on `uat`, as well as on `main` and pull requests. They retain their path filters, so documentation-only updates do not require application builds. A failed check must be investigated before promotion.

Acceptance work should use isolated training data or a separately authorized UAT environment. The branch alone does not create a server, hostname, deployment or database. Do not seed production financial records for testing.

## Promote a validated release

On GitHub, create a pull request with **base `main`** and **compare `uat`**. Review the complete release diff, successful checks and acceptance results. Merge the validated changes into `main` when releasing them. A merge commit preserves the shared branch history for this long-lived UAT branch.

The existing production workflow remains an explicit release action:

1. Open **Actions**, then **Production release**.
2. Select **Run workflow** and branch **main**.
3. CI verifies the release, publishes immutable image digests and deploys through the restricted SSH command.
4. Confirm workflow success, the server's active commit and health, and that maintenance is off.

Pushing or merging into `main` runs verification but does not automatically dispatch this workflow. Selecting `uat` for the production workflow does not deploy it: publish/deploy jobs remain restricted to `main`.

## Continue development after release

Return to `uat` and synchronize the released history, preserving ongoing work:

```bash
git fetch origin
git switch uat
git pull --ff-only origin uat
git merge origin/main
git push origin uat
```

Resolve and review any conflict; do not force-push, reset shared branches or discard unrelated work. Continue the next change on UAT.

The current setup does not assert GitHub branch protection or require a separate paid GitHub environment. Repository rules can be reviewed separately if enforcement is needed; this change establishes branch, CI and contributor workflow without changing production access permissions.
