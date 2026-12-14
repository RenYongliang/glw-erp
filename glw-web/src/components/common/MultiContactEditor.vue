<script setup lang="ts">
import { computed } from 'vue'
import { Check, Delete, Plus } from '@element-plus/icons-vue'
import type { ContactEntry } from '../../domain/contacts'
import './multi-editor.css'

const props = withDefaults(
  defineProps<{
    modelValue: ContactEntry[]
    disabled?: boolean
    namePlaceholder?: string
    phonePlaceholder?: string
    phoneMaxlength?: number
    addText?: string
  }>(),
  {
    disabled: false,
    namePlaceholder: '联系人姓名',
    phonePlaceholder: '联系电话',
    phoneMaxlength: 32,
    addText: '添加联系人',
  },
)
const emit = defineEmits<{ 'update:modelValue': [ContactEntry[]] }>()

/** 没有联系人时也展示一个空行，用户可以直接录入第一条。 */
const rows = computed<ContactEntry[]>(() =>
  props.modelValue.length ? props.modelValue : [{ contact: '', phone: '', default: true }],
)
const placeholderRow = computed(() => props.modelValue.length === 0)
/** 必须把已有联系人填完，才允许继续添加下一条。 */
const canAdd = computed(
  () =>
    props.modelValue.length > 0 &&
    props.modelValue.every((item) => item.contact.trim() && item.phone.trim()),
)

function emitList(list: ContactEntry[]) {
  emit('update:modelValue', list)
}
function add() {
  if (!canAdd.value) return
  emitList([...props.modelValue, { contact: '', phone: '', default: false }])
}
function updateField(index: number, field: 'contact' | 'phone', value: string) {
  if (placeholderRow.value) {
    emitList([{ contact: '', phone: '', default: true, [field]: value }])
    return
  }
  emitList(props.modelValue.map((item, i) => (i === index ? { ...item, [field]: value } : item)))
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
        :model-value="item.contact"
        :disabled="disabled"
        maxlength="32"
        :placeholder="namePlaceholder"
        @update:model-value="(value: string) => updateField(index, 'contact', value)"
      />
      <el-input
        :model-value="item.phone"
        :disabled="disabled"
        :maxlength="phoneMaxlength"
        :placeholder="phonePlaceholder"
        @update:model-value="(value: string) => updateField(index, 'phone', value)"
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
      :title="canAdd ? '' : '请先填写完当前联系人'"
      @click="add"
    >
      {{ addText }}
    </el-button>
  </div>
</template>
