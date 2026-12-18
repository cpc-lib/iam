export type IdentityType = 'USERNAME' | 'EMAIL' | 'PHONE'

/** DEF-181: 根据用户输入自动识别登录标识类型（邮箱 / 手机号 / 用户名）。 */
export function detectIdentityType(value: string): IdentityType {
  const trimmed = value.trim()
  if (!trimmed) return 'USERNAME'
  if (trimmed.includes('@')) return 'EMAIL'
  if (/^(\+[1-9]\d{6,14}|1[3-9]\d{9})$/.test(trimmed)) return 'PHONE'
  return 'USERNAME'
}
