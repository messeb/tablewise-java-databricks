"""Helpers shared by the Tablewise job scripts."""
import argparse


def parse_args(*extra: str, **defaults) -> argparse.Namespace:
    """Parses --catalog/--schema plus the given extra options (as --kebab-case)."""
    parser = argparse.ArgumentParser()
    parser.add_argument("--catalog", required=True)
    parser.add_argument("--schema", required=True)
    for name in extra:
        parser.add_argument(f"--{name}", default=defaults.get(name.replace("-", "_")))
    return parser.parse_args()


def spark_session():
    from pyspark.sql import SparkSession

    return SparkSession.builder.getOrCreate()


# Same feature names as net.messeb.tablewise.infrastructure.databricks.NoShowFeatures#asRecord in the Java service.
NOSHOW_FEATURES = [
    "party_size",
    "lead_time_hours",
    "hour_of_day",
    "day_of_week",
    "channel",
    "guest_prior_visits",
    "guest_prior_no_shows",
]
