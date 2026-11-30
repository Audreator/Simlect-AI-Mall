import type { Page } from '@playwright/test';

export const ok = (data: unknown = null) => ({
  status: 200,
  contentType: 'application/json',
  body: JSON.stringify({ status: 'success', code: 200, info: null, data })
});

export async function mockAdminSession(page: Page) {
  await page.route('**/api/account/checkLogin', (route) => route.fulfill(ok(true)));
  await page.route('**/admin-api/account/checkLogin', (route) => route.fulfill(ok(true)));
  await page.route('**/api/account/getUserInfo', (route) =>
    route.fulfill(ok({ userId: 'admin-1', nickName: 'Admin', avatar: '' }))
  );
  await page.route('**/admin-api/account/getUserInfo', (route) =>
    route.fulfill(ok({ userId: 'admin-1', nickName: 'Admin', avatar: '' }))
  );
}

export async function mockApi(page: Page, pattern: string, data: unknown) {
  await page.route(pattern, (route) => route.fulfill(ok(data)));
}

export async function mockApiMap(page: Page, map: Record<string, unknown>) {
  for (const [pattern, data] of Object.entries(map)) {
    await mockApi(page, pattern, data);
  }
}
