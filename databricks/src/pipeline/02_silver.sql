-- Silver: current state per reservation (AUTO CDC, SCD type 1), restaurants dimension, clean reviews.

CREATE OR REFRESH STREAMING TABLE silver_reservations
COMMENT 'Latest state of every reservation, built from the event stream.';

CREATE FLOW silver_reservations_cdc AS AUTO CDC INTO silver_reservations
FROM STREAM(bronze_reservation_events)
KEYS (reservation_id)
SEQUENCE BY occurred_at
COLUMNS * EXCEPT (event_id, source_file, ingested_at)
STORED AS SCD TYPE 1;

CREATE OR REFRESH MATERIALIZED VIEW dim_restaurants
COMMENT 'Restaurants as last published by the Tablewise service (or the seed job).'
AS SELECT
  restaurant_id,
  max_by(name, published_at) AS name,
  max_by(city, published_at) AS city,
  max_by(cuisine, published_at) AS cuisine,
  max_by(capacity, published_at) AS capacity,
  max_by(avg_spend, published_at) AS avg_spend,
  max(published_at) AS published_at
FROM read_files(
  '${landing_path}/restaurants/',
  format => 'json',
  schema => 'restaurant_id STRING, name STRING, city STRING, cuisine STRING, capacity INT, avg_spend DOUBLE, opens_at STRING, closes_at STRING, published_at TIMESTAMP'
)
GROUP BY restaurant_id;

CREATE OR REFRESH STREAMING TABLE silver_reviews
COMMENT 'Typed guest reviews.'
AS SELECT review_id, restaurant_id, reservation_id, rating, review_text, online_sentiment, online_sentiment_score, created_at
FROM STREAM(bronze_reviews);
