import { defineConfig } from "@playwright/test";

const WEB_PORT = 3100;
const API_PORT = 4010;

/** Performance tests run against the production build (`npm run build` first) and a fixed-latency API mock. */
export default defineConfig({
  testDir: "./e2e",
  workers: 1,
  // 20 runs of every admin and manager scenario take about 5 minutes on CI.
  timeout: 900_000,
  reporter: [["list"], ["html", { open: "never", outputFolder: "playwright-report" }]],
  use: {
    baseURL: `http://localhost:${WEB_PORT}`,
    browserName: "chromium",
    viewport: { width: 412, height: 915 },
    deviceScaleFactor: 2.625,
    isMobile: true,
    hasTouch: true,
  },
  webServer: [
    {
      command: "node e2e/mock-api.mjs",
      port: API_PORT,
      env: { MOCK_API_PORT: String(API_PORT), MOCK_API_DELAY_MS: "80" },
      reuseExistingServer: false,
    },
    {
      command: `npx next start -p ${WEB_PORT}`,
      port: WEB_PORT,
      env: {
        API_BASE_URL: `http://localhost:${API_PORT}`,
        AUTH_COOKIE_NAME: "compass_access_token",
        AUTH_URL: "http://localhost:3001",
      },
      reuseExistingServer: false,
    },
  ],
});
