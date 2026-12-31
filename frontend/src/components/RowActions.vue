<template>
  <div class="row-actions">
    <slot />
    <el-dropdown
      trigger="click"
      placement="left"
      popper-class="row-actions-pill-popper"
      :popper-options="{ modifiers: [{ name: 'offset', options: { offset: [0, 8] } }] }"
    >
      <button type="button" class="row-more" :aria-label="label" title="更多操作">
        <el-icon><MoreFilled /></el-icon>
      </button>
      <template #dropdown>
        <el-dropdown-menu class="row-actions-pill-menu"><slot name="more" /></el-dropdown-menu>
      </template>
    </el-dropdown>
  </div>
</template>

<script setup>
defineProps({ label: { type: String, required: true } })
</script>
