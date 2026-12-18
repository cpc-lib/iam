import type { BatchImportUserRow } from '@/api/identity/users'

/**
 * Escapes a CSV cell and neutralizes spreadsheet formula injection (=, +, -, @, tab, CR).
 */
export function escapeCsvCell(raw: string | number | null | undefined): string {
  if (raw === null || raw === undefined) return ''
  let text = String(raw)
  if (/^[=+\-@\t\r]/.test(text)) {
    text = `'${text}`
  }
  if (/[",\r\n]/.test(text)) {
    return `"${text.replace(/"/g, '""')}"`
  }
  return text
}

/**
 * Generates a UTF-8 BOM CSV string from user export rows.
 */
export function buildUsersCsv(
  rows: Array<{
    userId: string
    username?: string | null
    realName?: string | null
    email?: string | null
    phone?: string | null
    status?: string | null
  }>,
): string {
  const header = ['userId', 'username', 'displayName', 'email', 'phone', 'status']
  const lines = [header.join(',')]
  for (const row of rows) {
    lines.push(
      [
        escapeCsvCell(row.userId),
        escapeCsvCell(row.username),
        escapeCsvCell(row.realName),
        escapeCsvCell(row.email),
        escapeCsvCell(row.phone),
        escapeCsvCell(row.status),
      ].join(','),
    )
  }
  return `\uFEFF${lines.join('\r\n')}`
}

/**
 * Parses CSV lines (`username,displayName,email,phone,initialPassword`) into BatchImportUserRow[].
 * Skips blank lines and an optional header row starting with `username`.
 */
export function parseBatchUsersCsv(csvText: string): BatchImportUserRow[] {
  const lines = csvText
    .replace(/^\uFEFF/, '')
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0)

  const rows: BatchImportUserRow[] = []
  for (let i = 0; i < lines.length; i++) {
    const cols = lines[i].split(',').map((c) => c.trim().replace(/^"(.*)"$/, '$1'))
    if (i === 0 && cols[0]?.toLowerCase() === 'username') {
      continue
    }
    const [username, displayName, email, phone, initialPassword] = cols
    if (!username && !displayName) {
      continue
    }
    rows.push({
      identityType: 'USERNAME',
      identityValue: username ?? '',
      displayName: displayName || username || '',
      email: email || undefined,
      phone: phone || undefined,
      initialPassword: initialPassword || undefined,
    })
  }
  return rows
}
