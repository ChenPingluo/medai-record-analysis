<template>
  <div class="disclaimer-banner no-print" role="note">
    <el-icon class="disclaimer-icon"><InfoFilled /></el-icon>
    <span>医疗 AI 辅助声明：DeepSeek 分析结果与质控建议仅供临床参考，不能替代执业医师的最终临床诊断与处方决策。</span>
  </div>
</template>

<script setup>
// 全局医疗 AI 免责声明横幅（分析页与复核页顶部常驻展示）
</script>

<style scoped>
.disclaimer-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 14px;
  margin-bottom: 12px;
  background-color: #e6f4ff;
  border: 1px solid #91caff;
  border-radius: 6px;
  color: #0958d9;
  font-size: 13px;
  line-height: 1.5;
}

.disclaimer-icon {
  font-size: 16px;
  flex-shrink: 0;
}
</style>
