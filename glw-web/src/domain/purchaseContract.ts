import {
  chineseMoney,
  purchaseContact,
  purchasePhone,
  purchaseSupplierName,
  roundMoney,
  type PurchaseOrder,
} from './purchase'
import { deliveryNotePdf } from './deliveryNote'

/** 需方（我方）抬头，与财务对账单抬头保持一致。 */
const BUYER = {
  name: '深圳光联微电子有限公司',
  englishName: 'ShenzhenGuanglianMicroelectronics Co.,Ltd',
  contact: '黄宇',
  phone: '13713956403',
  address: '深圳福田区中电信息大厦东座1211-1215',
}

const TERMS = [
  '卖方须负责将产品送到交货地点并卸货到买方指定区域，卖方应独自承担一切有关送货的费用，并承担从发货至买方正式收货期间的一切风险',
  '买方收货后，如发现产品质量不合格或无法满足买方需求，买方有权要求退换货，卖方应自接到买方通知之日起五个工作日内前往买方收货地办理退换货手续，相关费用由卖方承担。',
  '卖方保证交货品质，由于产品品质不良引起的损失由卖方承担，如产品不符合质量要求，因急需使用，买方可对产品进行挑选或加工处理，由此产生的费用由卖方承担',
  '卖方收到订单后需签字盖章后回传。',
  'Date Code要求：2年以内',
  '此订单经双方签字盖章后生效，传真复印件同样有效。',
  '请在3个工作日内签字盖章回传本订单，否则视为默认本订单',
]

const W = 794
const H = 1123
const MARGIN_LEFT = 72
const MARGIN_RIGHT = 88
const CONTENT_WIDTH = W - MARGIN_LEFT - MARGIN_RIGHT
const CONTENT_CENTER = MARGIN_LEFT + CONTENT_WIDTH / 2
const TABLE_LEFT = MARGIN_LEFT
const TABLE_RIGHT = W - MARGIN_RIGHT
// 与真实 PDF 表格逐列测量后按比例换算的列宽（总和 634）。
const COLUMNS = [
  { key: 'index', label: '序号', width: 25 },
  { key: 'name', label: '品名', width: 57 },
  { key: 'spec', label: '规格', width: 99 },
  { key: 'quantity', label: '数量', width: 54 },
  { key: 'unit', label: '单位', width: 32 },
  { key: 'tax', label: '税率', width: 40 },
  { key: 'price', label: '单价（含税）', width: 60 },
  { key: 'amount', label: '合计', width: 75 },
  { key: 'delivery', label: '交付日期', width: 68 },
  { key: 'remark', label: '备注', width: 124 },
] as const
const FIRST_SIX_WIDTH = COLUMNS.slice(0, 6).reduce((sum, column) => sum + column.width, 0)
const SUMMARY_DIVIDER = TABLE_LEFT + FIRST_SIX_WIDTH

type ContractLine = PurchaseOrder['lines'][number]
type ContractRow = {
  index: string
  name: string
  spec: string
  quantity: number
  unit: string
  tax: string
  price: number
  amount: number
  delivery: string
  remark: string
}

const qtyText = (value: number) => Number(value).toLocaleString('zh-CN')
const amountText = (value: number) =>
  Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })
const priceText = (value: number) =>
  Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 4 })

/** 合同单价统一按含税口径展示；未税订单按税率换算。 */
function taxIncludedPrice(order: PurchaseOrder, line: ContractLine) {
  const price = Number(line.price || 0)
  const tax = Number(line.tax || 0)
  const value = order.taxIncluded === false ? price * (1 + tax / 100) : price
  return Math.round((value + Number.EPSILON) * 10000) / 10000
}

export function purchaseContractData(order: PurchaseOrder) {
  const lines: ContractRow[] = order.lines.map((line, index) => {
    const price = taxIncludedPrice(order, line)
    const quantity = Number(line.quantity || 0)
    return {
      index: String(index + 1),
      // 产品主数据当前没有单独的品名/分类字段，芯片分销合同按集成电路展示。
      name: '集成电路',
      spec: line.model?.trim() || '',
      quantity,
      unit: 'pcs',
      tax: `${line.tax ?? 0}%`,
      price,
      amount: roundMoney(price * quantity),
      delivery: line.delivery || order.delivery || '',
      remark: line.remark?.trim() || '',
    }
  })
  const gross = roundMoney(lines.reduce((sum, line) => sum + line.amount, 0))
  const total = Math.max(0, roundMoney(gross - Math.max(0, Number(order.discount) || 0)))
  const supplierName = purchaseSupplierName(order) || '—'
  const brands = [...new Set(order.lines.map((line) => line.brand?.trim()).filter(Boolean))]
  return {
    number: order.code || '待生成（草稿）',
    date: order.signed || '',
    currency: 'RMB',
    supplierCompany:
      brands.length && !brands.every((brand) => supplierName.includes(brand!))
        ? `${supplierName}(${brands.join('/')})`
        : supplierName,
    supplierContact: order.contact?.trim() || purchaseContact(order) || '—',
    supplierPhone: order.phone?.trim() || purchasePhone(order) || '—',
    supplierAddress: order.supplierAddress?.trim() || '—',
    buyer: BUYER,
    rows: lines,
    quantity: lines.reduce((sum, line) => sum + line.quantity, 0),
    total,
    uppercase: chineseMoney(total),
    // 合同付款方式只取供应商档案；未维护时保持空白，不回退订单备注。
    payment: order.supplierPaymentTerms?.trim() || '',
    deliveryAddress: BUYER.address,
    terms: TERMS,
  }
}

type Contract = ReturnType<typeof purchaseContractData>
const emptyRow: ContractRow = {
  index: '',
  name: '',
  spec: '',
  quantity: 0,
  unit: '',
  tax: '',
  price: 0,
  amount: 0,
  delivery: '',
  remark: '',
}
const atLeastFour = (rows: ContractRow[]) => {
  const result = [...rows]
  while (result.length < 4) result.push(emptyRow)
  return result
}
const escape = (value: unknown) =>
  String(value ?? '').replace(
    /[&<>"']/g,
    (char) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[char]!,
  )

export const purchaseContractStyles = `
 .purchase-contract-paper { box-sizing:border-box; width:${W}px; min-height:${H}px; padding:96px ${MARGIN_RIGHT}px 30px ${MARGIN_LEFT}px; margin:0 auto 20px; background:#fff; color:#111; font:11px/1.6 "SimSun","宋体",serif; }
 .purchase-contract-paper * { box-sizing:border-box; }
 .contract-head { position:relative; height:125px; }
 .contract-company { padding-top:8px; text-align:center; }
 .contract-company .cn { font-size:25.5px; font-weight:700; line-height:28px; letter-spacing:1px; }
 .contract-company .en { margin-top:2px; font-size:10.5px; line-height:12px; }
 .contract-company .title { margin-top:12px; font-size:18.5px; font-weight:700; line-height:22px; letter-spacing:5px; }
 .contract-meta { position:absolute; left:${518 - MARGIN_LEFT}px; top:89px; text-align:left; font-size:11.5px; line-height:18px; }
 .contract-parties { display:grid; grid-template-columns:1fr 1fr; gap:0 20px; font-size:11px; line-height:20px; }
 .contract-parties .party-label { font-size:11.5px; font-weight:700; }
 .contract-parties .party-line { overflow-wrap:anywhere; }
 .contract-lines { width:100%; margin-top:4px; border-collapse:collapse; table-layout:fixed; font-size:11px; }
 .contract-lines th,.contract-lines td { padding:0; border:1px solid #111; text-align:center; vertical-align:middle; overflow-wrap:anywhere; }
 .contract-lines th { height:35px; font-weight:400; line-height:13px; white-space:nowrap; }
 .contract-lines tr.data-row td { height:32px; }
 .contract-lines tr.summary-row td { height:41px; text-align:left; line-height:18px; }
 .contract-lines tr.payment-row td { height:40px; text-align:left; line-height:18px; }
 .contract-lines tr.notes-row td { height:149px; text-align:left; }
 .contract-lines tr.notes-row td.notes-label { text-align:center; vertical-align:middle; white-space:nowrap; }
 .contract-lines td.notes { padding:4px 6px; font-size:11px; line-height:1.62; }
 .contract-signatures { display:flex; justify-content:space-between; margin-top:24px; padding-right:52px; font-size:11.5px; }
 @media print { @page {size:A4 portrait;margin:0;} body {margin:0;} .purchase-contract-paper {width:210mm;min-height:297mm;margin:0;padding:25mm 23mm 8mm 19mm;box-shadow:none;} }
`

/** 表头“单价（含税）”在真实合同中为两行。 */
function headerCell(label: string) {
  return label === '单价（含税）' ? '单价<br>（含税）' : escape(label)
}

export function purchaseContractHtml(order: PurchaseOrder): { html: string; pages: number } {
  const data = purchaseContractData(order)
  const rows = atLeastFour(data.rows)
  const widthPercent = (width: number) => `${((width / CONTENT_WIDTH) * 100).toFixed(4)}%`
  const terms = data.terms
    .map((term, index) => `<div>${index + 1}.${escape(term)}</div>`)
    .join('')
  const html = `<section class="purchase-contract-paper">
    <div class="contract-head">
      <div class="contract-company">
        <div class="cn">${escape(data.buyer.name)}</div>
        <div class="en">${escape(data.buyer.englishName)}</div>
        <div class="title">采购合同</div>
      </div>
      <div class="contract-meta">
        <div>日期：${escape(data.date)}</div>
        <div>订单号：${escape(data.number)}</div>
        <div>币别：${escape(data.currency)}</div>
      </div>
    </div>
    <div class="contract-parties">
      <div>
        <div class="party-label">供方：</div>
        <div class="party-line">公司名称：${escape(data.supplierCompany)}</div>
        <div class="party-line">联系人：${escape(data.supplierContact)}</div>
        <div class="party-line">电话：${escape(data.supplierPhone)}</div>
        <div class="party-line">地址：${escape(data.supplierAddress)}</div>
      </div>
      <div>
        <div class="party-label">需方：</div>
        <div class="party-line">公司名称：${escape(data.buyer.name)}</div>
        <div class="party-line">联系人：${escape(data.buyer.contact)}</div>
        <div class="party-line">电话：${escape(data.buyer.phone)}</div>
        <div class="party-line">地址：${escape(data.buyer.address)}</div>
      </div>
    </div>
    <table class="contract-lines">
      <colgroup>${COLUMNS.map((column) => `<col style="width:${widthPercent(column.width)}">`).join('')}</colgroup>
      <thead><tr>${COLUMNS.map((column) => `<th>${headerCell(column.label)}</th>`).join('')}</tr></thead>
      <tbody>
        ${rows
          .map(
            (row) => `<tr class="data-row">
              <td>${escape(row.index)}</td>
              <td>${escape(row.name)}</td>
              <td>${escape(row.spec)}</td>
              <td>${row.quantity ? qtyText(row.quantity) : ''}</td>
              <td>${escape(row.unit)}</td>
              <td>${escape(row.tax)}</td>
              <td>${row.price ? priceText(row.price) : ''}</td>
              <td>${row.amount ? amountText(row.amount) : ''}</td>
              <td>${escape(row.delivery)}</td>
              <td>${escape(row.remark)}</td>
            </tr>`,
          )
          .join('')}
        <tr class="summary-row">
          <td colspan="6">合计数量：${qtyText(data.quantity)}</td>
          <td colspan="4">
            <div>合计金额：${amountText(data.total)}</div>
            <div>合计金额（大写）：${escape(data.uppercase)}</div>
          </td>
        </tr>
        <tr class="payment-row">
          <td colspan="6"><div>付款方式：</div><div>${escape(data.payment)}</div></td>
          <td colspan="4"><div>收货地址：</div><div>${escape(data.deliveryAddress)}</div></td>
        </tr>
        <tr class="notes-row">
          <td class="notes-label">备注</td>
          <td colspan="9" class="notes">${terms}</td>
        </tr>
      </tbody>
    </table>
    <div class="contract-signatures">
      <span>供方（公司签署及盖章）：</span>
      <span>需方（盖章）：${escape(data.buyer.name)}</span>
    </div>
  </section>`
  return { html, pages: 1 }
}

function wrapText(
  ctx: CanvasRenderingContext2D,
  value: string,
  maxWidth: number,
): string[] {
  const result: string[] = []
  for (const paragraph of String(value || '').split(/\r?\n/)) {
    let line = ''
    for (const char of paragraph) {
      if (line && ctx.measureText(line + char).width > maxWidth) {
        result.push(line)
        line = ''
      }
      line += char
    }
    result.push(line)
  }
  return result
}

export async function purchaseContractPdf(order: PurchaseOrder): Promise<Blob> {
  await document.fonts.ready
  const data = purchaseContractData(order)
  const rows = atLeastFour(data.rows)
  const canvas = document.createElement('canvas')
  canvas.width = W * 2
  canvas.height = H * 2
  const ctx = canvas.getContext('2d')!
  ctx.scale(2, 2)
  ctx.fillStyle = '#fff'
  ctx.fillRect(0, 0, W, H)
  ctx.fillStyle = '#111'
  ctx.textBaseline = 'top'
  const bodyFont = '11.5px "SimSun","宋体",serif'
  const tableFont = '11px "SimSun","宋体",serif'
  const smallFont = '11px "SimSun","宋体",serif'

  // 抬头
  ctx.textAlign = 'center'
  ctx.font = 'bold 25.5px "SimSun","宋体",serif'
  ctx.fillText(data.buyer.name, CONTENT_CENTER, 104)
  ctx.font = '10.5px "SimSun","宋体",serif'
  ctx.fillText(data.buyer.englishName, CONTENT_CENTER, 134)
  ctx.font = 'bold 18.5px "SimSun","宋体",serif'
  ctx.fillText('采购合同', CONTENT_CENTER, 157)

  // 日期/订单号/币别是同一个左边界，位于标题右下方。
  const metaLeft = 518
  ctx.textAlign = 'left'
  ctx.font = bodyFont
  ctx.fillText(`日期：${data.date}`, metaLeft, 185)
  ctx.fillText(`订单号：${data.number}`, metaLeft, 203)
  ctx.fillText(`币别：${data.currency}`, metaLeft, 221)

  // 供需双方信息
  const partyY = 221
  const rightPartyX = SUMMARY_DIVIDER
  const drawParty = (
    x: number,
    lines: string[],
    width: number,
  ) => {
    lines.forEach((line, index) => {
      const text =
        index === 0
          ? line
          : index === 1
            ? `公司名称：${line}`
            : index === 2
              ? `联系人：${line}`
              : index === 3
                ? `电话：${line}`
                : `地址：${line}`
      ctx.font = index === 0 ? 'bold 11.5px "SimSun","宋体",serif' : smallFont
      ctx.textAlign = 'left'
      ctx.fillText(text, x, partyY + index * 20, width)
    })
  }
  drawParty(TABLE_LEFT, [
    '供方：',
    data.supplierCompany,
    data.supplierContact,
    data.supplierPhone,
    data.supplierAddress,
  ], rightPartyX - TABLE_LEFT - 12)
  drawParty(rightPartyX, [
    '需方：',
    data.buyer.name,
    data.buyer.contact,
    data.buyer.phone,
    data.buyer.address,
  ], TABLE_RIGHT - rightPartyX - 4)

  // 表格尺寸
  const tableTop = 329
  const headerHeight = 35
  const dataRowHeight = 32
  const summaryHeight = 41
  const paymentHeight = 40
  const dataBottom = tableTop + headerHeight + rows.length * dataRowHeight
  const summaryBottom = dataBottom + summaryHeight
  const paymentBottom = summaryBottom + paymentHeight

  // 备注条款先计算高度
  ctx.font = smallFont
  const termsWidth = TABLE_RIGHT - (TABLE_LEFT + COLUMNS[0].width) - 12
  const termLines = data.terms.flatMap((term, index) =>
    wrapText(ctx, `${index + 1}.${term}`, termsWidth),
  )
  const notesHeight = Math.max(149, termLines.length * 17 + 12)
  const tableBottom = paymentBottom + notesHeight

  // 表格外框
  ctx.strokeStyle = '#111'
  ctx.lineWidth = 1
  ctx.strokeRect(TABLE_LEFT, tableTop, TABLE_RIGHT - TABLE_LEFT, tableBottom - tableTop)

  // 表头 + 数据行的竖线
  const columnX = [TABLE_LEFT]
  COLUMNS.forEach((column) => columnX.push(columnX[columnX.length - 1]! + column.width))
  columnX.forEach((x) => {
    ctx.beginPath()
    ctx.moveTo(x, tableTop)
    ctx.lineTo(x, dataBottom)
    ctx.stroke()
  })

  // 横向分隔线
  const horizontal = [tableTop, tableTop + headerHeight]
  for (let i = 1; i <= rows.length; i++) horizontal.push(tableTop + headerHeight + i * dataRowHeight)
  horizontal.push(summaryBottom, paymentBottom, tableBottom)
  horizontal.forEach((y) => {
    ctx.beginPath()
    ctx.moveTo(TABLE_LEFT, y)
    ctx.lineTo(TABLE_RIGHT, y)
    ctx.stroke()
  })

  // 合计/付款/备注行的竖线
  ;[SUMMARY_DIVIDER].forEach((x) => {
    ctx.beginPath()
    ctx.moveTo(x, dataBottom)
    ctx.lineTo(x, paymentBottom)
    ctx.stroke()
  })
  const notesDivider = TABLE_LEFT + COLUMNS[0].width
  ctx.beginPath()
  ctx.moveTo(notesDivider, paymentBottom)
  ctx.lineTo(notesDivider, tableBottom)
  ctx.stroke()

  // 表头
  ctx.fillStyle = '#111'
  ctx.textAlign = 'center'
  ctx.font = tableFont
  COLUMNS.forEach((column, index) => {
    const x = columnX[index]!
    if (column.key === 'price') {
      ctx.fillText('单价', x + column.width / 2, tableTop + 5)
      ctx.fillText('（含税）', x + column.width / 2, tableTop + 19)
    } else {
      ctx.fillText(column.label, x + column.width / 2, tableTop + (headerHeight - 11) / 2)
    }
  })

  // 商品行
  const cellValues = (row: ContractRow) => [
    row.index,
    row.name,
    row.spec,
    row.quantity ? qtyText(row.quantity) : '',
    row.unit,
    row.tax,
    row.price ? priceText(row.price) : '',
    row.amount ? amountText(row.amount) : '',
    row.delivery,
    row.remark,
  ]
  ctx.font = tableFont
  rows.forEach((row, rowIndex) => {
    const y = tableTop + headerHeight + rowIndex * dataRowHeight
    const values = cellValues(row)
    values.forEach((value, index) => {
      const column = COLUMNS[index]!
      ctx.textAlign = index === COLUMNS.length - 1 ? 'left' : 'center'
      const textX =
        index === COLUMNS.length - 1
          ? columnX[index]! + 4
          : columnX[index]! + column.width / 2
      ctx.fillText(value, textX, y + (dataRowHeight - 11) / 2, column.width - 8)
    })
  })

  // 合计行
  ctx.textAlign = 'left'
  ctx.font = tableFont
  ctx.fillText(
    `合计数量：${qtyText(data.quantity)}`,
    TABLE_LEFT + 6,
    dataBottom + (summaryHeight - 11) / 2,
  )
  ctx.fillText(
    `合计金额：${amountText(data.total)}`,
    SUMMARY_DIVIDER + 6,
    dataBottom + 5,
  )
  ctx.fillText(
    `合计金额（大写）：${data.uppercase}`,
    SUMMARY_DIVIDER + 6,
    dataBottom + 22,
  )

  // 付款方式 / 收货地址
  ctx.fillText('付款方式：', TABLE_LEFT + 6, summaryBottom + 4)
  ctx.fillText(data.payment, TABLE_LEFT + 6, summaryBottom + 21)
  ctx.fillText('收货地址：', SUMMARY_DIVIDER + 6, summaryBottom + 4)
  ctx.fillText(data.deliveryAddress, SUMMARY_DIVIDER + 6, summaryBottom + 21)

  // 备注
  ctx.font = tableFont
  ctx.textAlign = 'center'
  ctx.fillText('备注', TABLE_LEFT + COLUMNS[0].width / 2, paymentBottom + notesHeight / 2 - 6)
  ctx.textAlign = 'left'
  termLines.forEach((line, index) =>
    ctx.fillText(line, notesDivider + 6, paymentBottom + 6 + index * 17),
  )

  // 签章
  const signY = tableBottom + 24
  ctx.font = bodyFont
  ctx.textAlign = 'left'
  ctx.fillText('供方（公司签署及盖章）：', TABLE_LEFT, signY)
  const rightSign = `需方（盖章）：${data.buyer.name}`
  ctx.fillText(rightSign, TABLE_RIGHT - 52 - ctx.measureText(rightSign).width, signY)

  return deliveryNotePdf([canvas.toDataURL('image/jpeg', 0.95)], W, H, 595.28, 841.89)
}
