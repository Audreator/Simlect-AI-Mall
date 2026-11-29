<template>
  <div class="agent-multi-result">
    <MarkdownContent
      v-if="!blocks.length"
      class="multi-intro"
      :content="fallbackIntro"
      agent-rich
    />
    <template v-for="(block, index) in blocks" :key="`multi-block-${index}`">
      <div v-if="block.kind === 'text'" class="multi-block multi-text">
        <MarkdownContent :content="block.text || ''" agent-rich />
      </div>
      <div v-else-if="block.kind === 'product_list'" class="multi-block">
        <p class="multi-block-title">{{ block.intro || '相关商品' }}</p>
        <AgentProductList :list="block.products || []" />
      </div>
      <div v-else-if="block.kind === 'order_list'" class="multi-block">
        <p class="multi-block-title">订单信息</p>
        <AgentOrderList :list="block.orders || []" />
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import MarkdownContent from '@/components/common/MarkdownContent.vue';
import AgentProductList from '@/components/agent/AgentProductList.vue';
import AgentOrderList from '@/components/agent/AgentOrderList.vue';
import type { AgentMultiResultPayload } from '@/utils/agentMessageRender';

interface RenderBlock {
  kind: string;
  text?: string;
  intro?: string;
  products?: Record<string, any>[];
  orders?: Record<string, any>[];
}

const props = defineProps<{ data: AgentMultiResultPayload }>();

const blocks = computed<RenderBlock[]>(() => (props.data?.blocks || []) as RenderBlock[]);

const fallbackIntro = computed(() => props.data?.intro || '已分别处理你的问题');
</script>

<style scoped lang="scss">
@use '@/styles/variables' as *;

.agent-multi-result {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
  min-width: 0;
}

.multi-block {
  min-width: 0;
}

.multi-block-title {
  margin: 0 0 6px;
  font-size: 13px;
  line-height: 1.4;
  font-weight: 600;
  color: $color-text-title;
}

.multi-text :deep(.markdown-content) {
  font-size: 13px;
  line-height: 1.5;
}
</style>
