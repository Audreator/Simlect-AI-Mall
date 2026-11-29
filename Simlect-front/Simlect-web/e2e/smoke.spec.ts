import { expect, test } from '@playwright/test';
import { ok } from './fixtures';

test('web app boots without page errors', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    (route) => route.fulfill(ok(null))
  );
  await page.goto('/login');
  await expect(page.locator('#app')).toBeVisible();
  expect(errors).toEqual([]);
});
