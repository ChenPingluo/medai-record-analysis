<template>
  <div class="disclaimer-banner no-print" role="note">
    <el-icon class="disclaimer-icon"><InfoFilled /></el-icon>
    <span>AI 分析结果与质控建议仅供临床辅助参考，不能替代执业医师的最终诊断与处方决策。</span>
  </div>
</template>

<script setup>
// 医疗 AI 合规免责提示（轻盈低噪样式，分析页与复核页顶部常驻）
</script>

<style scoped>
.disclaimer-banner {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 12px;
  margin-bottom: 10px;
  background-color: #eef4f3;
  border: 1px solid var(--border-color);
  border-radius: 7px;
  color: #536b70;
  font-size: var(--font-xs);
  line-height: 1.4;
}

.disclaimer-icon {
  font-size: var(--font-base);
  color: #0d827a;
  flex-shrink: 0;
}
</style>
