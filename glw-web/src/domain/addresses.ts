/** 客户收货地址 / 供应商发货地址：后端以 JSON 数组字符串保存。 */
export interface AddressEntry {
  address: string
  default: boolean
}

/** 解析后端存的 JSON 列表；格式异常时按空列表处理，保证旧数据也能打开。 */
export function parseAddresses(raw?: string | null): AddressEntry[] {
  if (!raw) return []
  try {
    const list = JSON.parse(raw)
    if (!Array.isArray(list)) return []
    const entries = list
      .filter((item) => item && typeof item.address === 'string' && item.address.trim())
      .map((item) => ({ address: String(item.address), default: item.default === true }))
    if (entries.length && !entries.some((item) => item.default)) entries[0]!.default = true
    return entries
  } catch {
    return []
  }
}

/** 序列化为后端字段；没有有效地址时返回 null，保证可以清空。 */
export function serializeAddresses(list: AddressEntry[]): string | null {
  const entries = list
    .map((item) => ({ address: item.address.trim(), default: item.default }))
    .filter((item) => item.address)
  if (!entries.length) return null
  if (!entries.some((item) => item.default)) entries[0]!.default = true
  return JSON.stringify(entries)
}

/** 默认地址文本，列表或列展示用。 */
export function defaultAddressText(raw?: string | null): string {
  const entries = parseAddresses(raw)
  return entries.find((item) => item.default)?.address || entries[0]?.address || ''
}
