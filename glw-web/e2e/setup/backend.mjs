import { execFileSync, spawn } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'

const reset = path.join(import.meta.dirname, 'reset-db.mjs')
if (process.env.E2E_SKIP_RESET !== '1') {
  execFileSync(process.execPath, [reset], { stdio: 'inherit' })
}

const workspace = path.resolve(process.cwd(), '..')
const jar = path.join(workspace, 'glw-backend', 'target', 'glw-backend-0.0.1-SNAPSHOT.jar')
if (!fs.existsSync(jar)) {
  console.error('[e2e] backend jar not found. Run: npm run e2e:prepare')
  process.exit(1)
}

const database = process.env.E2E_DB_NAME || 'glw_e2e'
const dbHost = process.env.E2E_DB_HOST || '127.0.0.1'
const dbPort = process.env.E2E_DB_PORT || '3306'
const dbUser = process.env.E2E_DB_USER || 'root'
const dbPassword = process.env.E2E_DB_PASSWORD || 'Zyylno.1!'
const java =
  process.env.E2E_JAVA ||
  (process.env.JAVA_HOME
    ? path.join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'java.exe' : 'java')
    : 'java')

const child = spawn(
  java,
  ['-jar', jar, '--spring.profiles.active=local'],
  {
    stdio: 'inherit',
    env: {
      ...process.env,
      DB_URL: `jdbc:mysql://${dbHost}:${dbPort}/${database}?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai`,
      DB_USERNAME: dbUser,
      DB_PASSWORD: dbPassword,
      REDIS_HOST: process.env.E2E_REDIS_HOST || '127.0.0.1',
      REDIS_PORT: process.env.E2E_REDIS_PORT || '6379',
      REDIS_PASSWORD: process.env.E2E_REDIS_PASSWORD || 'Zyylno.1!',
      REDIS_DATABASE: process.env.E2E_REDIS_DATABASE || '15',
      JWT_SECRET: 'e2e-test-signing-secret-please-change',
      MINIO_ENDPOINT: process.env.MINIO_ENDPOINT || 'http://127.0.0.1:9000',
      MINIO_PUBLIC_ENDPOINT: process.env.MINIO_PUBLIC_ENDPOINT || 'http://127.0.0.1:9000',
      MINIO_ACCESS_KEY: process.env.MINIO_ACCESS_KEY || 'B3ukQzLpK4Vv1CVS',
      MINIO_SECRET_KEY:
        process.env.MINIO_SECRET_KEY || '16g7nWhri1Gv2YlCs0NkExnevZKpcFYd',
      MINIO_BUCKET: process.env.MINIO_BUCKET || 'glw-e2e',
    },
  },
)

child.on('exit', code => process.exit(code ?? 1))
for (const signal of ['SIGINT', 'SIGTERM']) {
  process.on(signal, () => child.kill(signal))
}
