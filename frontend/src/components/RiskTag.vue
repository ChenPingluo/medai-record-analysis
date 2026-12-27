<template>
  <el-tag :type="tagInfo.type" :size="size" effect="light" round>
    {{ tagInfo.label }}
  </el-tag>
</template>

<script setup>
import { computed } from 'vue'

/**
 * 风险等级标签组件：兼容传入 level 或 riskLevel 属性（LOW / MEDIUM / HIGH）。
 */
const props = defineProps({
  level: { type: String, default: '' },
  riskLevel: { type: String, default: '' },
  size: { type: String, default: 'small' }
})

const tagInfo = computed(() => {
  const value = props.level || props.riskLevel || ''
  switch (String(value).toUpperCase()) {
    case 'HIGH':
      return { label: '高危', type: 'danger' }
    case 'MEDIUM':
      return { label: '中危', type: 'warning' }
    case 'LOW':
      return { label: '低危', type: 'success' }
    default:
      return { label: '未评估', type: 'info' }
  }
})
</script>
