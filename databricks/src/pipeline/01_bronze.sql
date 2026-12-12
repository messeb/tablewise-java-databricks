-- Bronze: raw NDJSON from the landing volume, read incrementally with Auto Loader (read_files).
-- The event shape is defined by the Java service (net.messeb.tablewise.infrastructure.persistence.EventJson) and the seed job.

CREATE OR REFRESH STREAMING TABLE bronze_reservation_events (
  CONSTRAINT has_reservation_id EXPECT (reservation_id IS NOT NULL) ON VIOLATION DROP ROW,
  CONSTRAINT valid_party_size EXPECT (party_size BETWEEN 1 AND 50) ON VIOLATION DROP ROW,
  CONSTRAINT known_status EXPECT (status IN ('PENDING', 'CONFIRMED', 'SEATED', 'COMPLETED', 'CANCELLED', 'NO_SHOW'))
)
COMMENT 'Reservation events (one row per change) from the Tablewise service and the seed job.'
AS SELECT
  event_id,
  event_type,
  CAST(occurred_at AS TIMESTAMP) AS occurred_at,
  reservation_id,
  restaurant_id,
  guest_id,
  CAST(party_size AS INT) AS party_size,
  CAST(reservation_time AS TIMESTAMP) AS reservation_time,
  status,
  channel,
  special_requests,
  CAST(risk_score AS DOUBLE) AS risk_score,
  CAST(created_at AS TIMESTAMP) AS created_at,
  source,
  _metadata.file_path AS source_file,
  current_timestamp() AS ingested_at
FROM STREAM read_files(
  '${landing_path}/reservation_events/',
  format => 'json',
  schema => 'event_id STRING, event_type STRING, occurred_at STRING, reservation_id STRING, restaurant_id STRING, guest_id STRING, party_size BIGINT, reservation_time STRING, status STRING, channel STRING, special_requests STRING, risk_score DOUBLE, created_at STRING, source STRING'
);

CREATE OR REFRESH STREAMING TABLE bronze_reviews (
  CONSTRAINT has_review_id EXPECT (review_id IS NOT NULL) ON VIOLATION DROP ROW,
  CONSTRAINT valid_rating EXPECT (rating BETWEEN 1 AND 5) ON VIOLATION DROP ROW
)
COMMENT 'Guest reviews from the Tablewise service and the seed job.'
AS SELECT
  review_id,
  restaurant_id,
  reservation_id,
  CAST(rating AS INT) AS rating,
  review_text,
  sentiment AS online_sentiment,
  CAST(sentiment_score AS DOUBLE) AS online_sentiment_score,
  CAST(created_at AS TIMESTAMP) AS created_at,
  source,
  _metadata.file_path AS source_file,
  current_timestamp() AS ingested_at
FROM STREAM read_files(
  '${landing_path}/reviews/',
  format => 'json',
  schema => 'review_id STRING, restaurant_id STRING, reservation_id STRING, rating BIGINT, review_text STRING, sentiment STRING, sentiment_score DOUBLE, created_at STRING, source STRING'
);
