/** 客户/供应商多联系人：后端以 JSON 数组字符串保存。 */
export interface ContactEntry {
  contact: string
  phone: string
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
          .map((item) => ({ contact: String(item.contact ?? ''), phone: String(item.phone ?? '') }))
        if (entries.length) return entries
      }
    } catch {
      // 格式异常时走兜底
    }
  }
  if (fallbackContact || fallbackPhone)
    return [{ contact: fallbackContact || '', phone: fallbackPhone || '' }]
  return []
}

/** 序列化联系人列表；没有有效联系人时返回 null，保证可以清空。 */
export function serializeContacts(list: ContactEntry[]): string | null {
  const entries = list
    .map((item) => ({ contact: item.contact.trim(), phone: item.phone.trim() }))
    .filter((item) => item.contact || item.phone)
  return entries.length ? JSON.stringify(entries) : null
}

/** 第一条联系人，同步到旧的 contact/contactPhone 字段。 */
export function primaryContact(list: ContactEntry[]): ContactEntry {
  return list.find((item) => item.contact.trim() || item.phone.trim()) ?? { contact: '', phone: '' }
}
