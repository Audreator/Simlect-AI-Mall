<!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
<template>
  <!-- [zh] 开始标签 `<div>` -->
  <div class="rag-document">
    <!-- [zh] 开始标签 `<el-card>` -->
    <el-card shadow="never" class="upload-card">
      <!-- [zh] 开始标签 `<div>` -->
      <div class="upload-head">
        <!-- [zh] 开始标签 `<span>` -->
        <span class="upload-title">批量上传知识文档</span>
        <!-- [zh] 开始标签 `<span>` -->
        <span class="upload-tip">支持 .pdf（文本型）/ .docx / .md / .txt，单文件 ≤20MB，单批 ≤20 个</span>
      </div>
      <!-- [zh] 开始标签 `<el-upload>` -->
      <el-upload
        ref="uploadRef"
        :auto-upload="false"
        :file-list="fileList"
        :on-change="handleFileChange"
        :on-remove="handleFileRemove"
        accept=".pdf,.docx,.md,.txt"
        drag
        multiple
      >
        <!-- [zh] 开始标签 `<div>` -->
        <div class="upload-drop">将文件拖到此处，或点击选择文件</div>
      </el-upload>
      <!-- [zh] 开始标签 `<div>` -->
      <div class="upload-actions">
        <!-- [zh] 开始标签 `<el-button>` -->
        <el-button :loading="uploading" type="primary" @click="submitUpload">开始上传</el-button>
        <!-- [zh] 开始标签 `<el-progress>` -->
        <el-progress
          v-if="uploading || uploadPercent > 0"
          :percentage="uploadPercent"
          class="upload-progress"
        />
      </div>
    </el-card>

    <!-- [zh] 开始标签 `<el-row>` -->
    <el-row :gutter="16" class="list-row">
      <!-- [zh] 开始标签 `<el-col>` -->
      <el-col :span="9">
        <!-- [zh] 开始标签 `<el-card>` -->
        <el-card shadow="never">
          <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
          <template #header>
            <!-- [zh] 开始标签 `<span>` -->
            <span>导入批次</span>
          </template>
          <!-- [zh] 开始标签 `<el-table>` -->
          <el-table :data="batches" highlight-current-row size="small" @row-click="selectBatch">
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="批次号" min-width="130" prop="batchId" show-overflow-tooltip />
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="文件数" prop="totalFiles" width="70" />
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="成功/失败" width="90">
              <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
              <template #default="{ row }">{{ row.successFiles }}/{{ row.failedFiles }}</template>
            </el-table-column>
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="状态" width="90">
              <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
              <template #default="{ row }">
                <!-- [zh] 开始标签 `<el-tag>` -->
                <el-tag :type="batchStatusType(row.status)" size="small">{{ batchStatusText(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="创建时间" min-width="140" prop="createTime" />
          </el-table>
          <!-- [zh] 开始标签 `<div>` -->
          <div class="pager">
            <!-- [zh] 开始标签 `<el-pagination>` -->
            <el-pagination
              :current-page="batchPage.pageNo"
              :page-size="batchPage.pageSize"
              :total="batchPage.totalCount"
              layout="total, prev, pager, next"
              small
              @current-change="changeBatchPage"
            />
          </div>
        </el-card>
      </el-col>
      <!-- [zh] 开始标签 `<el-col>` -->
      <el-col :span="15">
        <!-- [zh] 开始标签 `<el-card>` -->
        <el-card shadow="never">
          <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
          <template #header>
            <!-- [zh] 开始标签 `<div>` -->
            <div class="doc-head">
              <!-- [zh] 开始标签 `<span>` -->
              <span>文档列表</span>
              <!-- [zh] 开始标签 `<el-button>` -->
              <el-button size="small" @click="loadDocs">刷新</el-button>
            </div>
          </template>
          <!-- [zh] 开始标签 `<el-table>` -->
          <el-table :data="docs" size="small">
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="文件名" min-width="140" prop="fileName" show-overflow-tooltip />
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="类型" prop="fileType" width="70" />
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="大小" width="90">
              <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
              <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
            </el-table-column>
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="页数" prop="pageCount" width="65" />
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="分片" prop="chunkCount" width="65" />
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="状态" width="95">
              <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
              <template #default="{ row }">
                <!-- [zh] 开始标签 `<el-tag>` -->
                <el-tag :type="docStatusType(row.status)" size="small">{{ docStatusText(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="操作" width="180">
              <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
              <template #default="{ row }">
                <!-- [zh] 开始标签 `<a>` -->
                <a class="a-link" @click="openChunks(row)">查看分片</a>
                <!-- [zh] 开始标签 `<el-divider>` -->
                <el-divider direction="vertical" />
                <!-- [zh] 开始标签 `<a>` -->
                <a class="a-link" @click="retryDoc(row)">重试</a>
                <!-- [zh] 开始标签 `<el-divider>` -->
                <el-divider direction="vertical" />
                <!-- [zh] 开始标签 `<a>` -->
                <a class="a-link" @click="deleteDoc(row)">删除</a>
              </template>
            </el-table-column>
            <!-- [zh] 开始标签 `<el-table-column>` -->
            <el-table-column label="错误" min-width="140">
              <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
              <template #default="{ row }">
                <!-- [zh] 开始标签 `<span>` -->
                <span v-if="row.errorMessage" class="error-text">{{ row.errorMessage }}</span>
                <!-- [zh] 开始标签 `<span>` -->
                <span v-else>-</span>
              </template>
            </el-table-column>
          </el-table>
          <!-- [zh] 开始标签 `<div>` -->
          <div class="pager">
            <!-- [zh] 开始标签 `<el-pagination>` -->
            <el-pagination
              :current-page="docPage.pageNo"
              :page-size="docPage.pageSize"
              :total="docPage.totalCount"
              layout="total, prev, pager, next"
              small
              @current-change="changeDocPage"
            />
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- [zh] 开始标签 `<el-drawer>` -->
    <el-drawer v-model="chunkDrawer.show" size="60%" title="分片预览">
      <!-- [zh] 开始标签 `<div>` -->
      <div class="chunk-head">
        <!-- [zh] 开始标签 `<span>` -->
        <span>文档：{{ chunkDrawer.doc ? chunkDrawer.doc.fileName : '-' }}</span>
        <!-- [zh] 开始标签 `<span>` -->
        <span>共 {{ chunkDrawer.doc ? chunkDrawer.doc.chunkCount : 0 }} 个分片</span>
      </div>
      <!-- [zh] 开始标签 `<el-table>` -->
      <el-table :data="chunks" size="small">
        <!-- [zh] 开始标签 `<el-table-column>` -->
        <el-table-column label="#" prop="chunkIndex" width="55" />
        <!-- [zh] 开始标签 `<el-table-column>` -->
        <el-table-column label="标题路径" min-width="150" prop="headingPath" show-overflow-tooltip />
        <!-- [zh] 开始标签 `<el-table-column>` -->
        <el-table-column label="Tokens" prop="tokenCount" width="80" />
        <!-- [zh] 开始标签 `<el-table-column>` -->
        <el-table-column label="页码" width="80">
          <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
          <template #default="{ row }">{{ pageRange(row) }}</template>
        </el-table-column>
        <!-- [zh] 开始标签 `<el-table-column>` -->
        <el-table-column label="内容预览" min-width="260">
          <!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
          <template #default="{ row }">
            <!-- [zh] 开始标签 `<div>` -->
            <div class="preview-text">{{ row.content }}</div>
          </template>
        </el-table-column>
      </el-table>
      <!-- [zh] 开始标签 `<div>` -->
      <div class="pager">
        <!-- [zh] 开始标签 `<el-pagination>` -->
        <el-pagination
          :current-page="chunkPage.pageNo"
          :page-size="chunkPage.pageSize"
          :total="chunkPage.totalCount"
          layout="total, prev, pager, next"
          small
          @current-change="changeChunkPage"
        />
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import axios from 'axios'
import { getCurrentInstance, onMounted, reactive, ref } from 'vue'

const { proxy } = getCurrentInstance()
const baseUrl = import.meta.env.PROD ? '/admin-api' : '/api'

const uploadRef = ref()
const fileList = ref([])
const uploading = ref(false)
const uploadPercent = ref(0)

const handleFileChange = (file, files) => {
  fileList.value = files
}

const handleFileRemove = (file, files) => {
  fileList.value = files
}

const submitUpload = async () => {
  if (fileList.value.length === 0) {
    proxy.Message.warning('请先选择要上传的文件')
    return
  }
  const formData = new FormData()
  fileList.value.forEach((item) => {
    if (item.raw) {
      formData.append('files', item.raw)
    }
  })
  uploading.value = true
  uploadPercent.value = 0
  try {
    const response = await axios.post(`${baseUrl}/rag/document/upload`, formData, {
      withCredentials: true,
      timeout: 120000,
      onUploadProgress: (event) => {
        if (event.total) {
          uploadPercent.value = Math.round((event.loaded * 100) / event.total)
        }
      },
    })
    if (response.data?.code !== 200) {
      throw new Error(response.data?.info || '上传失败')
    }
    proxy.Message.success('上传成功')
    fileList.value = []
    uploadRef.value?.clearFiles?.()
    await loadBatches()
    await loadDocs()
  } catch (error) {
    proxy.Message.error(error?.message || '上传失败')
  } finally {
    uploading.value = false
  }
}

const batches = ref([])
const batchPage = reactive({ pageNo: 1, pageSize: 10, totalCount: 0 })
const selectedBatchId = ref('')

const docs = ref([])
const docPage = reactive({ pageNo: 1, pageSize: 10, totalCount: 0 })

const chunks = ref([])
const chunkPage = reactive({ pageNo: 1, pageSize: 10, totalCount: 0 })
const chunkDrawer = reactive({ show: false, doc: null })

const loadBatches = async () => {
  const result = await proxy.Request({
    url: proxy.Api.ragDocumentLoadBatches,
    params: { pageNo: batchPage.pageNo, pageSize: batchPage.pageSize },
    showLoading: false,
  })
  if (!result) {
    return
  }
  batches.value = result.data?.list || []
  batchPage.totalCount = result.data?.totalCount || 0
  if (!selectedBatchId.value && batches.value.length > 0) {
    selectedBatchId.value = batches.value[0].batchId
  }
}

const loadDocs = async () => {
  const result = await proxy.Request({
    url: proxy.Api.ragDocumentLoadDocs,
    params: {
      batchId: selectedBatchId.value || undefined,
      pageNo: docPage.pageNo,
      pageSize: docPage.pageSize,
    },
    showLoading: false,
  })
  if (!result) {
    return
  }
  docs.value = result.data?.list || []
  docPage.totalCount = result.data?.totalCount || 0
}

const selectBatch = (row) => {
  selectedBatchId.value = row.batchId
  docPage.pageNo = 1
  loadDocs()
}

const changeBatchPage = (pageNo) => {
  batchPage.pageNo = pageNo
  loadBatches()
}

const changeDocPage = (pageNo) => {
  docPage.pageNo = pageNo
  loadDocs()
}

const openChunks = async (row) => {
  chunkDrawer.doc = row
  chunkDrawer.show = true
  chunkPage.pageNo = 1
  await loadChunks(row.docId)
}

const loadChunks = async (docId) => {
  const result = await proxy.Request({
    url: proxy.Api.ragDocumentGetChunks,
    params: { docId, pageNo: chunkPage.pageNo, pageSize: chunkPage.pageSize },
    showLoading: false,
  })
  if (!result) {
    return
  }
  chunks.value = result.data?.list || []
  chunkPage.totalCount = result.data?.totalCount || 0
}

const changeChunkPage = (pageNo) => {
  chunkPage.pageNo = pageNo
  if (chunkDrawer.doc) {
    loadChunks(chunkDrawer.doc.docId)
  }
}

const retryDoc = async (row) => {
  const mode = row.chunkCount > 0 ? 'vector' : 'parse'
  const result = await proxy.Request({
    url: proxy.Api.ragDocumentRetry,
    params: { docId: row.docId, mode },
  })
  if (!result) {
    return
  }
  proxy.Message.success('已提交重试')
  loadDocs()
}

const deleteDoc = (row) => {
  proxy.Confirm({
    message: `确定删除文档「${row.fileName}」及其分片、向量吗？`,
    okfun: async () => {
      const result = await proxy.Request({
        url: proxy.Api.ragDocumentDelete,
        params: { docId: row.docId },
      })
      if (!result) {
        return
      }
      proxy.Message.success('删除成功')
      loadDocs()
    },
  })
}

const docStatusText = (status) => {
  return ['待解析', '解析中', '已分片', '向量化中', '完成', '失败'][status] || '未知'
}

const docStatusType = (status) => {
  return ['info', '', 'warning', 'warning', 'success', 'danger'][status] || 'info'
}

const batchStatusText = (status) => {
  return ['处理中', '完成', '部分失败', '失败'][status] || '未知'
}

const batchStatusType = (status) => {
  return ['warning', 'success', 'warning', 'danger'][status] || 'info'
}

const formatSize = (size) => {
  if (size == null) {
    return '-'
  }
  if (size < 1024) {
    return `${size} B`
  }
  if (size < 1024 * 1024) {
    return `${(size / 1024).toFixed(1)} KB`
  }
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

const pageRange = (row) => {
  if (row.pageFrom == null && row.pageTo == null) {
    return '-'
  }
  if (row.pageFrom == null || row.pageFrom === row.pageTo) {
    return row.pageFrom == null ? '-' : `${row.pageFrom}`
  }
  return `${row.pageFrom}-${row.pageTo}`
}

onMounted(async () => {
  await loadBatches()
  await loadDocs()
})
</script>

/* [zh] 样式声明 */
<style lang="scss" scoped>
/* [zh] 样式规则 `.rag-document {` */
.rag-document {
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `flex-direction: column;` */
  flex-direction: column;
  /* [zh] 样式规则 `gap: 16px;` */
  gap: 16px;
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.upload-head {` */
.upload-head {
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `align-items: baseline;` */
  align-items: baseline;
  /* [zh] 样式规则 `gap: 12px;` */
  gap: 12px;
  /* [zh] 样式规则 `margin-bottom: 12px;` */
  margin-bottom: 12px;

  /* [zh] 样式规则 `.upload-title {` */
  .upload-title {
    /* [zh] 样式规则 `font-size: 15px;` */
    font-size: 15px;
    /* [zh] 样式规则 `font-weight: 600;` */
    font-weight: 600;
  /* [zh] 样式规则 `}` */
  }

  /* [zh] 样式规则 `.upload-tip {` */
  .upload-tip {
    /* [zh] 样式规则 `font-size: 12px;` */
    font-size: 12px;
    /* [zh] 样式规则 `color: var(--text3);` */
    color: var(--text3);
  /* [zh] 样式规则 `}` */
  }
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.upload-actions {` */
.upload-actions {
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `align-items: center;` */
  align-items: center;
  /* [zh] 样式规则 `gap: 16px;` */
  gap: 16px;
  /* [zh] 样式规则 `margin-top: 12px;` */
  margin-top: 12px;

  /* [zh] 样式规则 `.upload-progress {` */
  .upload-progress {
    /* [zh] 样式规则 `flex: 1;` */
    flex: 1;
    /* [zh] 样式规则 `max-width: 360px;` */
    max-width: 360px;
  /* [zh] 样式规则 `}` */
  }
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.upload-drop {` */
.upload-drop {
  /* [zh] 样式规则 `padding: 18px 0;` */
  padding: 18px 0;
  /* [zh] 样式规则 `color: var(--text2);` */
  color: var(--text2);
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.doc-head {` */
.doc-head {
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `align-items: center;` */
  align-items: center;
  /* [zh] 样式规则 `justify-content: space-between;` */
  justify-content: space-between;
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.error-text {` */
.error-text {
  /* [zh] 样式规则 `color: #d9534f;` */
  color: #d9534f;
  /* [zh] 样式规则 `font-size: 12px;` */
  font-size: 12px;
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.pager {` */
.pager {
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `justify-content: flex-end;` */
  justify-content: flex-end;
  /* [zh] 样式规则 `margin-top: 12px;` */
  margin-top: 12px;
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.chunk-head {` */
.chunk-head {
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `gap: 18px;` */
  gap: 18px;
  /* [zh] 样式规则 `margin-bottom: 12px;` */
  margin-bottom: 12px;
  /* [zh] 样式规则 `font-size: 13px;` */
  font-size: 13px;
  /* [zh] 样式规则 `color: var(--text2);` */
  color: var(--text2);
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.preview-text {` */
.preview-text {
  /* [zh] 样式规则 `white-space: pre-wrap;` */
  white-space: pre-wrap;
  /* [zh] 样式规则 `word-break: break-word;` */
  word-break: break-word;
  /* [zh] 样式规则 `font-size: 12px;` */
  font-size: 12px;
  /* [zh] 样式规则 `line-height: 1.5;` */
  line-height: 1.5;
/* [zh] 样式规则 `}` */
}
</style>
