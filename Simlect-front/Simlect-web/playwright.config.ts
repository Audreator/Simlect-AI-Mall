import { defineConfig, devices } from '@playwright/test';

const baseURL = 'http://127.0.0.1:6001';
const channel = process.env.PW_CHANNEL || 'msedge';

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  workers: process.env.CI ? 2 : undefined,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off'
  },
  projects: [
    {
      name: 'edge',
      use: {
        ...devices['Desktop Chrome'],
        channel
      }
    }
  ],
  webServer: {
    command: 'npm run dev -- --host 127.0.0.1 --port 6001',
    url: baseURL,
    reuseExistingServer: !process.env.CI,
    timeout: 120000
  }
});
