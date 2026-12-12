# Databricks review: what each feature does in Tablewise

<p align="center"><img src="assets/readme-header.png" alt="Tablewise: reservations in a Java service, intelligence on Databricks" width="100%"></p>

Tablewise is a restaurant reservation system. The Java service handles the transactional part: it takes bookings, moves them through their statuses and answers guests. Everything that needs data at scale or a model runs in Databricks. That covers the booking history, the forecast, the no-show model, the knowledge index and the language model.

This review goes through each Databricks feature and covers six points:

1. The job it does for the product.
2. Where it lives in the code.
3. When it runs.
4. What the app does when it is not available.
5. What it costs to keep running.
6. How sound the current implementation is.

## At a glance

| # | Databricks feature | Contribution to the product | Called from | Runs | Local fallback |
|---|---|---|---|---|---|
| 1 | **Foundation Model APIs** (LLM serving) | Turns "table for 4 at Luna on Friday 8pm" into a booking. Writes confirmations, answers the concierge, rates reviews. | `DatabricksLlmClient`, `DatabricksAiAssistant` | Per request | Regex parser and templates (`LocalAiAssistant`) |
| 2 | **Vector Search** | Finds the menu and house-rule sections that the concierge answers from (RAG). | `DatabricksVectorSearch` | Per question | TF-IDF index (`LocalKnowledgeSearch`) |
| 3 | **MLflow + Unity Catalog models + Model Serving** | Scores every new booking with a no-show risk. Risky bookings need confirmation. | `DatabricksNoShowRiskModel` and `train_noshow_model.py` / `deploy_noshow_endpoint.py` | Per booking; training weekly | Logistic regression trained in-process (`LocalRiskModel`) |
| 4 | **SQL Warehouse + Statement Execution API** | Serves the dashboard: KPIs, daily covers, leaderboard, forecast. | `DatabricksSqlExecutor`, `DatabricksAnalytics` | Per dashboard load | Same queries on the app DB (`LocalAnalytics`) |
| 5 | **Genie** (AI/BI) | "Ask your data": answers questions in plain language over the gold tables. | `DatabricksDataQuestions` | Per question | LLM text-to-SQL behind `ReadOnlySqlGuard`, else templates |
| 6 | **Unity Catalog Volumes + Files API** | Landing zone. The outbox events, reviews, restaurants and knowledge chunks leave the app here as NDJSON. | `DatabricksVolumeStorage`, `PublishToLandingZone` | Every flush interval | Local directory with the same layout |
| 7 | **Lakeflow Declarative Pipelines** (Auto Loader, AUTO CDC) | Turns raw events into bronze → silver (current reservation state, SCD 1) → gold metrics. | `databricks/src/pipeline/*.sql` | Hourly (refresh job) | The app DB *is* the current state |
| 8 | **Lakeflow Jobs** | Orchestrates setup, the hourly refresh, weekly training and the index build. The app can start runs and show them. | `DatabricksJobRunner`, `resources/jobs.yml` | Scheduled + on demand | In-process task runner (`LocalJobRunner`) |
| 9 | **AI Functions in SQL** | `ai_analyze_sentiment`, `ai_summarize` and `ai_classify` over all reviews in one batch. | `src/review_insights.sql` | In the refresh job | Per-review LLM call or keyword rules |
| 10 | **Serverless compute** (jobs, pipeline, warehouse) | Lets everything above run without cluster management. | `databricks.yml` environments | — | n/a |
| 11 | **Asset Bundles** | One `databricks bundle deploy` creates all of it per target (dev/prod). | `databricks/` | Deploy time | n/a |
| 12 | **Workspace / SCIM / Warehouses / Catalogs APIs** | Status page: who the app runs as, whether the warehouse is up, and whether this is Free Edition or a paid workspace. | `DatabricksPlatformInfo` | Status page | Shows "local" |

## How the pieces fit

![Tablewise architecture](assets/social-preview.png)

The service never reads Delta tables directly. It talks to Databricks through the Java SDK only, using two paths:

- **Write path (events out):** the transactional outbox is flushed to the landing volume. Auto Loader picks the files up. Because the app writes files and never tables, it needs no warehouse to take bookings, and a Databricks outage cannot block a reservation.
- **Read path (intelligence in):** gold tables via a SQL warehouse, models via serving endpoints, and knowledge via the vector index. Each of these sits behind a port with a local implementation. `FallbackProxy` tries Databricks first and falls back on any error. `CapabilityRegistry` reports per capability which side answered, so the UI badges show *LOCAL* or *DATABRICKS* honestly.

The rest of this review goes through the features one by one.

---

### 1. Foundation Model APIs: the language layer

**Contribution:** the LLM endpoint drives four product features:

- **Natural-language booking:** turns free text into strict JSON with restaurant, date, time, party size and requests. The result is validated against the real restaurant list before a booking is made.
- **Confirmation drafts:** personal confirmation texts that mention the guest's special requests.
- **Concierge answers:** grounded in the retrieved knowledge chunks, with a citation of the sections it used.
- **Review analysis:** sentiment, a score and topics for one review in real time.

**Implementation:** `servingEndpoints().query()` with chat messages. `chatJson` strips markdown fences and parses with Jackson, and invalid output counts as a failure, which triggers the fallback. The default endpoint is `databricks-meta-llama-3-3-70b-instruct` (pay-per-token), and you can change it with `TABLEWISE_LLM_ENDPOINT`.

**Assessment:**

- Good: the model never writes to the database directly. Its output is parsed, checked against reference data and then goes through the same `BookTable` rules as a form booking.
- Watch: the endpoint must accept `content` as a plain string, which Llama does. Pay-per-token is subject to rate limits, so a demo under load will show fallbacks. That is the intended behaviour, but it is worth knowing.

### 2. Vector Search: retrieval for the concierge

**Contribution:** answers to "can I bring my dog?" come from the restaurant's own house rules, not from the model's imagination.

**Implementation:**

- The app publishes `knowledge/knowledge_chunks.json`, one chunk per `##` section of the markdown files.
- `build_knowledge_index.py` MERGEs the chunks into `knowledge_docs`, a Delta table with Change Data Feed. It then creates or syncs the delta-sync index `knowledge_docs_index`, with managed embeddings (`databricks-gte-large-en`) on `content`.
- The app queries in `HYBRID` mode with a `restaurant_id` filter that also includes the group-wide chunks.

**Assessment:**

- Good: managed embeddings mean the Java side never computes vectors, and the same chunk IDs exist in the local TF-IDF index, so answers are comparable.
- Cost: a STANDARD vector search endpoint is **billed while it exists**, even when idle. It is the most expensive always-on item in the bundle. Delete it (`bundle destroy`, or remove `tablewise_vs`) when the demo is not in use.

### 3. MLflow, Unity Catalog models and Model Serving: no-show risk

**Contribution:** every booking gets a probability of not showing up. Above `risk-threshold` (0.35), the booking starts as `PENDING` and needs confirmation. The score also feeds the gold metrics (`avg_risk_score`).

**Implementation:**

- `train_noshow_model.py` builds the features from `silver_reservations`, with the guest's prior visits and no-shows counted cumulatively so there is no leakage.
- It fits a scikit-learn pipeline, logs AUC and log-loss, and registers `<catalog>.<schema>.noshow_model` with the alias `champion`.
- `deploy_noshow_endpoint.py` points `tablewise-noshow` at the champion version (scale-to-zero).
- The app sends `dataframe_records` whose keys match the training columns exactly (`NoShowFeatures#asRecord`). An offline test checks that contract.

**Assessment:**

- Good: train and serve share one feature contract, the alias decouples deploy from training, and scale-to-zero keeps idle cost near zero.
- Watch: the first request after scale-to-zero has a cold start of tens of seconds. The SDK call times out, and that booking uses the local model, which is acceptable for a demo. For production, disable scale-to-zero or warm the endpoint up.

### 4. SQL Warehouse and the Statement Execution API: the dashboard

**Contribution:** the Insights tab reads `gold_daily_metrics`, `demand_forecast`, `review_insights` and `dim_restaurants`, so the dashboard reflects *all* history and not only what the app database holds.

**Implementation:** `executeStatement` with `INLINE` / `JSON_ARRAY`, named parameters (no string concatenation of user input), polling with cancel on timeout, and conversion into a generic `TabularResult`. The bundle uses an existing warehouse that `scripts/bundle.sh` detects (on Free Edition, the built-in Serverless Starter Warehouse).

**Assessment:**

- Good: parameterised SQL, bounded waits and a small, cheap warehouse.
- Limit: INLINE results are capped at 25 MiB. That is fine for aggregates, but not for exports.

### 5. Genie: questions in plain language

**Contribution:** managers can ask "which restaurant had the most no-shows last month?" and get a table back.

**Implementation:** `genie().startConversation` → poll → `getMessageAttachmentQueryResult`. Without a Genie space, the app falls back to LLM text-to-SQL over a schema description. That SQL passes `ReadOnlySqlGuard` (single `SELECT`/`WITH` only, no DDL or DML) and runs on the warehouse.

**Assessment:**

- Good: two Databricks-native options and a safe guard in front of generated SQL.
- Gap: the bundle does **not** create the Genie space, because its serialized format is not stable in the CLI used here. You create it once in the UI over the gold tables and set `TABLEWISE_GENIE_SPACE_ID`.

### 6. Unity Catalog Volumes and the Files API: the landing zone

**Contribution:** the volume is the only interface from the app into the lakehouse. Its folders are `reservation_events/`, `reviews/`, `restaurants/` and `knowledge/`.

**Implementation:**

- `PublishToLandingZone` flushes unpublished outbox rows to one NDJSON file per batch on a schedule, then marks them published.
- Only the pseudonymous `guest_id` (a SHA-256 prefix) is written. Names and e-mail addresses never leave the app.

**Assessment:**

- Good: this is a simple, robust and governed contract (UC permissions on the volume), and privacy is handled by design.
- Watch: delivery is at least once. A crash between upload and "mark published" duplicates a file. The pipeline tolerates this because AUTO CDC keys on `reservation_id` and sequences by `occurred_at`.

### 7. Lakeflow Declarative Pipelines: bronze → silver → gold

**Contribution:** turns an event stream into the current state of every reservation and into daily business metrics.

**Implementation:**

- `01_bronze`: streaming tables built with `read_files`, with expectations that drop rows missing their keys.
- `02_silver`: `AUTO CDC ... STORED AS SCD TYPE 1` for reservations; `dim_restaurants` takes the latest version per ID.
- `03_gold`: the materialized view `gold_daily_metrics` with occupancy, revenue, no-shows and average risk.

**Assessment:** this is idiomatic, current syntax with data-quality expectations, and serverless runs incrementally. It has been checked against the bundle JSON schema and CLI validation, **but not executed against a live workspace**.

### 8. Lakeflow Jobs: orchestration, visible in the app

**Contribution:** four jobs, each tagged `tablewise_job`:

- `setup`: seed → pipeline → forecast + review insights + training → endpoint.
- `refresh`: hourly.
- `train_noshow`: weekly.
- `knowledge_index`.

The Operations tab lists them, starts runs and shows the run state.

**Implementation:** the app finds jobs by tag rather than by ID, so dev-mode name prefixes do not matter. It uses `jobs().runNow / getRun / listRuns`.

**Assessment:** discovery by tag is robust. Starting jobs from the app needs `CAN_MANAGE_RUN` on the jobs. The prod target grants this through the bundle-level `CAN_RUN` permission for the service principal.

### 9. AI Functions in SQL: batch review insights

**Contribution:** a sentiment, a one-line summary and a topic (food, service, wait time and so on) for *every* review in one SQL statement, with no Python and no model management.

**Assessment:** this is the cheapest way to enrich text at scale. The single-review path in the app (feature 1) and the batch path here produce the same fields, so the dashboard works with either source.

### 10–12. Serverless, Bundles, platform APIs

- **Serverless:** jobs use `environments` with environment version 3. The pipeline and the warehouse are serverless, and there is no cluster configuration anywhere.
- **Bundles:**
  - Variables cover catalog, schema and endpoints.
  - `dev` runs in development mode with prefixed names and paused schedules.
  - `prod` grants the app's service principal its run permissions.
  - Resource keys are unique across types; validation caught a collision here.
- **Platform APIs:** `currentUser().me()` and `warehouses().get()` make the status page show *who* the app is and whether the warehouse is running. `catalogs().list()` and `warehouses().list()` let `WorkspaceEdition` tell Free Edition from a paid workspace and point out a catalog that does not exist.
- **Free Edition or paid:** the bundle hardcodes no catalog or warehouse. `scripts/bundle.sh` detects both (on Free Edition: catalog `workspace` and the built-in warehouse) and makes model serving best-effort on Free Edition.

---

## The local fallback

The local fallback is what lets you develop and demo the app without a workspace, and what keeps it up when Databricks is not reachable.

| Mode | Behaviour |
|---|---|
| `TABLEWISE_MODE=local` | Never touches Databricks. This is the default when no host is configured. A `~/.databrickscfg` alone does **not** switch the mode. |
| `auto` | Databricks first, local on error, per call. |
| `databricks` | Databricks only, and errors surface. Useful to prove the integration. |
| `tablewise.capabilities.data-questions=local` | Override per capability (`ai`, `knowledge-search`, `risk-scoring`, `analytics`, `data-questions`, `jobs`, `files`). |

The integration test `DatabricksFallbackIntegrationTest` runs the whole app against a `WorkspaceClient` mock in which every call throws. Every endpoint still answers.

## Verification status

| Check | Result |
|---|---|
| Java tests (domain, use cases, adapters, integration, ArchUnit) | 70 / 70 pass |
| Python job logic (seed → features → model AUC > 0.65 → forecast) | 3 / 3 pass offline |
| Bundle config against the CLI JSON schema | 0 errors |
| `databricks bundle validate` (dummy host) | Passes static checks; stops at authentication, as expected |
| Cloudflare Worker `tsc --noEmit` | Pass |
| Deployed to a real workspace | **Not done**, on purpose |
| Container image built | Not done (Docker not available locally) |

## Risks and next steps

1. **Cost:** the vector search endpoint is always on. The serving endpoint is scale-to-zero, and the warehouse stops after 5 minutes.
2. **Genie space:** create it manually and set the ID. Automate it once the bundle resource format settles.
3. **First live run:** deploy to `dev`, run `tablewise_setup` and check three things: the pipeline expectations, the model AUC and the endpoint state. Then switch the app to `TABLEWISE_MODE=databricks` once to surface integration errors before going back to `auto`.
4. **State in the container:** Cloudflare container disks are ephemeral. Use `TABLEWISE_DB_URL` (Postgres or Lakebase) for anything beyond a demo.
5. **Architecture:** an onion/DDD restructuring of the service was started and paused. The services currently use the domain types directly, and the ports already isolate Databricks from the business logic.
