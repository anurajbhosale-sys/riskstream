import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";

// Dev server proxies each API prefix to the service that owns it (same routes as nginx.conf).
const tx = "http://localhost:8081";
const risk = "http://localhost:8082";
const cases = "http://localhost:8083";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      "/api/transactions": tx,
      "/api/accounts": tx,
      "/api/decisions": risk,
      "/api/rulesets": risk,
      "/api/shadow": risk,
      "/api/admin": risk,
      "/api/cases": cases,
      "/api/auth": cases,
      "/api/audit": cases,
    },
  },
  test: { environment: "node" },
});
