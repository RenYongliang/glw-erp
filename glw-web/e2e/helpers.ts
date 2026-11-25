import { expect, type Page } from '@playwright/test'

const receiptFile = {
  name: 'e2e-receipt.pdf',
  mimeType: 'application/pdf',
  buffer: Buffer.from('%PDF-1.4\n% GLW E2E receipt\n%%EOF\n'),
}

export async function login(page: Page) {
  await page.goto('/login')
  await page.getByRole('textbox', { name: '账号' }).fill('admin')
  await page.locator('input[aria-label="密码"]').fill('Admin123!')
  await page.getByRole('button', { name: /登\s*录/ }).click()
  await expect(page).not.toHaveURL(/\/login/)
}

export async function createPurchaseOrder(
  page: Page,
  quantity: number,
  deliveryDate: string,
) {
  await page.goto('/purchase/orders')
  await page.getByRole('button', { name: '添加', exact: true }).click()
  const dialog = page.locator('.el-dialog').filter({ hasText: '采购订单信息' })
  await expect(dialog).toBeVisible()

  await dialog.getByRole('button', { name: '选择或填写供应商名称' }).click()
  const supplierDialog = page.locator('.el-dialog').filter({ hasText: '选择供应商' })
  await supplierDialog.getByRole('button', { name: '选择', exact: true }).first().click()
  await expect(supplierDialog).toBeHidden()

  await dialog.getByRole('button', { name: '添加', exact: true }).click()
  const productDialog = page.locator('.el-dialog').filter({ hasText: '选择产品' })
  await productDialog
    .locator('tbody .el-checkbox__original')
    .first()
    .evaluate((element) => (element as HTMLInputElement).click())
  await productDialog.getByRole('button', { name: '确定添加' }).click()
  await expect(productDialog).toBeHidden()

  const quantityInput = dialog.locator('input[aria-label="数量"]')
  await quantityInput.fill(String(quantity))
  await quantityInput.press('Tab')
  await dialog.locator('input[aria-label="单价"]').fill('0.45')
  await dialog.locator('input[aria-label="单价"]').press('Tab')
  const deliveryInput = dialog.locator('input[aria-label="产品交付日期"]')
  await deliveryInput.fill(deliveryDate)
  await deliveryInput.press('Enter')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()

  const success = page.locator('.el-dialog').filter({ hasText: '采购订单已保存' })
  await expect(success).toBeVisible({ timeout: 60_000 })
  const text = await success.innerText()
  const code = text.match(/GL\d{8,}/)?.[0]
  if (!code) throw new Error(`采购单号未生成：${text}`)
  await success.getByRole('button', { name: '完成', exact: true }).click()
  return code
}

export async function receivePurchaseOrder(
  page: Page,
  orderCode: string,
  quantity: number,
  dateCode: string,
  lotCode: string,
) {
  await page.goto('/purchase/orders')
  const row = page.locator('tbody tr').filter({ hasText: orderCode }).first()
  await expect(row).toBeVisible()
  await row.getByRole('button', { name: '入库', exact: true }).click()

  const dialog = page.locator('.el-dialog').filter({ hasText: '入库产品明细' })
  await expect(dialog).toBeVisible()
  await dialog.getByLabel('原厂日期码').fill(dateCode)
  await dialog.getByLabel('原厂批次号').fill(lotCode)
  await dialog.getByLabel('批次本次入库数量').fill(String(quantity))
  await dialog.locator('input[type=file]').setInputFiles(receiptFile)
  await dialog
    .locator('.inbound-confirm-field input[type="checkbox"]')
    .evaluate((element) => (element as HTMLInputElement).click())
  await dialog.getByRole('button', { name: '确认入库', exact: true }).click()
  await expect(dialog).toBeHidden({ timeout: 30_000 })
}

export async function createSalesOrder(
  page: Page,
  quantity: number,
  deliveryDate: string,
) {
  await page.goto('/sales/orders')
  await page.getByRole('button', { name: '添加', exact: true }).click()
  const dialog = page.locator('.el-dialog').filter({ hasText: '销售订单信息' })
  await expect(dialog).toBeVisible()

  await dialog.getByRole('button', { name: '选择或填写客户名称' }).click()
  const customerDialog = page.locator('.el-dialog').filter({ hasText: '选择客户' })
  await customerDialog.getByRole('button', { name: '选择', exact: true }).first().click()
  await expect(customerDialog).toBeHidden()

  await dialog.getByRole('button', { name: '添加', exact: true }).click()
  const productDialog = page.locator('.el-dialog').filter({ hasText: '选择产品' })
  await productDialog
    .locator('tbody .el-checkbox__original')
    .first()
    .evaluate((element) => (element as HTMLInputElement).click())
  await productDialog.getByRole('button', { name: '确定添加' }).click()
  await expect(productDialog).toBeHidden()

  const quantityInput = dialog.locator('input[aria-label="数量"]')
  await quantityInput.fill(String(quantity))
  await quantityInput.press('Tab')
  await dialog.locator('input[aria-label="单价"]').fill('0.60')
  await dialog.locator('input[aria-label="单价"]').press('Tab')
  const delivery = dialog.locator('input[aria-label="交付日期"]')
  if (await delivery.count()) {
    await delivery.fill(deliveryDate)
    await delivery.press('Enter')
  }
  await dialog.getByRole('button', { name: '保存', exact: true }).click()

  const success = page.locator('.el-dialog').filter({ hasText: '销售订单已保存' })
  if (await success.isVisible()) {
    const text = await success.innerText()
    const code = text.match(/SO\d{8,}/)?.[0]
    if (!code) throw new Error(`销售单号未生成：${text}`)
    const done = success.getByRole('button', { name: '完成', exact: true })
    if (await done.count()) await done.click()
    return code
  }

  await expect(dialog).toBeHidden({ timeout: 60_000 })
  await page.goto('/sales/orders')
  const code = (await page.locator('tbody .purchase-record-link').first().innerText()).trim()
  if (!/^SO\d+$/.test(code)) throw new Error(`销售单号未生成：${code}`)
  return code
}

export async function shipSalesOrder(page: Page, orderCode: string, quantity?: number) {
  await page.goto('/sales/orders')
  const row = page.locator('tbody tr').filter({ hasText: orderCode }).first()
  await expect(row).toBeVisible()
  await row.getByRole('button', { name: '发货', exact: true }).click()

  const dialog = page.locator('.el-dialog').filter({ hasText: '发货信息' })
  await expect(dialog).toBeVisible()
  await dialog.getByRole('button', { name: '选择批次', exact: true }).first().click()

  const batchDialog = page.locator('.el-dialog').filter({ hasText: '选择发货批次' })
  await expect(batchDialog).toBeVisible()
  await batchDialog
    .locator('tbody input[type="checkbox"]')
    .first()
    .evaluate((element) => (element as HTMLInputElement).click())
  if (quantity !== undefined) {
    const shippingQuantity = batchDialog.locator('input[aria-label$="发货数量"]').first()
    await shippingQuantity.evaluate((element, value) => {
      const input = element as HTMLInputElement
      const setter = Object.getOwnPropertyDescriptor(
        HTMLInputElement.prototype,
        'value',
      )?.set
      setter?.call(input, String(value))
      input.dispatchEvent(new Event('input', { bubbles: true }))
      input.dispatchEvent(new Event('change', { bubbles: true }))
      input.blur()
    }, quantity)
  }
  await batchDialog.getByRole('button', { name: '确定批次', exact: true }).click()
  await expect(batchDialog).toBeHidden()

  await dialog.locator('input[aria-label="收货人"]').fill('E2E收货人')
  await dialog.locator('input[aria-label="收货联系电话"]').fill('13800000002')
  await dialog.locator('textarea[aria-label="收货地址"]').fill('深圳市测试路2号 E2E收货地址')
  await dialog.getByRole('button', { name: '提交', exact: true }).click()

  const success = page.locator('.el-dialog').filter({ hasText: '已生成，可以打印或下载发货单' })
  await expect(success).toBeVisible({ timeout: 60_000 })
  const text = await success.innerText()
  const code = text.match(/OUT\d{8,}/)?.[0]
  if (!code) throw new Error(`出库单号未生成：${text}`)
  await success.getByRole('button', { name: '完成', exact: true }).click()
  return code
}

export async function expectSalesDeliveryStatus(
  page: Page,
  orderCode: string,
  status: string,
) {
  await page.goto('/sales/orders')
  const row = page.locator('tbody tr').filter({ hasText: orderCode }).first()
  await expect(row).toContainText(status)
}

export async function receiveMultiplePurchaseOrders(
  page: Page,
  orderCodes: string[],
  totalQuantity: number,
  perOrderQuantity: number,
  dateCode: string,
  lotCode: string,
) {
  await page.goto('/purchase/receipts')
  await page.getByRole('button', { name: '添加', exact: true }).click()
  const dialog = page.locator('.el-dialog').filter({ hasText: '入库产品与批次' })
  await expect(dialog).toBeVisible()

  await dialog.locator('.multi-product-picker .el-select').click()
  await page.getByRole('option', { name: /E2E-PART-001/ }).first().click()
  await page.keyboard.press('Escape')

  for (const code of orderCodes) {
    await dialog
      .locator('tbody tr')
      .filter({ hasText: code })
      .first()
      .locator('.el-checkbox__original')
      .evaluate((element) => (element as HTMLInputElement).click())
  }

  await dialog.locator('input[aria-label="Date Code"]').first().fill(dateCode)
  await dialog.locator('input[aria-label="Lot Code"]').first().fill(lotCode)
  await dialog.locator('input[aria-label="批次入库数量"]').first().fill(String(totalQuantity))

  const allocation = dialog.locator('input[aria-label$="入库数量"]')
  const count = await allocation.count()
  for (let index = 0; index < count; index++) {
    const input = allocation.nth(index)
    const value = await input.getAttribute('aria-label')
    if (!value || value === '批次入库数量') continue
    await input.evaluate((element, quantity) => {
      const input = element as HTMLInputElement
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')?.set
      setter?.call(input, String(quantity))
      input.dispatchEvent(new Event('input', { bubbles: true }))
      input.dispatchEvent(new Event('change', { bubbles: true }))
      input.blur()
    }, perOrderQuantity)
  }

  await dialog.locator('input[type=file]').setInputFiles(receiptFile)
  await dialog
    .locator('.multi-inbound-confirm-field input[type="checkbox"]')
    .evaluate((element) => (element as HTMLInputElement).click())
  await dialog.getByRole('button', { name: '确认入库', exact: true }).click()
  await expect(dialog).toBeHidden({ timeout: 30_000 })
}

export async function shipMultipleSalesOrders(
  page: Page,
  orderCodes: string[],
  perOrderQuantity: number,
) {
  await page.goto('/sales/shipments')
  await page.getByRole('button', { name: '添加', exact: true }).click()
  const dialog = page.locator('.el-dialog').filter({ hasText: '出库产品与批次' })
  await expect(dialog).toBeVisible()

  await dialog.getByText('选择出库产品', { exact: true }).click()
  await page.getByRole('option', { name: /E2E-PART-001/ }).first().click()
  await page.keyboard.press('Escape')
  const totalQuantity = perOrderQuantity * orderCodes.length
  const picked = await dialog
    .locator('.outbound-stock-table tbody tr')
    .evaluateAll((rows, need) => {
      for (const row of rows) {
        const available = Number(
          (row.querySelectorAll('td')[5]?.textContent || '0').replace(/[^\d]/g, ''),
        )
        if (available >= need) {
          const input = row.querySelector<HTMLInputElement>('input[type=checkbox]')
          if (input) {
            input.click()
            return true
          }
        }
      }
      return false
    }, totalQuantity)
  if (!picked) throw new Error(`没有可用库存不少于 ${totalQuantity} 的批次`)

  const stockQuantity = dialog.locator('input[aria-label$="出库数量"]').first()
  await stockQuantity.evaluate((element, quantity) => {
    const inputElement = element as HTMLInputElement
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')?.set
    setter?.call(inputElement, String(quantity))
    inputElement.dispatchEvent(new Event('input', { bubbles: true }))
    inputElement.dispatchEvent(new Event('change', { bubbles: true }))
    inputElement.blur()
  }, totalQuantity)

  for (const code of orderCodes) {
    await dialog
      .locator('tbody tr')
      .filter({ hasText: code })
      .first()
      .locator('.el-checkbox__original')
      .evaluate((element) => (element as HTMLInputElement).click())
  }

  await dialog.getByRole('button', { name: '自动分配', exact: true }).click()

  const shipping = dialog.locator('input[aria-label="收货人"]')
  if (!(await shipping.inputValue())) await shipping.fill('E2E收货人')
  const phone = dialog.locator('input[aria-label="收货联系电话"]')
  if (!(await phone.inputValue())) await phone.fill('13800000002')
  const address = dialog.locator('textarea[aria-label="收货地址"]')
  if (!(await address.inputValue())) await address.fill('深圳市测试路2号 E2E收货地址')

  await dialog.getByRole('button', { name: '确认出库', exact: true }).click()
  const success = page.locator('.el-dialog').filter({ hasText: '已生成，可以打印或下载发货单' })
  await expect(success).toBeVisible({ timeout: 60_000 })
  const text = await success.innerText()
  const code = text.match(/OUT\d{8,}/)?.[0]
  if (!code) throw new Error(`出库单号未生成：${text}`)
  await success.getByRole('button', { name: '完成', exact: true }).click()
  return code
}

export async function signAllShipments(page: Page) {
  const token = await page.evaluate(() => {
    const raw =
      sessionStorage.getItem('glw.auth.session.v2') ||
      localStorage.getItem('glw.auth.session.v2')
    return raw ? JSON.parse(raw).accessToken : ''
  })
  if (!token) throw new Error('登录态中没有 accessToken')
  const headers = { Authorization: `Bearer ${token}` }
  const response = await page.request.post('/api/outbound-order/list', {
    headers,
    data: { pageNo: 1, pageSize: 200 },
  })
  const payload = await response.json()
  if (!response.ok() || payload.code !== 0)
    throw new Error(`查询出库单失败：${response.status()} ${payload.message || ''}`)
  const ids = (payload.data?.records || [])
    .filter((row: { signTime?: string | null }) => !row.signTime)
    .map((row: { id: number }) => row.id)
  if (!ids.length) return
  const signTime = new Date(Date.now() + 24 * 60 * 60 * 1000)
    .toLocaleString('sv-SE')
    .slice(0, 19)
  const signed = await page.request.post('/api/outbound-order/sign', {
    headers,
    data: { orderIds: ids, signTime },
  })
  const signedPayload = await signed.json()
  if (!signed.ok() || signedPayload.code !== 0)
    throw new Error(`出库单签收失败：${signed.status()} ${signedPayload.message || ''}`)
}

export async function generateAndConfirmStatement(page: Page, direction: 'AP' | 'AR') {
  const directionName = direction === 'AP' ? '应付 / 供应商' : '应收 / 客户'
  await page.goto('/finance/open-items')
  await page.getByRole('button', { name: directionName, exact: true }).click()
  await page.getByRole('combobox', { name: '往来单位筛选' }).click()
  await page.getByRole('option', { name: direction === 'AP' ? /E2E供/ : /E2E客/ }).click()
  const month = page.locator('input[aria-label="月份筛选"]')
  await month.fill(new Date().toISOString().slice(0, 7))
  await month.press('Enter')
  await page.getByRole('button', { name: '按筛选生成对账单', exact: true }).click()

  const preview = page.locator('.el-dialog').filter({ hasText: '生成时按客户结算档案' })
  await expect(preview).toBeVisible()
  await preview.getByRole('button', { name: '生成草稿', exact: true }).click()
  await expect(preview).toBeHidden({ timeout: 60_000 })

  await page.goto('/finance/statements')
  await page.getByRole('button', { name: directionName, exact: true }).click()
  const statementLink = page.locator('.el-table__body .el-button').first()
  await expect(statementLink).toBeVisible()
  await statementLink.click()

  const detail = page.locator('.el-dialog').filter({ hasText: '账单期间' }).last()
  await expect(detail).toBeVisible()
  await detail.getByRole('button', { name: '标记已发送', exact: true }).click()
  await page.locator('.el-message-box').getByRole('button', { name: '确定', exact: true }).click()
  await expect(detail.getByRole('button', { name: '确认对账', exact: true })).toBeVisible({
    timeout: 30_000,
  })
  await detail.getByRole('button', { name: '确认对账', exact: true }).click()
  await page.locator('.el-message-box').getByRole('button', { name: '确定', exact: true }).click()
  await expect(detail.getByRole('button', { name: '关闭', exact: true })).toBeVisible()
  await detail.getByRole('button', { name: '关闭', exact: true }).click()
}

export async function confirmStatementsByApi(page: Page, direction: 'AP' | 'AR') {
  const token = await page.evaluate(() => {
    const raw =
      sessionStorage.getItem('glw.auth.session.v2') ||
      localStorage.getItem('glw.auth.session.v2')
    return raw ? JSON.parse(raw).accessToken : ''
  })
  if (!token) throw new Error('登录态中没有 accessToken')
  const headers = { Authorization: `Bearer ${token}` }
  const listResponse = await page.request.post('/api/fin/open-item/list', {
    headers,
    data: { direction, pageNo: 1, pageSize: 200 },
  })
  const listPayload = await listResponse.json()
  if (!listResponse.ok() || listPayload.code !== 0)
    throw new Error(`查询财务开项失败：${listResponse.status()} ${listPayload.message || ''}`)
  const ids = (listPayload.data?.records || [])
    .filter((row: { reconcileStatus: string; basisReady?: number }) =>
      row.reconcileStatus === 'OPEN' && row.basisReady !== 0)
    .map((row: { id: number }) => row.id)
  if (!ids.length)
    throw new Error(
      `${direction} 没有可出对账单的记录；items=${JSON.stringify(listPayload.data?.records?.slice(0, 2) || [])}`,
    )

  const generated = await page.request.post('/api/fin/statement/generate', {
    headers,
    data: { openItemIds: ids, remark: 'E2E 自动对账' },
  })
  const generatedPayload = await generated.json()
  if (!generated.ok() || generatedPayload.code !== 0)
    throw new Error(`生成对账单失败：${generated.status()} ${generatedPayload.message || ''}`)
  const statements = generatedPayload.data || []
  for (const statement of statements) {
    const sent = await page.request.post(`/api/fin/statement/${statement.id}/send`, {
      headers,
      data: {},
    })
    const sentPayload = await sent.json()
    if (!sent.ok() || sentPayload.code !== 0)
      throw new Error(`发送对账单失败：${sent.status()} ${sentPayload.message || ''}`)
    const confirmed = await page.request.post(`/api/fin/statement/${statement.id}/confirm`, {
      headers,
      data: {},
    })
    const confirmedPayload = await confirmed.json()
    if (!confirmed.ok() || confirmedPayload.code !== 0)
      throw new Error(`确认对账单失败：${confirmed.status()} ${confirmedPayload.message || ''}`)
  }
  return statements.map((statement: { statementNo: string }) => statement.statementNo)
}

export async function settleOrderByUi(page: Page, kind: 'purchase' | 'sales', code: string) {
  await page.goto(kind === 'purchase' ? '/purchase/orders' : '/sales/orders')
  const row = page.locator('tbody tr').filter({ hasText: code }).first()
  await expect(row).toBeVisible()
  await row.getByRole('button', { name: kind === 'purchase' ? '付款' : '收款', exact: true }).click()
  const dialog = page.locator('.el-dialog').filter({ hasText: kind === 'purchase' ? '采购付款' : '销售收款' })
  await expect(dialog).toBeVisible()
  await dialog.getByRole('button', { name: '提交', exact: true }).click()
  await expect(dialog).toBeHidden({ timeout: 30_000 })
}

export async function expectPurchaseReceiptStatus(
  page: Page,
  orderCode: string,
  status: string,
) {
  await page.goto('/purchase/orders')
  const row = page.locator('tbody tr').filter({ hasText: orderCode }).first()
  await expect(row).toContainText(status)
}
