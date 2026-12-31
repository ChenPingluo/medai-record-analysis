<template>
  <div class="app-shell" :class="{ 'is-split-shell': isSplitPage }">
    <!-- 顶部无侧栏悬浮胶囊导览（方案 B） -->
    <header class="top-header no-print">
      <div class="header-left" @click="router.push('/workbench')">
        <svg class="brand-mark" viewBox="0 0 40 40" fill="none" aria-hidden="true">
          <rect x="4" y="4" width="22" height="28" rx="4" fill="#d9efec" stroke="rgba(13,130,122,0.3)" stroke-width="1" />
          <path
            d="M12 8h13l6 6v17a4 4 0 0 1-4 4H12a4 4 0 0 1-4-4V12a4 4 0 0 1 4-4Z"
            fill="#ffffff"
            stroke="rgba(13,118,112,0.28)"
            stroke-width="1"
          />
          <path d="M25 8v4a2 2 0 0 0 2 2h4l-6-6Z" fill="#cce1de" />
          <path d="M14.5 13h2v2.2h2.2v2h-2.2v2.2h-2v-2.2h-2.2v-2h2.2V13Z" fill="#0d827a" />
          <rect x="12" y="23" width="12" height="2.2" rx="1.1" fill="#c7d8db" />
          <rect x="12" y="27.5" width="8.5" height="2.2" rx="1.1" fill="#2cc2b5" />
          <circle cx="30" cy="30" r="6.5" fill="#f5f8f7" />
          <circle cx="30" cy="30" r="5.3" fill="#0e867e" />
          <path d="M27.7 30.1l1.6 1.6 3.2-3.4" stroke="#fff" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        <span class="brand-name">Med<span>QC</span></span>
      </div>

      <nav class="pill-nav" aria-label="主导航">
        <router-link
          v-for="item in navItems"
          :key="item.path"
          :to="item.path"
          class="pill-link"
          :class="{ active: activeMenu === item.path }"
        >
          {{ item.label }}
        </router-link>
      </nav>

      <div class="header-right">
        <button
          v-if="authStore.isAdmin"
          type="button"
          class="switch-btn no-print"
          @click="router.push('/admin/dashboard')"
        >
          管理后台
        </button>
        <TopUserMenu accent-color="#0f2c33" />
      </div>
    </header>

    <!-- 全宽主内容区 -->
    <main class="main-content" :class="{ 'is-wide-split': isSplitPage }">
      <!-- 病历和历史报告之间切换时隔离原文、预览、问答与异步请求。 -->
      <router-view :key="route.name === 'RecordAnalysis' ? route.fullPath : undefined" />
    </main>

    <!-- 底部居中极简合规声明 -->
    <footer class="site-footer no-print">
      AI 分析结果仅供临床辅助参考，不能替代执业医师最终诊断
    </footer>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import TopUserMenu from '../components/TopUserMenu.vue'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const navItems = [
  { path: '/workbench', label: '工作台' },
  { path: '/patients', label: '患者管理' },
  { path: '/records', label: '病历管理' },
  { path: '/reports', label: '历史报告' }
]

const activeMenu = computed(() => {
  if (route.path.startsWith('/records')) {
    return '/records'
  }
  if (route.path.startsWith('/reports')) {
    return '/reports'
  }
  return route.path
})

// 双栏页固定视口高度，两侧内容独立滚动
const isSplitPage = computed(
  () => route.name === 'RecordAnalysis' || route.name === 'RecordReview'
)
</script>

<style scoped>
.app-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--canvas-bg, #f5f8f7);
}

/* 分析/复核双栏页在桌面端锁定一屏高度，杜绝外层页面与内栏出现双重滚动条 */
@media (min-width: 993px) {
  .app-shell.is-split-shell {
    height: 100vh;
    overflow: hidden;
  }
}

.top-header {
  height: 68px;
  width: var(--page-width);
  margin-inline: auto;
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  gap: 16px;
  position: sticky;
  top: 0;
  z-index: 30;
  background: rgba(245, 248, 247, 0.84);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
}

.header-left {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  justify-self: start;
  user-select: none;
}

.brand-mark {
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  filter: drop-shadow(0 3px 6px rgba(13, 84, 82, 0.14));
}

.brand-name {
  font-size: var(--font-md);
  font-weight: 700;
  letter-spacing: 0.03em;
  color: var(--text-main, #10242d);
  white-space: nowrap;
}

.brand-name span {
  color: var(--primary-color, #0d827a);
}

/* 居中悬浮胶囊槽（选中项浮起弹出） */
.pill-nav {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px;
  border-radius: 999px;
  background: #ededed;
}

.pill-link {
  height: 32px;
  padding: 0 16px;
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  font-size: var(--font-base);
  font-weight: 450;
  color: #51686f;
  text-decoration: none;
  white-space: nowrap;
  transition:
    transform 0.22s cubic-bezier(0.22, 1, 0.36, 1),
    background-color 0.2s ease,
    box-shadow 0.22s cubic-bezier(0.22, 1, 0.36, 1),
    color 0.18s ease;
}

.pill-link:hover:not(.active) {
  color: var(--text-main, #10242d);
}

.pill-link.active {
  background: #ffffff;
  color: #0b6d67;
  font-weight: 600;
  transform: translateY(-0.5px);
  box-shadow:
    0 5px 14px -5px rgba(13, 68, 68, 0.28),
    0 1px 3px rgba(13, 44, 51, 0.1),
    inset 0 1px 0 rgba(255, 255, 255, 0.9);
}

.header-right {
  justify-self: end;
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.switch-btn {
  height: 30px;
  padding: 0 6px;
  border-radius: 6px;
  border: none;
  background: transparent;
  color: var(--text-secondary, #4d656d);
  font-size: var(--font-xs);
  font-weight: 500;
  cursor: pointer;
  font-family: inherit;
  white-space: nowrap;
  transition: all 0.16s ease;
}

.switch-btn:hover {
  color: #0b6d67;
  background: #f1f8f7;
}

.main-content {
  flex: 1;
  width: var(--page-width);
  margin-inline: auto;
  padding-block: 12px 24px;
}

.main-content.is-wide-split {
  /* 双栏阅读区共用排版尺度，正文按约 48 个中文字符限宽。 */
  --reading-size: clamp(15px, calc(12px + 0.22vw), 16px);
  --reading-color: #303438;
  --reading-width: 48em;
  --reading-gap: clamp(20px, 1.3vw, 26px);
  --panel-inset: clamp(22px, calc(2.5vw - 10px), 40px);
  --text-main: #202629;
  --text-secondary: #515c60;
  --text-muted: #68767a;
  padding-bottom: 12px;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.site-footer {
  flex-shrink: 0;
  text-align: center;
  padding: 10px 24px 14px;
  font-size: var(--font-xs);
  color: #7c9096;
}

@media (max-width: 980px) {
  .top-header {
    height: auto;
    padding-block: 12px;
    grid-template-columns: 1fr auto;
    grid-template-rows: auto auto;
    row-gap: 10px;
  }
  .pill-nav {
    grid-column: 1 / -1;
    grid-row: 2;
    justify-self: center;
    overflow-x: auto;
    max-width: 100%;
  }
  .pill-link {
    padding: 0 12px;
    font-size: var(--font-sm);
  }
  .main-content,
  .main-content.is-wide-split {
    padding-block: 12px 20px;
  }
}
</style>
