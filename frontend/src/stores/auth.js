import { defineStore } from 'pinia'

/** 从 localStorage 安全读取 userInfo JSON（损坏数据降级为 null） */
function readStoredUser() {
  try {
    const raw = localStorage.getItem('userInfo')
    return raw ? JSON.parse(raw) : null
  } catch (e) {
    return null
  }
}

/**
 * 认证状态 Store：维护 token、userInfo 及管理员/登录态判断。
 */
export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    userInfo: readStoredUser()
  }),
  getters: {
    /** 当前登录用户是否为管理员 */
    isAdmin: (state) => state.userInfo?.role === 'ADMIN',
    /** 当前是否已持有 Token */
    isLoggedIn: (state) => !!state.token
  },
  actions: {
    /** 登录成功后写入 token 与用户对象（同步持久化到 localStorage） */
    setAuth(token, user) {
      this.token = token || ''
      this.userInfo = user || null
      if (this.token) {
        localStorage.setItem('token', this.token)
      } else {
        localStorage.removeItem('token')
      }
      if (this.userInfo) {
        localStorage.setItem('userInfo', JSON.stringify(this.userInfo))
      } else {
        localStorage.removeItem('userInfo')
      }
    },
    /** 单独更新用户信息（如修改个人资料成功后） */
    setUser(user) {
      this.userInfo = user || null
      if (this.userInfo) {
        localStorage.setItem('userInfo', JSON.stringify(this.userInfo))
      } else {
        localStorage.removeItem('userInfo')
      }
    },
    /** 退出登录：清空 Pinia 状态与 localStorage */
    logout() {
      this.token = ''
      this.userInfo = null
      localStorage.removeItem('token')
      localStorage.removeItem('userInfo')
    }
  }
})
