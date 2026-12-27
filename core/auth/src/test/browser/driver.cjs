// Remote control for a real browser, used by PhonePageBrowserTest. Reads one JSON command per
// line on stdin and answers with one JSON line on stdout. Needs the `playwright` package and its
// browsers (`npx playwright install chromium webkit`).
'use strict';
const readline = require('readline');
const fs = require('fs');
const playwright = require('playwright');

const DEVICES = { chromium: 'Pixel 7', webkit: 'iPhone 13' };
let browser = null;
let context = null;
let page = null;

async function run(cmd) {
  switch (cmd.op) {
    case 'open': {
      const type = cmd.browser || 'chromium';
      const device = playwright.devices[DEVICES[type]];
      browser = await playwright[type].launch();
      // The TV kind is a WebView-sized desktop page; the fake proxy uses a test certificate.
      const options = cmd.tv === 'true'
        ? { viewport: { width: 960, height: 540 }, ignoreHTTPSErrors: true, locale: cmd.locale }
        : { ...device, locale: cmd.locale, acceptDownloads: true };
      context = await browser.newContext(options);
      page = await context.newPage();
      page.on('pageerror', (e) => process.stderr.write('pageerror: ' + e.message + '\n'));
      if (cmd.url) await page.goto(cmd.url);
      return { device: cmd.tv === 'true' ? 'tv' : DEVICES[type] };
    }
    case 'goto':
      await page.goto(cmd.url).catch((e) => { if (!/ERR_ABORTED|interrupted/.test(String(e))) throw e; });
      return {};
    case 'eval': {
      // Runs a script that ends in an expression; the result is returned as text.
      const result = await page.evaluate((source) => (0, eval)(source), cmd.script).catch((e) => {
        if (/context was destroyed|navigation/i.test(String(e))) return null; // the page navigated away
        throw e;
      });
      return { result: result === null || result === undefined ? null : String(result) };
    }
    case 'idle':
      await page.waitForLoadState('load', { timeout: cmd.timeout || 10000 }).catch(() => {});
      return { url: page.url() };
    case 'cookies': {
      const list = await context.cookies(cmd.url);
      return { header: list.map((c) => c.name + '=' + c.value).join('; ') };
    }
    case 'clearCookies':
      await context.clearCookies();
      return {};
    case 'fill':
      await page.fill(cmd.sel, cmd.value);
      return {};
    case 'type':
      await page.type(cmd.sel, cmd.value);
      return {};
    case 'click':
      await page.click(cmd.sel);
      return {};
    case 'waitText':
      await page.waitForFunction((t) => document.body.innerText.includes(t), cmd.text, { timeout: cmd.timeout || 15000 });
      return {};
    case 'waitSelector':
      await page.waitForSelector(cmd.sel, { timeout: cmd.timeout || 15000 });
      return {};
    case 'text':
      return { text: await page.innerText('#app') };
    case 'value':
      return { value: await page.inputValue(cmd.sel) };
    case 'attr':
      return { value: await page.getAttribute(cmd.sel, cmd.name) };
    case 'focused':
      return { id: await page.evaluate(() => document.activeElement && document.activeElement.id) };
    case 'layout':
      return await page.evaluate(() => ({
        overflowX: document.documentElement.scrollWidth > document.documentElement.clientWidth,
        width: document.documentElement.clientWidth,
        smallTargets: Array.from(document.querySelectorAll('input, button:not(.link)'))
          .filter((e) => e.offsetParent !== null && e.getBoundingClientRect().height < 44).length,
      }));
    case 'location':
      return { url: page.url() };
    case 'screenshot':
      fs.mkdirSync(require('path').dirname(cmd.path), { recursive: true });
      await page.screenshot({ path: cmd.path, fullPage: true });
      return {};
    case 'download': {
      const [download] = await Promise.all([page.waitForEvent('download', { timeout: 15000 }), page.click(cmd.sel)]);
      const file = await download.path();
      return { name: download.suggestedFilename(), text: fs.readFileSync(file, 'utf8') };
    }
    case 'close':
      if (browser) await browser.close();
      browser = null;
      return {};
    default:
      throw new Error('unknown op ' + cmd.op);
  }
}

const lines = readline.createInterface({ input: process.stdin });
let queue = Promise.resolve();
lines.on('line', (line) => {
  queue = queue.then(async () => {
    let answer;
    try {
      answer = { ok: true, ...(await run(JSON.parse(line))) };
    } catch (e) {
      answer = { ok: false, error: String(e && e.message || e).split('\n')[0] };
    }
    process.stdout.write(JSON.stringify(answer) + '\n');
  });
});
lines.on('close', () => { queue.then(() => browser && browser.close()).then(() => process.exit(0)); });
process.stdout.write(JSON.stringify({ ok: true, ready: true }) + '\n');
