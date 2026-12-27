<template>
  <div class="user-manage-page">
    <!-- 筛选栏与新增按钮卡片 -->
    <div class="page-card">
      <div class="page-header-bar">
        <div>
          <h3 class="page-title">医生与系统账号管理</h3>
          <p class="page-desc">管理系统登录账号、角色权限与启停状态（仅管理员可见）</p>
        </div>
        <el-button type="primary" @click="openCreateDialog">
          <el-icon><Plus /></el-icon>
          <span>新增用户</span>
        </el-button>
      </div>

      <el-form :inline="true" :model="query" class="filter-form" @submit.prevent>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            placeholder="账号 / 姓名"
            clearable
            style="width: 180px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </el-form-item>
        <el-form-item label="科室">
          <el-select
            v-model="query.department"
            placeholder="全部科室"
            clearable
            filterable
            allow-create
            style="width: 180px"
            @change="handleSearch"
          >
            <el-option
              v-for="dept in departmentOptions"
              :key="dept"
              :label="dept"
              :value="dept"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select
            v-model="query.status"
            placeholder="全部状态"
            clearable
            style="width: 130px"
            @change="handleSearch"
          >
            <el-option label="启用" :value="1" />
            <el-option label="禁用" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- 用户列表表格与分页卡片 -->
    <div class="page-card">
      <el-table v-loading="loading" :data="userList" border stripe style="width: 100%">
        <el-table-column prop="username" label="账号" min-width="120" show-overflow-tooltip />
        <el-table-column prop="realName" label="姓名" min-width="100" show-overflow-tooltip />
        <el-table-column prop="department" label="科室" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.department || '-' }}</template>
        </el-table-column>
        <el-table-column prop="title" label="职称" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.title || '-' }}</template>
        </el-table-column>
        <el-table-column prop="phone" label="联系电话" min-width="130">
          <template #default="{ row }">{{ row.phone || '-' }}</template>
        </el-table-column>
        <el-table-column prop="role" label="角色" width="110" align="center">
          <template #default="{ row }">
            <el-tag
              :type="row.role === 'ADMIN' ? undefined : 'primary'"
              :style="row.role === 'ADMIN' ? adminTagStyle : undefined"
              effect="light"
            >
              {{ row.role === 'ADMIN' ? 'ADMIN' : 'DOCTOR' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-switch
              :model-value="row.status === 1"
              active-text="启用"
              inactive-text="禁用"
              inline-prompt
              @change="(val) => handleStatusChange(row, val)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" min-width="168" show-overflow-tooltip>
          <template #default="{ row }">{{ row.createdAt || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEditDialog(row)">编辑</el-button>
            <el-button link type="warning" size="small" @click="handleResetPassword(row)">
              重置密码
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </div>

    <!-- 新增 / 编辑用户共用弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑用户资料' : '新增用户账号'"
      width="520px"
      :close-on-click-modal="false"
      @closed="handleDialogClosed"
    >
      <el-form ref="userFormRef" :model="form" :rules="formRules" label-width="90px">
        <el-form-item label="登录账号" prop="username">
          <el-input
            v-model="form.username"
            :disabled="isEdit"
            placeholder="3~50 位登录账号"
            maxlength="50"
          />
        </el-form-item>
        <el-form-item v-if="!isEdit" label="初始密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="6~32 位初始密码"
            maxlength="32"
          />
        </el-form-item>
        <el-form-item label="真实姓名" prop="realName">
          <el-input v-model="form.realName" placeholder="请输入真实姓名" maxlength="50" />
        </el-form-item>
        <el-form-item label="角色" prop="role">
          <el-select v-model="form.role" placeholder="请选择角色" style="width: 100%">
            <el-option label="医生（DOCTOR）" value="DOCTOR" />
            <el-option label="管理员（ADMIN）" value="ADMIN" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属科室" prop="department">
          <el-input v-model="form.department" placeholder="不填默认：全科" maxlength="50" />
        </el-form-item>
        <el-form-item label="职称" prop="title">
          <el-input v-model="form.title" placeholder="不填默认：主治医师" maxlength="50" />
        </el-form-item>
        <el-form-item label="联系电话" prop="phone">
          <el-input
            v-model="form.phone"
            placeholder="脱敏回显值不修改则保留原号码"
            maxlength="20"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          {{ isEdit ? '保存修改' : '确认创建' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { useAuthStore } from '../stores/auth'
import {
  createUser,
  pageUsers,
  resetUserPassword,
  updateUser,
  updateUserStatus
} from '../api/user'

const authStore = useAuthStore()

const departmentOptions = [
  '全科',
  '心血管内科',
  '呼吸内科',
  '消化内科',
  '神经内科',
  '内分泌科',
  '骨科',
  '急诊科',
  '信息科'
]

const adminTagStyle = {
  backgroundColor: '#f3e8ff',
  color: '#7c3aed',
  borderColor: '#d8b4fe'
}

// 查询条件与列表状态
const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  department: '',
  status: undefined
})
const userList = ref([])
const total = ref(0)
const loading = ref(false)

/** 加载当前页用户数据 */
async function loadUsers() {
  loading.value = true
  try {
    const params = {
      pageNum: query.pageNum,
      pageSize: query.pageSize
    }
    if (query.keyword && query.keyword.trim()) {
      params.keyword = query.keyword.trim()
    }
    if (query.department && query.department.trim()) {
      params.department = query.department.trim()
    }
    if (query.status !== undefined && query.status !== null && query.status !== '') {
      params.status = query.status
    }
    const data = await pageUsers(params)
    userList.value = data?.list || []
    total.value = Number(data?.total || 0)
    query.pageNum = Number(data?.pageNum || query.pageNum)
    query.pageSize = Number(data?.pageSize || query.pageSize)
  } catch (e) {
    // 全局拦截器已统一弹出错误提示
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  loadUsers()
}

function handleReset() {
  query.keyword = ''
  query.department = ''
  query.status = undefined
  query.pageNum = 1
  query.pageSize = 10
  loadUsers()
}

function handleSizeChange() {
  query.pageNum = 1
  loadUsers()
}

function handleCurrentChange() {
  loadUsers()
}

// 新增 / 编辑弹窗表单
const dialogVisible = ref(false)
const isEdit = ref(false)
const submitting = ref(false)
const editingId = ref(null)
const userFormRef = ref(null)

const form = reactive({
  username: '',
  password: '',
  realName: '',
  role: 'DOCTOR',
  department: '',
  title: '',
  phone: ''
})

const formRules = {
  username: [
    { required: true, message: '请输入登录账号', trigger: 'blur' },
    { min: 3, max: 50, message: '用户名长度须为 3~50 位', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度须为 6~32 位', trigger: 'blur' }
  ],
  realName: [
    { required: true, message: '请输入真实姓名', trigger: 'blur' },
    { max: 50, message: '姓名长度不能超过 50 位', trigger: 'blur' }
  ],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
  department: [{ max: 50, message: '科室长度不能超过 50 位', trigger: 'blur' }],
  title: [{ max: 50, message: '职称长度不能超过 50 位', trigger: 'blur' }],
  phone: [{ max: 20, message: '手机号长度不能超过 20 位', trigger: 'blur' }]
}

function resetFormData() {
  form.username = ''
  form.password = ''
  form.realName = ''
  form.role = 'DOCTOR'
  form.department = ''
  form.title = ''
  form.phone = ''
}

function handleDialogClosed() {
  resetFormData()
  userFormRef.value?.clearValidate()
}

function openCreateDialog() {
  isEdit.value = false
  editingId.value = null
  resetFormData()
  dialogVisible.value = true
  nextTick(() => userFormRef.value?.clearValidate())
}

function openEditDialog(row) {
  isEdit.value = true
  editingId.value = row.id
  form.username = row.username || ''
  form.password = ''
  form.realName = row.realName || ''
  form.role = row.role || 'DOCTOR'
  form.department = row.department || ''
  form.title = row.title || ''
  form.phone = row.phone || ''
  dialogVisible.value = true
  nextTick(() => userFormRef.value?.clearValidate())
}

async function handleSubmit() {
  if (submitting.value || !userFormRef.value) {
    return
  }
  try {
    await userFormRef.value.validate()
  } catch (e) {
    return
  }

  submitting.value = true
  try {
    if (isEdit.value) {
      await updateUser(editingId.value, {
        realName: form.realName.trim(),
        department: form.department.trim() || null,
        title: form.title.trim() || null,
        phone: form.phone && form.phone.trim() ? form.phone.trim() : null,
        role: form.role || 'DOCTOR'
      })
      ElMessage.success('修改成功')
    } else {
      await createUser({
        username: form.username.trim(),
        password: form.password,
        realName: form.realName.trim(),
        department: form.department.trim() || null,
        title: form.title.trim() || null,
        phone: form.phone && form.phone.trim() ? form.phone.trim() : null,
        role: form.role || 'DOCTOR'
      })
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    loadUsers()
  } catch (e) {
    // 业务错误（如 409 用户名已存在）由全局拦截器提示
  } finally {
    submitting.value = false
  }
}

/** 启停开关：禁用前二次确认；因使用受控 :model-value，取消或失败时开关自动保持原状并刷新 */
async function handleStatusChange(row, enabled) {
  const targetStatus = enabled ? 1 : 0
  if (targetStatus === 0 && row.id === authStore.userInfo?.id) {
    ElMessage.warning('不能禁用当前登录的管理员账号')
    return
  }
  if (targetStatus === 0) {
    try {
      await ElMessageBox.confirm(
        `确认禁用账号「${row.username}」吗？禁用后该用户将立即无法登录系统。`,
        '禁用账号确认',
        { type: 'warning', confirmButtonText: '确认禁用', cancelButtonText: '取消' }
      )
    } catch (e) {
      // 用户取消操作
      return
    }
  }

  try {
    await updateUserStatus(row.id, targetStatus)
    ElMessage.success(targetStatus === 1 ? '账号已启用' : '账号已禁用')
    loadUsers()
  } catch (e) {
    // 失败刷新列表以还原开关展示（全局拦截器已弹错误提示）
    loadUsers()
  }
}

/** 重置指定用户密码为 123456 */
async function handleResetPassword(row) {
  try {
    await ElMessageBox.confirm(
      `确认将该用户（${row.realName || row.username}）密码重置为 123456？`,
      '重置密码确认',
      { type: 'warning', confirmButtonText: '确认重置', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }
  try {
    await resetUserPassword(row.id)
    ElMessage.success('密码已重置为 123456')
  } catch (e) {
    // 全局拦截器已提示错误
  }
}

onMounted(() => {
  loadUsers()
})
</script>

<style scoped>
.page-desc {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--text-muted);
}

.filter-form {
  margin-top: 8px;
  margin-bottom: -18px;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
