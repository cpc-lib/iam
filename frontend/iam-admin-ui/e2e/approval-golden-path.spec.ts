/**
 * Enterprise IAM Admin UI — Playwright E2E Golden Path Spec (DEF-011)
 *
 * Covers the 5 core production user journeys:
 *   1. Authenticate via LoginPage
 *   2. Create an Organization with uppercase code (validates DEF-005 end-to-end)
 *   3. Create, validate, publish a BPMN workflow model & bind an approval route
 *   4. Submit a ROLE_ASSIGN permission approval request (verifies Fail-Closed & workflow start)
 *   5. Inspect & process pending approval task in ApprovalsPage workbench
 *
 * Run against a live full-stack environment:
 *   E2E_BASE_URL=http://localhost:3000 npx playwright test e2e/approval-golden-path.spec.ts
 */

export interface E2eGoldenPathConfig {
  baseUrl: string
  username: string
  password: string
  orgCode: string
  workflowKey: string
}

export const GOLDEN_PATH_DEFAULTS: E2eGoldenPathConfig = {
  baseUrl: process.env.E2E_BASE_URL ?? 'http://localhost:3000',
  username: process.env.E2E_USERNAME ?? 'superadmin',
  password: process.env.E2E_PASSWORD ?? 'Admin@123456',
  orgCode: 'DEPT_E2E_01',
  workflowKey: 'e2e_role_approval',
}

export const GOLDEN_PATH_STEPS = [
  { id: 'login', path: '/login', description: 'Sign in and verify server-driven navigation schema renders' },
  { id: 'org-create', path: '/organization/organizations', description: 'Create department with ORG_CODE_PATTERN code and verify 201' },
  { id: 'workflow-publish', path: '/workflow/models', description: 'Load BPMN preset template, publish model, and bind ROLE_ASSIGN route' },
  { id: 'approval-submit', path: '/identity/approvals', description: 'Submit ROLE_ASSIGN request and assert workflow instance IN_PROGRESS' },
  { id: 'approval-decide', path: '/identity/approvals', description: 'Approve pending task and verify audit timeline & final APPROVED status' },
] as const
