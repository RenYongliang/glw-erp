<script setup lang="ts">
import { computed } from 'vue'
import type { ContactEntry } from '../../domain/contacts'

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
  props.modelValue.length ? props.modelValue : [{ contact: '', phone: '' }],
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
  emitList([...props.modelValue, { contact: '', phone: '' }])
}
function updateField(index: number, field: keyof ContactEntry, value: string) {
  if (placeholderRow.value) {
    emitList([{ contact: '', phone: '', [field]: value }])
    return
  }
  emitList(props.modelValue.map((item, i) => (i === index ? { ...item, [field]: value } : item)))
}
function remove(index: number) {
  emitList(props.modelValue.filter((_, i) => i !== index))
}
</script>

<template>
  <div class="multi-contact-editor">
    <div v-for="(item, index) in rows" :key="index" class="multi-contact-row">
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
      <el-button
        v-if="!placeholderRow"
        link
        type="danger"
        :disabled="disabled"
        @click="remove(index)"
        >删除</el-button
      >
    </div>
    <el-button
      link
      type="primary"
      :disabled="disabled || !canAdd"
      class="multi-contact-add"
      :title="canAdd ? '' : '请先填写完当前联系人'"
      @click="add"
      >+ {{ addText }}</el-button
    >
  </div>
</template>

<style scoped>
.multi-contact-editor {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.multi-contact-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.multi-contact-row :deep(.el-input) {
  flex: 1;
}
.multi-contact-row :deep(.el-button) {
  flex: none;
}
.multi-contact-add {
  align-self: flex-start;
  padding-left: 0;
}
</style>
