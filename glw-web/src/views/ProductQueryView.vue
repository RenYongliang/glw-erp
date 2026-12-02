<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Search, Refresh, Download, Edit } from '@element-plus/icons-vue'
import {
  fetchProductPage,
  saveProduct,
  updateProduct,
  type ProductRow,
  type ProductQuery,
} from '../services/productApi'
import { fetchBrandOptions } from '../services/brandApi'
import { fetchAllPages } from '../services/salesApiData'
import { encodeCsv } from '../domain/crm'
import '../assets/purchase.css'

interface BrandChoice {
  id: number
  name: string
}

const rows = ref<ProductRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const keyword = ref('')
const loading = ref(false)
const exporting = ref(false)
const error = ref('')

const packaging = (row: ProductRow) =>
  row.mpq == null ? '—' : Number(row.mpq).toLocaleString('zh-CN')

let generation = 0
let searchTimer: ReturnType<typeof setTimeout> | undefined

function query(pageNo = page.value, size = pageSize.value): ProductQuery {
  return { pageNo, pageSize: size, keyword: keyword.value.trim() }
}

async function load() {
  const current = ++generation
  loading.value = true
  error.value = ''
  try {
    const result = await fetchProductPage(query())
    if (current !== generation) return
    if (page.value > 1 && !result.records.length && Number(result.total) > 0) {
      page.value = Math.ceil(Number(result.total) / pageSize.value)
      return
    }
    rows.value = result.records
    total.value = Number(result.total)
  } catch (e) {
    if (current !== generation) return
    error.value = e instanceof Error ? e.message : '产品加载失败'
    rows.value = []
    total.value = 0
  } finally {
    if (current === generation) loading.value = false
  }
}

function firstPage() {
  if (page.value === 1) void load()
  else page.value = 1
}
function searchNow() {
  clearTimeout(searchTimer)
  firstPage()
}

async function exportCsv() {
  if (exporting.value) return
  exporting.value = true
  try {
    const all = await fetchAllPages((pageNo, size) =>
      fetchProductPage({ pageNo, pageSize: size, keyword: keyword.value.trim() }),
    )
    const csv = encodeCsv([
      ['型号', '品牌', '封装', '描述', '最小包装'],
      ...all.map((row) => [
        row.partNo,
        row.brand || '—',
        row.packageType || '—',
        row.description || '—',
        packaging(row),
      ]),
    ])
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8;' }))
    const link = document.createElement('a')
    link.href = url
    link.download = `产品信息-${new Date().toISOString().slice(0, 10)}.csv`
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '导出失败')
  } finally {
    exporting.value = false
  }
}

const editorOpen = ref(false)
const saving = ref(false)
const form = ref<FormInstance>()
const brandOptions = ref<BrandChoice[]>([])
const brandLoading = ref(false)
const draft = ref<{
  brandId?: number
  partNo: string
  packageType: string
  description: string
  mpq?: number
}>({ partNo: '', packageType: '', description: '' })
const editingId = ref<number>()
const editingVersion = ref<number>()
const formRules: FormRules = {
  brandId: [{ required: true, message: '请选择品牌', trigger: 'change' }],
  partNo: [{ required: true, whitespace: true, message: '请填写型号', trigger: 'blur' }],
}

async function openEditor(row?: ProductRow) {
  editingId.value = row?.id
  editingVersion.value = row?.version
  draft.value = {
    brandId: row?.brandId,
    partNo: row?.partNo || '',
    packageType: row?.packageType || '',
    description: row?.description || '',
    mpq: row?.mpq ?? undefined,
  }
  brandOptions.value = []
  editorOpen.value = true
  void nextTick(() => form.value?.clearValidate())
  brandLoading.value = true
  try {
    brandOptions.value = (await fetchBrandOptions()).map((item) => ({
      id: item.id,
      name: item.name,
    }))
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '品牌选项加载失败')
  } finally {
    brandLoading.value = false
  }
}

function closeEditor() {
  editorOpen.value = false
  editingId.value = undefined
  editingVersion.value = undefined
}

async function submit() {
  if (!(await form.value?.validate().catch(() => false))) return
  const { brandId, partNo, packageType, description, mpq } = draft.value
  if (brandId == null) return
  if (editingId.value != null && editingVersion.value == null) return
  saving.value = true
  try {
    if (editingId.value != null) {
      await updateProduct(editingId.value, {
        brandId,
        partNo: partNo.trim(),
        packageType: packageType.trim() || null,
        description: description.trim() || null,
        mpq: mpq ?? null,
        version: editingVersion.value!,
      })
      ElMessage.success('已保存产品')
      closeEditor()
      await load()
    } else {
      await saveProduct({
        brandId,
        partNo: partNo.trim(),
        packageType: packageType.trim() || null,
        description: description.trim() || null,
        mpq: mpq ?? null,
      })
      ElMessage.success('已保存产品')
      closeEditor()
      if (keyword.value.trim()) {
        await load()
      } else {
        const target = Math.max(1, Math.ceil((total.value + 1) / pageSize.value))
        if (page.value === target) await load()
        else page.value = target
      }
    }
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存产品失败')
  } finally {
    saving.value = false
  }
}

watch(page, () => void load())
watch(pageSize, firstPage)
watch(keyword, () => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(firstPage, 300)
})
onMounted(() => {
  void load()
})
onBeforeUnmount(() => {
  clearTimeout(searchTimer)
  generation++
})
</script>

<template>
  <section class="purchase-page product-page">
    <div class="product-toolbar">
      <div class="product-actions">
        <el-button type="primary" :icon="Plus" @click="openEditor()">新增产品</el-button>
        <el-button
          :icon="Download"
          :loading="exporting"
          :disabled="loading || !!error || !total"
          @click="exportCsv"
          >导出</el-button
        >
      </div>
      <div class="product-filters">
        <el-input
          v-model="keyword"
          clearable
          :prefix-icon="Search"
          placeholder="搜索品牌、型号、封装、描述"
          aria-label="搜索产品"
          maxlength="128"
          @keyup.enter="searchNow"
        />
        <el-button
          :icon="Refresh"
          title="刷新"
          aria-label="刷新"
          :loading="loading"
          @click="load"
        />
      </div>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false">
      <el-button link @click="load">重试</el-button>
    </el-alert>
    <el-table
      v-else
      v-loading="loading"
      :data="rows"
      border
      stripe
      row-key="id"
      class="product-table"
      height="100%"
      empty-text="暂无产品"
    >
      <el-table-column
        type="index"
        label="#"
        width="56"
        align="center"
        :index="(index: number) => (page - 1) * pageSize + index + 1"
      />
      <el-table-column prop="partNo" label="型号" min-width="190" show-overflow-tooltip />
      <el-table-column prop="brand" label="品牌" width="130" show-overflow-tooltip>
        <template #default="{ row }">{{ row.brand || '—' }}</template>
      </el-table-column>
      <el-table-column prop="packageType" label="封装" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">{{ row.packageType || '—' }}</template>
      </el-table-column>
      <el-table-column prop="description" label="描述" min-width="240" show-overflow-tooltip>
        <template #default="{ row }">{{ row.description || '—' }}</template>
      </el-table-column>
      <el-table-column label="最小包装" width="110" align="right">
        <template #default="{ row }">{{ packaging(row) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="80" fixed="right" align="center">
        <template #default="{ row }">
          <el-button :icon="Edit" text title="编辑" aria-label="编辑" @click="openEditor(row)" />
        </template>
      </el-table-column>
    </el-table>
    <footer class="product-pagination">
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next, jumper"
      />
    </footer>
  </section>
  <el-dialog
    v-if="editorOpen"
    :model-value="true"
    :title="editingId == null ? '新增产品' : '编辑产品'"
    width="640px"
    class="purchase-dialog product-editor"
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    @close="closeEditor"
  >
    <el-form
      ref="form"
      :model="draft"
      :rules="formRules"
      label-position="top"
      :disabled="saving"
      class="product-form"
    >
      <el-form-item label="品牌" prop="brandId">
        <el-select
          v-model="draft.brandId"
          filterable
          clearable
          :loading="brandLoading"
          placeholder="请选择品牌"
          aria-label="品牌"
          no-data-text="暂无启用品牌"
        >
          <el-option
            v-for="item in brandOptions"
            :key="item.id"
            :value="item.id"
            :label="item.name"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="型号" prop="partNo">
        <el-input v-model="draft.partNo" maxlength="64" placeholder="例如 ET7303Y" />
      </el-form-item>
      <el-form-item label="封装">
        <el-input v-model="draft.packageType" maxlength="64" placeholder="留空则不填写" />
      </el-form-item>
      <el-form-item label="描述" class="product-full">
        <el-input
          v-model="draft.description"
          type="textarea"
          :rows="2"
          maxlength="500"
          show-word-limit
          placeholder="产品用途、关键参数等"
        />
      </el-form-item>
      <el-form-item label="最小包装数量">
        <el-input-number
          v-model="draft.mpq"
          :min="1"
          :max="100000000"
          :step="100"
          :precision="0"
          controls-position="right"
          placeholder="不填表示未知"
          aria-label="最小包装数量"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="closeEditor">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.product-page {
  height: calc(100vh - 122px);
  min-height: 440px;
}
.product-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  padding: 12px 0;
}
.product-actions,
.product-filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.product-filters > .el-input {
  width: 300px;
}
.product-table {
  flex: 1;
  min-height: 0;
  width: 100%;
  font-size: 13px;
  --el-table-header-bg-color: #f5f6fa;
  --el-table-tr-bg-color: #fff;
}
.product-table :deep(.el-table__row--striped > td.el-table__cell) {
  background: #eef2f6;
}
.product-table :deep(.cell) {
  line-height: 24px;
}
.product-pagination {
  display: flex;
  justify-content: flex-end;
  overflow-x: auto;
  padding: 12px 0;
}
.product-form {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 20px;
}
.product-form :deep(.el-select),
.product-form :deep(.el-input-number) {
  width: 100%;
}
.product-full {
  grid-column: 1 / -1;
}
@media (max-width: 650px) {
  .product-filters {
    width: 100%;
  }
  .product-filters > .el-input {
    flex: 1;
    min-width: 180px;
  }
  .product-form {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
