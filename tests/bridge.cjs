// Run the same pages as the Android app, with a fake Java bridge and no real keys.
const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const path = require("node:path");
(async () => {
  const browser = await chromium.launch({
    executablePath: process.env.CHROME || undefined,
  });
  try {
    const page = await browser.newPage({
      viewport: { width: 360, height: 780 },
    });
    page.setDefaultTimeout(4000);
    const errors = [];
    page.on("pageerror", (err) => errors.push(err));
    await page.route("https://appassets.androidplatform.net/*", (route) =>
      route.fulfill({
        path: path.join(
          process.env.WEB || "web",
          new URL(route.request().url()).pathname.slice(1),
        ),
      }),
    );
    await page.addInitScript(() => {
      const saved = new Set();
      window.calls = [];
      window.DualMind = {
        hasKey: (id) => saved.has(id),
        store: (id, key) => (key ? saved.add(id) : saved.delete(id)),
        copy: (value) => (window.copied = value),
        cancel: (n) => window.calls.push("cancel"),
        request: (n, id, model, payload, catalog) => {
          if (catalog) {
            const models = [
              "gemini-test-flash",
              "gemini-image",
              "gemini-audio",
            ].map((name) => ({
              name: "models/" + name,
              supportedGenerationMethods: ["generateContent"],
            }));
            models.push({
              name: "models/gemini-unsupported",
              supportedGenerationMethods: ["embedContent"],
            });
            window.onProviderEvent(n, 200, JSON.stringify({ models }));
            window.onProviderEvent(n, 200, null);
            return;
          }
          if (model === "gemini-old") {
            window.onProviderEvent(n, 404, null);
            return;
          }
          window.calls.push([id, model, payload]);
          if (payload.includes("wait forever")) return;
          for (const [i, text] of [
            "Q1: C,A",
            "\nQ2: B",
            "\nExplanation",
          ].entries()) {
            const data =
              id === "gemini"
                ? {
                    candidates: [
                      {
                        content: { parts: [{ text }] },
                        finishReason: i === 2 ? "STOP" : undefined,
                      },
                    ],
                  }
                : {
                    choices: [
                      {
                        delta: { content: text },
                        finish_reason: i === 2 ? "stop" : null,
                      },
                    ],
                  };
            window.onProviderEvent(n, 200, "data: " + JSON.stringify(data));
          }
          window.onProviderEvent(n, 200, null);
        },
      };
    });
    await page.goto("https://appassets.androidplatform.net/index.html");
    await page.click("#keys");
    await page.screenshot({ path: "/tmp/settings.png", fullPage: true });
    for (const b of await page.locator("#providers .panel").all()) {
      await b.locator("input[type=password]").fill("bogus-key");
      await b.getByText("Save", { exact: true }).click();
    }
    const gemini = page.locator("#providers .panel").first();
    const model = gemini.getByLabel("Model ID");
    const save = gemini.getByText("Save", { exact: true });
    const test = gemini.getByText("Test", { exact: true });
    await model.fill("gemini-old");
    await save.click();
    await test.click();
    await gemini.getByText(/returned 404/).waitFor();
    assert.equal(await gemini.locator("option").count(), 2);
    assert.equal(await model.inputValue(), "gemini-old");
    await gemini.locator("select").selectOption("gemini-test-flash");
    await save.click();
    await test.click();
    await gemini.getByText("Connected to gemini-test-flash.").waitFor();
    assert.equal(
      await page.evaluate(() => window.calls.pop()[1]),
      "gemini-test-flash",
    );
    await page.click("nav [data-page=solve]");
    await page.fill("#question", "MCQ test");
    await page.click("#submit");
    await page.getByText(/Both selected A,C/).waitFor();
    assert.equal(await page.evaluate(() => window.calls.length), 2);
    assert(
      !(await page.evaluate(() =>
        JSON.stringify(window.calls).includes("bogus-key"),
      )),
    );
    await page.getByText("Copy", { exact: true }).first().click();
    assert.match(await page.evaluate(() => window.copied), /Q2: B/);
    await page.fill("#question", "wait forever");
    await page.click("#submit");
    await page.getByText("Stop", { exact: true }).click();
    await page.getByText(/No comparison made/).waitFor();
    assert.equal(
      await page.evaluate(
        () => window.calls.filter((v) => v === "cancel").length,
      ),
      2,
    );
    assert.equal(
      await page.evaluate(() => compare("Q1: A", "Q1: A\nQ2: B")),
      null,
    );
    assert.equal(await page.evaluate(() => compare("Q1: ?", "Q1: ?")), null);
    assert.deepEqual(errors, []);
    console.log(
      "PASS • simulated Android bridge, streaming, multi-select, clipboard, cancellation, missing options",
    );
  } finally {
    await browser.close();
  }
})().catch((e) => {
  console.error(e);
  process.exitCode = 1;
});
