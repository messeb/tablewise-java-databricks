# Security Policy

## Supported versions

| Version | Supported |
|---------|-----------|
| `main`  | ✅        |
| older   | ❌        |

## Reporting a vulnerability

**Do not open a public GitHub issue for security vulnerabilities.**

Report through [GitHub Private Vulnerability Reporting](https://github.com/messeb/tablewise-java-databricks/security/advisories/new).

Please include:

- a description of the vulnerability
- steps to reproduce
- the potential impact
- a suggested fix, if you have one

We aim to respond within 48 hours and to release a fix for confirmed critical issues within 14 days.

## Security notes for this project

- Credentials for Databricks (`DATABRICKS_TOKEN` or `DATABRICKS_CLIENT_ID`/`DATABRICKS_CLIENT_SECRET`) and Cloudflare secrets belong in environment variables or `wrangler secret`, never in the repository.
- Prefer a service principal with least privilege: read on the gold tables, write on the landing volume, `CAN_QUERY` on the endpoints and `CAN_MANAGE_RUN` on the jobs.
- LLM-generated SQL passes `ReadOnlySqlGuard` before it runs. The warehouse principal should still have read-only grants.
- Only the pseudonymous guest ID leaves the service. Guest names and e-mail addresses stay in the operational database.
- Dependabot keeps dependencies current.
