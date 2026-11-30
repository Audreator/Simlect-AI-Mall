<template>
  <div
    class="skeleton-list"
    :class="[`skeleton-list--${variant}`, { 'skeleton-list--grid': grid }]"
    :style="grid && columns ? { gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` } : undefined"
  >
    <el-skeleton animated>
      <template #template>
        <div
          v-for="n in count"
          :key="n"
          class="skeleton-card"
          :class="{ 'is-chat-right': variant === 'chat' && n % 2 === 0 }"
        >
          <template v-if="variant === 'product'">
            <el-skeleton-item variant="image" class="sk-product-cover" />
            <div class="sk-lines">
              <div class="sk-name">
                <el-skeleton-item variant="text" class="sk-line" style="width: 94%" />
                <el-skeleton-item variant="text" class="sk-line" style="width: 62%" />
              </div>
              <div class="sk-price-row">
                <el-skeleton-item variant="text" class="sk-price" style="width: 46%" />
              </div>
              <el-skeleton-item variant="text" class="sk-sale" style="width: 28%" />
            </div>
          </template>

          <template v-else-if="variant === 'order'">
            <div class="sk-row sk-between">
              <el-skeleton-item variant="text" style="width: 54%" />
              <el-skeleton-item variant="text" style="width: 16%" />
            </div>
            <div v-for="i in 2" :key="i" class="sk-goods-row">
              <el-skeleton-item variant="image" class="sk-goods-thumb" />
              <div class="sk-lines">
                <el-skeleton-item variant="text" style="width: 92%" />
                <el-skeleton-item variant="text" style="width: 58%" />
                <el-skeleton-item variant="text" style="width: 34%" />
              </div>
              <el-skeleton-item variant="text" style="width: 48px" />
            </div>
            <div class="sk-row sk-between">
              <el-skeleton-item variant="text" style="width: 36%" />
              <el-skeleton-item variant="button" class="sk-btn" style="width: 72px" />
            </div>
          </template>

          <template v-else-if="variant === 'coupon'">
            <div class="sk-coupon-left">
              <el-skeleton-item variant="text" class="sk-coupon-price" style="width: 62%" />
              <el-skeleton-item variant="text" style="width: 72%" />
            </div>
            <div class="sk-coupon-body">
              <div class="sk-row sk-between">
                <el-skeleton-item variant="text" style="width: 58%" />
                <el-skeleton-item variant="text" style="width: 20%" />
              </div>
              <div v-for="i in 2" :key="i" class="sk-row sk-between">
                <el-skeleton-item variant="text" style="width: 18%" />
                <el-skeleton-item variant="text" style="width: 46%" />
              </div>
              <div class="sk-row sk-between">
                <el-skeleton-item variant="text" class="sk-progress" style="width: 52%" />
                <el-skeleton-item variant="button" class="sk-coupon-btn" style="width: 64px" />
              </div>
            </div>
          </template>

          <template v-else-if="variant === 'notification'">
            <el-skeleton-item variant="circle" class="sk-avatar" />
            <div class="sk-lines">
              <div class="sk-row sk-between">
                <el-skeleton-item variant="text" style="width: 52%" />
                <el-skeleton-item variant="text" style="width: 20%" />
              </div>
              <el-skeleton-item variant="text" style="width: 94%" />
              <el-skeleton-item variant="text" style="width: 58%" />
            </div>
          </template>

          <template v-else-if="variant === 'pay'">
            <div v-for="i in 4" :key="i" class="sk-row sk-between">
              <el-skeleton-item variant="text" style="width: 22%" />
              <el-skeleton-item variant="text" style="width: 56%" />
            </div>
          </template>

          <template v-else-if="variant === 'comment'">
            <div class="sk-row">
              <el-skeleton-item variant="circle" class="sk-avatar" />
              <div class="sk-lines">
                <el-skeleton-item variant="text" style="width: 38%" />
                <el-skeleton-item variant="text" style="width: 54%" />
              </div>
            </div>
            <el-skeleton-item variant="text" style="width: 96%" />
            <el-skeleton-item variant="text" style="width: 72%" />
            <div class="sk-img-row">
              <el-skeleton-item v-for="i in 3" :key="i" variant="image" class="sk-square" />
            </div>
          </template>

          <template v-else-if="variant === 'checkout'">
            <div class="sk-block">
              <el-skeleton-item variant="text" style="width: 38%" />
              <el-skeleton-item variant="text" style="width: 76%" />
            </div>
            <div v-for="i in 2" :key="i" class="sk-goods-row">
              <el-skeleton-item variant="image" class="sk-goods-thumb" />
              <div class="sk-lines">
                <el-skeleton-item variant="text" style="width: 90%" />
                <el-skeleton-item variant="text" style="width: 52%" />
              </div>
              <el-skeleton-item variant="text" style="width: 48px" />
            </div>
            <div v-for="i in 3" :key="i" class="sk-row sk-between">
              <el-skeleton-item variant="text" style="width: 32%" />
              <el-skeleton-item variant="text" style="width: 24%" />
            </div>
            <el-skeleton-item variant="button" class="sk-submit" style="width: 100%" />
          </template>

          <template v-else-if="variant === 'cart'">
            <div v-for="i in 3" :key="i" class="sk-goods-row">
              <el-skeleton-item variant="circle" class="sk-check" />
              <el-skeleton-item variant="image" class="sk-goods-thumb" />
              <div class="sk-lines">
                <el-skeleton-item variant="text" style="width: 92%" />
                <el-skeleton-item variant="text" style="width: 54%" />
                <el-skeleton-item variant="text" style="width: 36%" />
              </div>
            </div>
          </template>

          <template v-else-if="variant === 'detail'">
            <el-skeleton-item variant="image" class="sk-detail-cover" />
            <el-skeleton-item variant="text" style="width: 92%" />
            <el-skeleton-item variant="text" style="width: 64%" />
            <el-skeleton-item variant="text" class="sk-price" style="width: 38%" />
            <div class="sk-row">
              <el-skeleton-item variant="button" class="sk-btn" style="width: 46%" />
              <el-skeleton-item variant="button" class="sk-btn" style="width: 46%" />
            </div>
          </template>

          <template v-else-if="variant === 'category'">
            <el-skeleton-item variant="image" class="sk-cate-icon" />
            <div class="sk-lines">
              <el-skeleton-item variant="text" style="width: 64%" />
              <el-skeleton-item variant="text" style="width: 40%" />
            </div>
          </template>

          <template v-else-if="variant === 'chat'">
            <el-skeleton-item variant="circle" class="sk-avatar" />
            <div class="sk-bubble">
              <el-skeleton-item variant="text" style="width: 100%" />
              <el-skeleton-item variant="text" style="width: 64%" />
            </div>
          </template>

          <template v-else-if="variant === 'row'">
            <el-skeleton-item variant="image" class="sk-row-thumb" />
            <div class="sk-lines">
              <el-skeleton-item variant="h3" style="width: 46%" />
              <el-skeleton-item variant="text" style="width: 88%" />
              <el-skeleton-item variant="text" style="width: 32%" />
            </div>
          </template>

          <template v-else>
            <div class="sk-lines">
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
    variant?:
      | 'product'
      | 'row'
      | 'text'
      | 'chat'
      | 'order'
      | 'coupon'
      | 'notification'
      | 'pay'
      | 'comment'
      | 'checkout'
      | 'cart'
      | 'detail'
      | 'category';
    count?: number;
    grid?: boolean;
    columns?: number;
  }>(),
  {
    variant: 'row',
    count: 3,
    grid: false,
    columns: 2
  }
);
</script>

<style scoped lang="scss">
@use '@/styles/variables' as *;

.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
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
  border-radius: 16px;
  background: #ffffff;
}

.sk-lines {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
  min-width: 0;
}

.sk-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.sk-between {
  justify-content: space-between;
}

.sk-avatar {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  flex-shrink: 0;
}

.sk-btn {
  height: 32px;
  border-radius: 16px;
}

.sk-goods-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.sk-goods-thumb,
.sk-row-thumb {
  width: 64px;
  height: 64px;
  border-radius: 10px;
  flex-shrink: 0;
}

.sk-row-thumb {
  width: 56px;
  height: 56px;
}

.skeleton-list--product .skeleton-card {
  flex-direction: column;
  gap: 0;
  padding: 0;
  overflow: hidden;
  border-radius: $radius-card;
}

.sk-product-cover {
  display: block;
  width: 100%;
  height: auto;
  aspect-ratio: 1;
}

.skeleton-list--product .sk-lines {
  gap: 0;
  padding: 8px 10px 10px;
}

.sk-name {
  display: flex;
  flex-direction: column;
  gap: 4px;
  height: 34px;
  margin-bottom: 6px;
}

.sk-line {
  height: 15px;
}

.sk-price-row {
  display: flex;
  align-items: center;
  height: 20px;
  margin-bottom: 2px;
}

.sk-price {
  height: 16px;
}

.sk-sale {
  height: 14px;
}

.skeleton-list--order .skeleton-card,
.skeleton-list--comment .skeleton-card,
.skeleton-list--checkout .skeleton-card,
.skeleton-list--cart .skeleton-card,
.skeleton-list--detail .skeleton-card {
  flex-direction: column;
  align-items: stretch;
  gap: 10px;
}

.skeleton-list--order .skeleton-card {
  gap: 12px;
}

.skeleton-list--coupon {
  gap: 12px;
}

.skeleton-list--coupon .skeleton-card {
  align-items: stretch;
  gap: 0;
  min-height: 149px;
  padding: 0;
  border-radius: 12px;
  overflow: hidden;
}

.sk-coupon-left {
  width: 108px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 14px 8px;
  background: $color-bg-subtle;
}

.sk-coupon-price {
  height: 32px;
}

.sk-coupon-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 10px;
  padding: 14px 16px;
}

.sk-progress {
  height: 8px;
  border-radius: 4px;
}

.sk-coupon-btn {
  align-self: center;
  height: 32px;
  border-radius: 16px;
  flex-shrink: 0;
}

.skeleton-list--notification .skeleton-card {
  align-items: flex-start;
}

.skeleton-list--pay .skeleton-card {
  flex-direction: column;
  gap: 12px;
}

.skeleton-list--comment .sk-img-row {
  display: flex;
  gap: 8px;
  width: 100%;
}

.sk-square {
  width: 64px;
  height: 64px;
  border-radius: 8px;
}

.sk-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border-radius: 10px;
  background: $color-bg-subtle;
}

.sk-submit {
  height: 40px;
  border-radius: 20px;
}

.sk-check {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
}

.sk-detail-cover {
  width: 100%;
  height: auto;
  aspect-ratio: 1;
  border-radius: 12px;
}

.sk-cate-icon {
  width: 48px;
  height: 48px;
  border-radius: 10px;
  flex-shrink: 0;
}

.skeleton-list--category .skeleton-card {
  align-items: center;
  padding: 10px 12px;
  border-radius: 12px;
}

.skeleton-list--chat {
  gap: 12px;
}

.skeleton-list--chat .skeleton-card {
  padding: 0;
  background: transparent;
  align-items: flex-start;
}

.skeleton-list--chat .sk-avatar {
  margin-top: 4px;
}

.sk-bubble {
  width: 74%;
  max-width: 420px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border-radius: 14px;
  background: #ffffff;
}

.skeleton-list--chat .skeleton-card.is-chat-right {
  flex-direction: row-reverse;
}

.skeleton-list--chat .skeleton-card.is-chat-right .sk-bubble {
  background: #f4f4f5;
}
</style>
