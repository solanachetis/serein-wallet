import { bindings, defineConfig } from "cf/config";

import * as entrypoint from "./src/index.ts" with { type: "cf-worker" };

/**
 * The relay is one Worker with no storage. Its keys are secrets: their values are never in this file.
 * Locally they come from .env (see .env.example); on deploy, from `cf deploy --secrets-file .env`.
 * JUPITER_API_KEY is optional and read only when set.
 */
export default defineConfig({
  worker: {
    name: "serein-relay",
    entrypoint,
    compatibilityDate: "2026-12-01",
    env: {
      COINGECKO_API_KEY: bindings.secret(),
      SOLANA_RPC_URL: bindings.secret(),
    },
  },
});
