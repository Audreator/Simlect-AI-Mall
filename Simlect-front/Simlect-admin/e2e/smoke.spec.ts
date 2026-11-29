import { expect, test } from '@playwright/test';
import { ok } from './fixtures';

test('admin app boots without page errors', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.route('**/api/**', (route) => route.fulfill(ok(null)));
  await page.goto('/login');
  await expect(page.locator('body')).toBeVisible();
  expect(errors).toEqual([]);
});
