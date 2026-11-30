import { expect, test } from '@playwright/test';
import { mockAdminSession, ok } from './fixtures';

test('user AI profile drawer view refresh and clear', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));

  await mockAdminSession(page);

  let profile = {
    userId: 'U1',
    profileJson: JSON.stringify({
      version: 1,
      summary: '价格敏感，偏好坚果',
      preferences: { categories: ['零食'], brands: ['百草味'] },
    }),
    profileText: '价格敏感，偏好坚果零食',
    version: 1,
    model: 'deepseek-flash',
    lastRefreshTime: '2026-11-29 10:00:00',
  };
  let cleared = false;

  await page.route('**/api/user/loadUser', (route) =>
    route.fulfill(
      ok({
        totalCount: 1,
        pageSize: 15,
        pageNo: 1,
        pageTotal: 1,
        list: [
          {
            userId: 'U1',
            nickName: '测试用户',
            sex: 1,
            status: 1,
            joinTime: '2026-01-01 10:00:00',
            lastLoginTime: '2026-11-29 09:00:00',
            lastLoginIp: '127.0.0.1',
          },
        ],
      })
    )
  );
  await page.route('**/api/user/aiProfile/get', (route) => route.fulfill(ok(profile)));
  await page.route('**/api/user/aiProfile/refresh', (route) => {
    profile = {
      ...profile,
      profileText: '刷新后的画像：更偏好坚果',
      version: 3,
      lastRefreshTime: '2026-11-29 12:00:00',
    };
    return route.fulfill(ok(profile));
  });
  await page.route('**/api/user/aiProfile/clear', (route) => {
    cleared = true;
    return route.fulfill(ok(null));
  });

  await page.goto('/admin/user/userList');
  const profileLink = page.locator('[data-testid="ai-profile-link"]:visible').first();
  await expect(profileLink).toBeVisible();
  await profileLink.click();

  await expect(page.getByTestId('profile-text')).toHaveText('价格敏感，偏好坚果零食');
  await expect(page.getByTestId('profile-json')).toContainText('"summary": "价格敏感，偏好坚果"');
  await expect(page.getByTestId('profile-refresh-time')).toContainText('2026-11-29 10:00:00');
  await expect(page.getByTestId('profile-model')).toContainText('deepseek-flash');
  await expect(page.getByTestId('profile-version')).toContainText('1');

  await page.getByTestId('profile-refresh-btn').click();
  await expect(page.getByTestId('profile-text')).toHaveText('刷新后的画像：更偏好坚果');
  await expect(page.getByTestId('profile-version')).toContainText('3');
  await expect(page.getByTestId('profile-refresh-time')).toContainText('2026-11-29 12:00:00');

  await page.getByTestId('profile-clear-btn').click();
  await page.getByRole('button', { name: '确定' }).click();
  await expect(page.getByText('暂无 AI 画像')).toBeVisible();

  expect(cleared).toBe(true);
  expect(errors).toEqual([]);
});
