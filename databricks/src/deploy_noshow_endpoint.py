"""Creates or updates the serving endpoint for the champion version of the no-show model.

Does not wait for the endpoint to become ready (that can take several minutes); the Java service
falls back to its local model until the endpoint answers.

With --best-effort true (the "free" target) a failure only prints a warning. Databricks Free Edition
limits custom model serving; the registered model in Unity Catalog stays usable, and the Java service
scores bookings with its local model.
"""
from databricks.sdk import WorkspaceClient
from databricks.sdk.errors import NotFound
from databricks.sdk.service.serving import (
    EndpointCoreConfigInput,
    ServedEntityInput,
    ServingEndpointAccessControlRequest,
    ServingEndpointPermissionLevel,
)
from mlflow import MlflowClient

import os
import inspect
import sys

# Serverless jobs exec() the file without __file__; the code object still knows its path.
sys.path.insert(0, os.path.dirname(os.path.abspath(inspect.currentframe().f_code.co_filename)))  # make common.py importable

from common import parse_args


def main() -> None:
    args = parse_args("endpoint", "model-name", "app-service-principal", "best-effort", endpoint="tablewise-noshow",
                      model_name="noshow_model", app_service_principal="", best_effort="false")
    try:
        deploy(args)
    except Exception as e:  # noqa: BLE001 - any serving error is acceptable in best-effort mode
        if str(args.best_effort).lower() != "true":
            raise
        print(f"WARNING: could not deploy serving endpoint {args.endpoint}: {e}")
        print("The model is registered in Unity Catalog; the Java service uses its local no-show model.")


def deploy(args) -> None:
    full_name = f"{args.catalog}.{args.schema}.{args.model_name}"
    version = MlflowClient(registry_uri="databricks-uc").get_model_version_by_alias(full_name, "champion").version
    served = [ServedEntityInput(entity_name=full_name, entity_version=str(version), workload_size="Small",
                                scale_to_zero_enabled=True)]
    w = WorkspaceClient()
    try:
        existing = w.serving_endpoints.get(args.endpoint)
    except NotFound:
        existing = None
    if existing is None:
        w.serving_endpoints.create(name=args.endpoint, config=EndpointCoreConfigInput(name=args.endpoint, served_entities=served))
        print(f"Creating endpoint {args.endpoint} for {full_name} v{version}")
    else:
        w.serving_endpoints.update_config(name=args.endpoint, served_entities=served)
        print(f"Updating endpoint {args.endpoint} to {full_name} v{version}")

    if args.app_service_principal:
        endpoint = w.serving_endpoints.get(args.endpoint)
        w.serving_endpoints.update_permissions(endpoint.id, access_control_list=[ServingEndpointAccessControlRequest(
            service_principal_name=args.app_service_principal, permission_level=ServingEndpointPermissionLevel.CAN_QUERY)])
        print(f"Granted CAN_QUERY on {args.endpoint} to {args.app_service_principal}")


if __name__ == "__main__":
    main()
