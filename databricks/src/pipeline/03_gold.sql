-- Gold: daily metrics per restaurant. The Java service reads this table for its dashboard
-- (net.messeb.tablewise.infrastructure.databricks.DatabricksAnalytics); keep column names stable.

CREATE OR REFRESH MATERIALIZED VIEW gold_daily_metrics
COMMENT 'One row per restaurant and service day: bookings, covers, cancellations, no-shows, revenue, occupancy.'
AS SELECT
  r.restaurant_id,
  d.name AS restaurant_name,
  d.city,
  d.capacity,
  to_date(r.reservation_time) AS service_date,
  count(*) AS reservations,
  sum(CASE WHEN r.status <> 'CANCELLED' THEN r.party_size ELSE 0 END) AS booked_covers,
  sum(CASE WHEN r.status IN ('SEATED', 'COMPLETED') THEN r.party_size ELSE 0 END) AS seated_covers,
  count_if(r.status = 'CANCELLED') AS cancellations,
  count_if(r.status = 'NO_SHOW') AS no_shows,
  count_if(r.status IN ('SEATED', 'COMPLETED', 'NO_SHOW')) AS arrivals_due,
  CAST(sum(CASE WHEN r.status IN ('SEATED', 'COMPLETED') THEN r.party_size * d.avg_spend ELSE 0 END) AS DOUBLE) AS revenue,
  sum(CASE WHEN r.status IN ('SEATED', 'COMPLETED') THEN r.party_size ELSE 0 END) / (d.capacity * 2.0) AS occupancy,
  avg(r.risk_score) AS avg_risk_score
FROM silver_reservations r
JOIN dim_restaurants d ON d.restaurant_id = r.restaurant_id
GROUP BY r.restaurant_id, d.name, d.city, d.capacity, to_date(r.reservation_time);
