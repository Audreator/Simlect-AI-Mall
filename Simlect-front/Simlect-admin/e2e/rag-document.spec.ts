import { expect, test } from '@playwright/test';
import { mockAdminSession, ok } from './fixtures';

const pageResult = <T,>(list: T[]) => ({
  totalCount: list.length,
  pageSize: 10,
  pageNo: 1,
  pageTotal: 1,
  list
});

test('document knowledge base upload, preview and retry', async ({ page }) => {
  const pageErrors: string[] = [];
  page.on('pageerror', (error) => pageErrors.push(error.message));

  await mockAdminSession(page);
  await page.route('**/api/rag/loadRagQuestion', (route) =>
    route.fulfill(ok({ totalCount: 0, pageSize: 15, pageNo: 1, pageTotal: 0, list: [] }))
  );

  const batch = {
    batchId: 'B1',
    totalFiles: 1,
    successFiles: 0,
    failedFiles: 0,
    status: 0,
    createTime: '2026-11-29 10:00:00'
  };

  const uploadingDoc = {
    docId: 'D1',
    batchId: 'B1',
    title: 'guide',
    fileName: 'guide.md',
    fileType: '.md',
    fileSize: 2048,
    pageCount: null,
    chunkCount: 0,
    status: 1,
    errorMessage: null,
    createTime: '2026-11-29 10:00:00'
  };

  const finishedDoc = { ...uploadingDoc, status: 4, chunkCount: 3 };

  const failedDoc = {
    docId: 'D2',
    batchId: 'B1',
    title: 'scanned',
    fileName: 'scanned.pdf',
    fileType: '.pdf',
    fileSize: 4096,
    pageCount: 2,
    chunkCount: 0,
    status: 5,
    errorMessage: '暂不支持扫描版 PDF',
    createTime: '2026-11-29 10:00:00'
  };

  let docLoadCount = 0;
  let retryCount = 0;

  await page.route('**/api/rag/document/loadBatches', (route) =>
    route.fulfill(ok(pageResult([batch])))
  );

  await page.route('**/api/rag/document/loadDocs', (route) => {
    docLoadCount += 1;
    const list = docLoadCount >= 3 ? [finishedDoc, failedDoc] : [uploadingDoc];
    route.fulfill(ok(pageResult(list)));
  });

  await page.route('**/api/rag/document/upload', (route) =>
    route.fulfill(ok({ batchId: 'B1', docs: [uploadingDoc] }))
  );

  await page.route('**/api/rag/document/getChunks', (route) =>
    route.fulfill(
      ok(
        pageResult([
          {
            chunkId: 'C1',
            docId: 'D1',
            chunkIndex: 0,
            headingPath: '指南 > 安装',
            content: '指南 > 安装\n\n安装步骤说明内容',
            tokenCount: 120,
            pageFrom: 1,
            pageTo: 1,
            vectorStatus: 2
          }
        ])
      )
    )
  );

  await page.route('**/api/rag/document/retry', (route) => {
    retryCount += 1;
    route.fulfill(ok(null));
  });

  await page.route('**/api/rag/document/delete', (route) => route.fulfill(ok(null)));

  await page.goto('/admin/setting/rag');
  await page.getByRole('tab', { name: '文档知识库' }).click();

  await page.locator('input[type="file"]').setInputFiles({
    name: 'guide.md',
    mimeType: 'text/markdown',
    buffer: Buffer.from('# 指南\n\n安装步骤说明内容', 'utf-8')
  });

  await page.getByRole('button', { name: '开始上传' }).click();

  const uploadedRow = page.locator('tr', { hasText: 'guide.md' });
  await expect(uploadedRow).toBeVisible();
  await expect(uploadedRow).toContainText('解析中');
  await expect(page.getByText('B1')).toBeVisible();

  await page.getByRole('button', { name: '刷新' }).click();

  const finishedRow = page.locator('tr', { hasText: 'guide.md' });
  await expect(finishedRow).toContainText('完成');
  await expect(finishedRow).toContainText('3');

  await finishedRow.getByText('查看分片').click();
  const drawer = page.getByRole('dialog', { name: '分片预览' });
  await expect(drawer).toBeVisible();
  await expect(drawer).toContainText('分片预览');
  await expect(drawer).toContainText('指南 > 安装');
  await expect(drawer).toContainText('120');
  await expect(drawer).toContainText('安装步骤说明内容');

  await page.keyboard.press('Escape');
  await expect(drawer).toBeHidden();

  await expect(page.getByText('暂不支持扫描版 PDF')).toBeVisible();
  const failedRow = page.locator('tr', { hasText: 'scanned.pdf' });
  await expect(failedRow).toContainText('失败');
  await failedRow.getByText('重试').click();
  await expect.poll(() => retryCount).toBe(1);

  expect(pageErrors).toEqual([]);
});
