<script setup lang="ts">
import { CopyDocument } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'

const props = defineProps<{
  value?: string | number | null
  label?: string
}>()

async function copy(event: MouseEvent) {
  event.stopPropagation()
  const text = String(props.value ?? '').trim()
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制')
  } catch {
    // 非安全上下文等场景回退到临时文本框复制。
    const textarea = document.createElement('textarea')
    textarea.value = text
    textarea.style.position = 'fixed'
    textarea.style.opacity = '0'
    document.body.appendChild(textarea)
    textarea.select()
    const ok = document.execCommand('copy')
    document.body.removeChild(textarea)
    if (ok) ElMessage.success('已复制')
    else ElMessage.error('复制失败')
  }
}
</script>

<template>
  <el-button
    v-if="value"
    class="copy-number-button"
    link
    :icon="CopyDocument"
    :title="`复制${label || '单号'}`"
    :aria-label="`复制${label || '单号'}`"
    @click="copy"
    @dblclick.stop
  />
</template>

<style scoped>
.copy-number-button {
  margin-left: 2px;
  padding: 0;
  vertical-align: middle;
  color: var(--el-text-color-secondary);
}

.copy-number-button:hover {
  color: var(--el-color-primary);
}
</style>
