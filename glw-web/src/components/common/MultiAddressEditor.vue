<script setup lang="ts">
import type { AddressEntry } from '../../domain/addresses'

const props = withDefaults(
  defineProps<{
    modelValue: AddressEntry[]
    disabled?: boolean
    placeholder?: string
    addText?: string
    emptyText?: string
  }>(),
  { disabled: false, placeholder: '请输入地址', addText: '添加地址', emptyText: '暂无地址' },
)
const emit = defineEmits<{ 'update:modelValue': [AddressEntry[]] }>()

function emitList(list: AddressEntry[]) {
  emit('update:modelValue', list)
}
function add() {
  emitList([...props.modelValue, { address: '', default: props.modelValue.length === 0 }])
}
function updateAddress(index: number, address: string) {
  emitList(props.modelValue.map((item, i) => (i === index ? { ...item, address } : item)))
}
function setDefault(index: number) {
  emitList(props.modelValue.map((item, i) => ({ ...item, default: i === index })))
}
function remove(index: number) {
  const next = props.modelValue.filter((_, i) => i !== index)
  const first = next[0]
  if (first && !next.some((item) => item.default)) next[0] = { ...first, default: true }
  emitList(next)
}
</script>

<template>
  <div class="multi-address-editor">
    <div v-for="(item, index) in modelValue" :key="index" class="multi-address-row">
      <el-input
        :model-value="item.address"
        :disabled="disabled"
        maxlength="255"
        :placeholder="placeholder"
        @update:model-value="(value: string) => updateAddress(index, value)"
      />
      <el-tag v-if="item.default" type="success" effect="plain" class="multi-address-default"
        >默认</el-tag
      >
      <el-button v-else link type="primary" :disabled="disabled" @click="setDefault(index)"
        >设为默认</el-button
      >
      <el-button
        link
        type="danger"
        :disabled="disabled || modelValue.length <= 1"
        @click="remove(index)"
        >删除</el-button
      >
    </div>
    <div v-if="!modelValue.length" class="multi-address-empty">{{ emptyText }}</div>
    <el-button link type="primary" :disabled="disabled" class="multi-address-add" @click="add"
      >+ {{ addText }}</el-button
    >
  </div>
</template>

<style scoped>
.multi-address-editor {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.multi-address-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.multi-address-row :deep(.el-input) {
  flex: 1;
}
.multi-address-default,
.multi-address-row :deep(.el-button) {
  flex: none;
}
.multi-address-empty {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.multi-address-add {
  align-self: flex-start;
  padding-left: 0;
}
</style>
