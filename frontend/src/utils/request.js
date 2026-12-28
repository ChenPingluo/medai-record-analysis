import axios from 'axios'
import { ElMessage } from 'element-plus'

/**
 * 统一 Axios 请求实例：
 * - baseURL 为 /api（由 Vite 代理到后端 8080），超时 90 秒（兼容 DeepSeek 60s 超时）。
 * - 请求自动附加 Authorization: Bearer <token>。
 * - 响应 code === 200 时直接 resolve 业务载荷 res.data.data（调用方无需再 .data）。
 * - 非 200 业务码 reject 携带 { code, requestId, message } 的 Error：
 *     * config.silentError === true 时不弹全局提示（用于页面自定义处理，如 409 二次确认弹窗）；
 *     * 401 清除本地 token/userInfo 并跳转 /login（已在 /login 则不重复跳）。
 */
const request = axios.create({
  baseURL: '/api',
  timeout: 90000
})

/** 清理登录态并跳转登录页（避免在登录页重复跳转） */
function handleUnauthorized() {
  localStorage.removeItem('token')
  localStorage.removeItem('userInfo')
  if (window.location.pathname !== '/login') {
    window.location.href = '/login'
  }
}

/** 根据业务码弹出统一提示（400 使用 warning，其余使用 error） */
function showErrorTip(code, message, isWarning = false) {
  if (isWarning || code === 400) {
    ElMessage.warning(message)
  } else {
    ElMessage.error(message)
  }
}

// 请求拦截器：注入 Token；FormData 不手动设置 Content-Type（交给浏览器生成 multipart boundary）
request.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('token')
    if (token) {
      config.headers = config.headers || {}
      config.headers.Authorization = `Bearer ${token}`
    }
    if (typeof FormData !== 'undefined' && config.data instanceof FormData && config.headers) {
      delete config.headers['Content-Type']
      delete config.headers['content-type']
    }
    return config
  },
  (error) => Promise.reject(error)
)

// 响应拦截器：拆包业务 data 或统一转换为携带 .code/.requestId 的 Error
request.interceptors.response.use(
  (response) => {
    const body = response.data
    // 非标准 Result 结构（如下载 Blob 流）直接原样返回
    if (!body || typeof body !== 'object' || body.code === undefined || body.code === null) {
      return body
    }
    if (body.code === 200) {
      return body.data
    }

    const config = response.config || {}
    const silent = config.silentError === true
    const message = body.message || '请求失败'
    const err = Object.assign(new Error(message), {
      code: body.code,
      requestId: body.requestId
    })
    if (body.data !== undefined && body.data !== null) {
      err.data = body.data
    }

    if (body.code === 401) {
      if (!silent) {
        ElMessage.warning(message)
      }
      handleUnauthorized()
    } else if (!silent) {
      showErrorTip(body.code, message)
    }
    return Promise.reject(err)
  },
  (error) => {
    const config = error.config || {}
    const silent = config.silentError === true
    const resp = error.response
    const body = resp && resp.data && typeof resp.data === 'object' ? resp.data : null

    let code = body && body.code !== undefined ? body.code : (resp ? resp.status : -1)
    let message = body && body.message ? body.message : ''
    if (!message) {
      if (error.code === 'ECONNABORTED' || /timeout/i.test(error.message || '')) {
        message = '请求超时，请稍后重试'
      } else if (!resp) {
        message = '网络连接异常，请检查网络或后端服务是否启动'
      } else {
        message = error.message || '请求失败'
      }
    }

    const err = Object.assign(new Error(message), {
      code,
      requestId: body ? body.requestId : undefined
    })
    if (body && body.data !== undefined && body.data !== null) {
      err.data = body.data
    }

    if (code === 401) {
      if (!silent) {
        ElMessage.warning(message)
      }
      handleUnauthorized()
    } else if (!silent) {
      showErrorTip(code, message)
    }
    return Promise.reject(err)
  }
)

export default request
