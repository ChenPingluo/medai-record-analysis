import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'

/**
 * 全站 11 条路由定义（严格对齐 docs/06 §2）：
 * /login 独立全屏页，其余 10 个业务页面统一挂载在 MainLayout 下。
 */
const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('../views/Login.vue'),
    meta: { public: true, title: '登录' }
  },
  {
    path: '/',
    component: () => import('../layout/MainLayout.vue'),
    redirect: '/workbench',
    children: [
      {
        path: 'workbench',
        name: 'Workbench',
        component: () => import('../views/Workbench.vue'),
        meta: { title: '工作台' }
      },
      {
        path: 'patients',
        name: 'PatientManage',
        component: () => import('../views/PatientManage.vue'),
        meta: { title: '患者管理' }
      },
      {
        path: 'records',
        name: 'RecordManage',
        component: () => import('../views/RecordManage.vue'),
        meta: { title: '病历管理' }
      },
      {
        path: 'records/edit/:id?',
        name: 'RecordEdit',
        component: () => import('../views/RecordEdit.vue'),
        meta: { title: '病历录入/编辑' }
      },
      {
        path: 'records/:id/analysis',
        name: 'RecordAnalysis',
        component: () => import('../views/RecordAnalysis.vue'),
        meta: { title: '智能分析' }
      },
      {
        path: 'reports/:reportId/review',
        name: 'RecordReview',
        component: () => import('../views/RecordReview.vue'),
        meta: { title: '病历复核' }
      },
      {
        path: 'reports',
        name: 'ReportHistory',
        component: () => import('../views/ReportHistory.vue'),
        meta: { title: '历史报告' }
      },
      {
        path: 'admin/prompts',
        name: 'PromptManage',
        component: () => import('../views/PromptManage.vue'),
        meta: { requireAdmin: true, title: 'Prompt 模板' }
      },
      {
        path: 'admin/users',
        name: 'UserManage',
        component: () => import('../views/UserManage.vue'),
        meta: { requireAdmin: true, title: '用户管理' }
      },
      {
        path: 'admin/logs',
        name: 'LogManage',
        component: () => import('../views/LogManage.vue'),
        meta: { requireAdmin: true, title: '日志管理' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/workbench'
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

/** 全局前置守卫：登录态校验、回跳地址保留、管理员页面权限拦截 */
router.beforeEach((to) => {
  const authStore = useAuthStore()
  if (to.meta.title) {
    document.title = `${to.meta.title} - 智能病历分析与质控系统`
  }

  // 公开页面（登录页）：已登录则直接进入工作台
  if (to.meta.public) {
    if (to.path === '/login' && authStore.token) {
      return { path: '/workbench' }
    }
    return true
  }

  // 非公开页面：无 token 跳转登录页并携带 redirect
  if (!authStore.token) {
    return {
      path: '/login',
      query: { redirect: to.fullPath }
    }
  }

  // 管理员专属页面校验
  if (to.meta.requireAdmin && !authStore.isAdmin) {
    ElMessage.warning('无权限访问该页面')
    return { path: '/workbench' }
  }

  return true
})

export default router
