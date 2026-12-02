import { test, expect } from '@playwright/test'
import {
  createPurchaseOrder,
  createSalesOrder,
  expectPurchaseReceiptStatus,
  login,
  receivePurchaseOrder,
  shipSalesOrder,
  expectSalesDeliveryStatus,
  receiveMultiplePurchaseOrders,
  shipMultipleSalesOrders,
  signAllShipments,
  confirmStatementsByApi,
  settleOrderByUi,
} from './helpers'

let purchaseOrderCode = ''
let salesOrderCode = ''

test('入库弹窗全屏后仍能取消退出', async ({ page }) => {
  await login(page)
  await page.goto('/purchase/receipts')
  await page.getByRole('button', { name: '添加', exact: true }).click()
  const dialog = page.locator('.el-dialog').filter({ hasText: '新增入库' })
  await expect(dialog).toBeVisible()
  await dialog.getByRole('button', { name: '切换全屏', exact: true }).click()
  await expect(dialog).toHaveClass(/is-fullscreen/)
  await expect(dialog.getByRole('button', { name: '取消', exact: true })).toBeVisible()
  await dialog.getByRole('button', { name: '取消', exact: true }).click()
  await expect(dialog).toBeHidden({ timeout: 15_000 })

  await page.getByRole('button', { name: '添加', exact: true }).click()
  const reopened = page.locator('.el-dialog').filter({ hasText: '新增入库' })
  await reopened.getByRole('button', { name: '切换全屏', exact: true }).click()
  await reopened.getByRole('button', { name: '关闭此对话框', exact: true }).click()
  await expect(reopened).toBeHidden({ timeout: 15_000 })
})

test.describe.serial('采购到入库核心流程', () => {
  test('采购下单，同一采购单分两次入库，生成应付', async ({ page }) => {
    await login(page)
    const orderCode = await createPurchaseOrder(page, 100, '2026-12-31')
    purchaseOrderCode = orderCode
    expect(orderCode).toMatch(/^GL\d+$/)

    await receivePurchaseOrder(page, orderCode, 40, 'E2E-DC-01', 'E2E-LOT-01')
    await expectPurchaseReceiptStatus(page, orderCode, '部分收货')

    await receivePurchaseOrder(page, orderCode, 60, 'E2E-DC-02', 'E2E-LOT-02')
    await expectPurchaseReceiptStatus(page, orderCode, '全部收货')

    await page.goto('/finance/open-items')
    await page.getByRole('button', { name: '应付 / 供应商', exact: true }).click()
    const payable = page.locator('.el-table__body')
    await expect(payable).toContainText(orderCode)
    await expect(payable).toContainText('18.00')
    await expect(payable).toContainText('27.00')
  })

  test('销售下单，同一销售单分两次出库，生成应收', async ({ page }) => {
    await login(page)
    const orderCode = await createSalesOrder(page, 40, '2026-12-31')
    salesOrderCode = orderCode
    expect(orderCode).toMatch(/^SO\d+$/)

    await shipSalesOrder(page, orderCode, 20)
    await expectSalesDeliveryStatus(page, orderCode, '部分发货')

    await shipSalesOrder(page, orderCode, 20)
    await expectSalesDeliveryStatus(page, orderCode, '全部发货')

    await page.goto('/finance/open-items')
    const receivable = page.locator('.el-table__body')
    await expect(receivable).toContainText('12.00')
  })

  test('两张采购单一次入库', async ({ page }) => {
    await login(page)
    const first = await createPurchaseOrder(page, 20, '2026-12-31')
    const second = await createPurchaseOrder(page, 20, '2026-12-31')

    await receiveMultiplePurchaseOrders(
      page,
      [first, second],
      40,
      20,
      'E2E-MULTI-DC',
      'E2E-MULTI-LOT',
    )

    await page.goto('/purchase/receipts')
    const inboundRow = page.locator('tbody tr').filter({ hasText: first }).first()
    await expect(inboundRow).toContainText(second)
  })

  test('两张销售单一次出库', async ({ page }) => {
    await login(page)
    const first = await createSalesOrder(page, 20, '2026-12-31')
    const second = await createSalesOrder(page, 20, '2026-12-31')

    const outboundCode = await shipMultipleSalesOrders(page, [first, second], 20)
    expect(outboundCode).toMatch(/^OUT\d+$/)
  })

  test('应收应付对账、收付款核销，采购单和销售单完结', async ({ page }) => {
    await login(page)
    await signAllShipments(page)

    const apStatements = await confirmStatementsByApi(page, 'AP')
    const arStatements = await confirmStatementsByApi(page, 'AR')
    expect(apStatements.length).toBeGreaterThan(0)
    expect(arStatements.length).toBeGreaterThan(0)

    await page.goto('/finance/statements')
    await page.getByRole('button', { name: '应付 / 供应商', exact: true }).click()
    await expect(page.locator('.el-table__body')).toContainText(apStatements[0]!)
    await page.getByRole('button', { name: '应收 / 客户', exact: true }).click()
    await expect(page.locator('.el-table__body')).toContainText(arStatements[0]!)

    await settleOrderByUi(page, 'purchase', purchaseOrderCode)
    await settleOrderByUi(page, 'sales', salesOrderCode)

    await page.goto('/purchase/orders')
    await expect(
      page
        .locator('tbody tr')
        .filter({ hasText: purchaseOrderCode })
        .first()
        .locator('.order-status-badge'),
    ).toHaveText('结')
    await page.goto('/sales/orders')
    await expect(
      page
        .locator('tbody tr')
        .filter({ hasText: salesOrderCode })
        .first()
        .locator('.order-status-badge'),
    ).toHaveText('结')
  })
})
