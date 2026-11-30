<!-- [zh] SFC 区块开始（单文件组件 template/script/style 三段） -->
<template>
  <!-- [zh] 开始标签 `<LiquidGlassSurface>` -->
  <LiquidGlassSurface tag="header" intensity="medium" class="home-search-header ignore">
    <!-- [zh] 开始标签 `<div>` -->
    <div class="home-search-header__row">
      <!-- [zh] 开始标签 `<div>` -->
      <div class="search-bar">
        <el-select
          v-model="searchCategoryId"
          placeholder="全部分类"
          class="search-category"
          popper-class="search-category-popper"
          :teleported="true"
        >
          <el-option label="全部分类" value="" />
          <el-option
            v-for="c in categoryList"
            :key="c.categoryId"
            :label="c.categoryName"
            :value="c.categoryId"
          />
        </el-select>
        <span class="search-divider" />
        <button type="button" class="search-field" @click="goSearchPortal">
          <!-- [zh] 开始标签 `<el-icon>` -->
          <el-icon class="search-icon" :size="19"><Search /></el-icon>
          <!-- [zh] 开始标签 `<span>` -->
          <span class="placeholder">{{ placeholder }}</span>
        <!-- [zh] 闭合标签 `</button>` -->
        </button>
      <!-- [zh] 闭合标签 `</div>` -->
      </div>
      <!-- [zh] 开始标签 `<div>` -->
      <div class="home-search-header__actions">
        <!-- [zh] 开始标签 `<button>` -->
        <button
          v-if="authStore.isLoggedIn"
          type="button"
          class="icon-btn"
          aria-label="消息"
          @click="goNotifications"
        >
          <!-- [zh] 开始标签 `<el-badge>` -->
          <el-badge :value="unreadCount" :hidden="!unreadCount" :max="99">
            <!-- [zh] 开始标签 `<el-icon>` -->
            <el-icon :size="20"><Bell /></el-icon>
          <!-- [zh] 闭合标签 `</el-badge>` -->
          </el-badge>
        <!-- [zh] 闭合标签 `</button>` -->
        </button>
        <!-- [zh] 开始标签 `<button>` -->
        <button type="button" class="icon-btn" aria-label="智能客服" @click="goAgent">
          <!-- [zh] 开始标签 `<el-icon>` -->
          <el-icon :size="20"><ChatDotRound /></el-icon>
        <!-- [zh] 闭合标签 `</button>` -->
        </button>
      <!-- [zh] 闭合标签 `</div>` -->
      </div>
    <!-- [zh] 闭合标签 `</div>` -->
    </div>
    <!-- [zh] 开始标签 `<CategoryNavCard>` -->
    <CategoryNavCard />
  <!-- [zh] 闭合标签 `</LiquidGlassSurface>` -->
  </LiquidGlassSurface>
</template>

<script setup lang="ts">
import LiquidGlassSurface from '@/components/common/LiquidGlassSurface.vue';
import CategoryNavCard from '@/components/business/CategoryNavCard.vue';
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Bell, ChatDotRound, Search } from '@element-plus/icons-vue';
import { useOpenAgent } from '@/composables/useOpenAgent';
import { useUnreadCount } from '@/composables/useUnreadCount';
import { useAuthStore } from '@/stores/auth';
import { useSearchStore } from '@/stores/search';
import { productApi } from '@/api/modules';
import { flattenCategoryOptions, normalizeCategoryTree } from '@/utils/category';

withDefaults(
  defineProps<{
    placeholder?: string;
  }>(),
  { placeholder: '搜索商品/品牌' }
);

const router = useRouter();
const { openAgent } = useOpenAgent();
const authStore = useAuthStore();
const searchStore = useSearchStore();
const { unreadCount } = useUnreadCount();
const searchCategoryId = ref('');
const categoryList = ref<any[]>([]);

const goSearchPortal = () => {
  searchStore.setSearch({ keyWords: '', categoryId: searchCategoryId.value || '' });
  router.push('/search-portal');
};
const goNotifications = () => router.push('/notifications');
const goAgent = () => openAgent();

onMounted(async () => {
  try {
    const cats = await productApi.loadCategory();
    categoryList.value = flattenCategoryOptions(normalizeCategoryTree(cats || []), 'child');
  } catch {
    categoryList.value = [];
  }
});
</script>

/* [zh] 样式声明 */
<style scoped lang="scss">
/* [zh] 样式规则 `@use '@/styles/variables' as *;` */
@use '@/styles/variables' as *;

/* [zh] 样式规则 `.home-search-header {` */
.home-search-header {
  /* [zh] 样式规则 `flex-shrink: 0;` */
  flex-shrink: 0;
  /* [zh] 样式规则 `z-index: 1001;` */
  z-index: 1001;
  /* [zh] 样式规则 `position: fixed;` */
  position: fixed;
  /* [zh] 样式规则 `top: 0;` */
  top: 0;
  /* [zh] 样式规则 `left: 0;` */
  left: 0;
  /* [zh] 样式规则 `right: 0;` */
  right: 0;
  /* [zh] 样式规则 `background: #fff;` */
  background: #fff;
  /* [zh] 样式规则 `padding: 0;` */
  padding: 0;
  /* [zh] 样式规则 `padding-top: env(safe-area-inset-top, 0)` */
  padding-top: env(safe-area-inset-top, 0);
  /* [zh] 样式规则 `padding-bottom: 6px;` */
  padding-bottom: 6px;
  /* [zh] 样式规则 `min-height: calc($home-search-bar-height` */
  min-height: calc($home-search-bar-height + env(safe-area-inset-top, 0));
  /* [zh] 样式规则 `border-radius: 0;` */
  border-radius: 0;
  /* [zh] 样式规则 `border-bottom: 1px solid var(--glass-bor` */
  border-bottom: 1px solid var(--glass-border-soft);
  /* [zh] 样式规则 `box-shadow: var(--glass-shadow-sm);` */
  box-shadow: var(--glass-shadow-sm);

  /* [zh] 样式规则 `:deep(.liquid-glass-surface__content) {` */
  :deep(.liquid-glass-surface__content) {
    /* [zh] 样式规则 `width: 100%;` */
    width: 100%;
  /* [zh] 样式规则 `}` */
  }
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.home-search-header__row {` */
.home-search-header__row {
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `align-items: center;` */
  align-items: center;
  /* [zh] 样式规则 `gap: 10px;` */
  gap: 10px;
  /* [zh] 样式规则 `min-height: 42px;` */
  min-height: 42px;
  /* [zh] 样式规则 `margin-top: 10px;` */
  margin-top: 10px;
  /* [zh] 样式规则 `padding: 0 $app-page-gutter;` */
  padding: 0 $app-page-gutter;
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.search-bar {` */
.search-bar {
  /* [zh] 样式规则 `flex: 1;` */
  flex: 1;
  /* [zh] 样式规则 `min-width: 0;` */
  min-width: 0;
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `align-items: center;` */
  align-items: center;
  /* [zh] 样式规则 `height: 42px;` */
  height: 42px;
  /* [zh] 样式规则 `border: 1px solid rgba(120, 120, 128, 0.` */
  border: 1px solid rgba(120, 120, 128, 0.12);
  /* [zh] 样式规则 `border-radius: 14px;` */
  border-radius: 14px;
  /* [zh] 样式规则 `background: rgba(255, 255, 255, 0.55);` */
  background: rgba(255, 255, 255, 0.55);
  /* [zh] 样式规则 `overflow: hidden;` */
  overflow: hidden;
  /* [zh] 样式规则 `transition: background 0.2s ease, border` */
  transition: background 0.2s ease, border-color 0.2s ease;

  /* [zh] 样式规则 `&:active {` */
  &:active {
    /* [zh] 样式规则 `background: rgba(255, 255, 255, 0.72);` */
    background: rgba(255, 255, 255, 0.72);
    /* [zh] 样式规则 `border-color: rgba(120, 120, 128, 0.18);` */
    border-color: rgba(120, 120, 128, 0.18);
  /* [zh] 样式规则 `}` */
  }
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.search-category {` */
.search-category {
  /* [zh] 样式规则 `width: 96px;` */
  width: 96px;
  /* [zh] 样式规则 `flex-shrink: 0;` */
  flex-shrink: 0;

  /* [zh] 样式规则 `:deep(.el-select__wrapper) {` */
  :deep(.el-select__wrapper) {
    /* [zh] 样式规则 `height: 40px;` */
    height: 40px;
    /* [zh] 样式规则 `min-height: 40px;` */
    min-height: 40px;
    /* [zh] 样式规则 `padding: 0 6px 0 10px;` */
    padding: 0 6px 0 10px;
    /* [zh] 样式规则 `border-radius: 0;` */
    border-radius: 0;
    /* [zh] 样式规则 `background: transparent;` */
    background: transparent;
    /* [zh] 样式规则 `box-shadow: none !important;` */
    box-shadow: none !important;
  /* [zh] 样式规则 `}` */
  }

  /* [zh] 样式规则 `:deep(.el-select__selected-item),` */
  :deep(.el-select__selected-item),
  /* [zh] 样式规则 `:deep(.el-select__placeholder) {` */
  :deep(.el-select__placeholder) {
    /* [zh] 样式规则 `font-size: 13px;` */
    font-size: 13px;
    /* [zh] 样式规则 `color: $color-text-body;` */
    color: $color-text-body;
  /* [zh] 样式规则 `}` */
  }

  /* [zh] 样式规则 `:deep(.el-select__suffix) {` */
  :deep(.el-select__suffix) {
    /* [zh] 样式规则 `color: $color-text-muted;` */
    color: $color-text-muted;
  /* [zh] 样式规则 `}` */
  }
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.search-divider {` */
.search-divider {
  /* [zh] 样式规则 `width: 1px;` */
  width: 1px;
  /* [zh] 样式规则 `height: 18px;` */
  height: 18px;
  /* [zh] 样式规则 `flex-shrink: 0;` */
  flex-shrink: 0;
  /* [zh] 样式规则 `background: rgba(0, 0, 0, 0.08);` */
  background: rgba(0, 0, 0, 0.08);
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.search-field {` */
.search-field {
  /* [zh] 样式规则 `flex: 1;` */
  flex: 1;
  /* [zh] 样式规则 `min-width: 0;` */
  min-width: 0;
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `align-items: center;` */
  align-items: center;
  /* [zh] 样式规则 `gap: 8px;` */
  gap: 8px;
  /* [zh] 样式规则 `height: 100%;` */
  height: 100%;
  /* [zh] 样式规则 `padding: 0 12px;` */
  padding: 0 12px;
  /* [zh] 样式规则 `border: none;` */
  border: none;
  /* [zh] 样式规则 `background: transparent;` */
  background: transparent;
  /* [zh] 样式规则 `cursor: pointer;` */
  cursor: pointer;
  /* [zh] 样式规则 `text-align: left;` */
  text-align: left;

  /* [zh] 样式规则 `.search-icon {` */
  .search-icon {
    /* [zh] 样式规则 `flex-shrink: 0;` */
    flex-shrink: 0;
    /* [zh] 样式规则 `color: $color-text-muted;` */
    color: $color-text-muted;
  /* [zh] 样式规则 `}` */
  }

  /* [zh] 样式规则 `.placeholder {` */
  .placeholder {
    /* [zh] 样式规则 `flex: 1;` */
    flex: 1;
    /* [zh] 样式规则 `font-size: 14px;` */
    font-size: 14px;
    /* [zh] 样式规则 `color: $color-text-muted;` */
    color: $color-text-muted;
    /* [zh] 样式规则 `overflow: hidden;` */
    overflow: hidden;
    /* [zh] 样式规则 `text-overflow: ellipsis;` */
    text-overflow: ellipsis;
    /* [zh] 样式规则 `white-space: nowrap;` */
    white-space: nowrap;
  /* [zh] 样式规则 `}` */
  }
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.home-search-header__actions {` */
.home-search-header__actions {
  /* [zh] 样式规则 `display: flex;` */
  display: flex;
  /* [zh] 样式规则 `align-items: center;` */
  align-items: center;
  /* [zh] 样式规则 `gap: 4px;` */
  gap: 4px;
  /* [zh] 样式规则 `flex-shrink: 0;` */
  flex-shrink: 0;
/* [zh] 样式规则 `}` */
}

/* [zh] 样式规则 `.icon-btn {` */
.icon-btn {
  /* [zh] 样式规则 `width: 40px;` */
  width: 40px;
  /* [zh] 样式规则 `height: 40px;` */
  height: 40px;
  /* [zh] 样式规则 `padding: 0;` */
  padding: 0;
  /* [zh] 样式规则 `border: none;` */
  border: none;
  /* [zh] 样式规则 `background: rgba(255, 255, 255, 0.38);` */
  background: rgba(255, 255, 255, 0.38);
  /* [zh] 样式规则 `color: $color-text-body;` */
  color: $color-text-body;
  /* [zh] 样式规则 `display: grid;` */
  display: grid;
  /* [zh] 样式规则 `place-items: center;` */
  place-items: center;
  /* [zh] 样式规则 `cursor: pointer;` */
  cursor: pointer;
  /* [zh] 样式规则 `border-radius: 12px;` */
  border-radius: 12px;
  /* [zh] 样式规则 `transition: background 0.2s ease, transf` */
  transition: background 0.2s ease, transform 0.15s ease;

  /* [zh] 样式规则 `&:active {` */
  &:active {
    /* [zh] 样式规则 `background: rgba(255, 255, 255, 0.62);` */
    background: rgba(255, 255, 255, 0.62);
    /* [zh] 样式规则 `transform: scale(0.96);` */
    transform: scale(0.96);
  /* [zh] 样式规则 `}` */
  }
/* [zh] 样式规则 `}` */
}
</style>
