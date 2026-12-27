<template>
  <el-container class="layout-container" style="height: 100vh">
    <!-- 左侧深海蓝导航菜单（220px，可折叠） -->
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

        <!-- 管理员专属菜单 -->
        <template v-if="authStore.isAdmin">
          <el-menu-item index="/admin/prompts">
            <el-icon><MagicStick /></el-icon>
            <template #title>Prompt 模板</template>
          </el-menu-item>
          <el-menu-item index="/admin/users">
            <el-icon><User /></el-icon>
            <template #title>用户管理</template>
          </el-menu-item>
          <el-menu-item index="/admin/logs">
            <el-icon><DocumentChecked /></el-icon>
            <template #title>日志管理</template>
          </el-menu-item>
        </template>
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
          <!-- DeepSeek 运行模式徽标（获取失败静默降级不报错） -->
          <el-tag
            :type="modeState.mockEnabled ? 'warning' : 'success'"
            effect="light"
            round
            size="small"
            class="mode-tag no-print"
          >
            {{ modeState.mockEnabled ? 'Mock 演示' : 'DeepSeek 实时' }}
          </el-tag>

          <el-dropdown trigger="click" @command="handleUserCommand">
            <span class="user-dropdown-trigger">
              <el-avatar :size="28" class="user-avatar">{{ avatarText }}</el-avatar>
              <span class="user-name">{{ displayName }}</span>
              <span v-if="authStore.userInfo?.department" class="user-dept">
                {{ authStore.userInfo.department }}
              </span>
              <el-icon class="el-icon--right"><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <div class="user-meta-block">
                  <div class="user-meta-name">{{ displayName }}</div>
                  <div class="user-meta-dept">
                    {{ authStore.userInfo?.department || '未填写科室' }}
                    <span v-if="authStore.userInfo?.title"> · {{ authStore.userInfo.title }}</span>
                  </div>
                </div>
                <el-dropdown-item divided command="profile">
                  <el-icon><EditPen /></el-icon>个人资料
                </el-dropdown-item>
                <el-dropdown-item command="password">
                  <el-icon><Lock /></el-icon>修改密码
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <!-- 主内容区（浅灰画布背景 #f4f6f9） -->
      <el-main class="main-content" style="background-color: #f4f6f9; padding: 16px 20px">
        <router-view />
      </el-main>
    </el-container>
  </el-container>

  <!-- 修改个人资料弹窗（打开时从后端 getMe 拉取最新数据回显） -->
  <el-dialog
    v-model="profileDialogVisible"
    title="个人资料"
    width="480px"
    :close-on-click-modal="false"
  >
    <el-form
      ref="profileFormRef"
      v-loading="profileLoading"
      :model="profileForm"
      :rules="profileRules"
      label-width="90px"
    >
      <el-form-item label="登录账号">
        <el-input :model-value="profileForm.username" disabled />
      </el-form-item>
      <el-form-item label="真实姓名" prop="realName">
        <el-input v-model="profileForm.realName" placeholder="请输入真实姓名" maxlength="50" />
      </el-form-item>
      <el-form-item label="所属科室" prop="department">
        <el-input v-model="profileForm.department" placeholder="请输入所属科室" maxlength="50" />
      </el-form-item>
      <el-form-item label="职称" prop="title">
        <el-input v-model="profileForm.title" placeholder="如：主治医师" maxlength="50" />
      </el-form-item>
      <el-form-item label="联系电话" prop="phone">
        <el-input
          v-model="profileForm.phone"
          :placeholder="phonePlaceholder"
          maxlength="20"
        />
        <div v-if="isMaskedPhone" class="phone-tip">
          当前为脱敏号码，不修改或清空输入框均可保持原号码不变
        </div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="profileDialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="profileSubmitting" @click="submitProfile">
        保存
      </el-button>
    </template>
  </el-dialog>

  <!-- 修改密码弹窗 -->
  <el-dialog
    v-model="passwordDialogVisible"
    title="修改密码"
    width="480px"
    :close-on-click-modal="false"
    @closed="clearPasswordForm"
  >
    <el-form
      ref="passwordFormRef"
      :model="passwordForm"
      :rules="passwordRules"
      label-width="90px"
      @submit.prevent
    >
      <el-form-item label="原密码" prop="oldPassword">
        <el-input
          v-model="passwordForm.oldPassword"
          type="password"
          show-password
          placeholder="请输入当前密码"
        />
      </el-form-item>
      <el-form-item label="新密码" prop="newPassword">
        <el-input
          v-model="passwordForm.newPassword"
          type="password"
          show-password
          placeholder="6~32 位新密码"
        />
      </el-form-item>
      <el-form-item label="确认新密码" prop="confirmPassword">
        <el-input
          v-model="passwordForm.confirmPassword"
          type="password"
          show-password
          placeholder="再次输入新密码"
          @keyup.enter="submitPassword"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="passwordDialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="passwordSubmitting" @click="submitPassword">
        确认修改
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import request from '../utils/request'
import { getMe, updatePassword, updateProfile } from '../api/auth'
import { useAuthStore } from '../stores/auth'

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

// 顶栏运行模式徽标（请求 /health/mode 时关闭全局弹窗，失败静默降级不报错）
const modeState = reactive({ mockEnabled: false })
onMounted(async () => {
  try {
    const data = await request.get('/health/mode', { silentError: true })
    if (data && typeof data.mockEnabled === 'boolean') {
      modeState.mockEnabled = data.mockEnabled
    }
  } catch (e) {
    // 获取失败降级静默处理
  }
})

const displayName = computed(() => authStore.userInfo?.realName || authStore.userInfo?.username || '未登录')
const avatarText = computed(() => (displayName.value ? displayName.value.slice(0, 1) : '医'))

// 个人资料弹窗（打开时调用 getMe 获取数据库最新值）
const profileDialogVisible = ref(false)
const profileLoading = ref(false)
const profileSubmitting = ref(false)
const profileFormRef = ref(null)
const profileForm = reactive({
  username: '',
  realName: '',
  department: '',
  title: '',
  phone: ''
})

const profileRules = {
  realName: [
    { required: true, message: '请输入真实姓名', trigger: 'blur' },
    { max: 50, message: '姓名长度不能超过 50 位', trigger: 'blur' }
  ],
  department: [{ max: 50, message: '科室长度不能超过 50 位', trigger: 'blur' }],
  title: [{ max: 50, message: '职称长度不能超过 50 位', trigger: 'blur' }],
  phone: [{ max: 20, message: '手机号长度不能超过 20 位', trigger: 'blur' }]
}

const isMaskedPhone = computed(() => !!profileForm.phone && profileForm.phone.includes('*'))
const phonePlaceholder = computed(() =>
  isMaskedPhone.value ? '留空或不修改保持原号码' : '请输入联系电话（留空保持原号码）'
)

async function openProfileDialog() {
  // 先用本地缓存预填避免空白闪烁，随后以 getMe 接口返回值覆盖
  const cached = authStore.userInfo || {}
  profileForm.username = cached.username || ''
  profileForm.realName = cached.realName || ''
  profileForm.department = cached.department || ''
  profileForm.title = cached.title || ''
  profileForm.phone = cached.phone || ''
  profileDialogVisible.value = true
  profileLoading.value = true
  nextTick(() => profileFormRef.value?.clearValidate())

  try {
    const data = await getMe()
    profileForm.username = data?.username || ''
    profileForm.realName = data?.realName || ''
    profileForm.department = data?.department || ''
    profileForm.title = data?.title || ''
    profileForm.phone = data?.phone || ''
    authStore.setUser({ ...cached, ...(data || {}) })
    nextTick(() => profileFormRef.value?.clearValidate())
  } catch (e) {
    // 全局拦截器已弹出加载失败提示
  } finally {
    profileLoading.value = false
  }
}

async function submitProfile() {
  if (profileSubmitting.value || !profileFormRef.value) {
    return
  }
  try {
    await profileFormRef.value.validate()
  } catch (e) {
    return
  }

  profileSubmitting.value = true
  try {
    const payload = {
      realName: profileForm.realName.trim(),
      department: profileForm.department ? profileForm.department.trim() : null,
      title: profileForm.title ? profileForm.title.trim() : null,
      // 留空时传 null，后端保留原手机号；含 * 的脱敏值后端同样不会覆盖
      phone: profileForm.phone && profileForm.phone.trim() ? profileForm.phone.trim() : null
    }
    const res = await updateProfile(payload)
    authStore.setUser({ ...(authStore.userInfo || {}), ...(res || {}) })
    ElMessage.success('个人资料修改成功')
    profileDialogVisible.value = false
  } catch (e) {
    // 全局拦截器已弹出错误提示
  } finally {
    profileSubmitting.value = false
  }
}

// 修改密码弹窗（含二次确认一致性与表单校验规则）
const passwordDialogVisible = ref(false)
const passwordSubmitting = ref(false)
const passwordFormRef = ref(null)
const passwordForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })

const validateConfirmPassword = (rule, value, callback) => {
  if (!value) {
    callback(new Error('请再次输入新密码'))
  } else if (value !== passwordForm.newPassword) {
    callback(new Error('两次输入的新密码不一致'))
  } else {
    callback()
  }
}

const passwordRules = {
  oldPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 32, message: '新密码长度须为 6~32 位', trigger: 'blur' }
  ],
  confirmPassword: [{ required: true, validator: validateConfirmPassword, trigger: 'blur' }]
}

function clearPasswordForm() {
  passwordForm.oldPassword = ''
  passwordForm.newPassword = ''
  passwordForm.confirmPassword = ''
  passwordFormRef.value?.clearValidate()
}

function openPasswordDialog() {
  passwordForm.oldPassword = ''
  passwordForm.newPassword = ''
  passwordForm.confirmPassword = ''
  passwordDialogVisible.value = true
  nextTick(() => passwordFormRef.value?.clearValidate())
}

async function submitPassword() {
  if (passwordSubmitting.value || !passwordFormRef.value) {
    return
  }
  try {
    await passwordFormRef.value.validate()
  } catch (e) {
    return
  }

  passwordSubmitting.value = true
  try {
    await updatePassword({
      oldPassword: passwordForm.oldPassword,
      newPassword: passwordForm.newPassword
    })
    clearPasswordForm()
    ElMessage.success('密码修改成功')
    passwordDialogVisible.value = false
  } catch (e) {
    // 全局拦截器已弹出错误提示（如原密码不正确）
  } finally {
    passwordSubmitting.value = false
  }
}

function handleLogout() {
  authStore.logout()
  router.push('/login')
}

function handleUserCommand(command) {
  if (command === 'profile') {
    openProfileDialog()
  } else if (command === 'password') {
    openPasswordDialog()
  } else if (command === 'logout') {
    handleLogout()
  }
}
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

.user-dropdown-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  color: #1f2d3d;
  outline: none;
}

.user-avatar {
  background-color: #1677ff;
  font-size: 13px;
}

.user-name {
  font-size: 14px;
}

.user-dept {
  font-size: 12px;
  color: #8c9bad;
  background: #f4f6f9;
  border-radius: 4px;
  padding: 1px 6px;
}

.phone-tip {
  font-size: 12px;
  color: #8c9bad;
  line-height: 1.5;
  margin-top: 4px;
}

.user-meta-block {
  padding: 4px 16px 6px;
  min-width: 140px;
}

.user-meta-name {
  font-weight: 600;
  color: #1f2d3d;
  font-size: 14px;
}

.user-meta-dept {
  color: #8c9bad;
  font-size: 12px;
  margin-top: 2px;
}
</style>
