/** 客户/供应商多联系人：后端以 JSON 数组字符串保存，可指定一个默认联系人。 */
export interface ContactEntry {
  contact: string
  phone: string
  default: boolean
}

/** 解析联系人列表；旧数据没有 JSON 时用 contact/contactPhone 兜底。 */
export function parseContacts(
  raw?: string | null,
  fallbackContact?: string | null,
  fallbackPhone?: string | null,
): ContactEntry[] {
  if (raw) {
    try {
      const list = JSON.parse(raw)
      if (Array.isArray(list)) {
        const entries = list
          .filter((item) => item && (item.contact || item.phone))
          .map((item) => ({
            contact: String(item.contact ?? ''),
            phone: String(item.phone ?? ''),
            default: item.default === true,
          }))
        if (entries.length) {
          // 旧数据没有 default 标记时，默认第一个联系人
          if (!entries.some((item) => item.default)) entries[0]!.default = true
          return entries
        }
      }
    } catch {
      // 格式异常时走兜底
    }
  }
  if (fallbackContact || fallbackPhone)
    return [{ contact: fallbackContact || '', phone: fallbackPhone || '', default: true }]
  return []
}

/** 序列化联系人列表；没有有效联系人时返回 null，保证可以清空。 */
export function serializeContacts(list: ContactEntry[]): string | null {
  const entries = list
    .map((item) => ({ contact: item.contact.trim(), phone: item.phone.trim(), default: item.default }))
    .filter((item) => item.contact || item.phone)
  if (!entries.length) return null
  if (!entries.some((item) => item.default)) entries[0]!.default = true
  return JSON.stringify(entries)
}

/** 默认联系人（没有标记时取第一条），同步到旧的 contact/contactPhone 字段。 */
export function primaryContact(list: ContactEntry[]): ContactEntry {
  const entries = list.filter((item) => item.contact.trim() || item.phone.trim())
  return entries.find((item) => item.default) ?? entries[0] ?? { contact: '', phone: '', default: true }
}
