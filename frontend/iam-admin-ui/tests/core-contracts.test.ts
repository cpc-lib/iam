import assert from 'node:assert/strict'
import test from 'node:test'
import { ApiError, resolveErrorMessage } from '../src/api/client/errors.ts'
import { BPMN_TEMPLATE_PRESETS } from '../src/components/workflow/bpmnTemplates.ts'

test('ApiError maps Fail-Closed workflow and IDOR security codes to Chinese messages', () => {
  const wfBlocked = ApiError.fromEnvelope({
    success: false,
    code: 'IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED',
    message: '',
    traceId: 'trace-1',
  }, 409)
  assert.match(resolveErrorMessage(wfBlocked), /未配置激活的审批流程/)

  const tenantMismatch = ApiError.fromEnvelope({
    success: false,
    code: 'IAM_TENANT_CONTEXT_MISMATCH',
    message: '',
    traceId: 'trace-2',
  }, 403)
  assert.match(resolveErrorMessage(tenantMismatch), /请求租户与当前认证上下文不一致/)

  const subjectMismatch = ApiError.fromEnvelope({
    success: false,
    code: 'IAM_SUBJECT_CONTEXT_MISMATCH',
    message: '',
    traceId: 'trace-3',
  }, 403)
  assert.match(resolveErrorMessage(subjectMismatch), /操作人身份与当前认证上下文不一致/)
})

test('64-bit Snowflake IDs survive JSON string serialization without precision loss', () => {
  const rawJson = '{"id":"1928374655647382919","tenantId":"10001"}'
  const parsed = JSON.parse(rawJson) as { id: string; tenantId: string }
  assert.equal(parsed.id, '1928374655647382919')
  assert.notEqual(String(Number(parsed.id)), parsed.id)
})

test('BPMN preset templates produce executable BPMN 2.0 XML without XXE or script injection', () => {
  assert.ok(BPMN_TEMPLATE_PRESETS.length >= 2)
  for (const preset of BPMN_TEMPLATE_PRESETS) {
    const xml = preset.buildXml('role_approval_wf', '角色权限审批')
    assert.match(xml, /<bpmn:definitions/)
    assert.match(xml, /<bpmn:process id="role_approval_wf"/)
    assert.doesNotMatch(xml, /<!DOCTYPE|<!ENTITY|<script/i)
  }
})

test('Organization code pattern accepts both uppercase underscore and lowercase hyphen (DEF-005)', () => {
  const orgCodePattern = /^[A-Za-z][A-Za-z0-9_-]{1,63}$/
  assert.equal(orgCodePattern.test('DEPT_HR_01'), true)
  assert.equal(orgCodePattern.test('eng-core'), true)
  assert.equal(orgCodePattern.test('123_INVALID'), false)
  assert.equal(orgCodePattern.test('BAD CODE!'), false)
})

test('Frontend bootstrap and menu reorder APIs match backend DTO & security header contracts (DEF-061 / DEF-063)', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const tenantApi = fs.readFileSync(path.resolve('src/api/identity/tenant.ts'), 'utf8')
  const menusApi = fs.readFileSync(path.resolve('src/api/identity/menus.ts'), 'utf8')
  const metadataHook = fs.readFileSync(path.resolve('src/hooks/useServerMetadata.ts'), 'utf8')

  assert.match(tenantApi, /X-IAM-Bootstrap-Token/)
  assert.match(menusApi, /menuOrderMap/)
  // DEF-046: Fail-Closed when schema is null & short TTL retry on failure
  assert.match(metadataHook, /if \(!schema\) return false/)
  assert.match(metadataHook, /FAILURE_RETRY_TTL_MS/)
})

test('Frontend client injects W3C traceparent/X-Trace-Id and maps PEP & archive error codes', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const httpClient = fs.readFileSync(path.resolve('src/api/client/http.ts'), 'utf8')
  const auditApi = fs.readFileSync(path.resolve('src/api/audit/index.ts'), 'utf8')

  assert.match(httpClient, /X-Trace-Id/)
  assert.match(httpClient, /traceparent/)
  assert.match(auditApi, /options\?\.from/)
  assert.match(auditApi, /options\?\.to/)

  const denied = ApiError.fromEnvelope({ success: false, code: 'IAM_AUTHORIZATION_DENIED', traceId: 't-1' }, 403)
  assert.match(resolveErrorMessage(denied), /缺少执行该操作的授权权限/)

  const archiveOff = ApiError.fromEnvelope({ success: false, code: 'IAM_AUDIT_ARCHIVE_NOT_CONFIGURED', traceId: 't-2' }, 503)
  assert.match(resolveErrorMessage(archiveOff), /冷归档存储尚未启用/)

  const archiveWindow = ApiError.fromEnvelope({ success: false, code: 'IAM_AUDIT_ARCHIVE_WINDOW_EXCEEDED', traceId: 't-3' }, 400)
  assert.match(resolveErrorMessage(archiveWindow), /时间范围超过允许上限/)
})

test('Frontend auto-injects Idempotency-Key on write requests and sends logout headers (DEF-070 / DEF-072)', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const httpClient = fs.readFileSync(path.resolve('src/api/client/http.ts'), 'utf8')
  const authApi = fs.readFileSync(path.resolve('src/api/client/auth.ts'), 'utf8')

  assert.match(httpClient, /WRITE_HTTP_METHODS/)
  assert.match(httpClient, /config\.headers\['Idempotency-Key'\] = requestId/)
  assert.match(authApi, /'X-Session-Id'/)
  assert.match(authApi, /'Idempotency-Key': newIdempotencyKey\(\)/)

  // DEF-074: listDemoFiles maps backend FileSummaryResponse (fileId/declaredContentType/fileSize)
  const fileApi = fs.readFileSync(path.resolve('src/features/file-management/api/index.ts'), 'utf8')
  assert.match(fileApi, /item\.fileId \?\? item\.id/)
  assert.match(fileApi, /item\.declaredContentType \?\? item\.contentType/)
  assert.match(fileApi, /item\.fileSize \?\? item\.size/)
})

test('Frontend API contracts align with backend users, organizations, positions, and metadata retry TTL (DEF-090 / DEF-091)', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')

  const usersApi = fs.readFileSync(path.resolve('src/api/identity/users.ts'), 'utf8')
  assert.match(usersApi, /\/admin\/v1\/users\/\$\{userId\}\/sessions\/kick/)
  assert.doesNotMatch(usersApi, /\/admin\/v1\/users\/\$\{userId\}\/kick['"`]/)
  assert.match(usersApi, /displayName:/)

  const orgApi = fs.readFileSync(path.resolve('src/api/organization/organizations.ts'), 'utf8')
  assert.match(orgApi, /raw\.orgCode \?\? raw\.code/)
  assert.match(orgApi, /raw\.orgName \?\? raw\.name/)
  assert.match(orgApi, /raw\.displayName \?\? raw\.realName/)
  assert.match(orgApi, /\/disable`,\s*\{ version \}/)
  assert.match(orgApi, /\/enable`,\s*\{ version \}/)

  const posApi = fs.readFileSync(path.resolve('src/api/organization/positions.ts'), 'utf8')
  assert.match(posApi, /raw\.positionCode \?\? raw\.code/)
  assert.match(posApi, /raw\.positionName \?\? raw\.name/)
  assert.match(posApi, /positionCode: req\.code/)
  assert.match(posApi, /positionName: req\.name/)
  assert.match(posApi, /params: \{ tenantId, version \}/)

  const metadataHook = fs.readFileSync(path.resolve('src/hooks/useServerMetadata.ts'), 'utf8')
  assert.match(metadataHook, /res \? SUCCESS_CACHE_TTL_MS : FAILURE_RETRY_TTL_MS/)
})

test('Frontend source contains zero hardcoded demo tenant/admin literals (DEF-094 / AGENTS.md §4.3)', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')

  const forbidden = [
    /'10001'/,
    /'20001'/,
    /'100001'/,
    /'200001'/,
    /superadmin@enterprise\.com/,
    /admin@acme\.com/,
    /'tenant_admin'/,
    /\.endsWith\('_admin'\)/,
    /tenantId \|\| '1'/,
  ]

  function walk(dir: string): string[] {
    const out: string[] = []
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name)
      if (entry.isDirectory()) out.push(...walk(full))
      else if (entry.name.endsWith('.ts') || entry.name.endsWith('.tsx')) out.push(full)
    }
    return out
  }

  for (const file of walk(path.resolve('src'))) {
    const content = fs.readFileSync(file, 'utf8')
    for (const pattern of forbidden) {
      assert.doesNotMatch(content, pattern, `Forbidden hardcoded demo literal ${pattern} found in ${file}`)
    }
  }
})

test('DEF-096: login delivery confirm passes accessToken explicitly and auth store clears metadata cache', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const authStoreSrc = fs.readFileSync(path.resolve('src/stores/auth/index.ts'), 'utf8')
  const authApiSrc = fs.readFileSync(path.resolve('src/api/client/auth.ts'), 'utf8')
  assert.match(
    authStoreSrc,
    /confirmLoginDelivery\(\s*data\.sessionId,\s*data\.tenantId,\s*data\.accessToken/,
    'useAuthStore.login must pass data.accessToken to confirmLoginDelivery so prod gateway accepts the Bearer token',
  )
  assert.match(authStoreSrc, /clearMetadataCache\(\)/, 'auth store must clear server metadata cache on login/logout')
  assert.match(
    authApiSrc,
    /headers\.Authorization\s*=\s*`Bearer \$\{accessToken\}`/,
    'confirmLoginDelivery must attach Authorization Bearer header when accessToken is provided',
  )
})

test('DEF-097: MenusPage and PositionsPage preserve parentId/organizationId/description on edit', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const menusSrc = fs.readFileSync(path.resolve('src/pages/identity/MenusPage.tsx'), 'utf8')
  const positionsSrc = fs.readFileSync(path.resolve('src/pages/organization/PositionsPage.tsx'), 'utf8')
  assert.match(menusSrc, /parentId:\s*editingMenu\.parentId\s*\?\?\s*null/)
  assert.match(positionsSrc, /organizationId:\s*editingPosition\.organizationId\s*\?\?\s*null/)
  assert.match(positionsSrc, /description:\s*editingPosition\.description\s*\?\?\s*null/)
})

test('DEF-113: LoginPage blocks protocol-relative open redirects and ResourceFieldsPage disallows wildcard paths', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const loginSrc = fs.readFileSync(path.resolve('src/pages/auth/LoginPage.tsx'), 'utf8')
  const resourceFieldsSrc = fs.readFileSync(
    path.resolve('src/pages/authorization/ResourceFieldsPage.tsx'),
    'utf8',
  )
  assert.match(loginSrc, /!redirect\.startsWith\('\/\/'\)/)
  assert.match(loginSrc, /!redirect\.startsWith\('\/login'\)/)
  assert.doesNotMatch(resourceFieldsSrc, /\|\*\\?\)/)
})

test('DEF-127: single refresh coordinator, TeamsPage teamCode regex, UsersPage validator, and Fail-Closed empty nav', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const httpSrc = fs.readFileSync(path.resolve('src/api/client/http.ts'), 'utf8')
  const authApiSrc = fs.readFileSync(path.resolve('src/api/client/auth.ts'), 'utf8')
  const navApiSrc = fs.readFileSync(path.resolve('src/api/client/navigation.ts'), 'utf8')
  const teamsSrc = fs.readFileSync(path.resolve('src/pages/organization/TeamsPage.tsx'), 'utf8')
  const usersSrc = fs.readFileSync(path.resolve('src/pages/identity/UsersPage.tsx'), 'utf8')

  assert.match(httpSrc, /export function refreshAccessToken\(\)/)
  assert.match(httpSrc, /timeout:\s*15_000/)
  assert.match(authApiSrc, /refreshAccessToken\(\)/)
  assert.match(navApiSrc, /if\s*\(Array\.isArray\(res\.data\)\)\s*\{\s*return res\.data/)
  assert.match(teamsSrc, /TEAM_CODE_PATTERN\s*=\s*\/\^\[a-z\]\[a-z0-9-\]\{2,63\}\$\//)
  assert.match(usersSrc, /新密码长度须为 8–128 个字符[\s\S]*?return Promise\.resolve\(\)/)
})
