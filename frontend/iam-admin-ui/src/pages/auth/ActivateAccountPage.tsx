import { useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { CheckCircleOutlined, KeyOutlined, SafetyCertificateOutlined } from '@ant-design/icons'
import { Alert, App, Button, Card, Form, Input, Result } from 'antd'
import { resolveErrorMessage } from '@/api/client/errors'
import { activateUserInvitation } from '@/api/identity/users'

interface ActivateFormValues {
  tenantCode: string
  token: string
  newPassword: string
  confirmPassword: string
}

export default function ActivateAccountPage() {
  const { message } = App.useApp()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const [form] = Form.useForm<ActivateFormValues>()
  const [submitting, setSubmitting] = useState(false)
  const [activatedTenantCode, setActivatedTenantCode] = useState<string | null>(null)

  const handleSubmit = async (values: ActivateFormValues) => {
    setSubmitting(true)
    try {
      const res = await activateUserInvitation({
        tenantCode: values.tenantCode.trim(),
        token: values.token.trim(),
        newPassword: values.newPassword,
      })
      setActivatedTenantCode(res.tenantCode)
      message.success('账号激活成功，请使用新密码登录')
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setSubmitting(false)
    }
  }

  if (activatedTenantCode) {
    return (
      <Card className="w-full max-w-md shadow-lg rounded-2xl">
        <Result
          status="success"
          icon={<CheckCircleOutlined />}
          title="账号激活成功"
          subTitle={`您已成功激活租户【${activatedTenantCode}】下的企业账号并完成初始密码设置。`}
          extra={[
            <Button
              key="login"
              type="primary"
              onClick={() => navigate(`/login?tenant=${encodeURIComponent(activatedTenantCode)}`)}
            >
              前往登录
            </Button>,
          ]}
        />
      </Card>
    )
  }

  return (
    <Card className="w-full max-w-md shadow-lg rounded-2xl">
      <div className="mb-5 text-center">
        <div className="mx-auto mb-3 flex h-12 w-12 items-center justify-center rounded-2xl bg-blue-50 text-blue-600">
          <SafetyCertificateOutlined className="text-2xl" />
        </div>
        <h1 className="text-xl font-semibold text-slate-800 m-0">受邀账号激活</h1>
        <p className="mt-1 text-xs text-slate-500 m-0">
          请输入管理员下发的一次性激活令牌并设置您的个人登录密码
        </p>
      </div>

      <Alert
        type="info"
        showIcon
        className="mb-4"
        message="激活令牌仅限一次性使用，激活成功后将自动失效。"
      />

      <Form<ActivateFormValues>
        form={form}
        layout="vertical"
        initialValues={{
          tenantCode: searchParams.get('tenant') ?? '',
          token: searchParams.get('token') ?? '',
        }}
        onFinish={(values) => void handleSubmit(values)}
      >
        <Form.Item
          name="tenantCode"
          label="企业租户编码"
          rules={[{ required: true, message: '请输入企业租户编码' }]}
        >
          <Input placeholder="例如 acme" maxLength={64} />
        </Form.Item>
        <Form.Item
          name="token"
          label="激活令牌"
          rules={[{ required: true, message: '请输入激活令牌' }]}
        >
          <Input placeholder="粘贴一次性激活令牌" maxLength={256} />
        </Form.Item>
        <Form.Item
          name="newPassword"
          label="设置个人密码"
          rules={[
            { required: true, message: '请设置登录密码' },
            { min: 8, max: 128, message: '密码长度须为 8–128 个字符' },
          ]}
        >
          <Input.Password prefix={<KeyOutlined />} placeholder="8–128 位密码" autoComplete="new-password" />
        </Form.Item>
        <Form.Item
          name="confirmPassword"
          label="确认密码"
          dependencies={['newPassword']}
          rules={[
            { required: true, message: '请再次输入密码' },
            ({ getFieldValue }) => ({
              validator(_, value) {
                if (!value || getFieldValue('newPassword') === value) {
                  return Promise.resolve()
                }
                return Promise.reject(new Error('两次输入的密码不一致'))
              },
            }),
          ]}
        >
          <Input.Password prefix={<KeyOutlined />} placeholder="请再次输入密码" autoComplete="new-password" />
        </Form.Item>
        <Button type="primary" htmlType="submit" block size="large" loading={submitting}>
          激活账号
        </Button>
        <div className="mt-3 text-center">
          <Button type="link" onClick={() => navigate('/login')}>
            返回登录页
          </Button>
        </div>
      </Form>
    </Card>
  )
}
