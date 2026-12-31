<template>
  <span class="risk-label" :class="riskInfo.cls">{{ riskInfo.label }}</span>
</template>

<script setup>
import { computed } from 'vue'

/**
 * 风险等级纯文字层级组件（无圆点、无椭圆胶囊，保持表格与头部清爽）。
 * 兼容传入 level 或 riskLevel 属性（LOW / MEDIUM / HIGH）。
 */
const props = defineProps({
  level: { type: String, default: '' },
  riskLevel: { type: String, default: '' },
  size: { type: String, default: 'small' }
})

const riskInfo = computed(() => {
  const value = props.level || props.riskLevel || ''
  switch (String(value).toUpperCase()) {
    case 'HIGH':
      return { label: '高危', cls: 'is-high' }
    case 'MEDIUM':
      return { label: '中危', cls: 'is-mid' }
    case 'LOW':
      return { label: '低危', cls: 'is-low' }
    default:
      return { label: '未评估', cls: 'is-none' }
  }
})
</script>

<style scoped>
.risk-label {
  font-size: var(--font-sm);
  line-height: 1.4;
  white-space: nowrap;
}

.is-high {
  color: var(--danger-color, #b83b3b);
  font-weight: 600;
}

.is-mid {
  color: var(--warning-color, #a36718);
  font-weight: 500;
}

.is-low {
  color: var(--success-color, #1d7d61);
  font-weight: 500;
}

.is-none {
  color: var(--text-muted, #82979d);
}
</style>
