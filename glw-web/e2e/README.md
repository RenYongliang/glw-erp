# 业务全流程 E2E

这组测试真实打开页面，覆盖：

- 采购下单
- 同一采购单分两次入库
- 两张采购单一次入库
- 销售下单
- 同一销售单分两次出库
- 两张销售单一次出库
- 应收应付生成对账单并确认
- 采购付款、销售收款
- 采购单和销售单完结

## 前置条件

- 本机有 MySQL 8、Redis、MinIO
- Java 21
- Chrome（本地默认使用 `channel: chrome`）
- `glw-backend` 已构建：

```bash
cd glw-web
npm install
npm run e2e:prepare
```

测试使用独立数据库 `glw_e2e`，不会污染 `glw` 开发库。

## 运行

确保 `5173` 和 `8080` 没有被占用，然后：

```bash
npm run test:e2e
```

Playwright 会自动：

1. 重建 `glw_e2e`
2. 写入 E2E 管理员、供应商、客户、品牌、产品
3. 启动后端和前端
4. 执行测试

如果已经有前后端在运行，可以复用：

```bash
# 先重建测试库
npm run e2e:reset

# 启动后端（使用测试库）
JAVA_HOME=... E2E_SKIP_RESET=1 node e2e/setup/backend.mjs

# 启动前端
npm run dev -- --host 127.0.0.1 --port 5173

# 另一个终端执行
E2E_REUSE=1 npx playwright test e2e/business-flow.spec.ts
```

## 测试库连接

默认配置：

```text
数据库：glw_e2e
MySQL：127.0.0.1:3306
用户名：root
密码：Zyylno.1!
Redis：127.0.0.1:6379，DB 15
MinIO：http://127.0.0.1:9000
Bucket：glw-e2e
```

可通过 `E2E_DB_HOST`、`E2E_DB_PORT`、`E2E_DB_USER`、`E2E_DB_PASSWORD` 覆盖。

如果反复登录后提示“存储服务暂不可用”，先清理测试 Redis：

```bash
redis-cli -a <密码> -n 15 flushdb
```

## 账号

```text
用户名：admin
密码：Admin123!
```

`e2e/setup/reset-db.mjs` 会写入测试专用主数据，不会读取 `full_data.sql`。

## 说明

测试之间是串行执行的，后一个测试可以复用前一个测试创建的库存。不要只单独运行最后一个“应收应付对账”测试，否则前面测试创建的单据不存在，采购单/销售单编号为空。
