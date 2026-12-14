<script setup lang="ts">
import { computed } from 'vue'
import { Check, Delete, Plus } from '@element-plus/icons-vue'
import type { AddressEntry } from '../../domain/addresses'
import './multi-editor.css'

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
  <div class="multi-editor">
    <div
      v-for="(item, index) in rows"
      :key="index"
      class="multi-editor-row"
      :class="{ 'is-default': !placeholderRow && item.default }"
    >
      <el-input
        :model-value="item.address"
        :disabled="disabled"
        maxlength="255"
        :placeholder="placeholder"
        @update:model-value="(value: string) => updateAddress(index, value)"
      />
      <div v-if="!placeholderRow" class="multi-editor-actions">
        <span v-if="item.default" class="multi-editor-default is-default">
          <el-icon><Check /></el-icon>默认
        </span>
        <button
          v-else
          type="button"
          class="multi-editor-default"
          :disabled="disabled"
          @click="setDefault(index)"
        >
          设为默认
        </button>
        <el-button
          class="multi-editor-delete"
          text
          circle
          :icon="Delete"
          :disabled="disabled || modelValue.length <= 1"
          title="删除"
          aria-label="删除"
          @click="remove(index)"
        />
      </div>
    </div>
    <el-button
      class="multi-editor-add"
      :icon="Plus"
      :disabled="disabled || !canAdd"
      :title="canAdd ? '' : '请先填写完当前地址'"
      @click="add"
    >
      {{ addText }}
    </el-button>
  </div>
</template>
