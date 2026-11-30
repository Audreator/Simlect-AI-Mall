<template>
  <div class="skeleton-list" :class="[`skeleton-list--${variant}`, { 'skeleton-list--grid': grid }]">
    <el-skeleton animated>
      <template #template>
        <div v-for="n in count" :key="n" class="skeleton-card">
          <template v-if="variant === 'product'">
            <el-skeleton-item variant="image" class="skeleton-thumb-product" />
            <div class="skeleton-lines">
              <el-skeleton-item variant="text" style="width: 92%" />
              <el-skeleton-item variant="text" style="width: 60%" />
            </div>
          </template>
          <template v-else-if="variant === 'row'">
            <el-skeleton-item variant="image" class="skeleton-thumb-row" />
            <div class="skeleton-lines">
              <el-skeleton-item variant="h3" style="width: 46%" />
              <el-skeleton-item variant="text" style="width: 88%" />
              <el-skeleton-item variant="text" style="width: 32%" />
            </div>
          </template>
          <template v-else-if="variant === 'chat'">
            <div class="skeleton-bubble" :class="{ 'is-right': n % 2 === 0 }">
              <el-skeleton-item variant="text" style="width: 100%" />
              <el-skeleton-item variant="text" style="width: 64%" />
            </div>
          </template>
          <template v-else>
            <div class="skeleton-lines">
              <el-skeleton-item variant="h3" style="width: 40%" />
              <el-skeleton-item variant="text" style="width: 94%" />
              <el-skeleton-item variant="text" style="width: 78%" />
            </div>
          </template>
        </div>
      </template>
    </el-skeleton>
  </div>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    variant?: 'product' | 'row' | 'text' | 'chat';
    count?: number;
    grid?: boolean;
  }>(),
  {
    variant: 'row',
    count: 3,
    grid: false
  }
);
</script>

<style scoped lang="scss">
@use '@/styles/variables' as *;

.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 4px 0;
}

.skeleton-list--grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.skeleton-card {
  display: flex;
  gap: 12px;
  padding: 12px;
  border-radius: 12px;
  background: #ffffff;
}

.skeleton-list--product .skeleton-card {
  flex-direction: column;
  gap: 8px;
  padding: 10px;
}

.skeleton-thumb-product {
  width: 100%;
  aspect-ratio: 1 / 1;
  border-radius: 10px;
}

.skeleton-thumb-row {
  width: 56px;
  height: 56px;
  border-radius: 10px;
  flex-shrink: 0;
}

.skeleton-lines {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
  min-width: 0;
}

.skeleton-list--chat {
  padding: 12px;
}

.skeleton-list--chat .skeleton-card {
  padding: 0;
  background: transparent;
}

.skeleton-bubble {
  width: 74%;
  max-width: 420px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border-radius: 14px;
  background: #ffffff;

  &.is-right {
    align-self: flex-end;
    background: #f4f4f5;
  }
}
</style>
