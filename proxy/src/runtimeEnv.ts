let overrides: Record<string, string | undefined> = {};

/**
 * Sets runtime environment overrides (used by Cloudflare Workers `env` bindings).
 * Falls back cleanly to `process.env` when running on Node.js.
 */
export function setRuntimeEnv(env: Record<string, string | undefined>): void {
  overrides = env;
}

export function getEnv(key: string): string | undefined {
  const fromOverride = overrides[key];
  if (fromOverride !== undefined) return fromOverride;
  const proc = (globalThis as { process?: { env?: Record<string, string | undefined> } }).process;
  return proc?.env?.[key];
}
