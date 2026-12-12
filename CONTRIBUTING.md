# Contributing to Tablewise

Thank you for your interest in contributing!

## Development setup

You need JDK 25+ and Maven. Python 3.12 and Node.js are only needed for the Databricks scripts and the Cloudflare Worker.

1. Fork and clone the repository.
2. Run the service locally, without Databricks:

   ```bash
   cd app && mvn spring-boot:run
   ```

3. Run the tests:

   ```bash
   (cd app && mvn verify)                                   # domain, use cases, adapters, ArchUnit
   pip install -r databricks/requirements-dev.txt && pytest databricks/tests
   (cd cloudflare && npm ci && npx tsc --noEmit)
   ```

4. Create a feature branch: `git checkout -b feat/my-feature`.

Never point tests or local runs at a real workspace by accident. Without `DATABRICKS_HOST` the service stays in local mode.

## Architecture rules

The service follows an onion architecture (see [docs/architecture.md](docs/architecture.md)):

- `domain` is plain Java.
- `application` holds the use cases and ports, with no Spring.
- `infrastructure` and `web` are the outer ring.
- The Databricks SDK is only used in `infrastructure.databricks`.

`OnionArchitectureTest` enforces these rules, so a PR that breaks them fails CI.

Every new Databricks capability needs a port, a Databricks adapter, a local adapter and a test for both.

## How to contribute

### Reporting bugs

- Search existing issues first.
- Include steps to reproduce, expected and actual behaviour, and the mode (`local`, `auto` or `databricks`).

### Suggesting features

- Open a Discussion or an issue with the `enhancement` label. Explain the use case, not only the feature.

### Pull requests

1. Make sure all tests pass.
2. Update `CHANGELOG.md` under `[Unreleased]`.
3. Open a PR against `main` with a descriptive title.
4. Address the review feedback.

## Commit messages

Use [Conventional Commits](https://www.conventionalcommits.org): `feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `chore:`.

## Code style

- **Java:** 4-space indent, 140-column lines, records for value objects, constructor injection, no field injection, no Lombok.
- **Python:** follow PEP 8 and keep the job scripts runnable with `--help`.
- **SQL:** uppercase keywords, and keep the column names that the Java adapters read stable.
