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

test('SPEC §2.2 / DEF-173 ②: multi-department user assignment APIs, org includeSecondary, approval routing, and error codes', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const usersApi = fs.readFileSync(path.resolve('src/api/identity/users.ts'), 'utf8')
  const orgApi = fs.readFileSync(path.resolve('src/api/organization/organizations.ts'), 'utf8')
  const approvalsPage = fs.readFileSync(path.resolve('src/pages/identity/ApprovalsPage.tsx'), 'utf8')

  assert.match(usersApi, /\/admin\/v1\/users\/\$\{userId\}\/assignments/)
  assert.match(usersApi, /\/set-primary/)
  assert.match(orgApi, /includeSecondary/)
  assert.match(approvalsPage, /applicantDepartmentId/)

  for (const [code, pattern] of [
    ['IAM_PRIMARY_ASSIGNMENT_REQUIRED', /主部门/],
    ['IAM_PRIMARY_ASSIGNMENT_CONFLICT', /切换新主部门/],
    ['IAM_ASSIGNMENT_TARGET_INVALID', /不存在|已停用/],
    ['IAM_APPROVAL_DEPARTMENT_NOT_ASSIGNED', /发起部门/],
    ['IAM_POSITION_IN_USE', /生效任职/],
  ] as const) {
    const err = ApiError.fromEnvelope({ success: false, code, traceId: 't-assign' }, 409)
    assert.match(resolveErrorMessage(err), pattern)
  }
})

test('DEF-174 ② / DEF-178 ③ / DEF-181 ①②③: role API permissions UI, field sharing, smart login, real dashboard, and policy simulator', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const { detectIdentityType } = await import('../src/utils/identityType.ts')

  // Smart login identity type auto-detection (DEF-181 ②)
  assert.equal(detectIdentityType('alice@acme.com'), 'EMAIL')
  assert.equal(detectIdentityType(' 13800138000 '), 'PHONE')
  assert.equal(detectIdentityType('+8613800138000'), 'PHONE')
  assert.equal(detectIdentityType('alice_01'), 'USERNAME')
  assert.equal(detectIdentityType(''), 'USERNAME')

  const rolesPage = fs.readFileSync(path.resolve('src/pages/identity/RolesPage.tsx'), 'utf8')
  const rolesApi = fs.readFileSync(path.resolve('src/api/identity/roles.ts'), 'utf8')
  const sharesPage = fs.readFileSync(path.resolve('src/pages/sharing/SharesPage.tsx'), 'utf8')
  const dashboardPage = fs.readFileSync(path.resolve('src/pages/dashboard/DashboardPage.tsx'), 'utf8')
  const loginPage = fs.readFileSync(path.resolve('src/pages/auth/LoginPage.tsx'), 'utf8')
  const explainPage = fs.readFileSync(path.resolve('src/pages/authorization/ExplainPage.tsx'), 'utf8')
  const explainApi = fs.readFileSync(path.resolve('src/api/authorization/explain.ts'), 'utf8')

  // DEF-174 ②: RolesPage wires permission catalog + role API permissions replacement
  assert.match(rolesApi, /\/admin\/v1\/roles\/permissions\/catalog/)
  assert.match(rolesApi, /\/admin\/v1\/roles\/\$\{roleId\}\/permissions/)
  assert.match(rolesPage, /replaceRolePermissions/)
  assert.match(rolesPage, /getPermissionCatalog/)

  // DEF-178 ③: SharesPage no longer hardcodes fields: []
  assert.doesNotMatch(sharesPage, /fields:\s*\[\s*\],\s*\n\s*expireAt/)
  assert.match(sharesPage, /listResourceFields/)
  assert.match(sharesPage, /toShareFieldGrants/)

  // DEF-181 ①②③: Dashboard uses real displayName + teams/shares/approvals + nav gating; Login remembers tenant; ExplainPage has simulator
  assert.match(dashboardPage, /user\?\.displayName/)
  assert.match(dashboardPage, /listTeams/)
  assert.match(dashboardPage, /listShares/)
  assert.match(dashboardPage, /useNavigationStore/)
  assert.match(loginPage, /iam\.lastTenantCode/)
  assert.match(loginPage, /detectIdentityType/)
  assert.match(explainApi, /\/admin\/v1\/authorization\/simulate/)
  assert.match(explainPage, /simulateAuthorization/)
})

test('DEF-170 ① / DEF-173 ④ / DEF-176 ② / DEF-179 ③: tenant rate-limit error, forced RESET_REQUIRED, JIT expireAt, and /profile portal', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')

  const rateErr = ApiError.fromEnvelope({ success: false, code: 'IAM_TENANT_RATE_LIMIT_EXCEEDED', traceId: 't-rl' }, 429)
  assert.match(resolveErrorMessage(rateErr), /租户.*配额上限/)

  const layoutSrc = fs.readFileSync(path.resolve('src/layouts/BasicLayout/index.tsx'), 'utf8')
  const authStoreSrc = fs.readFileSync(path.resolve('src/stores/auth/index.ts'), 'utf8')
  const routerSrc = fs.readFileSync(path.resolve('src/app/router/index.tsx'), 'utf8')
  const rolesPageSrc = fs.readFileSync(path.resolve('src/pages/identity/RolesPage.tsx'), 'utf8')
  const profilePageSrc = fs.readFileSync(path.resolve('src/pages/profile/ProfilePage.tsx'), 'utf8')

  // DEF-173 ④: forced RESET_REQUIRED modal & refresh preserves flag
  assert.match(layoutSrc, /mustResetPassword = Boolean\(user\?\.passwordResetRequired\)/)
  assert.match(layoutSrc, /closable=\{!forced\}/)
  assert.match(authStoreSrc, /passwordResetRequired: Boolean\(data\.passwordResetRequired\)/)

  // DEF-176 ②: JIT expireAt passed to bindUserRole
  assert.match(rolesPageSrc, /expireAt:\s*expireAtIso/)

  // DEF-179 ③: /profile self-service personal center registered and linked
  assert.match(routerSrc, /path="profile"/)
  assert.match(layoutSrc, /navigate\('\/profile'\)/)
  assert.match(profilePageSrc, /listUserAssignments/)
  assert.match(profilePageSrc, /listSessions/)
})

test('SPEC 48: platform tenant package & menu entitlement error codes, API client, and TenantsPage governance drawers', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')

  const adminReqErr = ApiError.fromEnvelope({ success: false, code: 'IAM_PLATFORM_ADMIN_REQUIRED', traceId: 't-p1' }, 403)
  assert.match(resolveErrorMessage(adminReqErr), /平台根租户超级管理员/)
  const platformOnlyErr = ApiError.fromEnvelope({ success: false, code: 'IAM_PLATFORM_ONLY_MENU_FORBIDDEN', traceId: 't-p2' }, 403)
  assert.match(resolveErrorMessage(platformOnlyErr), /平台控制面专属菜单/)
  const exceedsErr = ApiError.fromEnvelope({ success: false, code: 'IAM_TENANT_MENU_EXCEEDS_ENTITLEMENT', traceId: 't-p3' }, 403)
  assert.match(resolveErrorMessage(exceedsErr), /授权.*菜单边界/)
  const conflictErr = ApiError.fromEnvelope({ success: false, code: 'IAM_TENANT_ENTITLEMENT_VERSION_CONFLICT', traceId: 't-p4' }, 409)
  assert.match(resolveErrorMessage(conflictErr), /菜单授权版本/)

  const governanceApi = fs.readFileSync(path.resolve('src/api/system/platformGovernance.ts'), 'utf8')
  const tenantsPage = fs.readFileSync(path.resolve('src/pages/system/TenantsPage.tsx'), 'utf8')

  assert.match(governanceApi, /\/admin\/v1\/platform\/menu-catalog\/tree/)
  assert.match(governanceApi, /\/admin\/v1\/platform\/tenant-packages/)
  assert.match(governanceApi, /\/admin\/v1\/platform\/tenants\/\$\{tenantId\}\/menus/)
  assert.match(tenantsPage, /assignTenantMenus/)
  assert.match(tenantsPage, /listTenantPackages/)
  assert.match(tenantsPage, /菜单套餐管理/)
  assert.match(tenantsPage, /分配菜单/)
  // AGENTS.md §4.3: never hardcode role checks on the frontend
  assert.doesNotMatch(tenantsPage, /role\s*===\s*['"](SUPER_ADMIN|ADMIN)['"]/)
})

test('Round 8 (SPEC 48 Phase 2 / DEF-172 / DEF-182 ①): package batch sync, tenant policy & hard quota, and CSV bulk user import/export', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const { buildUsersCsv, escapeCsvCell, parseBatchUsersCsv } = await import('../src/utils/csvUsers.ts')

  const quotaErr = ApiError.fromEnvelope({ success: false, code: 'IAM_TENANT_QUOTA_EXCEEDED', traceId: 't-q1' }, 403)
  assert.match(resolveErrorMessage(quotaErr), /资源配额上限/)

  // Formula injection neutralization + RFC 4180 quoting
  assert.equal(escapeCsvCell('=CMD()'), "'=CMD()")
  assert.equal(escapeCsvCell('+1+1'), "'+1+1")
  assert.equal(escapeCsvCell('a,b'), '"a,b"')

  const csv = buildUsersCsv([
    { userId: '9007199254740993', username: 'alice', realName: '=Alice', email: 'a@x.com', phone: '13800138000', status: 'ACTIVE' },
  ])
  assert.ok(csv.startsWith('\uFEFFuserId,username,displayName,email,phone,status'))
  assert.match(csv, /9007199254740993,alice,'=Alice,a@x\.com,13800138000,ACTIVE/)

  const parsed = parseBatchUsersCsv(
    'username,displayName,email,phone,initialPassword\nalice_01,张三,alice@x.com,13800138001,InitPass123!\nbob_02,李四',
  )
  assert.equal(parsed.length, 2)
  assert.equal(parsed[0].identityValue, 'alice_01')
  assert.equal(parsed[0].displayName, '张三')
  assert.equal(parsed[1].identityValue, 'bob_02')

  const governanceApi = fs.readFileSync(path.resolve('src/api/system/platformGovernance.ts'), 'utf8')
  const tenantsPage = fs.readFileSync(path.resolve('src/pages/system/TenantsPage.tsx'), 'utf8')
  const usersApi = fs.readFileSync(path.resolve('src/api/identity/users.ts'), 'utf8')
  const usersPage = fs.readFileSync(path.resolve('src/pages/identity/UsersPage.tsx'), 'utf8')

  assert.match(governanceApi, /\/admin\/v1\/platform\/tenant-packages\/\$\{packageId\}\/sync/)
  assert.match(governanceApi, /\/admin\/v1\/platform\/tenants\/\$\{tenantId\}\/governance-config/)
  assert.match(tenantsPage, /syncTenantPackage/)
  assert.match(tenantsPage, /updateTenantGovernanceConfig/)
  assert.match(tenantsPage, /安全与配额/)
  assert.match(tenantsPage, /同步租户/)
  assert.match(usersApi, /\/admin\/v1\/users\/batch-import/)
  assert.match(usersPage, /batchImportUsers/)
  assert.match(usersPage, /导出 CSV/)
  assert.match(usersPage, /批量导入/)
})

test('Round 9 (DEF-172 ③ / DEF-173 ④ / DEF-179 ①② / DEF-182 ③): offboarding, INVITED activation, dual workspace switcher, and i18n', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')
  const { translate, PLATFORM_CONTROL_PLANE_PATHS } = await import('../src/i18n/index.ts')

  assert.equal(translate('zh-CN', 'workspace.platform'), '平台运营')
  assert.equal(translate('en-US', 'workspace.platform'), 'Platform Ops')
  assert.ok(PLATFORM_CONTROL_PLANE_PATHS.has('/system/tenants'))
  assert.ok(PLATFORM_CONTROL_PLANE_PATHS.has('/system/dead-letters'))

  const coolingErr = ApiError.fromEnvelope({ success: false, code: 'IAM_OFFBOARDING_COOLING_ACTIVE', traceId: 't-o1' }, 409)
  assert.match(resolveErrorMessage(coolingErr), /解约冷静期尚未结束/)
  const expiredErr = ApiError.fromEnvelope({ success: false, code: 'IAM_INVITATION_EXPIRED', traceId: 't-i1' }, 410)
  assert.match(resolveErrorMessage(expiredErr), /激活令牌已过期/)

  const routerSrc = fs.readFileSync(path.resolve('src/app/router/index.tsx'), 'utf8')
  const layoutSrc = fs.readFileSync(path.resolve('src/layouts/BasicLayout/index.tsx'), 'utf8')
  const tenantsPage = fs.readFileSync(path.resolve('src/pages/system/TenantsPage.tsx'), 'utf8')
  const usersPage = fs.readFileSync(path.resolve('src/pages/identity/UsersPage.tsx'), 'utf8')
  const activatePage = fs.readFileSync(path.resolve('src/pages/auth/ActivateAccountPage.tsx'), 'utf8')

  assert.match(routerSrc, /path="\/activate"/)
  assert.match(activatePage, /activateUserInvitation/)
  assert.match(usersPage, /issueUserInvitation/)
  assert.match(tenantsPage, /initiateTenantOffboarding/)
  assert.match(tenantsPage, /finalizeTenantOffboarding/)
  assert.match(layoutSrc, /hasPlatformWorkspace/)
  assert.match(layoutSrc, /PLATFORM_CONTROL_PLANE_PATHS/)
  assert.match(layoutSrc, /setLocale/)
  // AGENTS.md §4.3: zero hardcoded role checks in BasicLayout
  assert.doesNotMatch(layoutSrc, /role\s*===\s*['"](SUPER_ADMIN|ADMIN)['"]/)
})

test('Round 10 (DEF-170 ② / DEF-176 ①③ / DEF-169 Phase 1): resilience errors, TOTP MFA, Service API Keys, and Access Certification UI', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')

  const cbErr = ApiError.fromEnvelope({ success: false, code: 'IAM_DEPENDENCY_CIRCUIT_OPEN', traceId: 't-cb1' }, 503)
  assert.match(resolveErrorMessage(cbErr), /熔断保护/)

  const mfaApi = fs.readFileSync(path.resolve('src/api/auth/mfaAndApiKeys.ts'), 'utf8')
  const certApi = fs.readFileSync(path.resolve('src/api/authorization/certifications.ts'), 'utf8')
  const profilePage = fs.readFileSync(path.resolve('src/pages/profile/ProfilePage.tsx'), 'utf8')
  const explainPage = fs.readFileSync(path.resolve('src/pages/authorization/ExplainPage.tsx'), 'utf8')

  assert.match(mfaApi, /\/api\/v1\/auth\/mfa\/totp\/enroll/)
  assert.match(mfaApi, /\/admin\/v1\/auth\/api-keys/)
  assert.match(certApi, /\/admin\/v1\/authorization\/certifications/)
  assert.match(profilePage, /双因素认证（TOTP）/)
  assert.match(profilePage, /API 密钥（机器身份）/)
  assert.match(explainPage, /定期访问认证/)
  assert.match(explainPage, /decideCertificationItem/)
})

test('Round 11 (DEF-177 ①② / DEF-182 ②): notification center, guest share links, and cursor pagination contracts', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')

  const guestErr = ApiError.fromEnvelope(
    { success: false, code: 'IAM_GUEST_SHARE_PASSCODE_INVALID', traceId: 't-gsl1' },
    403,
  )
  assert.match(resolveErrorMessage(guestErr), /提取码/)

  const notifApi = fs.readFileSync(path.resolve('src/api/system/notifications.ts'), 'utf8')
  const guestApi = fs.readFileSync(path.resolve('src/api/sharing/guestLinks.ts'), 'utf8')
  const layoutSrc = fs.readFileSync(path.resolve('src/layouts/BasicLayout/index.tsx'), 'utf8')
  const sharesPage = fs.readFileSync(path.resolve('src/pages/sharing/SharesPage.tsx'), 'utf8')
  const usersApi = fs.readFileSync(path.resolve('src/api/identity/users.ts'), 'utf8')

  assert.match(notifApi, /\/api\/v1\/notifications/)
  assert.match(notifApi, /\/admin\/v1\/notifications\/channels/)
  assert.match(guestApi, /\/api\/v1\/shares\/guest-links/)
  assert.match(guestApi, /\/api\/v1\/public\/guest-shares\/verify/)
  assert.match(layoutSrc, /NotificationCenterButton/)
  assert.match(sharesPage, /GuestShareLinksSection/)
  assert.match(usersApi, /\/admin\/v1\/users\/cursor/)
})

test('Round 12 (DEF-173 ① / DEF-169 Phase 2): global person memberships, handover checklist, OIDC PKCE & IdP federation', async () => {
  const fs = await import('node:fs')
  const path = await import('node:path')

  const oidcErr = ApiError.fromEnvelope(
    { success: false, code: 'IAM_OIDC_INVALID_GRANT', traceId: 't-oidc1' },
    400,
  )
  assert.match(resolveErrorMessage(oidcErr), /PKCE/)

  const membershipsApi = fs.readFileSync(path.resolve('src/api/identity/memberships.ts'), 'utf8')
  const oidcApi = fs.readFileSync(path.resolve('src/api/auth/oidcFederation.ts'), 'utf8')
  const profilePage = fs.readFileSync(path.resolve('src/pages/profile/ProfilePage.tsx'), 'utf8')

  assert.match(membershipsApi, /\/api\/v1\/memberships\/me/)
  assert.match(membershipsApi, /\/offboarding-handover/)
  assert.match(oidcApi, /\/admin\/v1\/auth\/oidc\/clients/)
  assert.match(oidcApi, /\/admin\/v1\/auth\/identity-providers/)
  assert.match(profilePage, /MyMembershipsTab/)
  assert.match(profilePage, /OidcAndFederationTab/)
})
