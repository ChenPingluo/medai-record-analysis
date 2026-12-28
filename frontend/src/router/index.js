import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'

/**
 * 双布局路由定义（严格对齐 docs/16 §2.2）：
 * - /login 独立全屏页；
 * - 临床业务页面挂载在 MainLayout 下；
 * - 管理端页面独立挂载在 AdminLayout 下（父级 meta.requireAdmin = true）。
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
      }
    ]
  },
  {
    path: '/admin',
    component: () => import('../layout/AdminLayout.vue'),
    redirect: '/admin/dashboard',
    meta: { requireAdmin: true },
    children: [
      {
        path: 'dashboard',
        name: 'AdminDashboard',
        component: () => import('../views/AdminDashboard.vue'),
        meta: { title: '管理总控台' }
      },
      {
        path: 'users',
        name: 'UserManage',
        component: () => import('../views/UserManage.vue'),
        meta: { title: '用户管理' }
      },
      {
        path: 'prompts',
        name: 'PromptManage',
        component: () => import('../views/PromptManage.vue'),
        meta: { title: 'Prompt 模板' }
      },
      {
        path: 'recycle-bin',
        name: 'AdminRecycleBin',
        component: () => import('../views/AdminRecycleBin.vue'),
        meta: { title: '数据回收站' }
      },
      {
        path: 'logs',
        name: 'LogManage',
        component: () => import('../views/LogManage.vue'),
        meta: { title: '日志审计' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    meta: { notFound: true },
    redirect: '/'
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

/** 获取指定角色的默认落地路径 */
function getDefaultHome(isAdmin) {
  return isAdmin ? '/admin/dashboard' : '/workbench'
}

/**
 * 校验并规范化登录后的站内回跳地址：
 * - 仅允许以单个 / 开头且非 //、不含协议/反斜杠/控制字符的同源站内路径；
 * - 拒绝通配符 404 路由、/、/login 以及超出当前角色权限的 /admin/** 路由；
 * - 不合法时统一回退到当前角色默认首页。
 *
 * @param {string} redirectPath 待校验回跳路径
 * @param {boolean} isAdmin 当前用户是否为管理员
 * @returns {string} 安全的目标路径
 */
export function resolveSafeRedirect(redirectPath, isAdmin) {
  const fallback = getDefaultHome(isAdmin)
  if (!redirectPath || typeof redirectPath !== 'string') {
    return fallback
  }
  const candidate = redirectPath.trim()
  if (
    !candidate.startsWith('/') ||
    candidate.startsWith('//') ||
    candidate.includes('\\') ||
    /[\r\n\t]/.test(candidate) ||
    /^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(candidate)
  ) {
    return fallback
  }

  let parsed
  try {
    parsed = new URL(candidate, window.location.origin)
  } catch (e) {
    return fallback
  }
  if (parsed.origin !== window.location.origin) {
    return fallback
  }

  const normalized = `${parsed.pathname}${parsed.search}${parsed.hash}`
  const resolved = router.resolve(normalized)
  if (
    !resolved.matched.length ||
    resolved.matched.some((record) => record.meta?.notFound) ||
    resolved.path === '/' ||
    resolved.path === '/login'
  ) {
    return fallback
  }

  if (resolved.matched.some((record) => record.meta?.requireAdmin) && !isAdmin) {
    return fallback
  }

  return resolved.fullPath
}

/** 全局前置守卫：根路径分流、登录态校验、回跳保留与管理员越权拦截 */
router.beforeEach((to) => {
  const authStore = useAuthStore()
  if (to.meta.title) {
    document.title = `${to.meta.title} - 智能病历分析与质控系统`
  }

  // 根路径统一按登录态与角色分流（未登录访问 / 不附带 redirect=/workbench）
  if (to.path === '/') {
    if (!authStore.token) {
      return { path: '/login' }
    }
    return { path: getDefaultHome(authStore.isAdmin) }
  }

  // 公开页面（登录页）：已登录则按角色进入默认首页
  if (to.meta.public) {
    if (to.path === '/login' && authStore.token) {
      return { path: getDefaultHome(authStore.isAdmin) }
    }
    return true
  }

  // 非公开页面：无 token 跳转登录页并保留深链接回跳地址
  if (!authStore.token) {
    return {
      path: '/login',
      query: { redirect: to.fullPath }
    }
  }

  // 管理员专属路由校验（通过 matched 覆盖 /admin 父路由及其所有子路由）
  if (to.matched.some((record) => record.meta?.requireAdmin) && !authStore.isAdmin) {
    ElMessage.warning('无权限访问该页面')
    return { path: '/workbench' }
  }

  return true
})

export default router
