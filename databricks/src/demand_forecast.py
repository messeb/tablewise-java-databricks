"""Demand forecast per restaurant and day for the next 14 days.

Expected covers = weighted mean of the same weekday over the last eight weeks (recent weeks count
more), with an 80% band from the weighted standard deviation. Written to <catalog>.<schema>.demand_forecast,
which the Java service reads (DatabricksAnalyticsGateway#forecast).
"""
from datetime import date, datetime, timedelta, timezone

import numpy as np
import pandas as pd

import os
import inspect
import sys

# Serverless jobs exec() the file without __file__; the code object still knows its path.
sys.path.insert(0, os.path.dirname(os.path.abspath(inspect.currentframe().f_code.co_filename)))  # make common.py importable

from common import parse_args, spark_session

WEEKS = 8


def forecast(daily: pd.DataFrame, today: date, horizon: int) -> pd.DataFrame:
    rows = []
    for restaurant_id, group in daily.groupby("restaurant_id"):
        covers = dict(zip(pd.to_datetime(group["service_date"]).dt.date, group["booked_covers"]))
        for offset in range(horizon):
            day = today + timedelta(days=offset)
            samples, weights = [], []
            for week in range(1, WEEKS + 3):
                past = day - timedelta(weeks=week)
                if past < today and past >= today - timedelta(weeks=WEEKS) and len(samples) < WEEKS:
                    samples.append(float(covers.get(past, 0)))
                    weights.append(1.0 / week)
            if not samples:
                continue
            values, w = np.array(samples), np.array(weights)
            mean = float(np.average(values, weights=w))
            std = float(np.sqrt(np.average((values - mean) ** 2, weights=w)))
            rows.append({"restaurant_id": restaurant_id, "forecast_date": day, "expected_covers": round(mean, 1),
                         "lower_covers": round(max(0.0, mean - 1.28 * std), 1), "upper_covers": round(mean + 1.28 * std, 1),
                         "generated_at": datetime.now(timezone.utc).replace(tzinfo=None)})
    return pd.DataFrame(rows)


def main() -> None:
    args = parse_args("horizon-days", horizon_days="14")
    spark = spark_session()
    table = f"{args.catalog}.{args.schema}"
    today = date.today()
    daily = spark.sql(f"""
        SELECT restaurant_id, service_date, booked_covers
        FROM {table}.gold_daily_metrics
        WHERE service_date >= date_sub(current_date(), {WEEKS * 7}) AND service_date < current_date()
    """).toPandas()
    result = forecast(daily, today, int(args.horizon_days))
    if result.empty:
        print("No history yet, nothing to forecast")
        return
    (spark.createDataFrame(result)
        .write.mode("overwrite").option("overwriteSchema", "true")
        .saveAsTable(f"{table}.demand_forecast"))
    print(f"Wrote {len(result)} forecast rows to {table}.demand_forecast")


if __name__ == "__main__":
    main()
