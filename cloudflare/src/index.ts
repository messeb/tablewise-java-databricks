import { Container, getContainer } from "@cloudflare/containers";

/**
 * Settings handed to the Java service as environment variables. Plain values come from "vars" in
 * wrangler.jsonc, credentials from Worker secrets. Empty values are left out, so the service uses
 * its defaults (and local fallbacks).
 */
const FORWARDED = [
  "TABLEWISE_MODE",
  "DATABRICKS_HOST",
  "DATABRICKS_CLIENT_ID",
  "DATABRICKS_CLIENT_SECRET",
  "DATABRICKS_TOKEN",
  "TABLEWISE_CATALOG",
  "TABLEWISE_SCHEMA",
  "TABLEWISE_VOLUME",
  "TABLEWISE_WAREHOUSE_ID",
  "TABLEWISE_LLM_ENDPOINT",
  "TABLEWISE_NOSHOW_ENDPOINT",
  "TABLEWISE_VECTOR_INDEX",
  "TABLEWISE_GENIE_SPACE_ID",
  "TABLEWISE_DB_URL",
  "TABLEWISE_DB_USER",
  "TABLEWISE_DB_PASSWORD",
  "TABLEWISE_PUBLISH_ON_STARTUP",
] as const;

/** Vars are typed by `wrangler types`; secrets are only known at runtime. */
const settings = (env: Env) => env as unknown as Record<string, string | undefined>;

/** The Spring Boot service from ../Dockerfile, listening on port 8080. */
export class TablewiseContainer extends Container {
  defaultPort = 8080;
  sleepAfter = "15m";
  enableInternet = true; // needed to reach the Databricks workspace
  pingEndpoint = "container/actuator/health";

  constructor(ctx: DurableObjectState<{}>, env: Env) {
    super(ctx, env);
    const values = settings(env);
    this.envVars = Object.fromEntries(
      FORWARDED.filter((key) => values[key]).map((key) => [key, values[key] as string]),
    );
  }

  override onStart(): void {
    console.log("Tablewise container started");
  }

  override onStop(): void {
    console.log("Tablewise container stopped");
  }

  override onError(error: unknown): unknown {
    console.error("Tablewise container error", error);
    throw error;
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (settings(env).DEMO_PASSWORD && !authorized(request, settings(env))) {
      return new Response("Authentication required", {
        status: 401,
        headers: { "WWW-Authenticate": 'Basic realm="Tablewise demo", charset="UTF-8"' },
      });
    }
    // One named instance: the service keeps its state in one database (H2 in the container,
    // or Postgres / Lakebase via TABLEWISE_DB_URL), so all requests go to the same container.
    return getContainer(env.TABLEWISE, "tablewise").fetch(request);
  },
} satisfies ExportedHandler<Env>;

function authorized(request: Request, env: Record<string, string | undefined>): boolean {
  const header = request.headers.get("Authorization") ?? "";
  if (!header.startsWith("Basic ")) return false;
  const [user, ...rest] = atob(header.slice(6)).split(":");
  const password = rest.join(":");
  return timingSafeEqual(user, env.DEMO_USER ?? "demo") && timingSafeEqual(password, env.DEMO_PASSWORD ?? "");
}

function timingSafeEqual(a: string, b: string): boolean {
  const encoder = new TextEncoder();
  const x = encoder.encode(a);
  const y = encoder.encode(b);
  let diff = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) diff |= (x[i] ?? 0) ^ (y[i] ?? 0);
  return diff === 0;
}
