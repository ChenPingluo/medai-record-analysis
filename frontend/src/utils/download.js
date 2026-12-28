import axios from 'axios'
import { ElMessage } from 'element-plus'

const EXCEL_MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

/**
 * 独立下载实例：不走 request.js 的业务拆包拦截器，完整保留 HTTP 状态码、响应头与 Blob。
 * 请求路径统一相对 /api（如 '/admin/logs/export'），避免出现 /api/api 重复前缀。
 */
const downloadClient = axios.create({
  baseURL: '/api',
  timeout: 90000,
  responseType: 'blob',
  validateStatus: () => true
})

/** 清理登录态并跳转登录页（避免在登录页重复跳转） */
function handleUnauthorized() {
  localStorage.removeItem('token')
  localStorage.removeItem('userInfo')
  if (window.location.pathname !== '/login') {
    window.location.href = '/login'
  }
}

/** 将可选 RequestId 拼接到错误提示文案后 */
function appendRequestId(message, requestId) {
  if (!requestId || String(message).includes(String(requestId))) {
    return message
  }
  return `${message}（RequestId: ${requestId}）`
}

/** 从 Content-Disposition 响应头安全提取下载文件名 */
function extractFilename(disposition, fallbackFilename) {
  if (!disposition || typeof disposition !== 'string') {
    return fallbackFilename
  }
  // 优先解析 RFC 5987 UTF-8 filename*
  const utf8Match = disposition.match(/filename\*\s*=\s*(?:UTF-8|utf-8)''([^;]+)/i)
  if (utf8Match && utf8Match[1]) {
    try {
      const decoded = decodeURIComponent(utf8Match[1].trim().replace(/^["']|["']$/g, ''))
      const clean = decoded.replace(/[/\\:*?"<>|\r\n]/g, '_').trim()
      if (clean) {
        return clean
      }
    } catch (e) {
      // 忽略异常编码，继续尝试普通 filename
    }
  }
  const plainMatch = disposition.match(/filename\s*=\s*"?([^";]+)"?/i)
  if (plainMatch && plainMatch[1]) {
    let raw = plainMatch[1].trim()
    try {
      if (raw.includes('%')) {
        raw = decodeURIComponent(raw)
      }
    } catch (e) {
      // 保留原始文本
    }
    const clean = raw.replace(/[/\\:*?"<>|\r\n]/g, '_').trim()
    if (clean) {
      return clean
    }
  }
  return fallbackFilename
}

/** 构造统一错误对象并按需弹出提示 */
function buildAndNotifyError({ code, message, requestId, data, isWarning = false, silentError = false }) {
  const err = Object.assign(new Error(message), {
    code,
    requestId
  })
  if (data !== undefined && data !== null) {
    err.data = data
  }
  if (!silentError) {
    if (isWarning) {
      ElMessage.warning(message)
    } else {
      ElMessage.error(message)
    }
  }
  return err
}

/**
 * 统一 Excel Blob 安全下载方法：
 * - 同时检查 HTTP 状态码、MIME 类型与 Blob 体积，拒绝 HTML 错误页与空文件；
 * - 对 HTTP 401 或业务 code === 401 自动清理登录态并跳转登录页；
 * - 内部不弹成功提示，由调用方结合业务上下文提示（如 5000 条截断警告）。
 *
 * @param {string} url 相对 /api 的接口路径（如 '/admin/logs/export'）
 * @param {object} [params={}] 查询参数
 * @param {string} [fallbackFilename='export.xlsx'] 缺省下载文件名
 * @param {{ silentError?: boolean }} [options={}] 可选配置
 * @returns {Promise<{ filename: string, requestId?: string }>}
 */
export async function downloadExcel(url, params = {}, fallbackFilename = 'export.xlsx', options = {}) {
  const silentError = options?.silentError === true
  const token = localStorage.getItem('token')
  const headers = {}
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  let response
  try {
    response = await downloadClient.get(url, { params, headers })
  } catch (error) {
    let message = '导出失败，请稍后重试'
    if (error?.code === 'ECONNABORTED' || /timeout/i.test(error?.message || '')) {
      message = '导出请求超时，请稍后重试'
    } else if (!error?.response) {
      message = '网络连接异常，请检查网络或后端服务是否启动'
    }
    throw buildAndNotifyError({
      code: -1,
      message,
      requestId: undefined,
      silentError
    })
  }

  const respHeaders = response.headers || {}
  const contentType = String(respHeaders['content-type'] || respHeaders['Content-Type'] || '').toLowerCase()
  const headerRequestId = respHeaders['x-request-id'] || respHeaders['X-Request-Id'] || ''
  const disposition = respHeaders['content-disposition'] || respHeaders['Content-Disposition'] || ''
  const blob = response.data
  const status = response.status

  const isJsonOrText = contentType.includes('application/json') || contentType.includes('text/plain')
  const isHtml = contentType.includes('text/html')
  const isExcel = contentType.includes(EXCEL_MIME)

  // 1) HTTP 401：尝试解析错误信息后清理登录态并跳登录页
  if (status === 401) {
    let message = '登录已过期，请重新登录'
    let requestId = headerRequestId || undefined
    let data
    if (isJsonOrText && blob instanceof Blob && blob.size > 0) {
      try {
        const text = await blob.text()
        const parsed = JSON.parse(text)
        if (parsed && typeof parsed === 'object') {
          message = parsed.message || message
          requestId = parsed.requestId || requestId
          data = parsed.data
        }
      } catch (e) {
        // 解析失败保留默认安全提示
      }
    }
    const err = buildAndNotifyError({
      code: 401,
      message: appendRequestId(message, requestId),
      requestId,
      data,
      isWarning: true,
      silentError
    })
    handleUnauthorized()
    throw err
  }

  // 2) JSON / text 错误体（含 HTTP 200 返回业务 401/403/500 的场景）
  if (isJsonOrText) {
    let parsed = null
    if (blob instanceof Blob && blob.size > 0) {
      try {
        const text = await blob.text()
        parsed = JSON.parse(text)
      } catch (e) {
        parsed = null
      }
    }
    if (parsed && typeof parsed === 'object') {
      const bizCode = parsed.code ?? status
      const requestId = parsed.requestId || headerRequestId || undefined
      const displayMessage = appendRequestId(parsed.message || '导出失败，请稍后重试', requestId)
      if (bizCode === 401) {
        const err = buildAndNotifyError({
          code: 401,
          message: displayMessage,
          requestId,
          data: parsed.data,
          isWarning: true,
          silentError
        })
        handleUnauthorized()
        throw err
      }
      throw buildAndNotifyError({
        code: bizCode,
        message: displayMessage,
        requestId,
        data: parsed.data,
        silentError
      })
    }
    throw buildAndNotifyError({
      code: status !== 200 ? status : -1,
      message: appendRequestId('导出失败，请稍后重试', headerRequestId || undefined),
      requestId: headerRequestId || undefined,
      silentError
    })
  }

  // 3) 非 Excel 内容、HTML 错误页或非 200 状态码：拒绝生成文件
  if (isHtml || status !== 200 || !isExcel) {
    throw buildAndNotifyError({
      code: status !== 200 ? status : -1,
      message: appendRequestId('导出失败：服务返回非 Excel 内容', headerRequestId || undefined),
      requestId: headerRequestId || undefined,
      silentError
    })
  }

  // 4) 空文件校验
  if (!(blob instanceof Blob) || blob.size === 0) {
    throw buildAndNotifyError({
      code: -1,
      message: appendRequestId('导出失败：文件内容为空', headerRequestId || undefined),
      requestId: headerRequestId || undefined,
      silentError
    })
  }

  // 5) 触发浏览器下载并立即释放 Object URL
  const filename = extractFilename(disposition, fallbackFilename)
  const objectUrl = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = objectUrl
  link.download = filename
  link.style.display = 'none'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(objectUrl)

  return {
    filename,
    requestId: headerRequestId || undefined
  }
}
