import { defineConfig, devices } from "@playwright/test";

/**
 * Runs the Vite dev server against a running backend. For CI, start the backend
 * separately with `java -jar` (mock provider) and the frontend with `npm run dev`
 * before `npx playwright test`.
 */
export default defineConfig({
  testDir: "./tests",
  timeout: 60_000,
  retries: 0,
  workers: 1,
  reporter: [["list"]],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? "http://localhost:5173",
    trace: "retain-on-failure",
    screenshot: "only-on-failure"
  },
  projects: [
    { name: "chromium", use: { ...devices["Desktop Chrome"] } }
  ]
});
