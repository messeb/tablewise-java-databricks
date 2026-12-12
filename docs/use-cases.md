# Tablewise — use cases

Tablewise is a reservation platform for a small restaurant group (four restaurants in two
cities). It is a demo data product: the Java service handles reservations, and Databricks holds
the AI, analytics and batch work. Each use case below names the Databricks feature it shows,
the Java SDK call that uses it, and the local fallback that runs when Databricks is not
configured or not reachable.

| # | Use case | Who | Databricks feature | Java SDK call | Local fallback |
|---|----------|-----|--------------------|---------------|----------------|
| 1 | **Book in plain language** – "table for 4 at Luna next Friday 8pm, window seat" becomes a reservation | Guest | Foundation Model API (pay-per-token LLM endpoint) | `servingEndpoints().query()` with chat `messages` | Rule-based parser (regex for party size, date, time, restaurant) |
| 2 | **Concierge chat (RAG)** – "Is there a vegan menu at Luna?" answered from menus and policies | Guest | Vector Search (delta-sync index, managed embeddings) + LLM | `vectorSearchIndexes().queryIndex()` then `servingEndpoints().query()` | In-memory keyword (TF-IDF) search over the same documents, plus an answer template |
| 3 | **No-show risk scoring** – every new booking gets a risk score; high risk means the guest must confirm or leave a deposit | Host | Custom model serving endpoint (MLflow model in Unity Catalog, trained by a job) | `servingEndpoints().query()` with `dataframe_records` | Logistic formula with the same features and hand-tuned weights |
| 4 | **Personal confirmation message** – friendly confirmation text with the restaurant's details | Guest | LLM endpoint | `servingEndpoints().query()` | Text template |
| 5 | **Review insights** – sentiment, short summary and topics for each guest review | Manager | LLM endpoint (online) and SQL AI functions `ai_analyze_sentiment` / `ai_summarize` (batch job) | `servingEndpoints().query()` | Word-list sentiment analysis |
| 6 | **Operations dashboard** – covers, occupancy, no-show rate, revenue per restaurant and day | Manager | SQL warehouse over gold tables of a Lakeflow declarative pipeline | `statementExecution().executeStatement()` with named parameters | The same KPIs as SQL on the operational database (H2/Postgres) |
| 7 | **Demand forecast and staffing** – expected covers for the next 14 days and suggested staff | Manager | Python job writes a `demand_forecast` table | `statementExecution().executeStatement()` | Local job: weekday average over the last 8 weeks |
| 8 | **Ask your data** – "Which restaurant had the most no-shows last month?" | Manager | AI/BI Genie space (if configured), otherwise LLM text-to-SQL on the warehouse | `genie().startConversation()` / `getMessageAttachmentQueryResult()` | Rule-based question → SQL on H2, with a read-only SQL check |
| 9 | **Run data jobs from the app** – refresh pipeline, retrain the no-show model, rebuild the knowledge index, watch run status | Admin | Lakeflow Jobs (deployed by the bundle, found by tag) | `jobs().list()`, `jobs().runNow()`, `jobs().getRun()`, `jobs().listRuns()` | In-process job runner that runs the local versions of the same steps |
| 10 | **Event ingestion** – each reservation change becomes an event and is shipped as NDJSON into a Unity Catalog volume, picked up by Auto Loader | System | UC Volumes + Files API + Auto Loader (`read_files`) in the pipeline | `files().upload()` | Files written to `./data/volume/…` |
| 11 | **Publish reference data** – restaurants and knowledge documents (menus, policies) are published to the volume as the source for the pipeline and the vector index | Admin | UC Volumes + Files API | `files().upload()`, `files().listDirectoryContents()` | Local directory |
| 12 | **Platform status** – shows which features run on Databricks or locally, the workspace identity and the warehouse state | Admin | Workspace / IAM / SQL warehouses APIs | `currentUser().me()`, `warehouses().get()` | "local" status |

## Reservation lifecycle

```
PENDING ──confirm──▶ CONFIRMED ──seat──▶ SEATED ──complete──▶ COMPLETED
   │                     │                  
   └──────cancel─────────┴──cancel──▶ CANCELLED
                         └──no-show──▶ NO_SHOW
```

A booking starts as `CONFIRMED` when its no-show risk is low, or as `PENDING` (guest must
confirm) when the risk is above the threshold (default 0.35). Every change writes a
`reservation_event` to an outbox. The outbox is flushed to the landing volume every 30 seconds.

## Data flow

```
Java service (Cloudflare Container)              Databricks
───────────────────────────────────              ──────────────────────────────────────────────
reservations DB (H2 / Postgres / Lakebase)
   │ outbox ──files().upload()──▶ /Volumes/<cat>/<schema>/landing/reservation_events/*.json
   │ reviews ─files().upload()──▶ /Volumes/.../landing/reviews/*.json
   │ restaurants, knowledge ────▶ /Volumes/.../landing/{restaurants,knowledge}/
   │                                     │ Auto Loader (Lakeflow declarative pipeline)
   │                                     ▼
   │                               bronze_* ─▶ silver_reservations (AUTO CDC, SCD1), silver_reviews
   │                                     ▼
   │                               gold_daily_metrics, dim_restaurants  (materialized views)
   │                                     ▼
   │                               jobs: demand_forecast, review_insights (AI functions),
   │                                     noshow model (MLflow → UC → serving endpoint),
   │                                     knowledge_docs → vector search index
   │
   ├─ statementExecution ◀── gold tables, forecast
   ├─ servingEndpoints  ◀── LLM endpoint, tablewise-noshow endpoint
   ├─ vectorSearchIndexes ◀─ knowledge_docs_index
   ├─ genie ◀────────────── Genie space (optional)
   └─ jobs ─────────────── runNow / getRun
```

## Fallback rules

* `tablewise.mode=local` – never calls Databricks (default when `DATABRICKS_HOST` is not set).
* `tablewise.mode=databricks` – uses Databricks for every feature that has its settings (for
  example a warehouse ID for analytics).
* `tablewise.mode=auto` – Databricks when the SDK is configured, otherwise local.
* With `tablewise.fallback-on-error=true` (default), any failed Databricks call is retried on the
  local implementation. The status page shows which provider answered the last call and the last
  error.
* Each feature can be overridden on its own, for example `tablewise.capabilities.genie=local`.
