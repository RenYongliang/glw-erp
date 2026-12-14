<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import { Plus, Search, Refresh, Edit, Delete, Document } from '@element-plus/icons-vue'
import {
  fetchSuppliers,
  fetchSupplierBrands,
  fetchSupplierProducts,
  saveSupplier,
  saveSupplierBrand,
  saveSupplierProduct,
  deleteSupplierRecord,
  deleteSupplierBrand,
  deleteSupplierProduct,
  type SupplierRecord,
  type SupplierBrandRecord,
  type SupplierProductRecord,
} from '../../services/supplierApi'
import { fetchBrandOptions, type BrandOption } from '../../services/brandApi'
import { fetchAllProducts, type ProductRow } from '../../services/productApi'
import { parseAddresses, serializeAddresses, type AddressEntry } from '../../domain/addresses'
import { parseContacts, primaryContact, serializeContacts, type ContactEntry } from '../../domain/contacts'
import MultiAddressEditor from '../common/MultiAddressEditor.vue'
import MultiContactEditor from '../common/MultiContactEditor.vue'
import '../../assets/purchase.css'

const props = defineProps<{ kind: 'suppliers' | 'brands' | 'products' }>()
const route = useRoute()
const router = useRouter()
const isSupplier = computed(() => props.kind === 'suppliers')
const isBrand = computed(() => props.kind === 'brands')
const isProduct = computed(() => props.kind === 'products')

const suppliers = ref<SupplierRecord[]>([])
const brands = ref<SupplierBrandRecord[]>([])
const supplierProducts = ref<SupplierProductRecord[]>([])
const productOptions = ref<ProductRow[]>([])
const brandOptions = ref<BrandOption[]>([])
const loading = ref(false)
const error = ref('')
const keyword = ref('')
const enabledFilter = ref('')
const supplierFilter = ref<number>()
const page = ref(1)
const pageSize = ref(20)
const title = computed(() =>
  isSupplier.value ? '供应商' : isBrand.value ? '供应商品牌' : '供应商商品',
)

const categoryOptions = ['原厂', '代理商', '贸易商', '其他']
const paymentTermOptions = [
  '次月结30天',
  '次月结60天',
  '次月结90天',
  '月结30天',
  '月结60天',
  '货到付款',
  '预付',
]
const enabledOptions = [
  { value: 'enabled', label: '启用' },
  { value: 'disabled', label: '停用' },
]

const filtered = computed(() => {
  const query = keyword.value.trim().toLowerCase()
  if (isSupplier.value)
    return suppliers.value.filter(
      (row) =>
        (!enabledFilter.value ||
          (enabledFilter.value === 'enabled' ? row.enabled : !row.enabled)) &&
        [
          row.code,
          row.name,
          row.shortName,
          row.category,
          row.contact,
          row.contactPhone,
          row.contacts,
          row.address,
          row.shippingAddresses,
          row.taxNo,
          row.bankName,
          row.bankAccount,
          row.paymentTerms,
          row.brands.join(' '),
        ]
          .join(' ')
          .toLowerCase()
          .includes(query),
    )
  if (isBrand.value)
    return brands.value.filter(
      (row) =>
        (!supplierFilter.value || row.supplierId === supplierFilter.value) &&
        [row.supplierName, row.brandName, row.remark].join(' ').toLowerCase().includes(query),
    )
  return supplierProducts.value.filter(
    (row) =>
      (!supplierFilter.value || row.supplierId === supplierFilter.value) &&
      [row.supplierName, row.brand, row.partNo, row.packageType, row.description, row.supplierPartNo]
        .join(' ')
        .toLowerCase()
        .includes(query),
  )
})
const pageRows = computed(() =>
  filtered.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value),
)
watch([keyword, enabledFilter, supplierFilter, pageSize], () => {
  page.value = 1
})

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [supplierRows, brandRows, productRows, brandOptionRows, productOptionRows] =
      await Promise.all([
        fetchSuppliers(),
        isBrand.value ? fetchSupplierBrands() : Promise.resolve([] as SupplierBrandRecord[]),
        isProduct.value ? fetchSupplierProducts() : Promise.resolve([] as SupplierProductRecord[]),
        isBrand.value ? fetchBrandOptions() : Promise.resolve([] as BrandOption[]),
        isProduct.value ? fetchAllProducts() : Promise.resolve([] as ProductRow[]),
      ])
    suppliers.value = supplierRows
    brands.value = brandRows
    supplierProducts.value = productRows
    brandOptions.value = brandOptionRows
    productOptions.value = productOptionRows
    page.value = Math.min(page.value, Math.max(1, Math.ceil(filtered.value.length / pageSize.value)))
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
}
onMounted(load)
watch(
  () => props.kind,
  () => {
    keyword.value = ''
    enabledFilter.value = ''
    supplierFilter.value = undefined
    page.value = 1
    void load()
  },
)
watch(
  () => route.query.supplierId,
  (value) => {
    supplierFilter.value = value ? Number(value) : undefined
  },
  { immediate: true },
)

const editor = ref(false)
const editingId = ref<number>()
const version = ref<number>()
const saving = ref(false)
const form = ref<FormInstance>()
const supplierDraft = ref({
  code: '',
  name: '',
  shortName: '',
  category: '',
  enabled: true,
  address: '',
  shippingAddresses: [] as AddressEntry[],
  contacts: [] as ContactEntry[],
  taxNo: '',
  bankName: '',
  bankAccount: '',
  accountName: '',
  paymentTerms: '',
  remark: '',
})
const brandDraft = ref({
  supplierId: undefined as number | undefined,
  brandId: undefined as number | undefined,
  remark: '',
})
const productDraft = ref({
  supplierId: undefined as number | undefined,
  productId: undefined as number | undefined,
  supplierPartNo: '',
})
const productBrandIds = ref<number[]>([])
const availableProductOptions = computed(() =>
  productOptions.value.filter(
    (product) => !productBrandIds.value.length || productBrandIds.value.includes(product.brandId),
  ),
)
const editorTitle = computed(() =>
  isSupplier.value
    ? `${editingId.value ? '编辑' : '新增'}供应商`
    : isBrand.value
      ? `${editingId.value ? '编辑' : '新增'}品牌关联`
      : '关联产品',
)
const rules = computed(() => {
  if (isSupplier.value)
    return {
      name: [{ required: true, whitespace: true, message: '请填写供应商名称', trigger: 'blur' }],
    }
  if (isBrand.value)
    return {
      supplierId: [{ required: true, message: '请选择供应商', trigger: 'change' }],
      brandId: [{ required: true, message: '请选择品牌', trigger: 'change' }],
    }
  return {
    supplierId: [{ required: true, message: '请选择供应商', trigger: 'change' }],
    productId: [{ required: true, message: '请选择产品', trigger: 'change' }],
  }
})

function openSupplier(row?: SupplierRecord) {
  editingId.value = row?.id
  version.value = row?.version
  supplierDraft.value = {
    code: row?.code || '',
    name: row?.name || '',
    shortName: row?.shortName || '',
    category: row?.category || '',
    enabled: row?.enabled ?? true,
    address: row?.address || '',
    shippingAddresses: parseAddresses(row?.shippingAddresses),
    contacts: parseContacts(row?.contacts, row?.contact, row?.contactPhone),
    taxNo: row?.taxNo || '',
    bankName: row?.bankName || '',
    bankAccount: row?.bankAccount || '',
    accountName: row?.accountName || '',
    paymentTerms: row?.paymentTerms || '',
    remark: row?.remark || '',
  }
  editor.value = true
  void nextTick(() => form.value?.clearValidate())
}
function openBrand(row?: SupplierBrandRecord, supplierId?: number) {
  editingId.value = row?.id
  version.value = row?.version
  brandDraft.value = {
    supplierId: row?.supplierId ?? supplierId ?? supplierFilter.value,
    brandId: row?.brandId,
    remark: row?.remark || '',
  }
  if (!suppliers.value.length) void load()
  if (!brandOptions.value.length) void load()
  editor.value = true
  void nextTick(() => form.value?.clearValidate())
}
async function openProduct(supplierId?: number) {
  productDraft.value = {
    supplierId: supplierId ?? supplierFilter.value,
    productId: undefined,
    supplierPartNo: '',
  }
  editor.value = true
  void nextTick(() => form.value?.clearValidate())
  if (!productOptions.value.length) void load()
  await loadProductBrands(productDraft.value.supplierId)
}
async function loadProductBrands(supplierId?: number) {
  productDraft.value.productId = undefined
  productBrandIds.value = []
  if (supplierId == null) return
  try {
    productBrandIds.value = (await fetchSupplierBrands(supplierId)).map((row) => row.brandId)
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '供应商品牌加载失败')
  }
}
function openRecord(row?: SupplierRecord | SupplierBrandRecord) {
  if (isSupplier.value) openSupplier(row as SupplierRecord | undefined)
  else if (isBrand.value) openBrand(row as SupplierBrandRecord | undefined)
}
function manageBrands(row: SupplierRecord) {
  void router.push({ path: '/supplier-brands', query: { supplierId: String(row.id) } })
}
async function submit() {
  if (!(await form.value?.validate().catch(() => false))) return
  saving.value = true
  try {
    if (isSupplier.value) {
      const primary = primaryContact(supplierDraft.value.contacts)
      await saveSupplier(
        {
          ...supplierDraft.value,
          name: supplierDraft.value.name.trim(),
          shippingAddresses: serializeAddresses(supplierDraft.value.shippingAddresses),
          contact: primary.contact,
          contactPhone: primary.phone,
          contacts: serializeContacts(supplierDraft.value.contacts),
          version: version.value,
        },
        editingId.value,
      )
    } else if (isBrand.value)
      await saveSupplierBrand(
        {
          ...brandDraft.value,
          supplierId: brandDraft.value.supplierId!,
          brandId: brandDraft.value.brandId!,
          version: version.value,
        },
        editingId.value,
      )
    else
      await saveSupplierProduct({
        supplierId: productDraft.value.supplierId!,
        productId: productDraft.value.productId!,
        supplierPartNo: productDraft.value.supplierPartNo.trim() || null,
      })
    ElMessage.success('已保存')
    editor.value = false
    await load()
  } catch (e) {
    ElMessage.error((e as Error).message)
  } finally {
    saving.value = false
  }
}
async function remove(row: SupplierRecord | SupplierBrandRecord | SupplierProductRecord) {
  try {
    await ElMessageBox.confirm(
      isSupplier.value
        ? `删除供应商“${(row as SupplierRecord).name}”会同时删除其品牌、商品关联，确定删除吗？`
        : isBrand.value
          ? `确定删除品牌关联“${(row as SupplierBrandRecord).brandName}”吗？`
          : `确定解除“${(row as SupplierProductRecord).supplierName} / ${(row as SupplierProductRecord).partNo}”的供货关系吗？`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
    if (isSupplier.value) await deleteSupplierRecord(row as SupplierRecord)
    else if (isBrand.value) await deleteSupplierBrand(row as SupplierBrandRecord)
    else await deleteSupplierProduct(row as SupplierProductRecord)
    ElMessage.success('已删除')
    await load()
  } catch (e) {
    if (e instanceof Error) ElMessage.error(e.message)
  }
}
function supplierLabel(id?: number | null) {
  const supplier = suppliers.value.find((row) => row.id === id)
  return supplier ? supplier.shortName || supplier.name : ''
}
function productLabel(product: ProductRow) {
  return [product.brand, product.partNo, product.packageType].filter(Boolean).join(' / ')
}
</script>

<template>
  <section class="purchase-page supplier-business-page">
    <div class="supplier-business-toolbar">
      <div class="supplier-business-actions">
        <el-button
          type="primary"
          :icon="Plus"
          @click="isSupplier ? openSupplier() : isBrand ? openBrand() : openProduct()"
        >
          {{ isSupplier ? '添加供应商' : isBrand ? '关联品牌' : '关联产品' }}
        </el-button>
      </div>
      <div class="supplier-business-filters">
        <el-select
          v-if="isSupplier"
          v-model="enabledFilter"
          clearable
          placeholder="全部状态"
          aria-label="筛选状态"
        >
          <el-option
            v-for="option in enabledOptions"
            :key="option.value"
            :value="option.value"
            :label="option.label"
          />
        </el-select>
        <el-select
          v-if="!isSupplier"
          v-model="supplierFilter"
          clearable
          filterable
          placeholder="全部供应商"
          aria-label="筛选供应商"
        >
          <el-option
            v-for="supplier in suppliers"
            :key="supplier.id"
            :value="supplier.id"
            :label="supplier.shortName || supplier.name"
          />
        </el-select>
        <el-input
          v-model="keyword"
          clearable
          :prefix-icon="Search"
          :placeholder="
            isSupplier
              ? '搜索编码、名称、品牌、联系人'
              : isBrand
                ? '搜索供应商、品牌或备注'
                : '搜索供应商、品牌、型号、封装'
          "
          aria-label="搜索记录"
        />
        <el-button :icon="Refresh" title="刷新" aria-label="刷新" :loading="loading" @click="load" />
      </div>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false">
      <el-button link @click="load">重试</el-button>
    </el-alert>
    <el-table
      v-else
      v-loading="loading"
      :data="pageRows"
      border
      stripe
      row-key="id"
      class="supplier-business-table"
      height="100%"
      :empty-text="isSupplier ? '暂无供应商' : isBrand ? '暂无供应商品牌' : '暂无供应商商品'"
      @row-dblclick="(row: SupplierRecord | SupplierBrandRecord) => openRecord(row)"
    >
      <el-table-column
        type="index"
        label="#"
        width="48"
        :index="(index: number) => (page - 1) * pageSize + index + 1"
      />
      <template v-if="isSupplier">
        <el-table-column prop="code" label="编码" width="120" show-overflow-tooltip />
        <el-table-column prop="name" label="供应商名称" min-width="210" show-overflow-tooltip>
          <template #default="{ row }">
            <el-button link type="primary" @click="openSupplier(row)">{{ row.name }}</el-button>
          </template>
        </el-table-column>
        <el-table-column prop="shortName" label="简称" width="110" show-overflow-tooltip />
        <el-table-column prop="category" label="分类" width="95" show-overflow-tooltip>
          <template #default="{ row }">
            <el-tag v-if="row.category" effect="plain">{{ row.category }}</el-tag>
            <span v-else class="supplier-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="品牌" min-width="190">
          <template #default="{ row }">
            <div v-if="row.brands.length" class="supplier-brand-tags">
              <el-tag v-for="brand in row.brands" :key="brand" size="small" effect="plain">{{
                brand
              }}</el-tag>
            </div>
            <span v-else class="supplier-muted">未维护</span>
          </template>
        </el-table-column>
        <el-table-column prop="contact" label="联系人" width="100" show-overflow-tooltip />
        <el-table-column prop="contactPhone" label="手机/电话" width="140" show-overflow-tooltip />
        <el-table-column prop="paymentTerms" label="付款方式" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.paymentTerms">{{ row.paymentTerms }}</span>
            <span v-else class="supplier-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.enabled ? 'success' : 'info'" effect="plain">{{
              row.enabled ? '启用' : '停用'
            }}</el-tag>
          </template>
        </el-table-column>
      </template>
      <template v-else-if="isBrand">
        <el-table-column label="供应商" min-width="210" show-overflow-tooltip>
          <template #default="{ row }">
            <el-button link type="primary" @click="openBrand(row)">{{ row.supplierName }}</el-button>
          </template>
        </el-table-column>
        <el-table-column prop="brandName" label="品牌" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <el-tag effect="plain">{{ row.brandName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="260" show-overflow-tooltip />
      </template>
      <template v-else>
        <el-table-column prop="supplierName" label="供应商" min-width="170" show-overflow-tooltip />
        <el-table-column prop="brand" label="品牌" width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.brand || '—' }}</template>
        </el-table-column>
        <el-table-column prop="partNo" label="型号" min-width="170" show-overflow-tooltip />
        <el-table-column prop="packageType" label="封装" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.packageType || '—' }}</template>
        </el-table-column>
        <el-table-column prop="description" label="描述" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.description || '—' }}</template>
        </el-table-column>
        <el-table-column label="最小包装" width="100" align="right">
          <template #default="{ row }">{{
            row.mpq == null ? '—' : Number(row.mpq).toLocaleString('zh-CN')
          }}</template>
        </el-table-column>
        <el-table-column prop="supplierPartNo" label="供应商料号" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ row.supplierPartNo || '—' }}</template>
        </el-table-column>
        <el-table-column label="主供" width="70" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.isPrimary" type="success" effect="plain" size="small">主供</el-tag>
            <span v-else class="supplier-muted">—</span>
          </template>
        </el-table-column>
      </template>
      <el-table-column
        label="操作"
        :width="isSupplier ? 190 : isBrand ? 105 : 70"
        fixed="right"
        align="center"
      >
        <template #default="{ row }">
          <div class="supplier-row-actions">
            <el-button v-if="isSupplier" link type="primary" @click="manageBrands(row)"
              >品牌</el-button
            >
            <el-button
              v-if="!isProduct"
              :icon="Edit"
              text
              title="编辑"
              aria-label="编辑"
              @click="openRecord(row)"
            />
            <el-button
              :icon="Delete"
              text
              type="danger"
              title="删除"
              aria-label="删除"
              @click="remove(row)"
            />
          </div>
        </template>
      </el-table-column>
    </el-table>
    <footer class="supplier-business-pagination">
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :total="filtered.length"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next"
      />
    </footer>
  </section>
  <el-dialog
    v-if="editor"
    :model-value="true"
    :title="editorTitle"
    width="820px"
    top="3vh"
    class="purchase-dialog supplier-business-editor"
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    @close="editor = false"
  >
    <el-form
      ref="form"
      :model="isSupplier ? supplierDraft : isBrand ? brandDraft : productDraft"
      :rules="rules"
      label-position="top"
      :disabled="saving"
      class="supplier-business-form"
    >
      <template v-if="isSupplier">
        <el-form-item label="供应商名称" prop="name" class="supplier-full">
          <el-input v-model="supplierDraft.name" maxlength="255" />
        </el-form-item>
        <el-form-item label="供应商编码">
          <el-input v-model="supplierDraft.code" maxlength="32" placeholder="留空则不填写" />
        </el-form-item>
        <el-form-item label="简称">
          <el-input v-model="supplierDraft.shortName" maxlength="64" />
        </el-form-item>
        <el-form-item label="分类">
          <el-select
            v-model="supplierDraft.category"
            filterable
            allow-create
            default-first-option
            clearable
            placeholder="选择或输入分类"
          >
            <el-option v-for="option in categoryOptions" :key="option" :value="option" :label="option" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-switch
            v-model="supplierDraft.enabled"
            active-text="启用"
            inactive-text="停用"
            inline-prompt
          />
        </el-form-item>
        <el-form-item label="联系人" class="supplier-full">
          <MultiContactEditor
            v-model="supplierDraft.contacts"
            :disabled="saving"
            name-placeholder="联系人姓名"
            phone-placeholder="手机/电话"
            :phone-maxlength="32"
            add-text="添加联系人"
          />
        </el-form-item>
        <el-form-item label="供应商办公地址" class="supplier-full">
          <el-input v-model="supplierDraft.address" maxlength="255" />
        </el-form-item>
        <el-form-item label="供应商发货地址" class="supplier-full">
          <MultiAddressEditor
            v-model="supplierDraft.shippingAddresses"
            :disabled="saving"
            placeholder="请输入发货地址"
            add-text="添加发货地址"
          />
        </el-form-item>
        <el-form-item label="付款方式">
          <el-select
            v-model="supplierDraft.paymentTerms"
            filterable
            allow-create
            default-first-option
            clearable
            placeholder="如：次月结30天"
          >
            <el-option
              v-for="option in paymentTermOptions"
              :key="option"
              :value="option"
              :label="option"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="税号">
          <el-input v-model="supplierDraft.taxNo" maxlength="32" />
        </el-form-item>
        <el-form-item label="开户行">
          <el-input v-model="supplierDraft.bankName" maxlength="128" />
        </el-form-item>
        <el-form-item label="银行账号">
          <el-input v-model="supplierDraft.bankAccount" maxlength="64" />
        </el-form-item>
        <el-form-item label="开户户名">
          <el-input v-model="supplierDraft.accountName" maxlength="128" />
        </el-form-item>
        <el-form-item label="备注" class="supplier-full">
          <el-input v-model="supplierDraft.remark" type="textarea" :rows="3" maxlength="255" />
        </el-form-item>
      </template>
      <template v-else-if="isBrand">
        <el-form-item label="供应商" prop="supplierId">
          <el-select v-model="brandDraft.supplierId" filterable placeholder="选择供应商">
            <el-option
              v-for="supplier in suppliers"
              :key="supplier.id"
              :value="supplier.id"
              :label="supplier.name"
            >
              <span>{{ supplier.name }}</span>
              <span v-if="supplier.code" class="supplier-option-code">{{ supplier.code }}</span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="品牌" prop="brandId">
          <div class="supplier-brand-picker">
            <el-select v-model="brandDraft.brandId" filterable placeholder="选择品牌">
              <el-option
                v-for="brand in brandOptions"
                :key="brand.id"
                :value="brand.id"
                :label="brand.name"
              >
                <span>{{ brand.name }}</span>
                <span v-if="brand.code" class="supplier-option-code">{{ brand.code }}</span>
              </el-option>
            </el-select>
            <el-button link type="primary" @click="router.push('/brands')">维护品牌</el-button>
          </div>
        </el-form-item>
        <el-form-item label="备注" class="supplier-full">
          <el-input v-model="brandDraft.remark" type="textarea" :rows="3" maxlength="255" />
        </el-form-item>
      </template>
      <template v-else>
        <el-form-item label="供应商" prop="supplierId">
          <el-select
            v-model="productDraft.supplierId"
            filterable
            placeholder="选择供应商"
            @change="loadProductBrands"
          >
            <el-option
              v-for="supplier in suppliers"
              :key="supplier.id"
              :value="supplier.id"
              :label="supplier.name"
            >
              <span>{{ supplier.name }}</span>
              <span v-if="supplier.code" class="supplier-option-code">{{ supplier.code }}</span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="产品" prop="productId">
          <el-select
            v-model="productDraft.productId"
            filterable
            :disabled="!productDraft.supplierId || !productBrandIds.length"
            :placeholder="
              !productDraft.supplierId
                ? '请先选择供应商'
                : productBrandIds.length
                  ? '选择产品'
                  : '该供应商未关联品牌'
            "
            no-data-text="没有可关联的产品，请先维护供应商品牌和产品"
          >
            <el-option
              v-for="product in availableProductOptions"
              :key="product.id"
              :value="product.id"
              :label="productLabel(product)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="供应商料号" class="supplier-full">
          <el-input
            v-model="productDraft.supplierPartNo"
            maxlength="64"
            placeholder="选填，供应商对该产品的料号"
          />
        </el-form-item>
      </template>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="editor = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.supplier-business-page {
  height: calc(100vh - 122px);
  min-height: 440px;
}
.supplier-business-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  padding: 12px 0;
}
.supplier-business-actions,
.supplier-business-filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.supplier-business-filters > .el-select {
  width: 155px;
}
.supplier-business-filters > .el-input {
  width: 280px;
}
.supplier-business-table {
  flex: 1;
  min-height: 0;
  width: 100%;
  font-size: 13px;
  --el-table-header-bg-color: #f5f6fa;
  --el-table-tr-bg-color: #fff;
}
.supplier-business-table :deep(.el-table__row--striped > td.el-table__cell) {
  background: #eef2f6;
}
.supplier-business-table :deep(.cell) {
  line-height: 24px;
}
.supplier-brand-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.supplier-muted {
  color: #8491a4;
}
.supplier-row-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: nowrap;
  gap: 2px;
}
.supplier-row-actions .el-button {
  flex-shrink: 0;
  padding: 6px 8px;
}
.supplier-business-pagination {
  display: flex;
  justify-content: flex-end;
  overflow-x: auto;
  padding: 12px 0;
}
.supplier-business-form {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 20px;
}
.supplier-full {
  grid-column: 1 / -1;
}
.supplier-option-code {
  float: right;
  color: #8491a4;
  font-size: 12px;
}
.supplier-brand-picker {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}
.supplier-brand-picker > .el-select {
  flex: 1;
  min-width: 0;
}
@media (max-width: 650px) {
  .supplier-business-form {
    grid-template-columns: minmax(0, 1fr);
  }
  .supplier-business-filters {
    width: 100%;
  }
  .supplier-business-filters > .el-input {
    flex: 1;
    min-width: 190px;
  }
}
</style>
