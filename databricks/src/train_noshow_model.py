"""Trains the no-show model and registers it in Unity Catalog with the alias "champion".

Input: finished bookings (COMPLETED or NO_SHOW) from silver_reservations. Features are the ones the
Java service sends to the serving endpoint (NoShowFeatures#asRecord); the model returns the no-show
probability per row.
"""
import mlflow
import numpy as np
import pandas as pd
from mlflow import MlflowClient
from mlflow.models import infer_signature
from sklearn.compose import ColumnTransformer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import log_loss, roc_auc_score
from sklearn.model_selection import train_test_split
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import OneHotEncoder, StandardScaler

import os
import inspect
import sys

# Serverless jobs exec() the file without __file__; the code object still knows its path.
sys.path.insert(0, os.path.dirname(os.path.abspath(inspect.currentframe().f_code.co_filename)))  # make common.py importable

from common import NOSHOW_FEATURES, parse_args, spark_session

NUMERIC = [f for f in NOSHOW_FEATURES if f != "channel"]


class NoShowModel(mlflow.pyfunc.PythonModel):
    """Wraps the sklearn pipeline so the endpoint returns one probability per row."""

    def __init__(self, pipeline):
        self.pipeline = pipeline

    def predict(self, context, model_input: pd.DataFrame, params=None):
        frame = model_input[NOSHOW_FEATURES].copy()
        frame[NUMERIC] = frame[NUMERIC].astype(float)
        return self.pipeline.predict_proba(frame)[:, 1]


def build_features(bookings: pd.DataFrame) -> pd.DataFrame:
    df = bookings.sort_values("reservation_time").copy()
    df["no_show"] = (df["status"] == "NO_SHOW").astype(int)
    df["visit"] = (df["status"] == "COMPLETED").astype(int)
    grouped = df.groupby("guest_id")
    df["guest_prior_visits"] = grouped["visit"].cumsum() - df["visit"]
    df["guest_prior_no_shows"] = grouped["no_show"].cumsum() - df["no_show"]
    reservation_time = pd.to_datetime(df["reservation_time"])
    created = pd.to_datetime(df["created_at"], utc=True).dt.tz_convert("Europe/Berlin").dt.tz_localize(None)
    df["lead_time_hours"] = ((reservation_time - created).dt.total_seconds() / 3600).clip(lower=0).round(1)
    df["hour_of_day"] = reservation_time.dt.hour
    df["day_of_week"] = reservation_time.dt.day_of_week + 1  # ISO: Monday = 1
    df["party_size"] = df["party_size"].astype(int)
    return df


def main() -> None:
    args = parse_args("model-name", "experiment", model_name="noshow_model", experiment="")
    spark = spark_session()
    bookings = spark.sql(f"""
        SELECT guest_id, party_size, reservation_time, created_at, channel, status
        FROM {args.catalog}.{args.schema}.silver_reservations
        WHERE status IN ('COMPLETED', 'NO_SHOW')
    """).toPandas()
    if len(bookings) < 200:
        raise SystemExit(f"Only {len(bookings)} finished bookings; run the setup job or wait for more data")

    df = build_features(bookings)
    x, y = df[NOSHOW_FEATURES], df["no_show"]
    x_train, x_test, y_train, y_test = train_test_split(x, y, test_size=0.2, random_state=42, stratify=y)
    pipeline = Pipeline([
        ("features", ColumnTransformer([
            ("numeric", StandardScaler(), NUMERIC),
            ("channel", OneHotEncoder(handle_unknown="ignore"), ["channel"]),
        ])),
        ("model", LogisticRegression(max_iter=1000)),
    ])
    full_name = f"{args.catalog}.{args.schema}.{args.model_name}"
    mlflow.set_registry_uri("databricks-uc")
    # Python file tasks have no default experiment (only notebooks do); create or reuse one in the bundle folder.
    if args.experiment:
        mlflow.set_experiment(args.experiment.removeprefix("/Workspace"))
    with mlflow.start_run(run_name="tablewise-noshow"):
        pipeline.fit(x_train, y_train)
        probabilities = pipeline.predict_proba(x_test)[:, 1]
        metrics = {"auc": roc_auc_score(y_test, probabilities), "log_loss": log_loss(y_test, probabilities),
                   "no_show_rate": float(y.mean()), "rows": float(len(df))}
        mlflow.log_metrics(metrics)
        example = x_train.head(5)
        info = mlflow.pyfunc.log_model(
            name="model",
            python_model=NoShowModel(pipeline),
            input_example=example,
            signature=infer_signature(example, np.array(pipeline.predict_proba(example)[:, 1])),
            registered_model_name=full_name,
            pip_requirements=["mlflow", "scikit-learn", "pandas", "numpy"],
        )
    version = info.registered_model_version
    MlflowClient(registry_uri="databricks-uc").set_registered_model_alias(full_name, "champion", version)
    print(f"Registered {full_name} version {version} as champion: {metrics}")


if __name__ == "__main__":
    main()
