import { expect, test } from '@playwright/test';
import { mockAdminSession, ok } from './fixtures';

const userMessage = '我想买一款适合办公室分享的坚果礼盒，预算在100元以内，最好有独立小包装，方便分给同事。';

const assistantMessage = [
  '根据你的预算和办公室分享场景，我为你筛选了以下几款坚果礼盒：',
  ...Array.from(
    { length: 10 },
    (_, index) =>
      `推荐 ${index + 1}：每日坚果混合装 750g，独立小包装，单价 ${39 + index} 元，库存充足，适合办公室分享与下午茶。`
  )
].join('\n');

const bizData = JSON.stringify({
  type: 'product_card',
  intro: '为你找到以下商品',
  products: [
    { productId: 'P1001', productName: '每日坚果礼盒 750g', price: 59.9, stock: 120 },
    { productId: 'P1002', productName: '混合坚果分享装 1kg', price: 89, stock: 36 }
  ]
});

const row = {
  messageId: 9001,
  userId: 'U888',
  status: 2,
  bizType: 'product_search',
  sendTime: '2026-11-29 10:20:30',
  userMessage,
  assistantMessage,
  bizData
};

const listResult = {
  list: [row],
  totalCount: 1,
  pageNo: 1,
  pageTotal: 1,
  pageSize: 15
};

const mockList = async (page: Parameters<typeof mockAdminSession>[0]) => {
  await page.route('**/api/agentMessage/loadDataList', (route) =>
    route.fulfill(ok(listResult))
  );
};

test('desktop: tooltip shows full AI reply and detail dialog shows full content', async ({
  page
}) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));

  await mockAdminSession(page);
  await mockList(page);

  await page.goto('/admin/setting/agentMessage');

  const aiCell = page.locator('.el-table__body .msg-line.ai');
  await expect(aiCell).toContainText('根据你的预算和办公室分享场景');

  await aiCell.hover();
  const tooltip = page.locator('.agent-tooltip-body');
  await expect(tooltip).toBeVisible();
  await expect(tooltip).toHaveText(assistantMessage);

  await page.locator('.el-table__body .list-op-panel').getByText('详情', { exact: true }).click();

  const dialog = page.locator('.agent-detail');
  await expect(dialog).toBeVisible();
  await expect(dialog).toContainText(userMessage);
  await expect(dialog).toContainText(assistantMessage);
  await expect(dialog).toContainText('product_search');
  await expect(dialog).toContainText('"type": "product_card"');
  await expect(dialog).toContainText('每日坚果礼盒 750g');
  await expect(dialog).toContainText('2026-11-29 10:20:30');

  const footer = page.locator('.dialog-footer');
  await expect(footer.getByText('复制全文', { exact: true })).toBeVisible();
  await expect(footer.getByText('关闭', { exact: true })).toBeVisible();

  await footer.getByText('关闭', { exact: true }).click();
  await expect(dialog).toBeHidden();

  expect(errors).toEqual([]);
});

test('mobile: detail dialog opens from message card', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));

  await page.setViewportSize({ width: 390, height: 844 });
  await mockAdminSession(page);
  await mockList(page);

  await page.goto('/admin/m/more/agent');

  await expect(page.locator('.m-msg')).toHaveCount(1);
  await page.locator('.msg-detail').click();

  const dialog = page.locator('.agent-detail');
  await expect(dialog).toBeVisible();
  await expect(dialog).toContainText(userMessage);
  await expect(dialog).toContainText(assistantMessage);
  await expect(dialog).toContainText('每日坚果礼盒 750g');
  await expect(page.locator('.dialog-footer').getByText('复制全文', { exact: true })).toBeVisible();

  expect(errors).toEqual([]);
});
