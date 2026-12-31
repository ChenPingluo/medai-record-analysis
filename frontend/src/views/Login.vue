<template>
  <main class="login-page">
    <!-- 左侧：晨光微晕 + 割圆术同心多边形 + 悬浮白瓷病历核验图标 -->
    <section class="brand-panel" aria-label="品牌标识">
      <div class="brand-dot-grid" aria-hidden="true"></div>
      <div class="light-beam-v" aria-hidden="true"></div>
      <div class="light-beam-h" aria-hidden="true"></div>
      <div class="sacred-aura" aria-hidden="true"></div>
      <div class="sacred-core-warm" aria-hidden="true"></div>

      <span class="corner-mark tl" aria-hidden="true"></span>
      <span class="corner-mark tr" aria-hidden="true"></span>
      <span class="corner-mark bl" aria-hidden="true"></span>
      <span class="corner-mark br" aria-hidden="true"></span>

      <!-- 割圆术同心圆与内接正多边形（4→5→6→8→12→24 边形，逐层变浅） -->
      <svg class="calibration-svg" viewBox="0 0 800 900" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
        <defs>
          <filter id="loginSoftLineGlow" x="-30%" y="-30%" width="160%" height="160%">
            <feGaussianBlur stdDeviation="2.2" result="blur" />
            <feMerge>
              <feMergeNode in="blur" />
              <feMergeNode in="SourceGraphic" />
            </feMerge>
          </filter>
          <linearGradient id="loginAxisV" gradientUnits="userSpaceOnUse" x1="0" y1="-460" x2="0" y2="460">
            <stop offset="0%" stop-color="#0d827a" stop-opacity="0" />
            <stop offset="30%" stop-color="#0d827a" stop-opacity="0.14" />
            <stop offset="50%" stop-color="#c9ab6c" stop-opacity="0.22" />
            <stop offset="70%" stop-color="#0d827a" stop-opacity="0.14" />
            <stop offset="100%" stop-color="#0d827a" stop-opacity="0" />
          </linearGradient>
          <linearGradient id="loginAxisH" gradientUnits="userSpaceOnUse" x1="-460" y1="0" x2="460" y2="0">
            <stop offset="0%" stop-color="#0d827a" stop-opacity="0" />
            <stop offset="30%" stop-color="#0d827a" stop-opacity="0.14" />
            <stop offset="50%" stop-color="#c9ab6c" stop-opacity="0.22" />
            <stop offset="70%" stop-color="#0d827a" stop-opacity="0.14" />
            <stop offset="100%" stop-color="#0d827a" stop-opacity="0" />
          </linearGradient>
        </defs>

        <g transform="translate(400 400)">
          <line x1="-460" y1="0" x2="460" y2="0" stroke="url(#loginAxisH)" stroke-width="1" />
          <line x1="0" y1="-460" x2="0" y2="460" stroke="url(#loginAxisV)" stroke-width="1" />

          <g v-for="layer in polygonLayers" :key="layer.sides">
            <circle
              :r="layer.r"
              fill="none"
              :stroke="layer.circleStroke"
              :stroke-width="layer.circleWidth"
              :filter="layer.glow ? 'url(#loginSoftLineGlow)' : null"
            />
            <polygon
              :points="layer.pointsStr"
              fill="none"
              :stroke="layer.polyStroke"
              :stroke-width="layer.polyWidth"
              stroke-linejoin="round"
              :filter="layer.glow ? 'url(#loginSoftLineGlow)' : null"
            />
            <template v-if="layer.dotR > 0">
              <circle
                v-for="(pt, idx) in layer.vertices"
                :key="`${layer.sides}-${idx}`"
                :cx="pt.x"
                :cy="pt.y"
                :r="layer.dotR"
                :fill="layer.dotColor"
                :filter="layer.glow ? 'url(#loginSoftLineGlow)' : null"
              />
            </template>
          </g>
        </g>
      </svg>

      <!-- 核心无黑底、微光白瓷病历核验图标 -->
      <div class="emblem-center">
        <div class="emblem-float">
          <svg class="emblem-svg" viewBox="0 0 220 220" fill="none" role="img" aria-label="MedQC 病历核验标志">
            <defs>
              <linearGradient id="loginSheetFill" x1="48" y1="44" x2="170" y2="192" gradientUnits="userSpaceOnUse">
                <stop offset="0%" stop-color="#ffffff" />
                <stop offset="100%" stop-color="#f2f8f7" />
              </linearGradient>
              <linearGradient id="loginBackSheetFill" x1="36" y1="28" x2="146" y2="174" gradientUnits="userSpaceOnUse">
                <stop offset="0%" stop-color="#e3f4f1" />
                <stop offset="100%" stop-color="#cce8e4" />
              </linearGradient>
              <linearGradient id="loginBadgeGrad" x1="138" y1="136" x2="188" y2="186" gradientUnits="userSpaceOnUse">
                <stop offset="0%" stop-color="#17a59b" />
                <stop offset="100%" stop-color="#0b7770" />
              </linearGradient>
              <filter id="loginCrossGlow" x="-45%" y="-45%" width="190%" height="190%">
                <feGaussianBlur stdDeviation="4" result="g" />
                <feColorMatrix
                  type="matrix"
                  values="0 0 0 0 0.08  0 0 0 0 0.65  0 0 0 0 0.60  0 0 0 0.34 0"
                  in="g"
                  result="colored"
                />
                <feMerge>
                  <feMergeNode in="colored" />
                  <feMergeNode in="SourceGraphic" />
                </feMerge>
              </filter>
              <filter id="loginBadgeGlow" x="-40%" y="-40%" width="180%" height="180%">
                <feGaussianBlur stdDeviation="5.5" result="b" />
                <feColorMatrix
                  type="matrix"
                  values="0 0 0 0 0.07  0 0 0 0 0.62  0 0 0 0 0.58  0 0 0 0.38 0"
                  in="b"
                  result="c"
                />
                <feMerge>
                  <feMergeNode in="c" />
                  <feMergeNode in="SourceGraphic" />
                </feMerge>
              </filter>
              <linearGradient id="loginFoldGrad" x1="142" y1="44" x2="170" y2="72" gradientUnits="userSpaceOnUse">
                <stop offset="0%" stop-color="#dcebe9" />
                <stop offset="100%" stop-color="#c3dbd8" />
              </linearGradient>
            </defs>

            <rect
              x="36"
              y="26"
              width="116"
              height="148"
              rx="18"
              fill="url(#loginBackSheetFill)"
              stroke="rgba(13, 130, 122, 0.3)"
              stroke-width="1.5"
            />
            <path
              d="M64 46H142L170 74V168C170 177.941 161.941 186 152 186H64C54.059 186 46 177.941 46 168V64C46 54.059 54.059 46 64 46Z"
              fill="url(#loginSheetFill)"
              stroke="rgba(13, 118, 112, 0.22)"
              stroke-width="1.5"
            />
            <path d="M64 47.5H141" stroke="rgba(255, 255, 255, 0.95)" stroke-width="1.5" stroke-linecap="round" />
            <path d="M142 46V64C142 69.523 146.477 74 152 74H170L142 46Z" fill="url(#loginFoldGrad)" />

            <circle cx="80" cy="86" r="21" fill="rgba(23, 165, 155, 0.085)" stroke="rgba(202, 174, 114, 0.35)" stroke-width="1" />
            <path
              d="M75 70H85V81H96V91H85V102H75V91H64V81H75V70Z"
              fill="#0d857d"
              filter="url(#loginCrossGlow)"
            />

            <rect x="108" y="81" width="38" height="9" rx="4.5" fill="#d0dee0" />
            <rect x="65" y="122" width="84" height="10" rx="5" fill="#cbdbe0" />
            <rect x="65" y="143" width="60" height="10" rx="5" fill="#2cc2b5" opacity="0.88" filter="url(#loginCrossGlow)" />
            <rect x="65" y="163" width="42" height="8" rx="4" fill="#d3e0e3" />

            <circle cx="163" cy="162" r="32" fill="#f7fbfb" />
            <circle cx="163" cy="162" r="27" fill="url(#loginBadgeGrad)" filter="url(#loginBadgeGlow)" />
            <circle cx="163" cy="162" r="26" fill="none" stroke="rgba(255, 255, 255, 0.36)" stroke-width="1.2" />
            <path
              d="M151.5 162.5L159.5 170.5L175 153.5"
              stroke="#ffffff"
              stroke-width="5.2"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </div>
      </div>

      <div class="brand-caption">
        <div class="brand-wordmark">Med<span class="accent-letters">QC</span></div>
        <div class="brand-cn">智能病历分析与质控系统</div>
      </div>
    </section>

    <!-- 右侧：纯白干净登录表单 -->
    <section class="form-panel" aria-label="登录表单">
      <div class="form-main">
        <h1 class="form-title">账号登录</h1>

        <el-form
          ref="loginFormRef"
          :model="loginForm"
          :rules="loginRules"
          class="login-form"
          @submit.prevent="handleLogin"
        >
          <el-form-item prop="username" class="login-form-item">
            <el-input
              v-model="loginForm.username"
              placeholder="请输入用户名"
              :prefix-icon="User"
              aria-label="用户名"
              clearable
              autocomplete="username"
            />
          </el-form-item>

          <el-form-item prop="password" class="login-form-item">
            <el-input
              v-model="loginForm.password"
              type="password"
              placeholder="请输入密码"
              :prefix-icon="Lock"
              aria-label="密码"
              show-password
              autocomplete="current-password"
              @keyup.enter="handleLogin"
            />
          </el-form-item>

          <el-button
            type="primary"
            class="login-submit-btn"
            :loading="loading"
            native-type="submit"
          >
            {{ loading ? '正在登录...' : '登录' }}
          </el-button>
        </el-form>

        <div class="demo-section">
          <div class="demo-title">演示账号（密码 123456）</div>
          <div class="demo-grid">
            <button
              v-for="item in demoAccounts"
              :key="item.username"
              type="button"
              class="demo-chip"
              :class="{ active: loginForm.username === item.username }"
              @click="fillDemo(item.username)"
            >
              <span class="demo-chip-role">{{ item.roleLabel }}</span>
              <span class="demo-chip-id">{{ item.username }}</span>
            </button>
          </div>
        </div>
      </div>

      <footer class="form-footer">
        AI 分析结果仅供临床辅助参考，不替代执业医师最终诊断
      </footer>
    </section>
  </main>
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

/** 割圆术同心几何层配置：由内向外 4→5→6→8→12→24 边形，线条逐层变浅 */
const POLYGON_SPECS = [
  { sides: 4, r: 172, circleStroke: 'rgba(198, 168, 108, 0.24)', polyStroke: 'rgba(198, 168, 108, 0.30)', circleWidth: 1.1, polyWidth: 1.15, dotR: 2.3, dotColor: '#c8ac72', glow: true },
  { sides: 5, r: 208, circleStroke: 'rgba(13, 126, 118, 0.14)', polyStroke: 'rgba(13, 126, 118, 0.19)', circleWidth: 0.95, polyWidth: 1.05, dotR: 1.8, dotColor: 'rgba(13, 130, 122, 0.35)', glow: false },
  { sides: 6, r: 248, circleStroke: 'rgba(13, 126, 118, 0.115)', polyStroke: 'rgba(13, 126, 118, 0.155)', circleWidth: 0.9, polyWidth: 1.0, dotR: 1.5, dotColor: 'rgba(13, 130, 122, 0.28)', glow: false },
  { sides: 8, r: 294, circleStroke: 'rgba(13, 126, 118, 0.09)', polyStroke: 'rgba(13, 126, 118, 0.12)', circleWidth: 0.85, polyWidth: 0.95, dotR: 0, dotColor: '', glow: false },
  { sides: 12, r: 344, circleStroke: 'rgba(13, 126, 118, 0.068)', polyStroke: 'rgba(13, 126, 118, 0.088)', circleWidth: 0.8, polyWidth: 0.9, dotR: 0, dotColor: '', glow: false },
  { sides: 24, r: 398, circleStroke: 'rgba(13, 126, 118, 0.048)', polyStroke: 'rgba(13, 126, 118, 0.062)', circleWidth: 0.75, polyWidth: 0.85, dotR: 0, dotColor: '', glow: false }
]

/** 计算每层内接正多边形的顶点坐标（首顶点朝正上方对称分布） */
const polygonLayers = POLYGON_SPECS.map((spec) => {
  const vertices = Array.from({ length: spec.sides }, (_, idx) => {
    const angle = -Math.PI / 2 + (2 * Math.PI * idx) / spec.sides
    return {
      x: +(spec.r * Math.cos(angle)).toFixed(2),
      y: +(spec.r * Math.sin(angle)).toFixed(2)
    }
  })
  return {
    ...spec,
    vertices,
    pointsStr: vertices.map((pt) => `${pt.x},${pt.y}`).join(' ')
  }
})

/** 演示快捷登录账号（初始密码统一为 123456） */
const demoAccounts = [
  { username: 'admin', roleLabel: '管理员' },
  { username: 'dr_zhang', roleLabel: '心血管科' },
  { username: 'dr_li', roleLabel: '呼吸科' }
]

const loginForm = reactive({
  username: '',
  password: ''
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

/** 提交登录：校验 -> 调接口 -> 写入 Pinia -> 安全回跳目标页或默认首页 */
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
/* 登录页与工作区共享内容宽度，背景延伸至视口边缘。 */
:global(#app:has(.login-page)) {
  background: linear-gradient(to right, #eef4f3 50%, #fff 50%);
}

.login-page {
  min-height: 100vh;
  width: var(--page-width);
  margin-inline: auto;
  display: grid;
  grid-template-columns: 54% 46%;
  background: #ffffff;
}

/* ================= 左侧：晨光微晕 + 割圆术同心多边形 + 悬浮白瓷病历 ================= */
.brand-panel {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  background: radial-gradient(circle at 50% 44.5%, #ffffff 0%, #f5faf9 38%, #eef4f3 72%, #e9f0f0 100%);
  overflow: hidden;
  padding: 48px;
}

.brand-dot-grid {
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(15, 92, 92, 0.1) 1px, transparent 1px);
  background-size: 28px 28px;
  mask-image: radial-gradient(circle at 50% 44.5%, rgba(0, 0, 0, 0.65) 0%, rgba(0, 0, 0, 0.38) 54%, rgba(0, 0, 0, 0.05) 100%);
  -webkit-mask-image: radial-gradient(circle at 50% 44.5%, rgba(0, 0, 0, 0.65) 0%, rgba(0, 0, 0, 0.38) 54%, rgba(0, 0, 0, 0.05) 100%);
  pointer-events: none;
}

.sacred-aura {
  position: absolute;
  left: 50%;
  top: 44.5%;
  width: 720px;
  height: 720px;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  background: radial-gradient(
    circle,
    rgba(255, 255, 255, 0.98) 0%,
    rgba(255, 250, 236, 0.66) 22%,
    rgba(45, 200, 186, 0.2) 42%,
    rgba(20, 148, 138, 0.06) 62%,
    rgba(255, 255, 255, 0) 76%
  );
  pointer-events: none;
  animation: gentleBreath 6.5s ease-in-out infinite;
}

.sacred-core-warm {
  position: absolute;
  left: 50%;
  top: 44.5%;
  width: 360px;
  height: 360px;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  background: radial-gradient(
    circle,
    rgba(255, 252, 240, 0.96) 0%,
    rgba(232, 210, 152, 0.26) 44%,
    rgba(255, 255, 255, 0) 72%
  );
  filter: blur(18px);
  pointer-events: none;
  animation: gentleBreathWarm 6.5s ease-in-out infinite;
}

.light-beam-v,
.light-beam-h {
  position: absolute;
  left: 50%;
  top: 44.5%;
  transform: translate(-50%, -50%);
  pointer-events: none;
}

.light-beam-v {
  width: 220px;
  height: 100%;
  background: linear-gradient(
    to bottom,
    rgba(255, 255, 255, 0) 0%,
    rgba(255, 253, 246, 0.42) 32%,
    rgba(255, 255, 255, 0.7) 50%,
    rgba(255, 253, 246, 0.36) 68%,
    rgba(255, 255, 255, 0) 100%
  );
  filter: blur(24px);
  opacity: 0.7;
}

.light-beam-h {
  width: 100%;
  height: 140px;
  background: linear-gradient(
    to right,
    rgba(255, 255, 255, 0) 0%,
    rgba(255, 253, 246, 0.38) 35%,
    rgba(255, 255, 255, 0.64) 50%,
    rgba(255, 253, 246, 0.38) 65%,
    rgba(255, 255, 255, 0) 100%
  );
  filter: blur(22px);
  opacity: 0.65;
}

.calibration-svg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}

.corner-mark {
  position: absolute;
  width: 20px;
  height: 20px;
  border-color: var(--border-hover);
  border-style: solid;
  pointer-events: none;
}
.corner-mark.tl {
  top: 32px;
  left: 32px;
  border-width: 1.5px 0 0 1.5px;
}
.corner-mark.tr {
  top: 32px;
  right: 32px;
  border-width: 1.5px 1.5px 0 0;
}
.corner-mark.bl {
  bottom: 32px;
  left: 32px;
  border-width: 0 0 1.5px 1.5px;
}
.corner-mark.br {
  bottom: 32px;
  right: 32px;
  border-width: 0 1.5px 1.5px 0;
}

@keyframes gentleBreath {
  0%,
  100% {
    opacity: 0.84;
    transform: translate(-50%, -50%) scale(0.985);
  }
  50% {
    opacity: 1;
    transform: translate(-50%, -50%) scale(1.025);
  }
}

@keyframes gentleBreathWarm {
  0%,
  100% {
    opacity: 0.72;
  }
  50% {
    opacity: 1;
  }
}

.emblem-center {
  position: absolute;
  left: 50%;
  top: 44.5%;
  transform: translate(-50%, -50%);
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: center;
}

.emblem-float {
  width: 320px;
  height: 320px;
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
}

.emblem-float::before {
  content: '';
  position: absolute;
  inset: 22px;
  border-radius: 50%;
  background: radial-gradient(
    circle,
    rgba(255, 255, 255, 0.96) 0%,
    rgba(255, 249, 232, 0.56) 44%,
    rgba(22, 184, 170, 0.16) 68%,
    rgba(255, 255, 255, 0) 100%
  );
  filter: blur(16px);
  pointer-events: none;
}

.emblem-svg {
  position: relative;
  z-index: 1;
  width: 316px;
  height: 316px;
  display: block;
  overflow: visible;
  filter: drop-shadow(0 20px 38px rgba(13, 84, 82, 0.17)) drop-shadow(0 4px 14px rgba(212, 182, 118, 0.22));
}

.brand-caption {
  position: absolute;
  left: 50%;
  bottom: 78px;
  transform: translateX(-50%);
  z-index: 2;
  text-align: center;
  user-select: none;
  white-space: nowrap;
}

.brand-wordmark {
  font-size: var(--font-kpi);
  font-weight: 700;
  letter-spacing: 0.055em;
  color: #132831;
  line-height: 1.2;
}

.brand-wordmark .accent-letters {
  color: #0d827a;
}

.brand-cn {
  margin-top: 8px;
  font-size: var(--font-base);
  letter-spacing: 0.14em;
  color: #4f6b6d;
  font-weight: 500;
}

/* ================= 右侧：纯白干净登录表单 ================= */
.form-panel {
  position: relative;
  background: #ffffff;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 40px 64px 32px;
}

.form-main {
  margin: auto 0;
  width: 100%;
  max-width: 356px;
  align-self: center;
}

.form-title {
  margin: 0 0 34px;
  text-align: center;
  font-size: var(--font-kpi);
  font-weight: 600;
  letter-spacing: 0.01em;
  color: #12212b;
}

.login-form-item {
  margin-bottom: 18px;
}

.login-form :deep(.el-input__wrapper) {
  height: 46px;
  padding: 0 12px;
  border-radius: 9px;
  background-color: #fbfcfc;
  box-shadow: 0 0 0 1px var(--border-color) inset;
  transition: box-shadow 0.18s ease, background-color 0.18s ease;
}

.login-form :deep(.el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px var(--border-hover) inset;
}

.login-form :deep(.el-input__wrapper.is-focus) {
  background-color: #ffffff;
  box-shadow: 0 0 0 1px var(--border-focus) inset;
}

.login-form :deep(.el-form-item.is-error .el-input__wrapper),
.login-form :deep(.el-form-item.is-error .el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px var(--border-focus) inset;
}

.login-form :deep(.el-form-item.is-error .el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px var(--border-focus) inset;
}

.login-form :deep(.el-input__inner) {
  font-size: var(--font-base);
  color: #12212b;
}

.login-form :deep(.el-input__inner::placeholder) {
  color: #9aaab2;
}

.login-form :deep(.el-input__prefix-inner) {
  color: #93a5ae;
  transition: color 0.18s ease;
}

.login-form :deep(.el-input__wrapper.is-focus .el-input__prefix-inner) {
  color: #0d827a;
}

.login-form :deep(.el-input__suffix-inner) {
  color: #8b9da6;
}

/* 登录按钮：多层青黛柔和投影 + 悬停抬升 + 斜向掠光动效 */
.login-submit-btn {
  position: relative;
  overflow: hidden;
  width: 100%;
  height: 46px;
  margin-top: 12px;
  border: none;
  border-radius: 9px;
  background: linear-gradient(180deg, #163d46 0%, #0d2b32 100%);
  color: #ffffff;
  font-size: var(--font-md);
  font-weight: 500;
  letter-spacing: 0.1em;
  box-shadow:
    0 10px 24px -8px rgba(13, 86, 86, 0.44),
    0 4px 10px -4px rgba(13, 43, 50, 0.28),
    inset 0 1px 0 rgba(255, 255, 255, 0.16);
  transition:
    transform 0.22s cubic-bezier(0.22, 1, 0.36, 1),
    box-shadow 0.22s cubic-bezier(0.22, 1, 0.36, 1),
    background 0.22s ease;
}

.login-submit-btn::before {
  content: '';
  position: absolute;
  top: 0;
  left: -110%;
  width: 65%;
  height: 100%;
  background: linear-gradient(
    110deg,
    rgba(255, 255, 255, 0) 0%,
    rgba(255, 255, 255, 0.2) 50%,
    rgba(255, 255, 255, 0) 100%
  );
  transform: skewX(-20deg);
  transition: left 0.6s cubic-bezier(0.22, 1, 0.36, 1);
  pointer-events: none;
}

.login-submit-btn:hover,
.login-submit-btn:focus-visible {
  transform: translateY(-2px);
  background: linear-gradient(180deg, #1a4b54 0%, #0f363f 100%);
  color: #ffffff;
  box-shadow:
    0 16px 32px -10px rgba(13, 114, 108, 0.5),
    0 6px 14px -4px rgba(13, 43, 50, 0.28),
    inset 0 1px 0 rgba(255, 255, 255, 0.22);
}

.login-submit-btn:hover::before {
  left: 145%;
}

.login-submit-btn:active {
  transform: translateY(0.5px) scale(0.988);
  box-shadow:
    0 6px 14px -6px rgba(13, 86, 86, 0.38),
    0 2px 5px -2px rgba(13, 43, 50, 0.24),
    inset 0 1px 0 rgba(255, 255, 255, 0.1);
}

.demo-section {
  margin-top: 34px;
  padding-top: 22px;
  border-top: 1px solid var(--border-color);
}

.demo-title {
  font-size: var(--font-xs);
  color: #8b9ca4;
  margin-bottom: 12px;
  text-align: center;
}

.demo-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
}

.demo-chip {
  appearance: none;
  border: none;
  background: #f4f6f6;
  color: #395059;
  border-radius: 7px;
  padding: 9px 8px;
  text-align: center;
  cursor: pointer;
  font-family: inherit;
  transition: border-color 0.16s ease, background-color 0.16s ease, color 0.16s ease, transform 0.16s ease;
}

.demo-chip:hover {
  background: #f1f6f6;
  transform: translateY(-1px);
}

.demo-chip.active {
  background: #e9f6f4;
  color: #0b6f69;
}

.demo-chip-role {
  display: block;
  font-size: var(--font-xs);
  font-weight: 500;
  line-height: 1.3;
}

.demo-chip-id {
  display: block;
  margin-top: 3px;
  font-size: var(--font-xs);
  color: #8b9ca4;
  font-family: var(--font-mono);
}

.demo-chip.active .demo-chip-id {
  color: #0d827a;
  opacity: 0.88;
}

.form-footer {
  text-align: center;
  font-size: var(--font-xs);
  color: #93a4ab;
}

@media (max-width: 960px) {
  :global(#app:has(.login-page)) { background: #fff; }
  .login-page {
    grid-template-columns: 1fr;
  }
  .brand-panel {
    min-height: 440px;

  }
  .emblem-float {
    width: 240px;
    height: 240px;
  }
  .emblem-svg {
    width: 232px;
    height: 232px;
  }
  .brand-caption {
    bottom: 24px;
  }
  .form-panel {
    padding: 40px 28px 28px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .sacred-aura,
  .sacred-core-warm {
    animation: none;
  }
}
</style>
