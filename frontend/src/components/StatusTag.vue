<template>
  <span class="status-label" :class="statusInfo.cls">{{ statusInfo.label }}</span>
</template>

<script setup>
import { computed } from 'vue'

/**
 * 状态纯文字层级组件（无圆点、无椭圆胶囊）。
 * 兼容病历状态（DRAFT/ANALYZING/PENDING_REVIEW/REVIEWED/FAILED）与报告状态（SUPERSEDED）。
 */
const props = defineProps({
  status: { type: String, default: '' },
  size: { type: String, default: 'small' }
})

const STATUS_MAP = {
  DRAFT: { label: '待分析', cls: 'is-muted' },
  ANALYZING: { label: '分析中', cls: 'is-primary' },
  PENDING_REVIEW: { label: '待复核', cls: 'is-warn' },
  REVIEWED: { label: '已归档', cls: 'is-ok' },
  FAILED: { label: '分析失败', cls: 'is-danger' },
  SUPERSEDED: { label: '已替代', cls: 'is-muted' }
}

const statusInfo = computed(() => {
  const key = String(props.status || '').toUpperCase()
  return STATUS_MAP[key] || { label: props.status || '未知', cls: 'is-muted' }
})
</script>

<style scoped>
.status-label {
  font-size: var(--font-sm);
  line-height: 1.4;
  white-space: nowrap;
}

.is-primary {
  color: var(--primary-color, #0d827a);
  font-weight: 500;
}

.is-warn {
  color: var(--warning-color, #a36718);
  font-weight: 500;
}

.is-ok {
  color: var(--success-color, #1d7d61);
  font-weight: 500;
}

.is-danger {
  color: var(--danger-color, #b83b3b);
  font-weight: 500;
}

.is-muted {
  color: var(--text-secondary, #4d656d);
}
</style>
