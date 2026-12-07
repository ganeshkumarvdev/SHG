# Repository branch workflow

- Use `uat` for ongoing development, features and bug fixes. The user requested this workflow on 7 December 2026.
- Check the current branch before editing or committing. Preserve unrelated working-tree changes when switching branches.
- Push development changes to `origin/uat`. Backend and frontend CI run on applicable UAT pushes and pull requests.
- Promote validated UAT changes into `main` for a production release, preferably through a `uat` to `main` pull request. Do not commit unfinished development directly to `main`.
- `main` is the production release source. The existing Production release workflow is manually dispatched from `main`; pushing UAT must not deploy the production application.
- After promotion, return the local development workspace to `uat` and synchronize it with `main` without force-pushing or discarding work.
- A UAT branch is not a separate deployment or database. Do not create another VPS application, hostname or database unless requested.

See [the development and release guide](docs/DEVELOPMENT_AND_RELEASE_WORKFLOW.md) for commands and handover details.
