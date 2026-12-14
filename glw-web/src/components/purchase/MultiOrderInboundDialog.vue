<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Delete, FullScreen } from '@element-plus/icons-vue'
import { usePurchaseStore } from '../../stores/purchase'
import { useAuthStore } from '../../stores/auth'
import AttachmentTiles from '../common/AttachmentTiles.vue'
import { uploadOrderAttachment } from '../../services/attachmentApi'
import type { AttachmentTypeDef } from '../../domain/attachments'
import {
  remainingQuantity,
  purchaseSupplierName,
  type PurchaseReceipt,
} from '../../domain/purchase'
import {
  pendingInboundProducts,
  matchingInboundOrders,
  inboundAllocationColumns,
  buildMultiInboundLines,
  buildSampleInboundLines,
  type MultiInboundProduct,
  type MultiInboundBatch,
} from '../../domain/multiInbound'
import { fetchSalesProducts, saveProduct } from '../../services/productApi'
import type { SalesProductOption } from '../../services/productApiData'
import { fetchBrandOptions, saveBrand, type BrandOption } from '../../services/brandApi'
import {
  fetchSupplierOptions,
  saveSupplier,
  type SupplierInput,
  type SupplierOption,
} from '../../services/supplierApi'

const emit = defineEmits<{ close: []; saved: [] }>()
const store = usePurchaseStore(),
  auth = useAuthStore()
const full = ref(false),
  saving = ref(false),
  dirty = ref(false)
type InboundType = 'PURCHASE' | 'SAMPLE'
const inboundTypes = [
  { value: 'PURCHASE', label: '采购入库' },
  { value: 'SAMPLE', label: '样品入库' },
] as const
const inboundType = ref<InboundType>('PURCHASE')
const isPurchaseInbound = computed(() => inboundType.value === 'PURCHASE')
const isSampleInbound = computed(() => inboundType.value === 'SAMPLE')
const sampleProducts = ref<SalesProductOption[]>([])
const sampleLoading = ref(false)
const sampleSupplierId = ref('')
const supplierOptions = ref<SupplierOption[]>([])
const supplierLoading = ref(false)
const quickOpen = ref(false)
const quickDraft = ref({ brandId: '', partNo: '', packageType: '' })
/** 弹窗里手工填的样品产品，确认入库时才真正创建品牌与产品。 */
interface PendingSampleProduct {
  brandId: string
  brandName: string
  partNo: string
  packageType: string
  productId?: string
}
const pendingProducts = ref<Record<string, PendingSampleProduct>>({})
const productSelect = ref<{ blur: () => void } | null>(null)
const productFilter = ref('')
const brands = ref<BrandOption[]>([])
const quickBrandFilter = ref('')
const visibleBrands = computed(() => {
  const query = quickBrandFilter.value.trim().toLowerCase()
  return query ? brands.value.filter((brand) => brand.name.toLowerCase().includes(query)) : brands.value
})
const productIds = ref<string[]>([]),
  orderIds = ref<string[]>([])
const drafts = ref<Record<string, MultiInboundProduct>>({})
const receivedAt = ref('')
const confirmed = ref(false)
const requestKey = crypto.randomUUID()
const photos = ref<PurchaseReceipt['photos']>([])
const pendingPhotos = ref<{ file: File; preview: PurchaseReceipt['photos'][number] }[]>([])
const inboundReceiptTypes = computed<AttachmentTypeDef[]>(() => [
  {
    key: 'INBOUND_RECEIPT',
    label: isSampleInbound.value ? '收货记录' : '收货回签',
    slots: 'unlimited',
  },
])
const pendingLines = computed(() =>
  store.state.orders.flatMap((order) =>
    order.lines.map((line) => ({
      order,
      line,
      pending: remainingQuantity(store.state, order.id, line.id),
    })),
  ),
)
const purchaseCatalog = computed(() => pendingInboundProducts(pendingLines.value))
/** 样品入库可选全部产品；采购入库只列待入库产品。 */
const catalog = computed<Array<MultiInboundProduct & { pending?: number }>>(() =>
  isPurchaseInbound.value
    ? purchaseCatalog.value
    : sampleProducts.value.map((product) => ({
        productId: product.id,
        brand: product.brand,
        model: product.name,
        packaging: product.model,
        batches: [],
      })),
)
const visibleCatalog = computed(() => {
  const query = productFilter.value.toLowerCase()
  return query
    ? catalog.value.filter((product) => productLabel(product).toLowerCase().includes(query))
    : catalog.value
})
const products = computed(() =>
  productIds.value.map((id) => drafts.value[id]).filter((p): p is MultiInboundProduct => !!p),
)
const candidates = computed(() => matchingInboundOrders(pendingLines.value, productIds.value))
const selectedOrders = computed(() =>
  candidates.value.filter((item) => orderIds.value.includes(item.order.id)),
)
const supplierId = computed(() => selectedOrders.value[0]?.order.supplierId)
const supplier = computed(
  () =>
    selectedOrders.value[0]?.order.supplierShortName ||
    purchaseSupplierName(selectedOrders.value[0]?.order) ||
    '—',
)
const newBatch = (): MultiInboundBatch => ({
  id: crypto.randomUUID(),
  dateCode: '',
  lotCode: '',
  quantity: undefined,
  quantities: {},
})
watch(productIds, (ids) => {
  for (const id of ids) {
    const source = catalog.value.find((product) => product.productId === id)
    if (source && !drafts.value[id]) drafts.value[id] = { ...source, batches: [newBatch()] }
  }
  productFilter.value = ''
  dirty.value = true
})
watch(candidates, (items) => {
  orderIds.value = orderIds.value.filter((id) => items.some((item) => item.order.id === id))
})
watch(inboundType, (type) => {
  productIds.value = []
  orderIds.value = []
  drafts.value = {}
  photos.value = []
  sampleSupplierId.value = ''
  dirty.value = true
  if (type === 'SAMPLE') {
    void loadSampleProducts()
    void loadSupplierOptions()
  }
})
async function loadSupplierOptions() {
  if (supplierOptions.value.length || supplierLoading.value) return
  supplierLoading.value = true
  try {
    supplierOptions.value = await fetchSupplierOptions()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    supplierLoading.value = false
  }
}
function supplierLabel(supplier: SupplierOption) {
  return supplier.shortName ? `${supplier.name}（${supplier.shortName}）` : supplier.name
}
const supplierFilter = ref('')
const visibleSupplierOptions = computed(() => {
  const query = supplierFilter.value.trim().toLowerCase()
  return query
    ? supplierOptions.value.filter((supplier) => supplierLabel(supplier).toLowerCase().includes(query))
    : supplierOptions.value
})
function filterSupplier(query: string) {
  supplierFilter.value = query
}
/** 输入到一半直接关掉下拉时，把输入内容留在输入框里，确认入库时再建档。 */
function onSupplierVisible(visible: boolean) {
  if (visible) {
    supplierFilter.value = ''
    return
  }
  const query = supplierFilter.value.trim()
  supplierFilter.value = ''
  if (!query || /^\d+$/.test(sampleSupplierId.value)) return
  const match = supplierOptions.value.find(
    (supplier) => supplier.name === query || supplierLabel(supplier) === query,
  )
  sampleSupplierId.value = match ? String(match.id) : query
}
function onSupplierClear() {
  supplierFilter.value = ''
  sampleSupplierId.value = ''
}
/**
 * 确认入库时才把手动输入的供应商名称落库：已存在同名供应商直接复用，否则按名称建档。
 * 中途取消不会留下空壳供应商。
 */
async function resolveSampleSupplier(): Promise<SupplierOption> {
  const value = sampleSupplierId.value.trim()
  const existing = /^\d+$/.test(value)
    ? supplierOptions.value.find((item) => String(item.id) === value)
    : supplierOptions.value.find((item) => item.name === value || supplierLabel(item) === value)
  if (existing) {
    sampleSupplierId.value = String(existing.id)
    return existing
  }
  if (!value || /^\d+$/.test(value)) {
    throw Error('供应商信息已失效，请重新选择')
  }
  const input: SupplierInput = {
    code: null,
    name: value,
    shortName: null,
    category: null,
    enabled: true,
    address: null,
    shippingAddresses: null,
    contact: null,
    contactPhone: null,
    contacts: null,
    taxNo: null,
    bankName: null,
    bankAccount: null,
    accountName: null,
    paymentTerms: null,
    remark: null,
  }
  const created = await saveSupplier(input)
  const option: SupplierOption = {
    id: created.id,
    code: created.code,
    name: created.name,
    shortName: created.shortName,
  }
  supplierOptions.value = [option, ...supplierOptions.value]
  sampleSupplierId.value = String(option.id)
  return option
}
async function loadSampleProducts() {
  if (sampleProducts.value.length || sampleLoading.value) return
  sampleLoading.value = true
  try {
    sampleProducts.value = await fetchSalesProducts()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    sampleLoading.value = false
  }
}
async function openQuickProduct(partNo = '') {
  productSelect.value?.blur()
  productFilter.value = ''
  quickDraft.value = { brandId: '', partNo: partNo.trim(), packageType: '' }
  quickOpen.value = true
  if (brands.value.length) return
  try {
    brands.value = await fetchBrandOptions()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}
/** 确认只把手工填写的产品加入本次入库，品牌与产品在确认入库时统一创建。 */
function applyQuickProduct() {
  const partNo = quickDraft.value.partNo.trim()
  const packageType = quickDraft.value.packageType.trim()
  const brandRaw = quickDraft.value.brandId.trim()
  if (!partNo) return ElMessage.warning('请填写型号')
  if (!brandRaw) return ElMessage.warning('请选择或输入品牌')
  if (!packageType) return ElMessage.warning('请填写封装')
  const brand = /^\d+$/.test(brandRaw)
    ? brands.value.find((item) => String(item.id) === brandRaw)
    : brands.value.find((item) => item.name === brandRaw)
  if (!brand && /^\d+$/.test(brandRaw)) return ElMessage.warning('品牌信息已失效，请重新选择')
  const id = `new-${crypto.randomUUID()}`
  pendingProducts.value[id] = {
    brandId: brand ? String(brand.id) : '',
    brandName: brand?.name || brandRaw,
    partNo,
    packageType,
  }
  const brandName = brand?.name || brandRaw
  const option: SalesProductOption = {
    id,
    code: id,
    supplierIds: [],
    supplierNames: '',
    brand: brandName,
    name: partNo,
    model: packageType,
    unit: '个',
    stock: 0,
    price: 0,
    tax: 13,
    cost: 0,
    estimatedCost: null,
    minCost: null,
    maxCost: null,
  }
  sampleProducts.value = [option, ...sampleProducts.value]
  if (!productIds.value.includes(id)) productIds.value = [...productIds.value, id]
  quickOpen.value = false
}
function filterQuickBrand(query: string) {
  quickBrandFilter.value = query
}
/** 输入完品牌直接关掉下拉时，把输入内容留在框里，确认入库时再建品牌。 */
function onQuickBrandVisible(visible: boolean) {
  if (visible) {
    quickBrandFilter.value = ''
    return
  }
  const query = quickBrandFilter.value.trim()
  quickBrandFilter.value = ''
  if (!query || /^\d+$/.test(quickDraft.value.brandId)) return
  const match = brands.value.find((brand) => brand.name === query)
  quickDraft.value.brandId = match ? String(match.id) : query
}
function onQuickBrandClear() {
  quickBrandFilter.value = ''
  quickDraft.value.brandId = ''
}
/**
 * 确认入库时统一落库：先建品牌（手工填的才建）和产品，再替换入库明细里的临时产品 ID。
 * 已建好的结果记在 pendingProducts 上，失败重试不会重复创建。
 */
async function resolveSampleProducts(): Promise<Map<string, string>> {
  const resolved = new Map<string, string>()
  for (const [tempId, draft] of Object.entries(pendingProducts.value)) {
    if (!productIds.value.includes(tempId)) continue
    if (draft.productId) {
      resolved.set(tempId, draft.productId)
      continue
    }
    let brandId = draft.brandId
    if (!brandId) {
      const created = await saveBrand({
        code: null,
        name: draft.brandName,
        manufacturer: null,
        enabled: true,
        remark: null,
      })
      brandId = String(created.id)
      draft.brandId = brandId
      brands.value = [
        { id: created.id, code: created.code, name: created.name, manufacturer: created.manufacturer },
        ...brands.value,
      ]
    }
    const productId = await saveProduct({
      brandId: Number(brandId),
      partNo: draft.partNo,
      packageType: draft.packageType,
      description: null,
      mpq: null,
    })
    draft.productId = String(productId)
    resolved.set(tempId, String(productId))
  }
  return resolved
}
function columns(product: MultiInboundProduct) {
  return inboundAllocationColumns(pendingLines.value, product.productId, orderIds.value)
}
function productLabel(product: MultiInboundProduct) {
  return [product.model, product.brand, product.packaging].filter(Boolean).join(' · ')
}
function filterProduct(query: string) {
  productFilter.value = query.trim()
}
function onCatalogVisible(visible: boolean) {
  if (!visible) productFilter.value = ''
}
/** 搜不到产品时直接回车，把输入的型号带进新建产品弹窗。 */
function onProductEnter(event: KeyboardEvent) {
  if (!isSampleInbound.value || event.isComposing || !productFilter.value) return
  if (visibleCatalog.value.length) return
  event.preventDefault()
  void openQuickProduct(productFilter.value)
}
function allocation(batch: MultiInboundBatch, product: MultiInboundProduct) {
  return columns(product).reduce(
    (sum, entry) => sum + (Number(batch.quantities[entry.line.id]) || 0),
    0,
  )
}
function orderQuantity(product: MultiInboundProduct, lineId: string) {
  return product.batches.reduce((sum, batch) => sum + (Number(batch.quantities[lineId]) || 0), 0)
}
const quantity = computed(() =>
  products.value.reduce(
    (sum, product) =>
      sum + product.batches.reduce((s, batch) => s + (Number(batch.quantity) || 0), 0),
    0,
  ),
)
const allocatedQuantity = computed(() =>
  products.value.reduce(
    (sum, product) => sum + product.batches.reduce((s, batch) => s + allocation(batch, product), 0),
    0,
  ),
)
function allocationLimit(
  batch: MultiInboundBatch,
  product: MultiInboundProduct,
  lineId: string,
  pending: number,
) {
  const current = Number(batch.quantities[lineId]) || 0
  return Math.max(
    0,
    Math.min(
      (Number(batch.quantity) || 0) - allocation(batch, product) + current,
      pending - orderQuantity(product, lineId) + current,
      100000000,
    ),
  )
}
function toggleOrder(id: string, selected: boolean) {
  orderIds.value = selected
    ? [...orderIds.value, id]
    : orderIds.value.filter((value) => value !== id)
  dirty.value = true
}
function addBatch(product: MultiInboundProduct) {
  product.batches.push(newBatch())
  dirty.value = true
}
function removeBatch(product: MultiInboundProduct, index: number) {
  if (product.batches.length > 1) {
    product.batches.splice(index, 1)
    dirty.value = true
  }
}
function summary(product: MultiInboundProduct) {
  return [
    '分配合计',
    '',
    product.batches
      .reduce((sum, batch) => sum + (Number(batch.quantity) || 0), 0)
      .toLocaleString('zh-CN'),
    ...columns(product).map(
      (entry) =>
        `${orderQuantity(product, entry.line.id).toLocaleString('zh-CN')} / ${entry.pending.toLocaleString('zh-CN')}`,
    ),
    product.batches
      .reduce((sum, batch) => sum + allocation(batch, product), 0)
      .toLocaleString('zh-CN'),
  ]
}
async function save() {
  if (saving.value) return
  try {
    if (!confirmed.value) return ElMessage.warning('请勾选入库确认')
    if (!receivedAt.value) return ElMessage.warning('请填写入库时间')
    if (!isSampleInbound.value && !photos.value.length)
      return ElMessage.warning('请上传收货回签')
    if (isSampleInbound.value && !sampleSupplierId.value.trim())
      return ElMessage.warning('请选择或输入供应商')
    saving.value = true
    let receipt: PurchaseReceipt
    if (isSampleInbound.value) {
      // 先按临时产品 ID 校验明细，避免建了品牌/产品之后才发现批次不合法。
      buildSampleInboundLines(products.value)
      const sampleSupplier = await resolveSampleSupplier()
      const resolvedIds = await resolveSampleProducts()
      const resolvedProducts = products.value.map((product) => {
        const resolvedId = resolvedIds.get(product.productId)
        return resolvedId ? { ...product, productId: resolvedId } : product
      })
      receipt = {
        id: crypto.randomUUID(),
        requestKey,
        code: '',
        inboundType: 'SAMPLE',
        supplierId: String(sampleSupplier.id),
        supplierName: sampleSupplier.name,
        orderId: '',
        orderIds: [],
        warehouse: '深圳盐田仓',
        lines: buildSampleInboundLines(resolvedProducts),
        quality: '合格',
        qualityNote: '',
        inspector: '',
        inspectionDepartment: '',
        inspectedAt: '',
        confirmed: confirmed.value,
        receivedAt: receivedAt.value,
        keeper: auth.user?.name || '入库员',
        department: auth.user?.department || '',
        photos: photos.value,
      }
    } else {
      if (!orderIds.value.length) throw Error('请选择采购单')
      const lines = buildMultiInboundLines(products.value, pendingLines.value, orderIds.value)
      const first = selectedOrders.value[0]!.order
      receipt = {
        id: crypto.randomUUID(),
        requestKey,
        code: '',
        inboundType: 'PURCHASE',
        orderId: first.id,
        orderIds: [...orderIds.value],
        warehouse: first.warehouse,
        lines,
        quality: '合格',
        qualityNote: '',
        inspector: '',
        inspectionDepartment: '',
        inspectedAt: '',
        confirmed: confirmed.value,
        receivedAt: receivedAt.value,
        keeper: auth.user?.name || '入库员',
        department: auth.user?.department || '',
        photos: photos.value,
      }
    }
    const created = await store.saveReceipt(receipt)
    if (pendingPhotos.value.length && created?.id) {
      let failed = 0
      for (const item of pendingPhotos.value) {
        try {
          await uploadOrderAttachment('INBOUND_ORDER', created.id, 'INBOUND_RECEIPT', item.file)
        } catch {
          failed++
        }
      }
      if (failed) ElMessage.warning(`${failed} 个收货回签文件上传失败，可在入库详情中重新上传`)
    }
    dirty.value = false
    ElMessage.success('入库成功')
    emit('saved')
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}
async function close(done?: () => void) {
  if (saving.value) return
  if (dirty.value) {
    try {
      await ElMessageBox.confirm('关闭后将丢失本次填写内容，是否继续？', '关闭入库单', {
        type: 'warning',
        confirmButtonText: '关闭',
        cancelButtonText: '继续填写',
      })
    } catch {
      return
    }
  }
  done?.()
  emit('close')
}
function onConfirmChange(value: boolean | string | number) {
  const checked = value === true || value === 'true'
  if (checked && !receivedAt.value)
    receivedAt.value = new Date().toLocaleString('sv-SE').slice(0, 19)
  if (!checked) receivedAt.value = ''
  dirty.value = true
}
async function removePhoto(photo: PurchaseReceipt['photos'][number]) {
  const index = photos.value.indexOf(photo)
  if (index >= 0) photos.value.splice(index, 1)
  const pendingIndex = pendingPhotos.value.findIndex(item => item.preview === photo)
  if (pendingIndex >= 0) pendingPhotos.value.splice(pendingIndex, 1)
  dirty.value = true
}
async function selectPhotos(files: File[]) {
  for (const file of files) {
    if (file.size > 10 * 1024 * 1024) {
      ElMessage.warning('单个收货回签不超过 10MB')
      continue
    }
    const url = await new Promise<string>((resolve, reject) => {
      const reader = new FileReader()
      reader.onload = () => resolve(String(reader.result))
      reader.onerror = reject
      reader.readAsDataURL(file)
    }).catch(() => '')
    if (!url) continue
    const preview = { name: file.name, url, type: 'INBOUND_RECEIPT' }
    photos.value.push(preview)
    pendingPhotos.value.push({ file, preview })
    dirty.value = true
  }
}
</script>

<template>
  <el-dialog
    :model-value="true"
    title="新增入库"
    width="min(1000px, 96vw)"
    top="3vh"
    :fullscreen="full"
    class="purchase-dialog multi-inbound-dialog"
    :close-on-click-modal="false"
    :before-close="close"
  >
    <template #header
      ><div class="multi-heading">
        <strong>新增入库</strong
        ><el-button
          text
          :icon="FullScreen"
          title="切换全屏"
          aria-label="切换全屏"
          @click="full = !full"
        /></div
    ></template>
    <h3 class='purchase-section multi-section-heading'>入库信息</h3>
    <el-form label-position='top' :disabled='saving' class='multi-inbound-info'>
      <el-form-item label='入库类型' required class='multi-inbound-own-row'>
        <el-select v-model='inboundType' aria-label='选择入库类型'>
          <el-option
            v-for='item in inboundTypes'
            :key='item.value'
            :label='item.label'
            :value='item.value'
          />
        </el-select>
      </el-form-item>
      <el-form-item v-if='isSampleInbound' label='供应商' required class='multi-inbound-own-row'>
        <el-select
          v-model='sampleSupplierId'
          filterable
          allow-create
          default-first-option
          clearable
          :loading='supplierLoading'
          :filter-method='filterSupplier'
          placeholder='选择或输入供应商名称'
          aria-label='选择或输入供应商名称'
          @visible-change='onSupplierVisible'
          @clear='onSupplierClear'
        >
          <el-option
            v-for='supplier in visibleSupplierOptions'
            :key='supplier.id'
            :label='supplierLabel(supplier)'
            :value='String(supplier.id)'
          />
        </el-select>
        <div class='multi-picker-hint'>
          手动输入的供应商将被新建，详细资料请在供应商档案中稍后维护。
        </div>
      </el-form-item>
    </el-form>
    <h3 class='purchase-section multi-section-heading'>
      入库产品与批次
      <small>
        {{ '已选 ' + products.length + ' 个产品' }}
      </small>
    </h3>
    <el-form
      v-loading='sampleLoading'
      label-position='top'
      :disabled='saving'
      class='multi-product-picker'
    >
      <el-form-item label='本次入库产品' required>
        <el-select
          ref='productSelect'
          v-model='productIds'
          multiple
          filterable
          clearable
          :filter-method='filterProduct'
          placeholder='选择入库产品'
          aria-label='选择入库产品'
          @visible-change='onCatalogVisible'
          @keydown.enter='onProductEnter'
        >
          <template v-if='isSampleInbound' #header>
            <div class='multi-create-option' @click='openQuickProduct(productFilter)'>
              还未添加产品？<span class='multi-create-option-action'>点击快速创建</span>
            </div>
          </template>
          <el-option
            v-for='product in visibleCatalog'
            :key='product.productId'
            :value='product.productId'
            :label='productLabel(product)'
          >
            <span class='multi-option-model'>{{ product.model }}</span>
            <span class='multi-option-meta'>{{ product.brand }} · {{ product.packaging }}</span>
            <span v-if='isPurchaseInbound' class='multi-option-pending'>待交 {{ (product.pending || 0).toLocaleString('zh-CN') }}</span>
          </el-option>
        </el-select>
        <div v-if='isSampleInbound' class='multi-picker-hint'>
          手动填写的产品将被新建，详细资料请在产品信息中稍后维护。
        </div>
      </el-form-item>
    </el-form>
    <el-empty v-if="!products.length" description="请选择入库产品" :image-size="52" />
    <div v-else class="multi-products">
      <section v-for="product in products" :key="product.productId" class="multi-product">
        <header class="multi-product-heading">
          <div>
            <strong>{{ product.model }}</strong
            ><span>{{ product.brand }}</span
            ><span :title="product.packaging">{{ product.packaging }}</span>
          </div>
          <el-button
            link
            type="primary"
            :icon="Plus"
            :disabled="saving"
            aria-label="添加产品批次"
            @click="addBatch(product)"
            >添加批次</el-button
          >
        </header>
        <el-table :data="product.batches" row-key="id" size="small" class="multi-batch-table">
          <el-table-column type="index" label="#" width="45" />
          <el-table-column min-width="160"
            ><template #header
              >Date Code<span v-if="isPurchaseInbound" class="multi-required"> *</span></template
            ><template #default="{ row }"
              ><el-input
                v-model="row.dateCode"
                maxlength="32"
                :required="isPurchaseInbound"
                :aria-required="isPurchaseInbound"
                aria-label="Date Code"
                :placeholder="isPurchaseInbound ? '原厂日期码' : '原厂日期码（选填）'"
                :disabled="saving"
                @input="dirty = true" /></template
          ></el-table-column>
          <el-table-column min-width="205"
            ><template #header
              >Lot Code<span v-if="isPurchaseInbound" class="multi-required"> *</span></template
            ><template #default="{ row }"
              ><el-input
                v-model="row.lotCode"
                maxlength="64"
                :required="isPurchaseInbound"
                :aria-required="isPurchaseInbound"
                aria-label="Lot Code"
                :placeholder="isPurchaseInbound ? '原厂批次号' : '原厂批次号（选填）'"
                :disabled="saving"
                @input="dirty = true" /></template
          ></el-table-column>
          <el-table-column width="180" align="right"
            ><template #header>入库数量<span class="multi-required"> *</span></template
            ><template #default="{ row }"
              ><el-input-number
                v-model="row.quantity"
                :min="1"
                :max="100000000"
                :step="100"
                :precision="0"
                controls-position="right"
                placeholder="入库数量"
                aria-label="批次入库数量"
                :disabled="saving"
                @change="dirty = true" /></template
          ></el-table-column>
          <el-table-column v-if="isPurchaseInbound" label="已分配数量" width="125" align="right"
            ><template #default="{ row }">{{
              allocation(row, product).toLocaleString('zh-CN')
            }}</template></el-table-column
          >
          <el-table-column width="48" align="center"
            ><template #default="{ $index }"
              ><el-tooltip :content="product.batches.length <= 1 ? '至少保留一个批次' : '删除批次'"
                ><el-button
                  text
                  :icon="Delete"
                  aria-label="删除产品批次"
                  :disabled="saving || product.batches.length <= 1"
                  @click="removeBatch(product, $index)" /></el-tooltip></template
          ></el-table-column>
        </el-table>
      </section>
    </div>
    <template v-if="isPurchaseInbound">
    <h3 class="purchase-section multi-section-heading">
      采购单与数量分配
      <small
        >已选 {{ orderIds.length }} / {{ candidates.length }} 张{{ supplierId ? ' · ' + supplier : '' }}</small
      >
    </h3>
    <el-table
      :data="candidates"
      row-key="order.id"
      size="small"
      class="multi-order-table"
      :empty-text="products.length ? '没有匹配的待入库采购单' : '请选择入库产品'"
    >
      <el-table-column width="44" align="center"
        ><template #default="{ row }"
          ><el-tooltip
            :disabled="!supplierId || row.order.supplierId === supplierId"
            content="同一入库单只能选择同一供应商"
            ><el-checkbox
              :model-value="orderIds.includes(row.order.id)"
              :disabled="saving || (!!supplierId && row.order.supplierId !== supplierId)"
              :aria-label="'选择采购单 ' + row.order.code"
              @change="toggleOrder(row.order.id, !!$event)" /></el-tooltip></template
      ></el-table-column>
      <el-table-column label="采购单号" min-width="145"
        ><template #default="{ row }">{{ row.order.code }}</template></el-table-column
      >
      <el-table-column label="供应商" min-width="100"
        ><template #default="{ row }"
          ><span :title="purchaseSupplierName(row.order)">{{
            row.order.supplierShortName || purchaseSupplierName(row.order)
          }}</span></template
        ></el-table-column
      >
      <el-table-column label="采购日期" width="115"
        ><template #default="{ row }">{{ row.order.signed }}</template></el-table-column
      >
      <el-table-column label="匹配产品 / 待交数量" min-width="225"
        ><template #default="{ row }"
          ><div class="multi-matched-products">
            <span v-for="entry in row.matches" :key="entry.line.id"
              >{{ entry.line.model }} <b>{{ entry.pending.toLocaleString('zh-CN') }}</b></span
            >
          </div></template
        ></el-table-column
      >
    </el-table>
    <el-empty v-if="!selectedOrders.length" description="请选择采购单" :image-size="52" />
    <div v-else class="multi-products multi-allocation-products">
      <section v-for="product in products" :key="product.productId" class="multi-product">
        <header class="multi-product-heading">
          <div>
            <strong>{{ product.model }}</strong
            ><span>{{ product.brand }}</span
            ><span>{{ product.packaging }}</span>
          </div>
        </header>
        <el-table
          v-if="columns(product).length"
          :data="product.batches"
          row-key="id"
          size="small"
          class="multi-allocation-table"
          show-summary
          :summary-method="() => summary(product)"
        >
          <el-table-column label="Date Code" min-width="115"
            ><template #default="{ row }">{{ row.dateCode || '—' }}</template></el-table-column
          >
          <el-table-column label="Lot Code" min-width="145"
            ><template #default="{ row }">{{ row.lotCode || '—' }}</template></el-table-column
          >
          <el-table-column label="入库数量" width="100" align="right"
            ><template #default="{ row }">{{
              (Number(row.quantity) || 0).toLocaleString('zh-CN')
            }}</template></el-table-column
          >
          <el-table-column
            v-for="entry in columns(product)"
            :key="entry.line.id"
            min-width="175"
            align="right"
            ><template #header
              ><div class="multi-allocation-order">
                <span>{{ entry.order.code }}</span
                ><small
                  :class="{ 'is-over': orderQuantity(product, entry.line.id) > entry.pending }"
                  >已分配 {{ orderQuantity(product, entry.line.id).toLocaleString('zh-CN') }} / 待交
                  {{ entry.pending.toLocaleString('zh-CN') }}</small
                >
              </div></template
            ><template #default="{ row }"
              ><el-input-number
                v-model="row.quantities[entry.line.id]"
                :min="0"
                :max="allocationLimit(row, product, entry.line.id, entry.pending)"
                :step="100"
                :precision="0"
                controls-position="right"
                placeholder="0"
                :disabled="saving || !row.quantity"
                :aria-label="`${product.model} ${entry.order.code} 入库数量`"
                @change="dirty = true" /></template
          ></el-table-column>
          <el-table-column label="已分配" width="100" align="right"
            ><template #default="{ row }"
              ><b :class="{ 'is-over': allocation(row, product) > (Number(row.quantity) || 0) }">{{
                allocation(row, product).toLocaleString('zh-CN')
              }}</b></template
            ></el-table-column
          >
        </el-table>
        <div v-else class="multi-unmatched">该产品尚未选择可入库的采购单</div>
      </section>
    </div>
    </template>
    <h3 class="purchase-section multi-section-heading">入库确认</h3>
    <div class="multi-inbound-confirm">
      <div class="multi-inbound-confirm-field">
        <span>入库确认</span>
        <el-checkbox
          v-model="confirmed"
          :disabled="saving"
          aria-label="入库确认"
          @change="onConfirmChange"
        />
      </div>
      <div class="multi-inbound-confirm-field multi-inbound-confirm-time">
        <span>入库时间</span>
        <el-date-picker
          v-model="receivedAt"
          type="datetime"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm:ss"
          :clearable="false"
          :disabled="saving || !confirmed"
          placeholder="勾选后自动填写当前时间"
          aria-label="入库时间"
        />
      </div>
    </div>
    <p class="purchase-tip">
      {{
        isSampleInbound
          ? '收货记录为选填，可上传收货照片，支持 PDF、图片等格式。'
          : '收货回签为必传，支持 PDF、图片等格式。'
      }}
    </p>
    <AttachmentTiles
      :attachments="photos"
      :types="inboundReceiptTypes"
      :uploadable="!saving"
      :removable="!saving"
      @upload="selectPhotos"
      @remove="removePhoto"
    />
    <template #footer
      ><span class="multi-footer-total"
        >{{ products.length }} 个产品 ·
        {{ isSampleInbound ? '样品入库' : orderIds.length + ' 张采购单' }} ·
        <b>{{ quantity.toLocaleString('zh-CN') }}</b> 件</span
      ><el-button :disabled="saving" @click="close()">取消</el-button
      ><el-button
        type="primary"
        :disabled="!products.length || (!isSampleInbound && orderIds.length < 1)"
        :loading="saving"
        @click="save"
        >确认入库</el-button
      ></template
    >
  </el-dialog>
  <el-dialog
    v-model="quickOpen"
    title="新建样品产品"
    width="min(460px, 94vw)"
    append-to-body
    :close-on-click-modal="false"
    class="purchase-dialog"
  >
    <el-form label-position="top">
      <el-form-item label="型号" required>
        <el-input
          v-model="quickDraft.partNo"
          maxlength="64"
          show-word-limit
          placeholder="如 ET7303Y"
        />
      </el-form-item>
      <el-form-item label="品牌" required>
        <el-select
          v-model="quickDraft.brandId"
          filterable
          allow-create
          default-first-option
          clearable
          :filter-method="filterQuickBrand"
          placeholder="选择或输入品牌名称"
          style="width: 100%"
          @visible-change="onQuickBrandVisible"
          @clear="onQuickBrandClear"
        >
          <el-option
            v-for="brand in visibleBrands"
            :key="brand.id"
            :label="brand.name"
            :value="String(brand.id)"
          />
        </el-select>
        <div class="multi-picker-hint">手动输入的品牌将被新建，详细资料请在品牌管理中稍后维护。</div>
      </el-form-item>
      <el-form-item label="封装" required>
        <el-input v-model="quickDraft.packageType" maxlength="64" placeholder="如 QFN14" />
      </el-form-item>
      <p class="purchase-tip">
        确认后加入本次入库；品牌与产品在点「确认入库」时统一创建，详细资料可在产品信息中稍后补全。
      </p>
    </el-form>
    <template #footer>
      <el-button @click="quickOpen = false">取消</el-button>
      <el-button type="primary" @click="applyQuickProduct">确认</el-button>
    </template>
  </el-dialog>
</template>


<style scoped>
.multi-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-right: 25px;
}
.multi-heading strong {
  font-size: 17px;
}
.multi-inbound-info {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  column-gap: 16px;
}
.multi-inbound-info .el-form-item {
  margin-bottom: 10px;
}
/* 独占一行但保持原来的半栏宽度 */
.multi-inbound-info .multi-inbound-own-row {
  grid-column: 1;
}
.multi-inbound-info :deep(.el-date-editor) {
  width: 100%;
}
.multi-section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.multi-section-heading small {
  color: #8b95a3;
  font-size: 12px;
  font-weight: 400;
}
.multi-product-picker .el-form-item {
  margin-bottom: 12px;
}
.multi-product-picker .el-select {
  width: 100%;
}
.multi-picker-hint {
  margin: 4px 0 0;
  color: #8b95a3;
  font-size: 12px;
  line-height: 1.5;
}
.multi-create-option {
  display: flex;
  align-items: center;
  gap: 2px;
  color: #606266;
  font-size: 13px;
  cursor: pointer;
}
.multi-create-option-action {
  color: var(--el-color-primary);
}
.multi-create-option:hover .multi-create-option-action {
  text-decoration: underline;
}
.multi-option-model {
  display: inline-block;
  min-width: 110px;
  margin-right: 12px;
}
.multi-option-meta {
  color: #84909e;
  font-size: 12px;
}
.multi-option-pending {
  margin-left: 16px;
  color: #638274;
  font-size: 12px;
}
.multi-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 30px;
  padding: 4px 0 14px;
  border-bottom: 1px solid #e7ebef;
  font-size: 13px;
  color: #7e8895;
}
.multi-meta label {
  display: flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
}
.multi-meta b {
  color: #344152;
  margin-left: 8px;
  font-weight: 600;
}
.multi-meta :deep(.el-date-editor) {
  flex: 0 0 210px;
  width: 210px;
}
.multi-meta .multi-total {
  color: #268a70;
  font-size: 17px;
}
.multi-section-title {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  font-size: 14px;
  color: #344152;
  margin: 20px 0 10px;
}
.multi-section-title small {
  font-size: 12px;
  color: #8b95a3;
  font-weight: 400;
}
.multi-products {
  border: 1px solid #e0e6ed;
  border-radius: 4px;
  overflow: hidden;
}
.multi-product + .multi-product {
  border-top: 1px solid #dce2e9;
}
.multi-product-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 7px 12px;
  min-height: 43px;
  box-sizing: border-box;
  background: #f4f7fa;
}
.multi-product-heading > div {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 16px;
  min-width: 0;
}
.multi-product-heading strong {
  font-size: 14px;
  color: #344152;
}
.multi-product-heading span {
  font-size: 12px;
  color: #7b8695;
}
.multi-product-heading .el-button {
  flex-shrink: 0;
}
.multi-required,
.is-over {
  color: #dd5b58;
}
.multi-products :deep(th.el-table__cell),
.multi-order-table :deep(th.el-table__cell) {
  background: #fff;
  color: #7b8795;
  font-weight: 500;
}
.multi-products :deep(td.el-table__cell) {
  height: 45px;
}
.multi-products :deep(.el-table__inner-wrapper::before) {
  display: none;
}
.multi-order-table {
  border: 1px solid #e0e6ed;
  border-radius: 4px;
}
.multi-order-table :deep(.el-checkbox) {
  height: 28px;
}
.multi-matched-products {
  display: flex;
  gap: 6px 18px;
  flex-wrap: wrap;
  font-size: 12px;
}
.multi-matched-products b {
  color: #638274;
  margin-left: 6px;
}
.multi-allocation-order {
  display: flex;
  flex-direction: column;
  line-height: 20px;
}
.multi-allocation-order small {
  font-size: 11px;
  font-weight: 400;
}
.multi-products :deep(.el-input-number) {
  width: 146px;
}
.multi-unmatched {
  padding: 14px 12px;
  color: #b08150;
  font-size: 12px;
}
.multi-photo-actions {
  display: flex;
  gap: 16px;
  font-size: 13px;
  color: #52759a;
}
.multi-photo-actions label {
  display: flex;
  align-items: center;
  gap: 5px;
  cursor: pointer;
}
.multi-photo-actions input {
  display: none;
}
.multi-photos {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}
.multi-photos > div {
  display: flex;
  align-items: flex-start;
}
.multi-photos .el-image {
  width: 64px;
  height: 64px;
  border-radius: 4px;
}
.multi-inbound-confirm {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px 40px;
  padding: 2px 0 8px;
}
.multi-inbound-confirm-field {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: #7a8291;
}
.multi-inbound-confirm-field > span {
  white-space: nowrap;
}
.multi-inbound-confirm-time :deep(.el-date-editor) {
  width: 210px;
}
.multi-footer-total {
  float: left;
  line-height: 32px;
  color: #8a95a3;
  font-size: 12px;
}
.multi-footer-total b {
  color: #268a70;
}
@media (max-width: 650px) {
  .multi-inbound-info {
    grid-template-columns: 1fr;
  }
  .multi-meta {
    gap: 12px;
  }
  .multi-product-heading {
    align-items: flex-start;
  }
  .multi-footer-total {
    float: none;
    display: block;
    text-align: left;
  }
  .multi-option-meta,
  .multi-option-pending {
    display: none;
  }
}
</style>
