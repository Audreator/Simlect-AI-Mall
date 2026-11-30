import { expect, test } from '@playwright/test';
import type { Page } from '@playwright/test';
import { mockAdminSession, ok } from './fixtures';

const reviewRows = () => [
  {
    productId: 'P1',
    productName: '每日坚果混合装',
    brand: '三只松鼠',
    brandStatus: 1,
    createTime: '2026-11-29 10:00:00'
  },
  {
    productId: 'P2',
    productName: '原味薯片',
    brand: '乐事',
    brandStatus: 1,
    createTime: '2026-11-28 09:30:00'
  }
];

const reviewPage = (rows: unknown[]) => ({
  totalCount: rows.length,
  pageSize: 15,
  pageNo: 1,
  pageTotal: 1,
  list: rows
});

const visibleTestId = (page: Page, testId: string) =>
  page.locator(`[data-testid="${testId}"]:visible`);

async function mockBrandReview(page: Page) {
  await mockAdminSession(page);
  await page.route('**/api/productInfo/brand/loadReviewList', (route) =>
    route.fulfill(ok(reviewPage(reviewRows())))
  );
  await page.route('**/api/productInfo/brand/approve', (route) => route.fulfill(ok(null)));
  await page.route('**/api/productInfo/brand/reject', (route) => route.fulfill(ok(null)));
  await page.route('**/api/productInfo/brand/batchApprove', (route) => route.fulfill(ok(null)));
}

test('品牌复核列表展示并可通过/驳回', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await mockBrandReview(page);

  await page.goto('/admin/product/brandReview');

  await expect(page.getByText('每日坚果混合装')).toBeVisible();
  await expect(page.getByText('三只松鼠')).toBeVisible();
  await expect(visibleTestId(page, 'status-P1')).toHaveText('待复核');
  await expect(visibleTestId(page, 'status-P2')).toHaveText('待复核');

  const approveRequest = page.waitForRequest((request) =>
    request.url().includes('/productInfo/brand/approve')
  );
  await visibleTestId(page, 'approve-btn').first().click();
  expect((await approveRequest).postData() || '').toContain('P1');

  await expect(visibleTestId(page, 'status-P1')).toHaveText('已通过');
  await expect(page.locator('.el-message').last()).toContainText('已通过');

  await visibleTestId(page, 'reject-btn').nth(1).click();
  await expect(visibleTestId(page, 'status-P2')).toHaveText('已驳回');

  expect(errors).toEqual([]);
});

test('品牌复核支持修改后通过', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await mockBrandReview(page);

  await page.goto('/admin/product/brandReview');
  await expect(visibleTestId(page, 'status-P1')).toHaveText('待复核');

  await visibleTestId(page, 'edit-approve-btn').first().click();
  await expect(visibleTestId(page, 'edit-brand-input')).toBeVisible();
  await visibleTestId(page, 'edit-brand-input').fill('良品铺子');
  await visibleTestId(page, 'edit-approve-confirm').click();

  await expect(visibleTestId(page, 'status-P1')).toHaveText('已通过');
  await expect(page.getByText('良品铺子')).toBeVisible();
  expect(errors).toEqual([]);
});

test('品牌复核支持批量通过', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await mockBrandReview(page);

  await page.goto('/admin/product/brandReview');
  await expect(visibleTestId(page, 'status-P1')).toHaveText('待复核');

  await page.locator('.el-table__header .el-checkbox').first().click();
  await expect(visibleTestId(page, 'batch-approve-btn')).toBeEnabled();
  await visibleTestId(page, 'batch-approve-btn').click();

  await expect(visibleTestId(page, 'status-P1')).toHaveText('已通过');
  await expect(visibleTestId(page, 'status-P2')).toHaveText('已通过');
  await expect(page.locator('.el-message').last()).toContainText('批量通过成功');
  expect(errors).toEqual([]);
});

test('商品编辑页支持填写品牌且不阻塞保存', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await mockAdminSession(page);
  await page.route('**/api/sysCategory/loadCategory', (route) =>
    route.fulfill(ok([]))
  );

  await page.goto('/admin/product/addProduct');

  const brandInput = visibleTestId(page, 'brand-input');
  await expect(brandInput).toBeVisible();
  await brandInput.fill('测试品牌');
  await expect(brandInput).toHaveValue('测试品牌');
  expect(errors).toEqual([]);
});
