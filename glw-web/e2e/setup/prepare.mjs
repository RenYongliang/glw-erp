import { spawnSync } from 'node:child_process'
import path from 'node:path'

const workspace = path.resolve(process.cwd(), '..')
const backend = path.join(workspace, 'glw-backend')
const wrapper = path.join(backend, process.platform === 'win32' ? 'mvnw.cmd' : 'mvnw')
const result = spawnSync(wrapper, ['-DskipTests', 'package'], {
  cwd: backend,
  stdio: 'inherit',
  shell: process.platform === 'win32',
  env: process.env,
})
process.exit(result.status ?? 1)
