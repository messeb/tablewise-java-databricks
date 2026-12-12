-- Batch review analysis with Databricks SQL AI functions. Runs as a SQL task on the bundle's warehouse.
-- Parameters :catalog and :schema come from the job.
USE CATALOG IDENTIFIER(:catalog);
USE SCHEMA IDENTIFIER(:schema);

CREATE OR REPLACE TABLE review_insights
COMMENT 'Sentiment, summary and main topic per review, computed with ai_analyze_sentiment, ai_summarize and ai_classify.'
AS SELECT
  review_id,
  restaurant_id,
  rating,
  review_text,
  upper(ai_analyze_sentiment(review_text)) AS sentiment,
  ai_summarize(review_text, 20) AS summary,
  ai_classify(review_text, ARRAY('food', 'service', 'ambience', 'price', 'wait time', 'drinks')) AS main_topic,
  online_sentiment,
  current_timestamp() AS analyzed_at
FROM silver_reviews;
