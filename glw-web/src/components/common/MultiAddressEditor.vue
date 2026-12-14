<script setup lang="ts">
import { computed } from 'vue'
import type { AddressEntry } from '../../domain/addresses'

const props = withDefaults(
  defineProps<{
    modelValue: AddressEntry[]
    disabled?: boolean
    placeholder?: string
    addText?: string
  }>(),
  { disabled: false, placeholder: '请输入地址', addText: '添加地址' },
)
const emit = defineEmits<{ 'update:modelValue': [AddressEntry[]] }>()

/** 没有地址时也展示一个空输入框，用户可以直接录入第一条。 */
const rows = computed<AddressEntry[]>(() =>
  props.modelValue.length ? props.modelValue : [{ address: '', default: true }],
)
const placeholderRow = computed(() => props.modelValue.length === 0)
/** 必须把已有地址填完，才允许继续添加下一条。 */
const canAdd = computed(
  () => props.modelValue.length > 0 && props.modelValue.every((item) => item.address.trim()),
)

function emitList(list: AddressEntry[]) {
  emit('update:modelValue', list)
}
function add() {
  if (!canAdd.value) return
  emitList([...props.modelValue, { address: '', default: false }])
}
function updateAddress(index: number, address: string) {
  if (placeholderRow.value) {
    emitList([{ address, default: true }])
    return
  }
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
    <div v-for="(item, index) in rows" :key="index" class="multi-address-row">
      <el-input
        :model-value="item.address"
        :disabled="disabled"
        maxlength="255"
        :placeholder="placeholder"
        @update:model-value="(value: string) => updateAddress(index, value)"
      />
      <template v-if="!placeholderRow">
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
      </template>
    </div>
    <el-button
      link
      type="primary"
      :disabled="disabled || !canAdd"
      class="multi-address-add"
      :title="canAdd ? '' : '请先填写完当前地址'"
      @click="add"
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
.multi-address-add {
  align-self: flex-start;
  padding-left: 0;
}
</style>
