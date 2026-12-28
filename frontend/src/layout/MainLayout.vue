<template>
  <el-container class="layout-container" style="height: 100vh">
    <!-- 左侧深海蓝临床导航菜单（220px，可折叠） -->
    <el-aside :width="isCollapse ? '64px' : '220px'" class="layout-aside sidebar">
      <div class="logo-area" @click="router.push('/workbench')">
        <el-icon :size="24" color="#ffffff"><FirstAidKit /></el-icon>
        <span v-show="!isCollapse" class="logo-text">智能病历质控系统</span>
      </div>

      <el-menu
        :default-active="activeMenu"
        :collapse="isCollapse"
        :collapse-transition="false"
        router
        background-color="#0f1f38"
        text-color="rgba(255, 255, 255, 0.78)"
        active-text-color="#ffffff"
        class="sidebar-menu"
      >
        <el-menu-item index="/workbench">
          <el-icon><Odometer /></el-icon>
          <template #title>工作台</template>
        </el-menu-item>
        <el-menu-item index="/patients">
          <el-icon><UserFilled /></el-icon>
          <template #title>患者管理</template>
        </el-menu-item>
        <el-menu-item index="/records">
          <el-icon><Document /></el-icon>
          <template #title>病历管理</template>
        </el-menu-item>
        <el-menu-item index="/reports">
          <el-icon><Files /></el-icon>
          <template #title>历史报告</template>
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
          <span class="current-page-title">{{ route.meta.title || '工作台' }}</span>
        </div>

        <div class="header-right">
          <!-- 管理员专属：一键切入管理后台 -->
          <el-button
            v-if="authStore.isAdmin"
            size="small"
            plain
            class="admin-entry-btn no-print"
            @click="router.push('/admin/dashboard')"
          >
            <el-icon><Setting /></el-icon>
            <span>进入管理后台</span>
          </el-button>

          <TopUserMenu />
        </div>
      </el-header>

      <!-- 主内容区（浅灰画布背景 #f4f6f9） -->
      <el-main class="main-content" style="background-color: #f4f6f9; padding: 16px 20px">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import TopUserMenu from '../components/TopUserMenu.vue'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const isCollapse = ref(false)
const activeMenu = computed(() => {
  if (route.path.startsWith('/records')) {
    return '/records'
  }
  return route.path
})
</script>

<style scoped>
.layout-aside {
  background-color: #0f1f38;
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
  color: #ffffff;
  cursor: pointer;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
  flex-shrink: 0;
}

.logo-text {
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.5px;
  white-space: nowrap;
}

.sidebar-menu {
  border-right: none;
  flex: 1;
}

.sidebar-menu :deep(.el-menu-item.is-active) {
  background-color: #1677ff !important;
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

.admin-entry-btn {
  color: var(--admin-accent, #4f46e5);
  border-color: #c7d2fe;
  background-color: var(--admin-accent-light, #eef2ff);
}

.admin-entry-btn:hover,
.admin-entry-btn:focus {
  color: #ffffff;
  border-color: var(--admin-accent-hover, #6366f1);
  background-color: var(--admin-accent-hover, #6366f1);
}
</style>
