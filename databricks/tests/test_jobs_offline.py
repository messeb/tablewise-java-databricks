"""Offline checks of the job logic, without Spark, MLflow or a workspace.

    pip install pandas numpy scikit-learn pytest
    pytest databricks/tests
"""
import json
import subprocess
import sys
import types
from datetime import date, timedelta
from pathlib import Path

import pandas as pd
import pytest

SRC = Path(__file__).resolve().parents[1] / "src"
sys.path.insert(0, str(SRC))

# train_noshow_model imports mlflow at module level; a stub is enough for the feature/model logic.
if "mlflow" not in sys.modules:
    mlflow = types.ModuleType("mlflow")
    mlflow.pyfunc = types.SimpleNamespace(PythonModel=object)
    mlflow.MlflowClient = object
    models = types.ModuleType("mlflow.models")
    models.infer_signature = lambda *a, **k: None
    sys.modules.update({"mlflow": mlflow, "mlflow.models": models})

import demand_forecast  # noqa: E402
import train_noshow_model  # noqa: E402


@pytest.fixture(scope="module")
def landing(tmp_path_factory) -> Path:
    out = tmp_path_factory.mktemp("landing")
    subprocess.run([sys.executable, str(SRC / "seed_history.py"), "--catalog", "c", "--schema", "s",
                    "--history-days", "90", "--output-dir", str(out)], check=True)
    return out


def silver(landing: Path) -> pd.DataFrame:
    """What AUTO CDC produces: the latest event per reservation."""
    events = pd.read_json(landing / "reservation_events/seed/events.json", lines=True)
    events = events.sort_values("occurred_at").groupby("reservation_id").tail(1)
    return events


def test_seed_writes_contract_files(landing):
    first = json.loads((landing / "reservation_events/seed/events.json").read_text().splitlines()[0])
    assert set(first) >= {"event_id", "event_type", "occurred_at", "reservation_id", "restaurant_id", "guest_id",
                          "party_size", "reservation_time", "status", "channel", "risk_score", "created_at"}
    restaurants = [json.loads(line) for line in (landing / "restaurants/restaurants_seed.json").read_text().splitlines()]
    assert {r["restaurant_id"] for r in restaurants} == {"r-luna", "r-sakura", "r-fjord", "r-verde"}
    assert (landing / "reviews/seed/reviews.json").stat().st_size > 0


def test_model_learns_no_show_signal(landing):
    from sklearn.metrics import roc_auc_score

    df = silver(landing)
    finished = df[df["status"].isin(["COMPLETED", "NO_SHOW"])]
    features = train_noshow_model.build_features(finished)
    assert list(features[train_noshow_model.NOSHOW_FEATURES].columns) == train_noshow_model.NOSHOW_FEATURES
    assert 0.04 < features["no_show"].mean() < 0.25

    model = train_noshow_model.NoShowModel(None)
    from sklearn.compose import ColumnTransformer
    from sklearn.linear_model import LogisticRegression
    from sklearn.pipeline import Pipeline
    from sklearn.preprocessing import OneHotEncoder, StandardScaler

    model.pipeline = Pipeline([
        ("features", ColumnTransformer([("n", StandardScaler(), train_noshow_model.NUMERIC),
                                        ("c", OneHotEncoder(handle_unknown="ignore"), ["channel"])])),
        ("model", LogisticRegression(max_iter=1000)),
    ]).fit(features[train_noshow_model.NOSHOW_FEATURES], features["no_show"])
    # The Java service sends exactly this record (NoShowFeatures#asRecord).
    request = pd.DataFrame([{"party_size": 4, "lead_time_hours": 72.5, "hour_of_day": 20, "day_of_week": 5,
                             "channel": "PHONE", "guest_prior_visits": 0, "guest_prior_no_shows": 2}])
    probability = model.predict(None, request)[0]
    assert 0 < probability < 1
    auc = roc_auc_score(features["no_show"], model.predict(None, features))
    assert auc > 0.65


def test_forecast_uses_same_weekday_history():
    today = date(2026, 12, 12)
    daily = pd.DataFrame([
        {"restaurant_id": "r-luna", "service_date": today - timedelta(weeks=w), "booked_covers": 100 + w}
        for w in range(1, 9)
    ])
    result = demand_forecast.forecast(daily, today, 7)
    first = result.iloc[0]
    assert first["forecast_date"] == today
    assert 100 < first["expected_covers"] < 105  # recent weeks weigh more
    assert first["lower_covers"] <= first["expected_covers"] <= first["upper_covers"]
    assert result.iloc[1]["expected_covers"] == 0  # no history for that weekday
