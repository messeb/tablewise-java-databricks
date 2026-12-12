# Changelog

All notable changes to this project will be documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Changed

- Dependencies updated: wrangler 4.173, TypeScript 7, Maven 3.10 build image, Python job floors (mlflow 3.18, scikit-learn 1.10, pandas 3.1, databricks-sdk 0.175).
- Dependabot opens one grouped PR for all ecosystems.

### Added

- Java 25 / Spring Boot 4 reservation service using the Databricks SDK for Java:
  - LLM booking assistant, confirmations and review analysis (Foundation Model API)
  - Concierge with retrieval over Vector Search
  - No-show risk from a Model Serving endpoint
  - Dashboard on a SQL warehouse
  - "Ask your data" via Genie or text-to-SQL
  - Lakeflow Jobs control
  - Landing zone on a Unity Catalog volume
- Local fallback for every capability; `local`, `auto` and `databricks` modes.
- Onion architecture with a DDD domain model, enforced by ArchUnit tests.
- Databricks Asset Bundle:
  - Lakeflow pipeline (bronze/silver/gold with AUTO CDC)
  - Jobs for setup, refresh, no-show training and the knowledge index
  - SQL warehouse, vector search endpoint, UC volume and registered model
  - AI Functions for review insights
- Cloudflare Worker and container configuration, Dockerfile.
- Documentation: Databricks feature review, architecture, use cases, social preview image.
