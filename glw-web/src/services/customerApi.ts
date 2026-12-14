import { apiRequest } from './api'
import { fetchAllPages, type PageResponse } from './salesApiData'
import { defaultAddressText } from '../domain/addresses'
import { parseContacts, primaryContact } from '../domain/contacts'

interface CustomerResponse {
  id: number
  name: string
  shortName?: string | null
  address?: string | null
  deliveryAddresses?: string | null
  contact?: string | null
  contactPhone?: string | null
  contacts?: string | null
  settleType?: string | null
}

export interface CustomerOption {
  id: string
  name: string
  shortName: string
  /** 客户办公地址。 */
  address: string
  /** 默认收货地址，出库单、发货单默认带出。 */
  deliveryAddress: string
  /** 默认联系人姓名。 */
  contact: string
  /** 默认联系人电话。 */
  phone: string
  settlement: string
}

export async function fetchCustomerOptions(): Promise<CustomerOption[]> {
  const rows = await fetchAllPages((pageNo, pageSize) => apiRequest<PageResponse<CustomerResponse>>(
    '/customer/list', { method: 'POST', body: JSON.stringify({ pageNo, pageSize }) },
  ))
  const settlements: Record<string, string> = { CASH: '现金', MONTHLY: '月结', PREPAID: '预付', COD: '货到付款' }
  return rows.map(row => {
    const contact = primaryContact(parseContacts(row.contacts, row.contact, row.contactPhone))
    return {
      id: String(row.id), name: row.name, shortName: row.shortName || '',
      address: row.address || '',
      deliveryAddress: defaultAddressText(row.deliveryAddresses),
      contact: contact.contact, phone: contact.phone,
      settlement: row.settleType ? settlements[row.settleType] || row.settleType : '—',
    }
  })
}
