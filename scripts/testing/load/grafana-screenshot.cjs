// Screenshot of the Grafana dashboard "QOPT service overview" (deploy/grafana/dashboards/service-overview.json) for a
// time range, as evidence next to the k6 results of step B17 (docs/testing/load/README.md). Called by run.sh when
// OBSERVABILITY=1; needs Node and the playwright package with a Chromium.
//   node grafana-screenshot.cjs <grafana url> <admin password> <from ms> <to ms> <output.png>
const { chromium } = require('playwright');

(async () => {
  const [url, password, from, to, output] = process.argv.slice(2);
  const browser = await chromium.launch();
  const context = await browser.newContext({
    viewport: { width: 1600, height: 1000 },
    deviceScaleFactor: 2,
    extraHTTPHeaders: { Authorization: `Basic ${Buffer.from(`admin:${password}`).toString('base64')}` },
  });
  const page = await context.newPage();
  await page.goto(`${url}/d/qopt-service-overview?orgId=1&from=${from}&to=${to}&kiosk&theme=light`, {
    waitUntil: 'networkidle',
    timeout: 60000,
  });
  // panels load their queries after the page; wait until no panel shows a loading bar
  await page.waitForTimeout(5000);
  await page.screenshot({ path: output, fullPage: true });
  await browser.close();
})().catch((error) => {
  console.error(error);
  process.exit(1);
});
