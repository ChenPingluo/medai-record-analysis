<template>
  <el-tag :type="tagInfo.type" :size="size" effect="light">
    {{ tagInfo.label }}
  </el-tag>
</template>

<script setup>
import { computed } from 'vue'

/**
 * 状态标签组件：兼容病历状态（DRAFT/ANALYZING/PENDING_REVIEW/REVIEWED/FAILED）与报告状态（SUPERSEDED）。
 */
const props = defineProps({
  status: { type: String, default: '' },
  size: { type: String, default: 'small' }
})

const STATUS_MAP = {
  DRAFT: { label: '待分析', type: 'info' },
  ANALYZING: { label: '分析中', type: 'primary' },
  PENDING_REVIEW: { label: '待复核', type: 'warning' },
  REVIEWED: { label: '已复核', type: 'success' },
  FAILED: { label: '分析失败', type: 'danger' },
  SUPERSEDED: { label: '已替代', type: 'info' }
}

const tagInfo = computed(() => {
  const key = String(props.status || '').toUpperCase()
  return STATUS_MAP[key] || { label: props.status || '未知', type: 'info' }
})
</script>
