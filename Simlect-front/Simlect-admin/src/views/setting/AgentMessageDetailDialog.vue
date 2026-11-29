<template>
  <Dialog
    :show="visible"
    :title="dialogTitle"
    :buttons="buttons"
    :show-cancel="false"
    :width="dialogWidth"
    :top="dialogTop"
    @close="close"
  >
    <div class="agent-detail">
      <div class="meta-grid">
        <div class="meta-item">
          <span class="meta-label">消息ID</span>
          <span class="meta-value">{{ row?.messageId ?? '—' }}</span>
        </div>
        <div class="meta-item">
          <span class="meta-label">用户ID</span>
          <span class="meta-value">{{ row?.userId || '—' }}</span>
        </div>
        <div class="meta-item">
          <span class="meta-label">状态</span>
          <span class="meta-value">{{ statusText }}</span>
        </div>
        <div class="meta-item">
          <span class="meta-label">业务类型</span>
          <span class="meta-value">{{ row?.bizType || '—' }}</span>
        </div>
        <div class="meta-item">
          <span class="meta-label">发送时间</span>
          <span class="meta-value">{{ row?.sendTime || '—' }}</span>
        </div>
      </div>

      <section class="detail-block">
        <div class="block-head">
          <span class="block-title">用户消息</span>
        </div>
        <pre class="detail-text">{{ userText }}</pre>
      </section>

      <section class="detail-block">
        <div class="block-head">
          <span class="block-title">AI 回复</span>
          <span v-if="assistantIsJson" class="block-badge">JSON</span>
        </div>
        <pre class="detail-text">{{ assistantText }}</pre>
      </section>

      <section v-if="bizText" class="detail-block">
        <div class="block-head">
          <span class="block-title">业务数据</span>
          <span v-if="bizIsJson" class="block-badge">JSON</span>
        </div>
        <pre class="detail-text">{{ bizText }}</pre>
      </section>
    </div>
  </Dialog>
</template>

<script setup>
import { computed, getCurrentInstance } from 'vue'

const props = defineProps({
  visible: {
    type: Boolean,
    default: false,
  },
  row: {
    type: Object,
    default: () => ({}),
  },
})

const emit = defineEmits(['update:visible'])
const { proxy } = getCurrentInstance()

const isMobileScreen = () =>
  typeof window !== 'undefined' && window.innerWidth <= 768

const dialogWidth = isMobileScreen() ? '100%' : '760px'
const dialogTop = isMobileScreen() ? 0 : 60
const dialogTitle = computed(() =>
  props.row?.messageId ? `对话详情 #${props.row.messageId}` : '对话详情'
)

const statusText = computed(() => {
  const status = props.row?.status
  if (status === 0) return '已取消'
  if (status === 1) return '回答中'
  return '完成'
})

const pretty = (raw) => {
  if (raw === null || raw === undefined || raw === '') return ''
  if (typeof raw === 'object') {
    try {
      return JSON.stringify(raw, null, 2)
    } catch {
      return String(raw)
    }
  }
  const text = String(raw)
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch {
    return text
  }
}

const isJsonText = (raw) => {
  if (raw && typeof raw === 'object') return true
  if (typeof raw !== 'string') return false
  const text = raw.trim()
  if (!text || (text[0] !== '{' && text[0] !== '[')) return false
  try {
    JSON.parse(text)
    return true
  } catch {
    return false
  }
}

const userText = computed(() =>
  props.row?.userMessage === null ||
  props.row?.userMessage === undefined ||
  props.row?.userMessage === ''
    ? '—'
    : String(props.row.userMessage)
)
const assistantText = computed(() => pretty(props.row?.assistantMessage) || '—')
const bizText = computed(() =>
  props.row?.bizData === null || props.row?.bizData === undefined
    ? ''
    : pretty(props.row.bizData)
)
const assistantIsJson = computed(() => isJsonText(props.row?.assistantMessage))
const bizIsJson = computed(() => isJsonText(props.row?.bizData))

const writeClipboard = async (text) => {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text)
      return true
    }
  } catch {
    // 剪贴板 API 不可用时降级
  }
  try {
    const textarea = document.createElement('textarea')
    textarea.value = text
    textarea.setAttribute('readonly', '')
    textarea.style.position = 'fixed'
    textarea.style.top = '0'
    textarea.style.left = '-9999px'
    document.body.appendChild(textarea)
    textarea.select()
    const copied = document.execCommand('copy')
    document.body.removeChild(textarea)
    return copied
  } catch {
    return false
  }
}

const textOrEmpty = (value) =>
  value === null || value === undefined || value === '' ? '—' : String(value)

const copyAll = async () => {
  const content = [
    '【用户消息】',
    textOrEmpty(props.row?.userMessage),
    '',
    '【AI 回复】',
    textOrEmpty(props.row?.assistantMessage),
  ].join('\n')
  const copied = await writeClipboard(content)
  if (copied) {
    proxy.Message.success('已复制全文')
  } else {
    proxy.Message.error('复制失败，请手动选择文本复制')
  }
}

const close = () => emit('update:visible', false)

const buttons = [
  { type: 'primary', text: '复制全文', click: copyAll },
  { type: 'info', text: '关闭', click: close },
]
</script>

<style scoped lang="scss">
.agent-detail {
  display: flex;
  flex-direction: column;
  gap: 14px;
  text-align: left;
}

.meta-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: 8px 16px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--primary-muted, rgba(201, 117, 79, 0.08));
}

.meta-item {
  display: flex;
  align-items: baseline;
  gap: 6px;
  min-width: 0;
  font-size: 13px;
}

.meta-label {
  flex-shrink: 0;
  color: var(--text3, #8b95a8);
}

.meta-value {
  color: var(--text, #2a2420);
  word-break: break-word;
}

.detail-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.block-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.block-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text2, #5c554f);
}

.block-badge {
  padding: 1px 6px;
  border-radius: 6px;
  font-size: 11px;
  color: var(--primary, #c9754f);
  background: var(--primary-muted, rgba(201, 117, 79, 0.12));
}

.detail-text {
  margin: 0;
  padding: 10px 12px;
  max-height: 170px;
  overflow: auto;
  border: 1px solid var(--header-border, rgba(42, 36, 32, 0.12));
  border-radius: 10px;
  background: var(--surface, #fff);
  color: var(--text, #2a2420);
  font-family: inherit;
  font-size: 13px;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-word;
}

@media (max-width: 768px) {
  .meta-grid {
    grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
  }

  .detail-text {
    max-height: 30vh;
  }
}
</style>
