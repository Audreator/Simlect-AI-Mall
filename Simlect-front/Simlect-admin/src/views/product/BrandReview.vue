<template>
  <div class="brand-review-page">
    <el-card class="table-data-card">
      <div class="review-toolbar">
        <div class="review-tip">仅展示 brand_status=1（待复核）的商品；通过后品牌参与筛选，驳回后不参与。</div>
        <el-button
          type="success"
          data-testid="batch-approve-btn"
          :disabled="selectedRows.length === 0"
          @click="batchApprove"
        >
          批量通过
        </el-button>
      </div>
      <div class="table-panel">
        <Table
          :columns="columns"
          :fetch="loadDataList"
          :dataSource="tableData"
          :options="{ selectType: 'checkbox' }"
          :selected="() => true"
          @rowSelected="handleSelectionChange"
        >
          <!-- 商品名 + ID -->
          <template #slotProduct="{ row }">
            <div class="product-info">
              <div class="product-name">{{ row.productName }}</div>
              <div class="product-id">ID:{{ row.productId }}</div>
            </div>
          </template>

          <!-- 当前品牌：仅已通过时展示 -->
          <template #slotCurrentBrand="{ row }">
            <span>{{ row.brandStatus === 2 && row.brand ? row.brand : '—' }}</span>
          </template>

          <!-- 建议品牌：待复核时展示 LLM/脚本抽取结果 -->
          <template #slotSuggestedBrand="{ row }">
            <span>{{ row.brandStatus === 1 && row.brand ? row.brand : '—' }}</span>
          </template>

          <!-- 状态 -->
          <template #slotStatus="{ row }">
            <el-tag
              :type="statusType(row.brandStatus)"
              effect="dark"
              :data-testid="'status-' + row.productId"
            >
              {{ statusText(row.brandStatus) }}
            </el-tag>
          </template>

          <!-- 操作 -->
          <template #slotOp="{ row }">
            <div class="list-op-panel">
              <el-button
                size="small"
                type="success"
                data-testid="approve-btn"
                :disabled="row.brandStatus !== 1"
                @click="approve(row)"
              >
                通过
              </el-button>
              <el-button
                size="small"
                type="primary"
                data-testid="edit-approve-btn"
                :disabled="row.brandStatus !== 1"
                @click="openEditApprove(row)"
              >
                修改后通过
              </el-button>
              <el-button
                size="small"
                type="danger"
                data-testid="reject-btn"
                :disabled="row.brandStatus !== 1"
                @click="reject(row)"
              >
                驳回
              </el-button>
            </div>
          </template>
        </Table>
      </div>
    </el-card>

    <!-- 修改品牌后通过 -->
    <el-dialog v-model="dialogVisible" title="修改品牌后通过" width="420px">
      <el-input
        v-model="editingBrand"
        data-testid="edit-brand-input"
        placeholder="请输入品牌，留空则使用建议品牌"
        clearable
      />
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" data-testid="edit-approve-confirm" @click="confirmEditApprove">
          确认通过
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, getCurrentInstance } from 'vue'
const { proxy } = getCurrentInstance()

const columns = [
  { label: '商品信息', prop: 'productName', scopedSlots: 'slotProduct' },
  { label: '当前品牌', prop: 'currentBrand', width: 140, scopedSlots: 'slotCurrentBrand' },
  { label: '建议品牌', prop: 'brand', width: 140, scopedSlots: 'slotSuggestedBrand' },
  { label: '状态', prop: 'brandStatus', width: 110, scopedSlots: 'slotStatus' },
  { label: '更新时间', prop: 'createTime', width: 180 },
  { label: '操作', prop: 'op', width: 300, scopedSlots: 'slotOp' },
]

const tableData = ref({})
const selectedRows = ref([])
const dialogVisible = ref(false)
const editingBrand = ref('')
const editingRow = ref(null)

const loadDataList = async () => {
  const params = {
    pageNo: tableData.value.pageNo,
    pageSize: tableData.value.pageSize,
  }
  const result = await proxy.Request({
    url: proxy.Api.loadBrandReview,
    params,
  })
  if (!result) {
    return
  }
  Object.assign(tableData.value, result.data)
}

const handleSelectionChange = (rows) => {
  selectedRows.value = rows || []
}

const statusText = (status) => {
  const map = { 1: '待复核', 2: '已通过', 3: '已驳回' }
  return map[status] || '未知'
}

const statusType = (status) => {
  const map = { 1: 'warning', 2: 'success', 3: 'danger' }
  return map[status] || 'info'
}

const approve = async (row, brand) => {
  const result = await proxy.Request({
    url: proxy.Api.approveBrand,
    params: {
      productId: row.productId,
      brand: brand || '',
    },
  })
  if (!result) {
    return
  }
  row.brandStatus = 2
  if (brand) {
    row.brand = brand
  }
  proxy.Message.success('已通过')
}

const reject = async (row) => {
  const result = await proxy.Request({
    url: proxy.Api.rejectBrand,
    params: { productId: row.productId },
  })
  if (!result) {
    return
  }
  row.brandStatus = 3
  proxy.Message.success('已驳回')
}

const batchApprove = async () => {
  if (selectedRows.value.length === 0) {
    return
  }
  const result = await proxy.Request({
    url: proxy.Api.batchApproveBrand,
    dataType: 'json',
    params: {
      productIds: selectedRows.value.map((row) => row.productId),
    },
  })
  if (!result) {
    return
  }
  selectedRows.value.forEach((row) => {
    row.brandStatus = 2
  })
  proxy.Message.success('批量通过成功')
}

const openEditApprove = (row) => {
  editingRow.value = row
  editingBrand.value = row.brand || ''
  dialogVisible.value = true
}

const confirmEditApprove = async () => {
  if (!editingRow.value) {
    return
  }
  const brand = editingBrand.value.trim()
  if (!brand) {
    proxy.Message.warning('请输入品牌')
    return
  }
  await approve(editingRow.value, brand)
  dialogVisible.value = false
  editingRow.value = null
}
</script>

<style lang="scss" scoped>
.brand-review-page {
  .review-toolbar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 12px;
    gap: 12px;

    .review-tip {
      color: #909399;
      font-size: 13px;
    }
  }

  .table-panel {
    height: calc(100vh - 185px);
  }

  .product-info {
    display: flex;
    flex-direction: column;

    .product-name {
      font-size: 15px;
    }

    .product-id {
      margin-top: 3px;
      font-size: 12px;
      color: #999999;
    }
  }

  .list-op-panel {
    display: inline-flex;
    flex-wrap: wrap;
    gap: 8px;
    align-items: center;
  }
}
</style>
