import http from '@/api/client/http'
import { newIdempotencyKey } from './idempotency'

export type LeaveType = 'ANNUAL' | 'SICK' | 'PERSONAL' | 'COMPENSATORY'
export type LeaveRequestStatus = 'PENDING_APPROVAL' | 'APPROVED' | 'REJECTED' | 'CANCELLED'

export interface LeaveRequestItem {
  id: string
  tenantId: string
  applicantUserId: string
  applicantDepartmentId?: string | null
  leaveType: LeaveType
  startDate: string
  endDate: string
  workingDays: number
  reason: string
  status: LeaveRequestStatus
  version: number
  createdAt: string
  updatedAt: string
}

export interface LeaveRequestPage {
  items: LeaveRequestItem[]
  total: number
  page: number
  pageSize: number
}

export interface SubmitLeaveRequestInput {
  applicantDepartmentId?: string
  leaveType: LeaveType
  startDate: string
  endDate: string
  reason: string
}

/**
 * Calculates inclusive working days (Monday–Friday, excluding Saturday and Sunday)
 * between two YYYY-MM-DD date strings.
 */
export function calculateWorkingDays(startDate: string, endDate: string): number {
  if (!startDate || !endDate) return 0
  const start = new Date(`${startDate}T00:00:00Z`)
  const end = new Date(`${endDate}T00:00:00Z`)
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime()) || end < start) {
    return 0
  }
  let days = 0
  const cursor = new Date(start)
  while (cursor <= end) {
    const dow = cursor.getUTCDay()
    if (dow !== 0 && dow !== 6) {
      days += 1
    }
    cursor.setUTCDate(cursor.getUTCDate() + 1)
  }
  return days
}

export async function listLeaveRequests(params: {
  mineOnly?: boolean
  status?: LeaveRequestStatus
  page?: number
  pageSize?: number
} = {}): Promise<LeaveRequestPage> {
  const { data } = await http.get<LeaveRequestPage>('/api/v1/leave-requests', { params })
  return data
}

export async function submitLeaveRequest(
  input: SubmitLeaveRequestInput,
  idempotencyKey = newIdempotencyKey(),
): Promise<LeaveRequestItem> {
  const { data } = await http.post<LeaveRequestItem>('/api/v1/leave-requests', input, {
    headers: { 'Idempotency-Key': idempotencyKey },
  })
  return data
}

export async function cancelLeaveRequest(
  id: string,
  idempotencyKey = newIdempotencyKey(),
): Promise<LeaveRequestItem> {
  const { data } = await http.post<LeaveRequestItem>(
    `/api/v1/leave-requests/${id}/cancel`,
    {},
    { headers: { 'Idempotency-Key': idempotencyKey } },
  )
  return data
}

export async function decideLeaveRequest(
  id: string,
  status: 'APPROVED' | 'REJECTED',
  idempotencyKey = newIdempotencyKey(),
): Promise<LeaveRequestItem> {
  const { data } = await http.post<LeaveRequestItem>(
    `/api/v1/leave-requests/${id}/approval-callback`,
    { status },
    { headers: { 'Idempotency-Key': idempotencyKey } },
  )
  return data
}
