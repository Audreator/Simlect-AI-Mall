import { expect, test } from '@playwright/test';
import { installFakeWebSocket, mockAgentHistory, mockApi, mockWebSession } from './fixtures';

// 手机视图：直接渲染 /ai-assistant 页面，避开 PC 端悬浮面板的挂载时序。
test.use({
  viewport: { width: 390, height: 844 },
  userAgent:
    'Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36'
});

const MULTI_MESSAGE = {
  messageId: 101,
  userMessage: '我要买零食，然后查一下我的订单',
  status: 2,
  bizType: 'multi_result',
  assistantMessage: JSON.stringify({
    type: 'MULTI_RESULT',
    intro: '已分别处理你的问题',
    blocks: [
      { kind: 'text', text: '已为你整理零食推荐，并查到一笔最近订单。' },
      {
        kind: 'product_list',
        intro: '为你推荐以下零食',
        products: [
          { productId: 'p1', productName: '乐事薯片', minPrice: 6.5 },
          { productId: 'p2', productName: '每日坚果', minPrice: 29.9 }
        ]
      },
      {
        kind: 'order_list',
        orders: [
          {
            orderId: 'SO20261129001',
            orderStatus: 2,
            orderStatusName: '待发货',
            orderItemList: [
              { orderItemId: 'SO20261129001_1', productName: '旺旺雪饼', cover: '' }
            ]
          }
        ]
      }
    ]
  })
};

test('renders multi-result blocks in order', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));

  await installFakeWebSocket(page);
  await mockWebSession(page);
  await mockApi(page, '**/api/userMember/**', null);
  await mockAgentHistory(page, [MULTI_MESSAGE]);

  await page.goto('/ai-assistant');

  await expect(page.getByText('已为你整理零食推荐，并查到一笔最近订单。')).toBeVisible();
  await expect(page.getByText('乐事薯片')).toBeVisible();
  await expect(page.getByText('每日坚果')).toBeVisible();
  await expect(page.getByText('订单号 SO20261129001')).toBeVisible();

  // 卡片按 blocks 顺序：文本 → 商品 → 订单
  const textBox = await page.getByText('已为你整理零食推荐，并查到一笔最近订单。').boundingBox();
  const productBox = await page.getByText('乐事薯片').boundingBox();
  const orderBox = await page.getByText('订单号 SO20261129001').boundingBox();
  expect(textBox && productBox && orderBox).toBeTruthy();
  if (textBox && productBox && orderBox) {
    expect(textBox.y).toBeLessThan(productBox.y);
    expect(productBox.y).toBeLessThan(orderBox.y);
  }

  const bodyText = await page.locator('body').innerText();
  expect(bodyText).not.toContain('MULTI_RESULT');
  expect(bodyText).not.toContain('"blocks"');
  expect(errors).toEqual([]);
});

test('falls back to intro text for corrupted multi-result', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));

  await installFakeWebSocket(page);
  await mockWebSession(page);
  await mockApi(page, '**/api/userMember/**', null);
  await mockAgentHistory(page, [
    {
      messageId: 102,
      userMessage: '查订单，然后查物流',
      status: 2,
      bizType: 'multi_result',
      assistantMessage: '{"type":"MULTI_RESULT","blocks":'
    }
  ]);

  await page.goto('/ai-assistant');

  await expect(page.getByText('已分别处理你的问题')).toBeVisible();
  const bodyText = await page.locator('body').innerText();
  expect(bodyText).not.toContain('{"type"');
  expect(bodyText).not.toContain('MULTI_RESULT');
  expect(errors).toEqual([]);
});
