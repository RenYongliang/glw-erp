import { apiRequest } from './api'
import { fetchAllPages, type PageResponse } from './salesApiData'

export interface SupplierOption {
  id: number
  code: string | null
  name: string
  shortName: string | null
}
export interface SupplierRecord {
  id: number
  version: number
  code: string | null
  name: string
  shortName: string | null
  category: string | null
  enabled: boolean
  address: string | null
  shippingAddresses: string | null
  contact: string | null
  contactPhone: string | null
  contacts: string | null
  taxNo: string | null
  bankName: string | null
  bankAccount: string | null
  accountName: string | null
  paymentTerms: string | null
  remark: string | null
  brands: string[]
}
export interface SupplierBrandRecord {
  id: number
  version: number
  supplierId: number
  supplierName: string
  brandId: number
  brandName: string
  remark: string | null
}
export interface SupplierProductRecord {
  id: number
  version: number
  supplierId: number
  supplierName: string
  productId: number
  brand: string | null
  partNo: string
  packageType: string | null
  description: string | null
  mpq: number | null
  supplierPartNo: string | null
  isPrimary: boolean
}
export interface SupplierProductInput {
  supplierId: number
  productId: number
  supplierPartNo?: string | null
}
export type SupplierInput = Omit<SupplierRecord, 'id' | 'version' | 'brands'> & { version?: number }
export type SupplierBrandInput = Omit<
  SupplierBrandRecord,
  'id' | 'version' | 'supplierName' | 'brandName'
> & { version?: number }

export const fetchSuppliers = () =>
  fetchAllPages((pageNo, pageSize) =>
    apiRequest<PageResponse<SupplierRecord>>('/supplier/list', {
      method: 'POST',
      body: JSON.stringify({ pageNo, pageSize }),
    }),
  )
export const fetchSupplierOptions = () => apiRequest<SupplierOption[]>('/supplier/options')
export const fetchSupplierBrands = (supplierId?: number) =>
  apiRequest<SupplierBrandRecord[]>(
    `/supplier-brand/list${supplierId ? `?supplierId=${supplierId}` : ''}`,
  )
export function saveSupplier(input: SupplierInput, id?: number) {
  return apiRequest<SupplierRecord>(`/supplier${id ? '/' + id : ''}`, {
    method: id ? 'PUT' : 'POST',
    body: JSON.stringify(input),
  })
}
export function saveSupplierBrand(input: SupplierBrandInput, id?: number) {
  return apiRequest<SupplierBrandRecord>(`/supplier-brand${id ? '/' + id : ''}`, {
    method: id ? 'PUT' : 'POST',
    body: JSON.stringify(input),
  })
}
export function deleteSupplierRecord(row: { id: number; version: number }) {
  return apiRequest<void>(`/supplier/${row.id}?version=${row.version}`, { method: 'DELETE' })
}
export function deleteSupplierBrand(row: { id: number; version: number }) {
  return apiRequest<void>(`/supplier-brand/${row.id}?version=${row.version}`, { method: 'DELETE' })
}

export function fetchSupplierProducts(supplierId?: number, keyword?: string) {
  const params = new URLSearchParams()
  if (supplierId) params.set('supplierId', String(supplierId))
  if (keyword) params.set('keyword', keyword)
  const query = params.toString()
  return apiRequest<SupplierProductRecord[]>(`/supplier-product/list${query ? '?' + query : ''}`)
}
export function saveSupplierProduct(input: SupplierProductInput) {
  return apiRequest<SupplierProductRecord>('/supplier-product', {
    method: 'POST',
    body: JSON.stringify(input),
  })
}
export function deleteSupplierProduct(row: { id: number; version: number }) {
  return apiRequest<void>(`/supplier-product/${row.id}?version=${row.version}`, {
    method: 'DELETE',
  })
}
