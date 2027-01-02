import { expect, test } from "@playwright/test";
import { independentSessions } from "./support/sample-runs";

test("independentOffers", async ({ browser, page }) => {
  test.setTimeout(600_000);
  await independentSessions(browser, page, async ({ a, b, resetA, cleanA }) => {
    await a.send();
    await a.accept();
    await b.send();
    await expect(b.pendingOffer).toBeVisible();
    const finishReset = await resetA();
    await b.refresh();
    await expect(b.pendingOffer).toBeVisible();
    await finishReset();
    await expect(a.sendOffer).toBeVisible();
    await b.refresh();
    await expect(b.pendingOffer).toBeVisible();
    await a.send();
    await cleanA();
    await b.refresh();
    await expect(b.pendingOffer).toBeVisible();
    await b.accept();
  });
});
