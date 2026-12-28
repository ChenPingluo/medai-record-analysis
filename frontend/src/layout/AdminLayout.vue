<template>
  <el-container class="layout-container admin-layout" style="height: 100vh">
    <!-- 左侧深靛夜色管理导航栏（220px，可折叠） -->
    <el-aside :width="isCollapse ? '64px' : '220px'" class="layout-aside sidebar admin-sidebar">
      <div class="logo-area" @click="router.push('/admin/dashboard')">
        <span class="logo-icon-box">
          <el-icon :size="20" color="#ffffff"><Platform /></el-icon>
        </span>
        <div v-show="!isCollapse" class="logo-text-group">
          <span class="logo-title">后台管理中心</span>
          <span class="logo-subtitle">ADMIN CONSOLE</span>
        </div>
      </div>

      <el-menu
        :default-active="activeMenu"
        :collapse="isCollapse"
        :collapse-transition="false"
        router
        background-color="#161b2e"
        text-color="rgba(255, 255, 255, 0.78)"
        active-text-color="#ffffff"
        class="sidebar-menu"
      >
        <el-menu-item index="/admin/dashboard">
          <el-icon><DataAnalysis /></el-icon>
          <template #title>管理总控台</template>
        </el-menu-item>
        <el-menu-item index="/admin/users">
          <el-icon><User /></el-icon>
          <template #title>用户管理</template>
        </el-menu-item>
        <el-menu-item index="/admin/prompts">
          <el-icon><MagicStick /></el-icon>
          <template #title>Prompt 模板</template>
        </el-menu-item>
        <el-menu-item index="/admin/recycle-bin">
          <el-icon><Delete /></el-icon>
          <template #title>数据回收站</template>
        </el-menu-item>
        <el-menu-item index="/admin/logs">
          <el-icon><DocumentChecked /></el-icon>
          <template #title>日志审计</template>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container class="layout-body-container">
      <!-- 顶部 56px 白色通栏 -->
      <el-header height="56px" class="layout-header top-header">
        <div class="header-left">
          <el-button text class="collapse-btn" @click="isCollapse = !isCollapse">
            <el-icon :size="20">
              <Expand v-if="isCollapse" />
              <Fold v-else />
            </el-icon>
          </el-button>
          <span class="current-page-title">{{ route.meta.title || '管理总控台' }}</span>
          <el-tag size="small" effect="light" class="console-badge no-print">ADMIN</el-tag>
        </div>

        <div class="header-right">
          <el-button
            size="small"
            plain
            class="switch-clinical-btn no-print"
            @click="router.push('/workbench')"
          >
            <el-icon><Back /></el-icon>
            <span>返回临床工作台</span>
          </el-button>

          <TopUserMenu accent-color="#4f46e5" />
        </div>
      </el-header>

      <!-- 管理端主内容区 -->
      <el-main class="main-content" style="background-color: #f4f6f9; padding: 16px 20px">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import TopUserMenu from '../components/TopUserMenu.vue'

const route = useRoute()
const router = useRouter()

const isCollapse = ref(false)
const activeMenu = computed(() => {
  if (route.path === '/admin') {
    return '/admin/dashboard'
  }
  return route.path
})
</script>

<style scoped>
.admin-sidebar {
  background-color: var(--admin-sidebar-bg, #161b2e);
  transition: width 0.2s ease;
  overflow-x: hidden;
  display: flex;
  flex-direction: column;
}

.logo-area {
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 0 12px;
  color: #ffffff;
  cursor: pointer;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
  flex-shrink: 0;
}

.logo-icon-box {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background-color: var(--admin-accent, #4f46e5);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.logo-text-group {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
  white-space: nowrap;
}

.logo-title {
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.5px;
  color: #ffffff;
}

.logo-subtitle {
  font-size: 10px;
  letter-spacing: 1.2px;
  color: rgba(255, 255, 255, 0.55);
  margin-top: 2px;
}

.sidebar-menu {
  border-right: none;
  flex: 1;
}

.sidebar-menu :deep(.el-menu-item:hover) {
  background-color: rgba(99, 102, 241, 0.16) !important;
}

.sidebar-menu :deep(.el-menu-item.is-active) {
  background-color: var(--admin-sidebar-active-bg, #4f46e5) !important;
}

.layout-header {
  background-color: #ffffff;
  border-bottom: 1px solid #e8ecf2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
}

.header-left,
.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.collapse-btn {
  padding: 4px;
  color: #455366;
}

.current-page-title {
  font-size: 16px;
  font-weight: 600;
  color: #1f2d3d;
}

.console-badge {
  color: var(--admin-accent, #4f46e5);
  background-color: var(--admin-accent-light, #eef2ff);
  border-color: #c7d2fe;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.switch-clinical-btn {
  color: var(--admin-accent, #4f46e5);
  border-color: #c7d2fe;
  background-color: var(--admin-accent-light, #eef2ff);
}

.switch-clinical-btn:hover,
.switch-clinical-btn:focus {
  color: #ffffff;
  border-color: var(--admin-accent-hover, #6366f1);
  background-color: var(--admin-accent-hover, #6366f1);
}
</style>
