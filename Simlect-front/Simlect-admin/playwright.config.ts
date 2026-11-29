import { createHash } from 'node:crypto';
import { defineConfig, devices } from '@playwright/test';

// 每个 worktree 使用不同端口，避免并行执行时互相抢 Vite dev server。
const hash = createHash('md5').update(process.cwd()).digest();
const port = 6100 + (hash.readUInt16BE(0) % 800);
const baseURL = `http://127.0.0.1:${port}`;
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
    command: `npm run dev -- --host 127.0.0.1 --port ${port}`,
    url: baseURL,
    reuseExistingServer: !process.env.CI,
    timeout: 120000
  }
});
