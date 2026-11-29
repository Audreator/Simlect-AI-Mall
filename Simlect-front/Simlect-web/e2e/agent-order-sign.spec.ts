import { expect, test } from '@playwright/test';
import { installFakeWebSocket, mockAgentHistory, mockApi, mockWebSession, ok } from './fixtures';

// /ai-assistant 在桌面端会被路由重定向到 PC 助手面板，这里用移动端视口验证移动端对话页
test.use({ viewport: { width: 390, height: 844 } });

const PLACE_TOKEN = `act_${'a'.repeat(32)}`;
const SIGN_TOKEN = `act_${'b'.repeat(32)}`;

const placeOrderCard = {
  type: 'ACTION_CONFIRM',
  token: PLACE_TOKEN,
  actionType: 'PLACE_ORDER',
  label: '下单',
  summary: '下单：测试手机（颜色:红色 / 尺码:XL）×2，合计 198 元',
  confirmText: '确认下单',
  riskTip: '确认后将创建订单并进入支付',
  status: 0,
  orderAmount: 198,
  items: [
    {
      productId: 'P1',
      productName: '测试手机',
      propertyInfo: '颜色:红色 / 尺码:XL',
      buyCount: 2,
      itemAmount: 99
    }
  ],
  details: [
    { label: '商品', value: '测试手机' },
    { label: '规格', value: '颜色:红色 / 尺码:XL' },
    { label: '数量', value: '2 件' },
    { label: '单价', value: '99 元' },
    { label: '总价', value: '198 元' },
    { label: '收货地址', value: '张三 138****8000 杭州市西湖区' }
  ]
};

const signCard = {
  type: 'ACTION_CONFIRM',
  token: SIGN_TOKEN,
  actionType: 'SIGN_IN',
  label: '签到',
  summary: '每日签到',
  confirmText: '确认签到',
  riskTip: '',
  status: 0,
  details: [{ label: '签到', value: '每日签到' }]
};

const productSearchCard = {
  type: 'PRODUCT_SEARCH_RESULT',
  intro: '为你推荐以下商品',
  products: [{ productId: 'P1', productName: '测试手机', minPrice: 99, cover: '' }]
};

test('agent order confirm, sign confirm and product list render', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));

  await installFakeWebSocket(page);
  await mockWebSession(page);
  await mockApi(page, '**/api/userMember/**', null);

  await mockAgentHistory(page, [
    {
      messageId: 1,
      userMessage: '帮我买个手机',
      assistantMessage: JSON.stringify(placeOrderCard),
      status: 2,
      bizType: 'action_confirm'
    },
    {
      messageId: 2,
      userMessage: '帮我签到',
      assistantMessage: JSON.stringify(signCard),
      status: 2,
      bizType: 'action_confirm'
    },
    {
      messageId: 3,
      userMessage: '推荐手机',
      assistantMessage: JSON.stringify(productSearchCard),
      status: 2,
      bizType: 'product_search'
    }
  ]);

  await page.route('**/api/agent/confirmAction', (route) => {
    const body = decodeURIComponent(route.request().postData() || '');
    const data = body.includes(SIGN_TOKEN)
      ? { actionType: 'SIGN_IN', success: true, resultMessage: '签到成功', data: { signed: true } }
      : {
          actionType: 'PLACE_ORDER',
          success: true,
          resultMessage: '下单成功，正在跳转支付页',
          data: { orderId: 'o1', payOrderId: 'pay-1', amount: 198, redirectUrl: '/payment/pay-1' }
        };
    return route.fulfill(ok(data));
  });
  await mockApi(page, '**/api/agent/cancelAction', null);
  await mockApi(page, '**/api/order/getOrderInfo', {
    orderId: 'o1',
    payOrderId: 'pay-1',
    orderStatus: 0,
    amount: 198,
    payTotalAmount: 198,
    subject: '测试手机'
  });
  await mockApi(page, '**/api/order/getPayInfo', { payInfo: '', amount: 198, payOrderId: 'pay-1' });

  await page.goto('/ai-assistant?view=mobile');

  const placeCard = page.locator('.action-confirm-card', { hasText: '测试手机' });
  const signCardLocator = page.locator('.action-confirm-card', { hasText: '每日签到' });
  await expect(placeCard).toBeVisible();
  await expect(placeCard.getByText('颜色:红色 / 尺码:XL').first()).toBeVisible();
  await expect(placeCard.getByText('张三 138****8000 杭州市西湖区')).toBeVisible();
  await expect(signCardLocator).toBeVisible();

  await expect(page.locator('.agent-products .product-link', { hasText: '测试手机' })).toBeVisible();

  await signCardLocator.locator('.btn-confirm').click();
  await expect(signCardLocator.getByText('签到成功')).toBeVisible();

  await placeCard.locator('.btn-confirm').click();
  const payButton = placeCard.getByRole('button', { name: '去支付' });
  await expect(payButton).toBeVisible();
  await payButton.click();
  await expect(page).toHaveURL(/\/payment\/pay-1$/);

  expect(errors).toEqual([]);
});
