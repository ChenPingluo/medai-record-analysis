<template>
  <div class="login-screen">
    <div class="login-box">
      <!-- 左侧医疗蓝渐变品牌与核心亮点面板 -->
      <div class="login-left">
        <div class="login-brand">
          <div class="brand-badge">
            <el-icon :size="20"><FirstAidKit /></el-icon>
            <span>Spring Boot 3 + DeepSeek 大模型</span>
          </div>
          <h1>智能病历分析与质控系统</h1>
          <p class="brand-desc">
            面向临床辅助阅览与病案质控场景，融合多版本病历管理、大模型结构化提取、原文证据溯源高亮与医生人工复核闭环。
          </p>

          <div class="login-feats">
            <div class="login-feat">
              <span class="feat-dot">✦</span>
              <span>AI 结构化抽取与原文溯源</span>
            </div>
            <div class="login-feat">
              <span class="feat-dot">✦</span>
              <span>双重病历质控与人工复核</span>
            </div>
            <div class="login-feat">
              <span class="feat-dot">✦</span>
              <span>多版本留痕与上下文问答</span>
            </div>
          </div>
        </div>

        <div class="login-footer">
          <div class="compliance-tip">AI 分析结果仅供临床辅助参考，不能替代执业医师最终诊断</div>
          <div class="school-tip">医学智能信息处理 · 工程项目实践演示系统</div>
        </div>
      </div>

      <!-- 右侧白色登录表单面板 -->
      <div class="login-right">
        <h2>账号登录</h2>
        <p class="login-subtitle">请使用医生或管理员账号登录系统</p>

        <el-form
          ref="loginFormRef"
          :model="loginForm"
          :rules="loginRules"
          label-position="top"
          size="large"
          class="login-form"
          @submit.prevent
        >
          <el-form-item label="用户名" prop="username">
            <el-input
              v-model="loginForm.username"
              placeholder="请输入登录账号"
              :prefix-icon="User"
              clearable
              autocomplete="username"
            />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="loginForm.password"
              type="password"
              placeholder="请输入登录密码"
              :prefix-icon="Lock"
              show-password
              autocomplete="current-password"
              @keyup.enter="handleLogin"
            />
          </el-form-item>

          <el-button
            type="primary"
            class="login-submit-btn"
            size="large"
            :loading="loading"
            @click="handleLogin"
          >
            {{ loading ? '正在登录...' : '登录系统' }}
          </el-button>
        </el-form>

        <div class="demo-account-block">
          <div class="demo-title">演示账号一键填入（初始密码均为 123456）</div>
          <div class="demo-btns">
            <el-button
              size="small"
              round
              :type="loginForm.username === 'admin' ? 'primary' : 'default'"
              :plain="loginForm.username !== 'admin'"
              @click="fillDemo('admin')"
            >
              admin / 123456（管理员）
            </el-button>
            <el-button
              size="small"
              round
              :type="loginForm.username === 'dr_zhang' ? 'primary' : 'default'"
              :plain="loginForm.username !== 'dr_zhang'"
              @click="fillDemo('dr_zhang')"
            >
              dr_zhang / 123456（心血管医生）
            </el-button>
            <el-button
              size="small"
              round
              :type="loginForm.username === 'dr_li' ? 'primary' : 'default'"
              :plain="loginForm.username !== 'dr_li'"
              @click="fillDemo('dr_li')"
            >
              dr_li / 123456（呼吸科医生）
            </el-button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Lock, User } from '@element-plus/icons-vue'
import { login } from '../api/auth'
import { useAuthStore } from '../stores/auth'
import { resolveSafeRedirect } from '../router'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const loginFormRef = ref(null)
const loading = ref(false)

const loginForm = reactive({
  username: 'dr_zhang',
  password: '123456'
})

const loginRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { max: 50, message: '用户名长度不能超过 50 位', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' }
  ]
}

/** 一键填入演示账号与密码，并清除残留校验提示 */
function fillDemo(username) {
  loginForm.username = username
  loginForm.password = '123456'
  loginFormRef.value?.clearValidate()
}

/** 提交登录：校验 -> 调接口 -> 写入 Pinia -> 跳转回跳地址或工作台 */
async function handleLogin() {
  if (loading.value || !loginFormRef.value) {
    return
  }
  try {
    await loginFormRef.value.validate()
  } catch (e) {
    return
  }

  loading.value = true
  try {
    const data = await login({
      username: loginForm.username.trim(),
      password: loginForm.password
    })
    authStore.setAuth(data.token, data.user)
    ElMessage.success('登录成功')
    const rawRedirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    const target = resolveSafeRedirect(rawRedirect, authStore.isAdmin)
    router.replace(target)
  } catch (err) {
    // login 接口配置了 silentError，此处统一展示后端返回的中文原因
    ElMessage.error(err.message || '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-screen {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px 20px;
  background: linear-gradient(135deg, #0f1f38 0%, #164e8c 55%, #1677ff 100%);
}

.login-box {
  width: 920px;
  max-width: 100%;
  background: #ffffff;
  border-radius: 14px;
  overflow: hidden;
  display: grid;
  grid-template-columns: 1.1fr 1fr;
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.25);
}

.login-left {
  background: linear-gradient(160deg, #102a4c 0%, #1677ff 100%);
  color: #ffffff;
  padding: 44px 38px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

.brand-badge {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.9);
  background: rgba(255, 255, 255, 0.12);
  padding: 6px 12px;
  border-radius: 20px;
  margin-bottom: 22px;
}

.login-left h1 {
  font-size: 26px;
  line-height: 1.4;
  margin: 0 0 14px;
  font-weight: 700;
  letter-spacing: 1px;
}

.brand-desc {
  color: rgba(255, 255, 255, 0.86);
  font-size: 13px;
  line-height: 1.8;
  margin: 0;
}

.login-feats {
  margin-top: 30px;
  display: grid;
  gap: 12px;
}

.login-feat {
  background: rgba(255, 255, 255, 0.14);
  border: 1px solid rgba(255, 255, 255, 0.12);
  padding: 12px 14px;
  border-radius: 8px;
  font-size: 14px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.feat-dot {
  color: #91caff;
  font-weight: 700;
}

.login-footer {
  margin-top: 36px;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.78);
  line-height: 1.7;
}

.school-tip {
  opacity: 0.8;
  margin-top: 4px;
}

.login-right {
  padding: 44px 38px 34px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.login-right h2 {
  font-size: 22px;
  margin: 0 0 6px;
  color: #1f2d3d;
}

.login-subtitle {
  color: #8c9bad;
  font-size: 13px;
  margin: 0 0 24px;
}

.login-submit-btn {
  width: 100%;
  margin-top: 6px;
  font-weight: 600;
  letter-spacing: 2px;
}

.demo-account-block {
  margin-top: 24px;
  padding-top: 18px;
  border-top: 1px dashed #e8ecf2;
}

.demo-title {
  font-size: 12px;
  color: #8c9bad;
  margin-bottom: 10px;
}

.demo-btns {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.demo-btns .el-button {
  margin-left: 0 !important;
}

@media (max-width: 820px) {
  .login-box {
    grid-template-columns: 1fr;
  }
  .login-left {
    padding: 28px 26px;
  }
  .login-right {
    padding: 28px 26px;
  }
}
</style>
