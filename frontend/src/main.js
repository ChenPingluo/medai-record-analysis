import { createApp } from 'vue'
import { createPinia } from 'pinia'
import {
  ElAlert, ElAside, ElAvatar, ElButton, ElCheckbox, ElCol, ElCollapse, ElCollapseItem,
  ElContainer, ElDatePicker, ElDescriptions, ElDescriptionsItem, ElDialog, ElDivider, ElDrawer,
  ElDropdown, ElDropdownItem, ElDropdownMenu, ElEmpty, ElForm, ElFormItem, ElHeader, ElIcon,
  ElInput, ElInputNumber, ElLink, ElMain, ElMenu, ElMenuItem, ElOption, ElPagination, ElPopconfirm, ElPopover,
  ElProgress, ElRadio, ElRadioButton, ElRadioGroup, ElResult, ElRow, ElSelect, ElSkeleton,
  ElStatistic, ElSwitch, ElTable, ElTableColumn, ElTabPane, ElTabs, ElTag, ElTimeline,
  ElTimelineItem, ElTooltip, ElUpload, ElLoading
} from 'element-plus'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import 'element-plus/dist/index.css'
import './styles/theme.css'

import App from './App.vue'
import router from './router'

const app = createApp(App)
const pinia = createPinia()

// 必须先注册 Pinia 再注册 Router，保证路由前置守卫中可正常调用 useAuthStore()
app.use(pinia)
app.use(router)
// 仅注册当前界面使用的组件与加载指令。
const components = [
  ElAlert, ElAside, ElAvatar, ElButton, ElCheckbox, ElCol, ElCollapse, ElCollapseItem,
  ElContainer, ElDatePicker, ElDescriptions, ElDescriptionsItem, ElDialog, ElDivider, ElDrawer,
  ElDropdown, ElDropdownItem, ElDropdownMenu, ElEmpty, ElForm, ElFormItem, ElHeader, ElIcon,
  ElInput, ElInputNumber, ElLink, ElMain, ElMenu, ElMenuItem, ElOption, ElPagination, ElPopconfirm, ElPopover,
  ElProgress, ElRadio, ElRadioButton, ElRadioGroup, ElResult, ElRow, ElSelect, ElSkeleton,
  ElStatistic, ElSwitch, ElTable, ElTableColumn, ElTabPane, ElTabs, ElTag, ElTimeline,
  ElTimelineItem, ElTooltip, ElUpload, ElLoading
]
components.forEach(component => app.use(component))

// 全局注册 Element Plus 图标，模板中可直接使用 <el-icon><User /></el-icon>
for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(key, component)
}

// 全局监听滚动活动：仅在滚动过程中显示半透明无箭头滚动条，静止约 900ms 后自动隐藏
const scrollTimers = new WeakMap()
window.addEventListener(
  'scroll',
  (event) => {
    const target = event.target === document ? document.documentElement : event.target
    if (!target || !target.classList) return
    target.classList.add('is-scrolling')
    const prev = scrollTimers.get(target)
    if (prev) clearTimeout(prev)
    scrollTimers.set(
      target,
      setTimeout(() => {
        target.classList.remove('is-scrolling')
        scrollTimers.delete(target)
      }, 900)
    )
  },
  { capture: true, passive: true }
)

app.mount('#app')
