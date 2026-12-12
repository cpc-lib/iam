import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import test from 'node:test'
import { BPMN_TEMPLATE_PRESETS } from '../src/components/workflow/bpmnTemplates.ts'

function collectTsFiles(dir: string): string[] {
  const results: string[] = []
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) {
      results.push(...collectTsFiles(full))
    } else if (entry.name.endsWith('.ts') || entry.name.endsWith('.tsx')) {
      results.push(full)
    }
  }
  return results
}

test('BPMN multi-stage template defines DEPT_LEADER, conditional gateway, countersign, and CC nodes', () => {
  const multiStage = BPMN_TEMPLATE_PRESETS.find((p) => p.key === 'multi-stage-conditional')
  assert.ok(multiStage, 'multi-stage-conditional template must exist')
  const xml = multiStage.buildXml('perm_approval_v1', '权限多级审批')

  assert.match(xml, /iam:assigneeStrategy="DEPT_LEADER"/)
  assert.match(xml, /iam:approvalMode="QUORUM_COUNT"|iam:approvalMode="AND_SIGN"/)
  assert.match(xml, /<bpmn:exclusiveGateway/)
  assert.match(xml, /iam:emptyAssigneePolicy="BLOCK"/)
  assert.match(xml, /iamAssigneeResolver\.resolve\(execution\)/)
  assert.match(xml, /iamCountersign\.isCompleted\(execution\)/)
})

test('Frontend source adheres to AGENTS.md §4.3 (zero hardcoded role literal guards in pages)', () => {
  const pagesDir = path.resolve(import.meta.dirname, '../src/pages')
  const files = collectTsFiles(pagesDir)
  assert.ok(files.length > 0, 'Expected page files under src/pages')

  const forbiddenPattern = /\brole\s*===\s*['"](ADMIN|SUPER_ADMIN|TENANT_ADMIN)['"]/
  for (const file of files) {
    const content = fs.readFileSync(file, 'utf8')
    assert.doesNotMatch(
      content,
      forbiddenPattern,
      `Hardcoded role literal check found in ${path.relative(pagesDir, file)}`,
    )
  }
})

test('OrganizationsPage uses unified cross-contract ORG_CODE_PATTERN (DEF-005)', () => {
  const orgPagePath = path.resolve(import.meta.dirname, '../src/pages/organization/OrganizationsPage.tsx')
  const source = fs.readFileSync(orgPagePath, 'utf8')
  assert.match(source, /ORG_CODE_PATTERN\s*=\s*\/\^\[A-Za-z\]\[A-Za-z0-9_-\]\{1,63\}\$\//)
})

test('Frontend API clients never invoke blocked /internal/v1/ endpoints (DEF-020)', () => {
  const apiDir = path.resolve(import.meta.dirname, '../src/api')
  const files = collectTsFiles(apiDir)
  assert.ok(files.length > 0, 'Expected API files under src/api')
  for (const file of files) {
    const content = fs.readFileSync(file, 'utf8')
    assert.doesNotMatch(
      content,
      /\/internal\/v1\//,
      `Blocked internal API path referenced in ${path.relative(apiDir, file)}`,
    )
  }
})

test('Page operation gates use permission codes, never DOM control ids (DEF-146)', () => {
  const pagesDir = path.resolve(import.meta.dirname, '../src/pages')
  const files = collectTsFiles(pagesDir)
  assert.ok(files.length > 0, 'Expected page files under src/pages')

  for (const file of files) {
    const content = fs.readFileSync(file, 'utf8')
    const controlIds = content.match(/hasOperation\(\s*['"]btn-[^'"]*['"]\s*\)/g)
    assert.equal(
      controlIds,
      null,
      `hasOperation must receive an operationId (resource:action); control id found in ${path.relative(pagesDir, file)}: ${controlIds?.join(', ')}`,
    )
  }
})
