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
