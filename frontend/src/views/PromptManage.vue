<template>
  <div class="prompt-manage-page">
    <!-- 页面顶部说明卡片 -->
    <div class="page-card intro-card">
      <div class="intro-left">
        <h2 class="page-title">Prompt 提示词模板管理</h2>
        <p class="intro-desc">
          此处维护 DeepSeek 智能病历分析所用的 System Prompt 模板。标记为「默认模板」且状态为「启用」的模板将在医生发起智能分析与多轮问答时自动加载。
          提示词中请明确要求模型逐字摘录原文片段（evidenceQuote），以便系统完成精准溯源高亮。
        </p>
      </div>
      <el-button :icon="Refresh" circle title="刷新列表" @click="loadList" />
    </div>

    <!-- 当前生效模型与覆盖规则提示条 -->
    <el-alert
      v-if="modelConfig"
      type="info"
      :closable="false"
      show-icon
      class="model-config-alert"
    >
      <template #title>
        当前生效模型：<strong>{{ modelConfig.modelName }}</strong>
        （来源：{{ modelConfig.modelSourceLabel }} / {{ modelConfig.modelSource }}）
        ｜ 运行模式：{{ modelConfig.mockEnabled ? 'Mock 演示' : 'DeepSeek 实时' }}
        ｜ 环境变量 DEEPSEEK_MODEL：{{ modelConfig.envModel || '未配置' }}
      </template>
      <template #default>
        <div class="model-rule-desc">{{ modelConfig.precedenceRule }}（分析与多轮问答已统一复用该规则）</div>
      </template>
    </el-alert>

    <!-- 模板列表表格 -->
    <div class="page-card">
      <el-table v-loading="loading" :data="prompts" border stripe style="width: 100%;">
        <el-table-column prop="id" label="ID" width="70" align="center" />
        <el-table-column prop="templateCode" label="模板编码" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <code class="code-text">{{ row.templateCode }}</code>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="模板名称" min-width="200" show-overflow-tooltip />
        <el-table-column prop="modelName" label="模型" width="150">
          <template #default="{ row }">
            <el-tag size="small" type="primary" effect="plain">{{ row.modelName || 'deepseek-chat' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="temperature" label="温度" width="90" align="center">
          <template #default="{ row }">
            {{ row.temperature != null ? Number(row.temperature).toFixed(2) : '0.20' }}
          </template>
        </el-table-column>
        <el-table-column label="默认模板" width="110" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.isDefault === 1" type="warning" effect="dark" size="small">默认模板</el-tag>
            <span v-else class="muted-text">—</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '启用' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="175" align="center" />
        <el-table-column label="操作" width="220" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row)">查看/编辑</el-button>
            <el-button
              link
              type="warning"
              size="small"
              :disabled="row.isDefault === 1"
              :loading="settingDefaultId === row.id"
              @click="handleSetDefault(row)"
            >设为默认</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无 Prompt 模板" />
        </template>
      </el-table>
    </div>

    <!-- 编辑弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editingNameTitle"
      width="760px"
      top="5vh"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="formRules"
        label-width="100px"
        label-position="top"
      >
        <div class="form-grid">
          <el-form-item label="模板名称" prop="name">
            <el-input v-model="form.name" maxlength="100" show-word-limit placeholder="请输入模板名称" />
          </el-form-item>
          <el-form-item label="调用模型" prop="modelName">
            <el-select v-model="form.modelName" filterable allow-create default-first-option placeholder="选择或输入模型">
              <el-option label="deepseek-chat（通用对话/结构化推荐）" value="deepseek-chat" />
              <el-option label="deepseek-reasoner（深度推理）" value="deepseek-reasoner" />
            </el-select>
          </el-form-item>
          <el-form-item label="采样温度 Temperature（0.0 ~ 1.0）" prop="temperature">
            <div class="temp-control">
              <el-input-number v-model="form.temperature" :min="0" :max="1" :step="0.05" :precision="2" />
              <span class="temp-tip">医疗分析建议保持低温度（如 0.2）以减少幻觉</span>
            </div>
          </el-form-item>
          <el-form-item label="启用状态" prop="status">
            <div class="switch-wrap">
              <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="禁用" />
            </div>
          </el-form-item>
        </div>

        <el-form-item label="System Prompt 提示词内容" prop="systemPrompt">
          <el-input
            v-model="form.systemPrompt"
            type="textarea"
            :rows="18"
            class="prompt-textarea"
            placeholder="请输入完整的 System Prompt 内容，包含 JSON 输出格式契约与 evidenceQuote 逐字引用要求…"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveEdit">保存模板</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { listPrompts, getModelConfig, updatePrompt, setDefaultPrompt } from '../api/prompt'

const loading = ref(false)
const saving = ref(false)
const settingDefaultId = ref(null)
const prompts = ref([])
const modelConfig = ref(null)
const dialogVisible = ref(false)
const editingId = ref(null)
const editingNameTitle = ref('编辑 Prompt 模板')
const formRef = ref(null)

const form = reactive({
  name: '',
  modelName: 'deepseek-chat',
  temperature: 0.2,
  status: 1,
  systemPrompt: ''
})

const formRules = {
  name: [
    { required: true, message: '模板名称不能为空', trigger: 'blur' },
    { max: 100, message: '模板名称最长100字', trigger: 'blur' }
  ],
  modelName: [
    { max: 50, message: '模型名称最长50字', trigger: 'blur' }
  ],
  systemPrompt: [
    { required: true, message: '提示词内容不能为空', trigger: 'blur' }
  ]
}

async function loadList() {
  loading.value = true
  try {
    const [data, cfg] = await Promise.all([
      listPrompts(),
      getModelConfig().catch(() => null)
    ])
    prompts.value = Array.isArray(data) ? data : []
    modelConfig.value = cfg || null
  } catch (err) {
    // 全局拦截器已提示非 200 错误
    prompts.value = []
  } finally {
    loading.value = false
  }
}

function openEdit(row) {
  editingId.value = row.id
  editingNameTitle.value = `编辑 Prompt 模板 — ${row.name || row.templateCode || ''}`
  form.name = row.name || ''
  form.modelName = row.modelName || 'deepseek-chat'
  form.temperature = row.temperature != null ? Number(row.temperature) : 0.2
  form.status = row.status != null ? Number(row.status) : 1
  form.systemPrompt = row.systemPrompt || ''
  dialogVisible.value = true
  nextTick(() => {
    if (formRef.value) formRef.value.clearValidate()
  })
}

async function saveEdit() {
  if (formRef.value) {
    try {
      await formRef.value.validate()
    } catch (e) {
      return
    }
  }
  if (saving.value) return

  saving.value = true
  try {
    await updatePrompt(editingId.value, {
      name: form.name.trim(),
      systemPrompt: form.systemPrompt,
      modelName: (form.modelName || '').trim() || 'deepseek-chat',
      temperature: Number(form.temperature),
      status: form.status
    })
    ElMessage.success('Prompt 模板保存成功')
    dialogVisible.value = false
    await loadList()
  } catch (err) {
    // 全局拦截器已弹出具体错误原因
  } finally {
    saving.value = false
  }
}

async function handleSetDefault(row) {
  try {
    await ElMessageBox.confirm(
      `确认将「${row.name}」设为默认分析模板？其余模板将取消默认。`,
      '设为默认模板确认',
      {
        confirmButtonText: '确认设为默认',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch (e) {
    return
  }

  settingDefaultId.value = row.id
  try {
    await setDefaultPrompt(row.id)
    ElMessage.success('已设为默认模板')
    await loadList()
  } catch (err) {
    // 全局拦截器已弹出具体错误原因（如已停用 400）
  } finally {
    settingDefaultId.value = null
  }
}

onMounted(() => {
  loadList()
})
</script>

<style scoped>
.intro-card {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.model-config-alert {
  margin-bottom: 16px;
}

.model-rule-desc {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-secondary);
}

.intro-desc {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-secondary);
  max-width: 960px;
}

.code-text {
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12.5px;
  color: #0958d9;
  background: #f0f5ff;
  padding: 2px 6px;
  border-radius: 4px;
}

.muted-text {
  color: var(--text-muted);
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  column-gap: 20px;
}

.temp-control {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.temp-tip {
  font-size: 12px;
  color: var(--text-muted);
}

.switch-wrap {
  height: 32px;
  display: flex;
  align-items: center;
}

.prompt-textarea :deep(textarea) {
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.65;
}
</style>
