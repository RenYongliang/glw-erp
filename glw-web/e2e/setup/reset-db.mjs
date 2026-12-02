import fs from 'node:fs'
import path from 'node:path'
import mysql from 'mysql2/promise'

const workspace = path.resolve(process.cwd(), '..')
const schemaFile = path.join(workspace, 'glw-backend', 'src', 'main', 'resources', 'db', 'glw.sql')
const database = process.env.E2E_DB_NAME || 'glw_e2e'
const config = {
  host: process.env.E2E_DB_HOST || '127.0.0.1',
  port: Number(process.env.E2E_DB_PORT || 3306),
  user: process.env.E2E_DB_USER || 'root',
  password: process.env.E2E_DB_PASSWORD || 'Zyylno.1!',
  multipleStatements: true,
}

const schema = fs
  .readFileSync(schemaFile, 'utf8')
  .replace(
    /CREATE DATABASE IF NOT EXISTS `glw`/,
    `CREATE DATABASE IF NOT EXISTS \`${database}\``,
  )
  .replace(/USE `glw`;/, `USE \`${database}\`;`)

const seed = `
INSERT INTO sys_department (id, name, parent_id, level, sort_no, enabled, deleted, version)
VALUES (1, '总经办', 0, 1, 1, 1, 0, 0);

INSERT INTO sys_user
  (id, username, password_hash, name, role, department, department_id, enabled, deleted, version)
VALUES
  (1, 'admin', '$2a$10$LJ9S7JCkTQf0eRubB3Fx/uSe1aZvsleTDSZE9SeMyWFv/plG7d7Nq',
   '管理员', 'ADMIN', '总经办', 1, 1, 0, 0);

INSERT INTO brand (id, code, name, manufacturer, enabled, version)
VALUES (1, 'E2EB', 'E2E品牌', 'E2E原厂', 1, 0);

INSERT INTO supplier
  (id, code, name, short_name, category, enabled, address, contact, contact_phone, version)
VALUES
  (1, 'E2ES', 'E2E供应商', 'E2E供', '原厂', 1, '深圳市测试路1号', '测试联系人', '13800000001', 0);

INSERT INTO supplier_brand (supplier_id, brand_id, version)
VALUES (1, 1, 0);

INSERT INTO product (id, brand_id, brand, part_no, package_type, version)
VALUES (1, 1, 'E2E品牌', 'E2E-PART-001', 'SOP8', 0);

INSERT INTO supplier_product (supplier_id, product_id, is_primary, version)
VALUES (1, 1, 1, 0);

INSERT INTO customer
  (id, name, short_name, category, address, contact, contact_phone, settle_type, version)
VALUES
  (1, 'E2E客户', 'E2E客', '成交客户', '深圳市测试路2号', '客户联系人', '13900000001', 'MONTHLY', 0);

INSERT INTO fin_profile
  (direction, partner_id, term_days, term_basis, cutoff_day, cycle_months,
   statement_lag_months, statement_day, due_rule, credit_days, credit_basis,
   due_month_offset, due_day, auto_generate, reconcile_basis, plan_source)
VALUES
  ('AP', 1, 0, 'BIZ_DATE', NULL, 1, 0, 1, 'CREDIT_DAYS', 0, 'PERIOD_END', 0, 0, 0, 'INBOUND', 'CUSTOM'),
  ('AR', 1, 0, 'BIZ_DATE', NULL, 1, 0, 1, 'CREDIT_DAYS', 0, 'PERIOD_END', 0, 0, 0, 'SIGNED', 'CUSTOM');
`

const connection = await mysql.createConnection(config)
try {
  await connection.query(`DROP DATABASE IF EXISTS \`${database}\``)
  await connection.query(
    `CREATE DATABASE \`${database}\` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci`,
  )
  await connection.query(schema)
  await connection.query(seed)
  console.log(`[e2e] reset ${database} complete`)
} finally {
  await connection.end()
}
