<!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
<template>
  <el-empty :description="description" :image-size="compact ? 56 : 76" class="app-empty">
    <!-- [zh] 用页面语义图标替换默认空盒子插画 -->
    <template #image>
      <span class="app-empty-icon" :style="{ width: `${iconBoxSize}px`, height: `${iconBoxSize}px` }">
        <el-icon :size="compact ? 26 : 36"><component :is="resolvedIcon" /></el-icon>
      </span>
    </template>
    <slot />
  </el-empty>
</template>

<script setup lang="ts">
import { computed, type Component } from 'vue';
import {
  ChatLineSquare,
  Document,
  Goods,
  Grid,
  Location,
  MagicStick,
  RefreshLeft,
  Search,
  ShoppingCart,
  Star,
  Ticket,
  User,
  Van,
  View
} from '@element-plus/icons-vue';

type EmptyVariant =
  | 'goods'
  | 'search'
  | 'comment'
  | 'order'
  | 'coupon'
  | 'cart'
  | 'wishlist'
  | 'footprint'
  | 'address'
  | 'logistics'
  | 'aftersale'
  | 'category'
  | 'recommend'
  | 'user';

const props = withDefaults(
  defineProps<{
    variant?: EmptyVariant;
    description?: string;
    compact?: boolean;
  }>(),
  {
    variant: 'goods',
    description: '',
    compact: false
  }
);

const ICONS: Record<EmptyVariant, Component> = {
  goods: Goods,
  search: Search,
  comment: ChatLineSquare,
  order: Document,
  coupon: Ticket,
  cart: ShoppingCart,
  wishlist: Star,
  footprint: View,
  address: Location,
  logistics: Van,
  aftersale: RefreshLeft,
  category: Grid,
  recommend: MagicStick,
  user: User
};

const resolvedIcon = computed(() => ICONS[props.variant] || Goods);
const iconBoxSize = computed(() => (props.compact ? 56 : 76));
</script>

<style scoped lang="scss">
@use '@/styles/variables' as *;

.app-empty-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: $color-bg-subtle;
  color: $color-text-muted;
}

.app-empty :deep(.el-empty__image) {
  opacity: 1;
}

.app-empty .app-empty-icon :deep(svg) {
  color: inherit;
  fill: currentColor;
  width: 1em;
  height: 1em;
}
</style>
