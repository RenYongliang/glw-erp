import { apiRequest } from './api'
import { fetchAllPages, type PageResponse } from './salesApiData'
import { toSalesProductOption, toProductCostBatch, type ProductOptionResponse, type ProductCostBatchResponse } from './productApiData'

/** 产品信息列表行：主数据加当前正库存的成本参考。 */
export interface ProductRow {
  id: number
  brandId: number
  brand: string | null
  partNo: string
  packageType: string | null
  description: string | null
  mpq: number | null
  version: number
  supplierIds: number[]
  supplierNames: string
  stockQuantity: number
  estimatedCost: number | string | null
  minCost: number | string | null
  maxCost: number | string | null
}
export interface ProductQuery {
  pageNo: number
  pageSize: number
  keyword?: string
}
export interface ProductSaveInput {
  brandId: number
  partNo: string
  packageType: string | null
  description: string | null
  mpq: number | null
}

export function fetchProductPage(query: ProductQuery) {
  return apiRequest<PageResponse<ProductRow>>('/product/list', {
    method: 'POST',
    body: JSON.stringify(query),
  })
}
export interface ProductUpdateInput {
  brandId: number
  partNo: string
  packageType: string | null
  description: string | null
  mpq: number | null
  version: number
}

export function saveProduct(input: ProductSaveInput) {
  return apiRequest<number>('/product', { method: 'POST', body: JSON.stringify(input) })
}

/** 供应商商品维护时选择产品用。 */
export function fetchAllProducts() {
  return fetchAllPages((pageNo, pageSize) => fetchProductPage({ pageNo, pageSize }))
}
export function updateProduct(id: number, input: ProductUpdateInput) {
  return apiRequest<number>(`/product/${id}`, { method: 'PUT', body: JSON.stringify(input) })
}

export async function fetchSalesProducts() {
  const rows = await fetchAllPages((pageNo, pageSize) => apiRequest<PageResponse<ProductOptionResponse>>(
    '/product/list', { method: 'POST', body: JSON.stringify({ pageNo, pageSize }) },
  ))
  return rows.map(toSalesProductOption)
}

export async function fetchProductCostBatches(productId: string) {
  const rows = await apiRequest<ProductCostBatchResponse[]>(`/product/${encodeURIComponent(productId)}/cost-batches`)
  return rows.map(toProductCostBatch)
}
