import { LockOutlined, ApartmentOutlined, UserOutlined } from '@ant-design/icons'
import { App, Button, Form, Input, Select } from 'antd'
import { useEffect, useRef } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { detectIdentityType } from '@/api/client/auth'
import type { IdentityType } from '@/api/client/auth'
import { useAuthStore } from '@/stores/auth'

const LAST_TENANT_CODE_KEY = 'iam.lastTenantCode'
const TENANT_CODE_PATTERN = /^[a-z][a-z0-9-]{2,63}$/

interface LoginFormValues {
  tenantCode: string
  identityType: IdentityType
  identity: string
  password: string
}

const IDENTITY_TYPE_OPTIONS = [
  { value: 'USERNAME', label: '用户名' },
  { value: 'EMAIL', label: '邮箱' },
  { value: 'PHONE', label: '手机号' },
]

function resolveInitialTenantCode(urlTenant: string | null): string {
  const candidate = urlTenant?.trim() ?? ''
  if (TENANT_CODE_PATTERN.test(candidate)) {
    return candidate
  }
  try {
    const saved = localStorage.getItem(LAST_TENANT_CODE_KEY)?.trim() ?? ''
    if (TENANT_CODE_PATTERN.test(saved)) {
      return saved
    }
  } catch {
    // ignore storage access errors
  }
  return ''
}

export default function LoginPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const { message } = App.useApp()
  const [form] = Form.useForm<LoginFormValues>()
  const manualIdentityTypeRef = useRef(false)

  const status = useAuthStore((s) => s.status)
  const login = useAuthStore((s) => s.login)

  const urlTenant = searchParams.get('tenant')

  useEffect(() => {
    const initialTenant = resolveInitialTenantCode(urlTenant)
    if (initialTenant) {
      form.setFieldValue('tenantCode', initialTenant)
    }
  }, [form, urlTenant])

  const handleIdentityChange = (value: string) => {
    if (manualIdentityTypeRef.current) return
    const detected = detectIdentityType(value)
    if (form.getFieldValue('identityType') !== detected) {
      form.setFieldValue('identityType', detected)
    }
  }

  const handleFinish = async (values: LoginFormValues) => {
    const normalizedTenantCode = values.tenantCode.trim()
    const ok = await login({
      ...values,
      tenantCode: normalizedTenantCode,
      identity: values.identity.trim(),
    })
    if (ok) {
      try {
        localStorage.setItem(LAST_TENANT_CODE_KEY, normalizedTenantCode)
      } catch {
        // ignore storage access errors
      }
      message.success('登录成功')
      const redirect = searchParams.get('redirect')
      // DEF-113: Reject protocol-relative (//evil.com), backslash (/\evil.com), and /login loop redirects.
      const isSafeRedirect =
        !!redirect &&
        redirect.startsWith('/') &&
        !redirect.startsWith('//') &&
        !redirect.startsWith('/\\') &&
        !redirect.startsWith('/login')
      navigate(isSafeRedirect ? redirect : '/dashboard', { replace: true })
    } else {
      message.error(useAuthStore.getState().error ?? '登录失败，请稍后重试')
    }
  }

  return (
    <Form<LoginFormValues>
      form={form}
      layout="vertical"
      requiredMark={false}
      initialValues={{
        tenantCode: resolveInitialTenantCode(urlTenant),
        identityType: 'USERNAME',
      }}
      onFinish={handleFinish}
    >
      <Form.Item
        name="tenantCode"
        label="租户编码"
        extra="支持 URL ?tenant= 预填，登录成功后自动记住上次租户编码"
        rules={[
          { required: true, whitespace: true, message: '请输入租户编码' },
          {
            pattern: TENANT_CODE_PATTERN,
            message: '租户编码需以小写字母开头，3-64 位小写字母/数字/连字符',
          },
        ]}
      >
        <Input
          prefix={<ApartmentOutlined className="text-slate-300" />}
          placeholder="例如：acme-corp"
          size="large"
          autoComplete="organization"
        />
      </Form.Item>
      <Form.Item
        name="identity"
        label="登录账号"
        extra="输入邮箱（含 @）或手机号将自动识别登录方式"
        rules={[{ required: true, whitespace: true, message: '请输入登录账号' }]}
      >
        <Input
          prefix={<UserOutlined className="text-slate-300" />}
          placeholder="用户名 / 工作邮箱 / 手机号"
          size="large"
          autoComplete="username"
          onChange={(e) => handleIdentityChange(e.target.value)}
        />
      </Form.Item>
      <Form.Item name="identityType" label="登录方式">
        <Select
          options={IDENTITY_TYPE_OPTIONS}
          onChange={() => {
            manualIdentityTypeRef.current = true
          }}
        />
      </Form.Item>
      <Form.Item name="password" label="密码" rules={[{ required: true, message: '请输入密码' }]}>
        <Input.Password
          prefix={<LockOutlined className="text-slate-300" />}
          placeholder="请输入密码"
          size="large"
          autoComplete="current-password"
        />
      </Form.Item>
      <Form.Item className="mb-2">
        <Button type="primary" htmlType="submit" size="large" block loading={status === 'loading'}>
          登 录
        </Button>
      </Form.Item>
      <div className="mt-2 text-center text-xs text-slate-400">
        如需开通企业账号，请联系所属租户管理员
      </div>
    </Form>
  )
}
