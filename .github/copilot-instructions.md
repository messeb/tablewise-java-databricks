# Copilot Instructions

## Project overview

Tablewise is a restaurant reservation demo. A Java service handles bookings and calls Databricks through the Databricks SDK for Java for:

- LLM tasks (Foundation Model API)
- Vector Search
- a no-show model on Model Serving
- SQL on a warehouse
- Genie
- Lakeflow Jobs
- Unity Catalog volumes

`databricks/` holds the Asset Bundle with the data product. Every Databricks capability has a local fallback.

## Tech stack

- **Service:** Java 25, Spring Boot 4 (Jackson 3 `tools.jackson`), Maven, `databricks-sdk-java`, JdbcClient, H2 or Postgres.
- **Data product:** Databricks Asset Bundle, Lakeflow declarative pipeline (SQL), Python job scripts (pandas, scikit-learn, MLflow 3), AI Functions.
- **Hosting:** Cloudflare Worker + Container (TypeScript, `@cloudflare/containers`).

## Code conventions

- **Onion architecture** under `net.messeb.tablewise`, enforced by `OnionArchitectureTest`:
  - `domain` is plain Java: aggregates, value objects, policies, events and repository interfaces.
  - `application` holds the use cases (`@UseCase`, no Spring) and the ports in `application.port`.
  - `infrastructure` holds the adapters and Spring config. `web` holds the controllers and DTOs, and never imports infrastructure.
- **Databricks SDK** classes appear only in `infrastructure.databricks` (and the wiring in `infrastructure.config`).
- **New capability:** add a port, a Databricks adapter, a local adapter, and wire both in `AdapterConfiguration` with `FallbackProxy`.
- **Aggregates** are created through factories (`Reservation.book`). The use case stores the aggregate and appends its pulled events to the `EventOutbox` in one transaction.
- **Wire formats** (event JSON, model feature names) are contracts with `databricks/`. Change both sides together.
- **Privacy:** never ship guest names or e-mail addresses to Databricks; use `GuestId`.

## Testing

- `cd app && mvn verify`: domain and use-case unit tests, adapter tests with mocked SDK, Spring integration tests, ArchUnit.
- `pytest databricks/tests`: offline tests of the job logic.
- Tests must never call a real workspace.
