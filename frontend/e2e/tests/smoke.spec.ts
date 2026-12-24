import { test, expect } from "@playwright/test";

test.describe("SynaptiX AI UI", () => {
  test("loads title and both main panels", async ({ page }) => {
    await page.goto("/");
    await expect(page.getByRole("heading", { name: "SynaptiX AI" })).toBeVisible();
    await expect(page.getByText("Agent", { exact: false })).toBeVisible();
    await expect(
      page.getByText("BENCHMARK · FIRST-ACTION LATENCY (MS)")
    ).toBeVisible();
  });

  test("runs a 2-sample benchmark and renders chart", async ({ page }) => {
    await page.goto("/");

    // Narrow the run count to keep the test quick and deterministic.
    const runsInput = page.locator('input[type="number"]');
    await runsInput.fill("2");

    await page.getByRole("button", { name: "Run benchmark" }).click();

    await expect(page.getByText("Sequential mean")).toBeVisible({ timeout: 60_000 });
    await expect(page.getByText("Concurrent mean")).toBeVisible();
  });

  test("sends an intent via the input box and sees it in the current-intent panel", async ({
    page
  }) => {
    await page.goto("/");

    const input = page.getByPlaceholder("Click the Submit button");
    await input.fill("task done");
    await page.getByRole("button", { name: "Send" }).click();

    // The live intent box should pick up our new transcript from the WebSocket feed.
    await expect(page.getByText(/"task done"/)).toBeVisible({ timeout: 10_000 });
  });

  test("emergency stop engages and clears", async ({ page }) => {
    await page.goto("/");

    await page.getByRole("button", { name: "Emergency stop" }).click();
    await expect(page.getByText("E-STOP ENGAGED")).toBeVisible();

    await page.getByRole("button", { name: "Clear" }).click();
    await expect(page.getByText("ready")).toBeVisible();
  });
});
