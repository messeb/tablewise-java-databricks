"""Loads the knowledge chunks the Java service published and syncs the vector search index.

Source: <landing>/knowledge/knowledge_chunks.json (written by PublishingService#publishKnowledge).
Target: Delta table knowledge_docs (change data feed on) and the delta-sync index knowledge_docs_index
with managed embeddings on the content column. The Java service queries the index with
vectorSearchIndexes().queryIndex() and filters by restaurant_id.
"""
import os

from databricks.sdk import WorkspaceClient
from databricks.sdk.errors import NotFound
from databricks.sdk.service.vectorsearch import (
    DeltaSyncVectorIndexSpecRequest,
    EmbeddingSourceColumn,
    PipelineType,
    VectorIndexType,
)

import inspect
import sys

# Serverless jobs exec() the file without __file__; the code object still knows its path.
sys.path.insert(0, os.path.dirname(os.path.abspath(inspect.currentframe().f_code.co_filename)))  # make common.py importable

from common import parse_args, spark_session

COLUMNS = ["chunk_id", "restaurant_id", "title", "section", "content"]


def main() -> None:
    args = parse_args("volume", "vector-search-endpoint", "embedding-endpoint", volume="landing",
                      vector_search_endpoint="tablewise-vs", embedding_endpoint="databricks-gte-large-en")
    source = f"/Volumes/{args.catalog}/{args.schema}/{args.volume}/knowledge/knowledge_chunks.json"
    if not os.path.exists(source):
        print(f"{source} not found. Publish the knowledge base from the Tablewise app first (Operations > Publish knowledge).")
        return
    spark = spark_session()
    table = f"{args.catalog}.{args.schema}.knowledge_docs"
    spark.sql(f"""
        CREATE TABLE IF NOT EXISTS {table} (
          chunk_id STRING NOT NULL, restaurant_id STRING, title STRING, section STRING, content STRING, published_at TIMESTAMP)
        TBLPROPERTIES (delta.enableChangeDataFeed = true)
    """)
    spark.read.schema(
        "chunk_id STRING, restaurant_id STRING, title STRING, section STRING, content STRING, published_at TIMESTAMP"
    ).json(source).createOrReplaceTempView("incoming_chunks")
    spark.sql(f"""
        MERGE INTO {table} t USING incoming_chunks s ON t.chunk_id = s.chunk_id
        WHEN MATCHED AND (t.content <> s.content OR t.title <> s.title OR t.section <> s.section) THEN UPDATE SET *
        WHEN NOT MATCHED THEN INSERT *
        WHEN NOT MATCHED BY SOURCE THEN DELETE
    """)
    print(f"{table}: {spark.table(table).count()} chunks")

    w = WorkspaceClient()
    index_name = f"{args.catalog}.{args.schema}.knowledge_docs_index"
    try:
        w.vector_search_indexes.get_index(index_name)
        w.vector_search_indexes.sync_index(index_name)
        print(f"Triggered sync of {index_name}")
    except NotFound:
        w.vector_search_indexes.create_index(
            name=index_name,
            endpoint_name=args.vector_search_endpoint,
            primary_key="chunk_id",
            index_type=VectorIndexType.DELTA_SYNC,
            delta_sync_index_spec=DeltaSyncVectorIndexSpecRequest(
                source_table=table,
                pipeline_type=PipelineType.TRIGGERED,
                columns_to_sync=COLUMNS,
                embedding_source_columns=[EmbeddingSourceColumn(name="content", embedding_model_endpoint_name=args.embedding_endpoint)],
            ),
        )
        print(f"Created {index_name} on endpoint {args.vector_search_endpoint}")


if __name__ == "__main__":
    main()
