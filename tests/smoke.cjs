const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

(async () => {
  const browser = await chromium.launch({
    executablePath: process.env.CHROME || undefined,
  });
  try {
    const page = await browser.newPage({
      viewport: { width: 390, height: 844 },
    });
    page.setDefaultTimeout(3500);
    const errors = [],
      requests = [];
    page.on("pageerror", (e) => {
      console.error(e);
      errors.push(e);
    });
    await page.route("https://appassets.androidplatform.net/*", (route) => {
      const file = new URL(route.request().url()).pathname.slice(1);
      return route.fulfill({ path: path.join(process.env.WEB || "web", file) });
    });
    let conflict = false,
      quota = false;
    await page.route(
      /https:\/\/(generativelanguage.googleapis.com|api.groq.com)\//,
      async (route) => {
        const req = route.request(),
          gem = req.url().includes("googleapis");
        if (req.method() === "GET") {
          assert.equal(
            req.url(),
            "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000",
          );
          assert.equal(req.headers()["x-goog-api-key"], "dummy-test-0");
          return route.fulfill({
            json: {
              models: [
                {
                  name: "models/gemini-test",
                  supportedGenerationMethods: ["generateContent"],
                },
              ],
            },
          });
        }
        const body = req.postDataJSON();
        const prompt = gem
          ? body.contents[0].parts[0].text
          : body.messages[0].content;
        requests.push({
          gem,
          prompt,
          body,
          auth: req.headers()[gem ? "x-goog-api-key" : "authorization"],
        });
        if (!gem && quota) return route.fulfill({ status: 429 });
        const answer = prompt.startsWith("Transcribe")
          ? "Which? A. Stack B. Queue"
          : prompt.includes("Now audit")
            ? "Check the order."
            : prompt.includes("Mode: Code")
              ? "**Solution**\n```python\nprint(42)\n```"
              : prompt.includes("word OK")
                ? "OK"
                : "Q1: " +
                  (!gem && conflict ? "A" : "B") +
                  "\nQueue <img src=x>";
        const packet = gem
          ? {
              candidates: [
                {
                  content: { parts: [{ text: answer }] },
                  finishReason: "STOP",
                },
              ],
            }
          : {
              choices: [{ delta: { content: answer }, finish_reason: "stop" }],
            };
        await route.fulfill({
          contentType: "text/event-stream",
          body: "data: " + JSON.stringify(packet) + "\n\n",
        });
      },
    );
    await page.goto("https://appassets.androidplatform.net/index.html");
    const $ = (s) => page.locator(s);
    await page.screenshot({ path: "/tmp/mobile.png" });
    assert.equal(await page.evaluate(() => document.body.scrollWidth), 390);
    await $("#keys").click();
    for (let i = 0; i < 2; i++) {
      const box = $("#providers .panel").nth(i);
      await box
        .locator("input")
        .first()
        .fill("dummy-test-" + i);
      await box.getByText("Save", { exact: true }).click();
      await box.getByText("Test", { exact: true }).click();
      await box.getByText(/Connected to/).waitFor();
    }
    await page.getByText("Find models").click();
    await page.getByLabel("Gemini models").waitFor();
    assert.equal(
      await page
        .getByLabel("Gemini models")
        .locator("option")
        .last()
        .innerText(),
      "gemini-test",
    );
    assert.equal(requests[0].auth, "dummy-test-0");
    assert.equal(requests[1].auth, "Bearer dummy-test-1");
    await $("nav [data-page=solve]").click();
    await $("[data-example=MCQ]").click();
    await $("#submit").click();
    await page.getByText(/Both selected B/).waitFor();
    assert.equal(await $(".answer img").count(), 0);
    assert.equal(requests.length, 4);
    conflict = true;
    await $("#question").fill("Are you sure?");
    await $("#submit").click();
    await page.getByText(/Check the order/).waitFor();
    assert.match(requests.at(-1).prompt, /FIFO/);
    await page.getByText("New question").click();
    await $("#files").setInputFiles(["/tmp/mobile.png", "/tmp/mobile.png"]);
    await page.getByText("Read images").waitFor();
    await $("#submit").click();
    await page.getByText(/Review the text/).waitFor();
    assert.equal(requests.at(-1).body.contents[0].parts.length, 3);
    assert.match(await $("#question").inputValue(), /Stack/);
    await $("#question").fill("corrected");
    quota = true;
    await $("#submit").click();
    await page.getByText(/Only Gemini/).waitFor();
    assert.match(requests.at(-1).prompt, /corrected/);
    assert.match(await $(".results").innerText(), /quota/);
    await page.getByText("New question").click();
    quota = false;
    await $("[data-example=Code]").click();
    await $("#submit").click();
    await page.getByText(/not been executed/).waitFor();
    assert.equal(await $(".answer pre").count(), 2);
    await $("nav [data-page=history]").click();
    assert.equal(await $(".record").count(), 3);
    await $(".record").last().click();
    await page.getByText(/Both selected B/).waitFor();
    assert(
      !(await page.evaluate(() =>
        JSON.stringify(localStorage).includes("dummy-test"),
      )),
    );
    await $("#keys").click();
    await page.getByText("Remove", { exact: true }).first().click();
    assert.equal(
      await page.getByText("Remove", { exact: true }).last().isVisible(),
      true,
    );
    await page.reload();
    assert.equal(
      await page.evaluate(() => enabled("gemini") || enabled("groq")),
      false,
    );
    assert.deepEqual(errors, []);
    console.log(
      "PASS • key tests, dual MCQ, disagreement review, follow-up, multi-image transcription, quota fallback, code, history, session privacy",
    );
  } finally {
    await browser.close();
  }
})().catch((e) => {
  console.error(e);
  process.exitCode = 1;
});
