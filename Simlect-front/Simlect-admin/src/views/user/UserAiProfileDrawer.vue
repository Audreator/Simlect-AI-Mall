<template>
  <Drawer
    title="AI 画像"
    :show="show"
    width="720px"
    :show-cancel="false"
    @close="close"
  >
    <div class="profile-toolbar">
      <div class="profile-meta">
        <span data-testid="profile-version">版本：{{ profile ? profile.version : '-' }}</span>
        <span data-testid="profile-refresh-time">
          刷新时间：{{ profile && profile.lastRefreshTime ? profile.lastRefreshTime : '-' }}
        </span>
        <span data-testid="profile-model">模型：{{ profile && profile.model ? profile.model : '-' }}</span>
      </div>
      <div class="profile-actions">
        <el-button
          type="primary"
          size="small"
          :loading="refreshing"
          data-testid="profile-refresh-btn"
          @click="refreshProfile"
        >
          刷新
        </el-button>
        <el-button
          type="danger"
          size="small"
          :disabled="!profile"
          data-testid="profile-clear-btn"
          @click="clearProfile"
        >
          清空
        </el-button>
        <el-button size="small" data-testid="profile-close-btn" @click="close">关闭</el-button>
      </div>
    </div>

    <div v-if="loading" class="profile-loading">加载中...</div>
    <el-empty v-else-if="!profile" description="暂无 AI 画像" class="ai-profile-empty">
      <template #image>
        <span class="ai-profile-empty-icon">AI</span>
      </template>
    </el-empty>
    <template v-else>
      <h4 class="profile-section-title">画像摘要</h4>
      <p class="profile-text" data-testid="profile-text">
        {{ profile.profileText || '暂无摘要' }}
      </p>
      <h4 class="profile-section-title">画像 JSON</h4>
      <pre class="profile-json" data-testid="profile-json">{{ formattedJson }}</pre>
    </template>
  </Drawer>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { getCurrentInstance } from 'vue'

const props = defineProps({
  show: { type: Boolean, default: false },
  userId: { type: String, default: '' },
})
const emit = defineEmits(['close', 'updated'])

const { proxy } = getCurrentInstance()
const profile = ref(null)
const loading = ref(false)
const refreshing = ref(false)

const formattedJson = computed(() => {
  const raw = profile.value && profile.value.profileJson
  if (!raw) return '暂无画像 JSON'
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch (e) {
    return String(raw)
  }
})

const close = () => {
  emit('close')
}

const loadProfile = async () => {
  if (!props.userId) {
    profile.value = null
    return
  }
  loading.value = true
  try {
    const result = await proxy.Request({
      url: proxy.Api.userAiProfileGet,
      params: { userId: props.userId },
      showLoading: false,
    })
    if (result) {
      profile.value = result.data || null
    }
  } finally {
    loading.value = false
  }
}

const refreshProfile = async () => {
  if (!props.userId) return
  refreshing.value = true
  try {
    const result = await proxy.Request({
      url: proxy.Api.userAiProfileRefresh,
      params: { userId: props.userId },
      showLoading: false,
    })
    if (result) {
      profile.value = result.data || profile.value
      proxy.Message.success('已提交刷新，将在下次会话时更新画像')
      emit('updated', profile.value)
    }
  } finally {
    refreshing.value = false
  }
}

const clearProfile = () => {
  if (!props.userId) return
  proxy.Confirm({
    message: '确定清空该用户的 AI 画像吗？',
    okfun: async () => {
      const result = await proxy.Request({
        url: proxy.Api.userAiProfileClear,
        params: { userId: props.userId },
        showLoading: false,
      })
      if (result) {
        profile.value = null
        proxy.Message.success('已清空 AI 画像')
        emit('updated', null)
      }
    },
  })
}

watch(
  () => props.show,
  (visible) => {
    if (visible) {
      loadProfile()
    } else {
      profile.value = null
    }
  }
)
</script>

<style scoped lang="scss">
.profile-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid #ebeef5;
  margin-bottom: 12px;
}

.profile-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  color: #606266;
  font-size: 13px;
}

.profile-actions {
  display: inline-flex;
  gap: 8px;
  flex-shrink: 0;
}

.profile-loading {
  padding: 24px 0;
  text-align: center;
  color: #909399;
}

.ai-profile-empty :deep(.el-empty__image) {
  opacity: 1;
}

.ai-profile-empty-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 76px;
  height: 76px;
  border-radius: 50%;
  background: #f5f5f5;
  color: #181818;
  font-size: 20px;
  font-weight: 600;
}

.profile-section-title {
  margin: 16px 0 8px;
  font-size: 14px;
  color: #303133;
}

.profile-text {
  margin: 0;
  padding: 10px 12px;
  background: #f5f7fa;
  border-radius: 6px;
  line-height: 1.7;
  color: #303133;
  white-space: pre-wrap;
}

.profile-json {
  margin: 0;
  padding: 12px;
  max-height: 420px;
  overflow: auto;
  background: #1f2430;
  color: #e6e6e6;
  border-radius: 6px;
  font-size: 12px;
  line-height: 1.5;
}
</style>
