<template>
  <ElConfigProvider :locale="zhCn" :message="messageConfig">
    <router-view />
  </ElConfigProvider>
</template>

<script setup>
import { ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'

const messageConfig = {
  placement: 'bottom',
  offset: 24,
  duration: 2000,
  grouping: true,
  showClose: true
}
</script>
