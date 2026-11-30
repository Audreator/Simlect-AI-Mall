import type { Page } from '@playwright/test';

export const ok = (data: unknown = null) => ({
  status: 200,
  contentType: 'application/json',
  body: JSON.stringify({ status: 'success', code: 200, info: null, data })
});

export async function mockWebSession(page: Page) {
  await page.route('**/api/account/autoLogin', (route) =>
    route.fulfill(ok({ userId: 'u1', nickName: 'Tester', avatar: '', email: 'tester@example.com' }))
  );
  await page.route('**/api/account/getUserInfo', (route) =>
    route.fulfill(ok({ userId: 'u1', nickName: 'Tester', avatar: '', email: 'tester@example.com' }))
  );
  await page.route('**/api/agent/pauseProductConsult', (route) => route.fulfill(ok(null)));
  await page.route('**/api/agent/getProductConsultContext', (route) => route.fulfill(ok(null)));
  await page.route('**/api/productCart/**', (route) => route.fulfill(ok(null)));
  await page.route('**/api/userNotification/**', (route) => route.fulfill(ok(null)));
}

export async function mockApi(page: Page, pattern: string, data: unknown) {
  await page.route(pattern, (route) => route.fulfill(ok(data)));
}

export async function mockAgentHistory(page: Page, messages: unknown[]) {
  await mockApi(page, '**/api/agent/loadHistoryMessage', {
    totalCount: messages.length,
    pageSize: 15,
    pageNo: 1,
    pageTotal: 1,
    list: messages
  });
}

export async function installFakeWebSocket(page: Page) {
  await page.addInitScript(() => {
    class FakeWebSocket {
      static CONNECTING = 0;
      static OPEN = 1;
      static CLOSING = 2;
      static CLOSED = 3;
      readyState = 1;
      url: string;
      onopen: ((ev: unknown) => void) | null = null;
      onmessage: ((ev: { data: string }) => void) | null = null;
      onclose: ((ev: { code: number }) => void) | null = null;
      onerror: ((ev: unknown) => void) | null = null;

      constructor(url: string) {
        this.url = url;
        (window as unknown as { __fakeWs: FakeWebSocket }).__fakeWs = this;
        setTimeout(() => this.onopen?.({}), 0);
      }

      send(data: string) {
        if (data === 'ping') {
          setTimeout(() => this.onmessage?.({ data: 'pong' }), 0);
        }
      }

      close() {
        this.readyState = 3;
        this.onclose?.({ code: 1000 });
      }

      addEventListener(type: string, cb: (ev: unknown) => void) {
        (this as unknown as Record<string, unknown>)['on' + type] = cb;
      }

      removeEventListener() {}
    }

    (window as unknown as { WebSocket: unknown }).WebSocket = FakeWebSocket;
    (window as unknown as { __emitAgent: (payload: unknown) => void }).__emitAgent = (payload) => {
      const ws = (window as unknown as { __fakeWs?: FakeWebSocket }).__fakeWs;
      ws?.onmessage?.({ data: JSON.stringify(payload) });
    };
  });
}
