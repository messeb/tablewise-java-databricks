# Architecture: onion with a DDD domain model

The service lives under `net.messeb.tablewise` and is built as an onion. Dependencies point inwards only. ArchUnit checks this on every build (`OnionArchitectureTest`).

```
            ┌──────────────────────────────────────────────────────────────┐
            │  web (inbound adapter)        infrastructure (outbound)       │
            │  REST controllers, views      JDBC, Databricks SDK, local     │
            │                               adapters, fallback, Spring      │
            │      ┌────────────────────────────────────────────────┐      │
            │      │  application                                     │      │
            │      │  use cases (@UseCase) + ports (interfaces)       │      │
            │      │      ┌──────────────────────────────────┐       │      │
            │      │      │  domain                            │       │      │
            │      │      │  aggregates, value objects,        │       │      │
            │      │      │  policies, events, repositories    │       │      │
            │      │      └──────────────────────────────────┘       │      │
            │      └────────────────────────────────────────────────┘      │
            └──────────────────────────────────────────────────────────────┘
```

## Rings

| Ring | Package | Contains | May depend on |
|---|---|---|---|
| Domain | `domain.*` | Aggregates `Reservation`, `Review`; value objects (`ReservationId`, `GuestId`, `PartySize`, `RiskScore`, `OpeningHours`, `Rating`, …); the domain services `BookingPolicy` and `DemandForecaster`; domain events; repository interfaces | JDK only |
| Application | `application.*` | Use cases (`BookTable`, `ChangeReservationStatus`, `BookFromText`, `AnswerGuestQuestion`, `SubmitReview`, `InsightsQueries`, `RecomputeForecast`, `PublishToLandingZone`, `Operations`); outbound ports in `application.port` | Domain, JDK |
| Infrastructure | `infrastructure.*` | Port implementations: `persistence` (JDBC, outbox), `databricks` (SDK adapters), `local` (offline adapters, demo data), `fallback` (proxy + capability registry), `landing`, `knowledge`; Spring wiring in `config`; settings | Everything inward |
| Web | `web.*` | REST controllers, request DTOs, JSON views, error mapping | Application, domain |

`TablewiseApplication` is the composition root.

## Bounded contexts in the domain

- **restaurant:** reference data. `Restaurant`, `OpeningHours`; the last seating is one hour before closing.
- **reservation:** the core.
  - `Reservation` is the aggregate root with its lifecycle (PENDING → CONFIRMED → SEATED → COMPLETED, or CANCELLED / NO_SHOW).
  - Each change records a `ReservationEvent`.
  - `BookingPolicy` holds the rules: opening hours, no past bookings, the online party-size limit, capacity per seating window, alternatives, and when a booking needs confirmation.
  - `Guest` carries the personal data; `GuestId` is its pseudonymous hash, the only identity that leaves the service.
- **review:** `Review` with `Rating` and `ReviewAnalysis`. Submitting a review records `ReviewSubmitted`.
- **forecast:** `DemandForecaster` (seasonal-naive, 80% band) and `StaffingPlan`.
- **knowledge:** `KnowledgeChunk`, one section of the menus and house rules.

## Ports and adapters

Every port has a local adapter and a Databricks adapter. `AdapterConfiguration` picks one per capability and wraps it in `FallbackProxy`: Databricks first, local on error.

| Port (application) | Databricks adapter | Local adapter |
|---|---|---|
| `AiAssistant` | `DatabricksAiAssistant` (Foundation Model API) | `LocalAiAssistant` (rules, templates) |
| `KnowledgeSearch` | `DatabricksVectorSearch` | `LocalKnowledgeSearch` (TF-IDF) |
| `NoShowRiskModel` | `DatabricksNoShowRiskModel` (Model Serving) | `LocalNoShowRiskModel` (logistic regression) |
| `Analytics` | `DatabricksAnalytics` (SQL warehouse) | `LocalAnalytics` (JDBC) |
| `DataQuestions` | `DatabricksDataQuestions` (Genie / text-to-SQL) | `LocalDataQuestions` (templates) |
| `JobRunner` | `DatabricksJobRunner` (Lakeflow Jobs) | `LocalJobRunner` |
| `LandingZone` → `FileStorage` | `DatabricksVolumeStorage` (UC volume) | `LocalFileStorage` |
| `EventOutbox`, `Transactions`, repositories | — | JDBC (`persistence`) |
| `PlatformDiagnostics` | `PlatformDiagnosticsAdapter` | |

## Conventions

- **Use cases** carry `@UseCase`, a plain annotation from the application ring. `ApplicationConfiguration` component-scans for it, so the inner rings stay free of Spring.
- **Aggregates** are created with factories (`Reservation.book`, `Review.submit`) and rebuilt with `restore`. Only factories and behaviour methods record events. The use case stores the aggregate and its pulled events in one transaction (transactional outbox).
- **Value objects** validate themselves (`PartySize`, `RiskScore`, `Rating`, …). Invalid input becomes `IllegalArgumentException` (400), a broken business rule becomes `DomainException` (409), and an unknown entity becomes `EntityNotFoundException` (404).
- **The wire format to Databricks** (`EventJson`, `NoShowFeatures`) is an infrastructure concern. The domain knows nothing about snake_case or JSON.
- **Tests per ring:**
  - Domain tests are pure.
  - Use-case tests use in-memory fakes for the ports.
  - Adapter tests mock the SDK.
  - Integration tests run the whole app in local mode and against a failing workspace.
