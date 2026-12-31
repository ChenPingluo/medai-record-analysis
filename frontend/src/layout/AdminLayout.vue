<template>
  <div class="app-shell admin-shell">
    <!-- 顶部无侧栏悬浮胶囊导览（与临床端统一设计语言，轻徽标区分管理端） -->
    <header class="top-header no-print">
      <div class="header-left" @click="router.push('/admin/dashboard')">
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
          <circle cx="30" cy="30" r="5.3" fill="#0f2c33" />
          <path d="M27.7 30.1l1.6 1.6 3.2-3.4" stroke="#fff" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        <span class="brand-name">Med<span>QC</span></span>
        <span class="console-title">管理端</span>
      </div>

      <nav class="pill-nav" aria-label="管理导航">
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
        <button type="button" class="switch-btn no-print" @click="router.push('/workbench')">
          临床端
        </button>
        <TopUserMenu accent-color="#0f2c33" />
      </div>
    </header>

    <main class="main-content">
      <router-view />
    </main>

    <footer class="site-footer no-print">
      AI 分析结果仅供临床辅助参考，不能替代执业医师最终诊断
    </footer>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import TopUserMenu from '../components/TopUserMenu.vue'

const route = useRoute()
const router = useRouter()

const navItems = [
  { path: '/admin/dashboard', label: '总控台' },
  { path: '/admin/users', label: '用户管理' },
  { path: '/admin/prompts', label: 'Prompt 模板' },
  { path: '/admin/recycle-bin', label: '回收站' },
  { path: '/admin/logs', label: '日志审计' }
]

const activeMenu = computed(() => {
  if (route.path === '/admin') {
    return '/admin/dashboard'
  }
  return route.path
})
</script>

<style scoped>
.app-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--canvas-bg, #f5f8f7);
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

.console-title {
  font-size: var(--font-xs);
  font-weight: 500;
  color: #5b6f75;
  letter-spacing: 0.03em;
}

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
  padding: 0 15px;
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
  color: var(--text-main, #10242d);
  font-weight: 600;
  transform: translateY(-0.5px);
  box-shadow:
    0 5px 14px -5px rgba(13, 68, 68, 0.26),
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

.site-footer {
  text-align: center;
  padding: 12px 24px 20px;
  font-size: var(--font-xs);
  color: #93a6ab;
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
  .main-content {
    padding-block: 12px 20px;
  }
}
</style>
