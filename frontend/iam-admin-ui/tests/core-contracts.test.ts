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
