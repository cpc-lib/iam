import { LockOutlined, SafetyCertificateOutlined } from '@ant-design/icons'
import { Alert, Button, Card, Descriptions, Form, Input, Tag, Typography } from 'antd'
import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { resolveErrorMessage } from '@/api/client/errors'
import { verifyGuestShareLink, type VerifiedGuestAccessResponse } from '@/api/sharing/guestLinks'

export default function GuestShareAccessPage() {
  const { token } = useParams<{ token: string }>()
  const [loading, setLoading] = useState(false)
  const [errorMsg, setErrorMsg] = useState<string | null>(null)
  const [verified, setVerified] = useState<VerifiedGuestAccessResponse | null>(null)

  const handleVerify = async (values: { passcode?: string }) => {
    if (!token) {
      setErrorMsg('缺少访客分享令牌')
      return
    }
    setLoading(true)
    setErrorMsg(null)
    try {
      const res = await verifyGuestShareLink({
        token,
        passcode: values.passcode?.trim() || undefined,
      })
      setVerified(res)
    } catch (error) {
      setErrorMsg(resolveErrorMessage(error))
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-50 p-6">
      <Card className="w-full max-w-lg rounded-2xl shadow-sm">
        <div className="mb-4 flex items-center gap-3">
          <SafetyCertificateOutlined className="text-2xl text-indigo-600" />
          <div>
            <Typography.Title level={4} style={{ margin: 0 }}>
              受控外部访客资源访问
            </Typography.Title>
            <Typography.Text type="secondary">
              请输入提取码（如已设置）完成安全校验
            </Typography.Text>
          </div>
        </div>

        {errorMsg && <Alert type="error" showIcon message={errorMsg} className="mb-4" />}

        {!verified ? (
          <Form layout="vertical" onFinish={(v) => void handleVerify(v)}>
            <Form.Item name="passcode" label="访问提取码（未设提取码可直接留空）">
              <Input.Password
                prefix={<LockOutlined />}
                placeholder="4-32 位提取码"
                maxLength={32}
              />
            </Form.Item>
            <Button type="primary" htmlType="submit" loading={loading} block>
              验证并获取访问凭证
            </Button>
          </Form>
        ) : (
          <div className="space-y-4">
            <Alert
              type="success"
              showIcon
              message="访客分享链接校验通过"
              description={
                verified.watermarkEnforced
                  ? '该资源已开启强制水印保护，所有预览与导出操作均留痕审计。'
                  : '请在有效期内合规使用共享资源。'
              }
            />
            <Descriptions bordered size="small" column={1}>
              <Descriptions.Item label="资源名称">
                {verified.resourceName || verified.resourceId}
              </Descriptions.Item>
              <Descriptions.Item label="资源类型">{verified.resourceType}</Descriptions.Item>
              <Descriptions.Item label="剩余访问次数">
                <Tag color="blue">{verified.remainingAccessCount}</Tag>
              </Descriptions.Item>
              <Descriptions.Item label="强制水印">
                <Tag color={verified.watermarkEnforced ? 'orange' : 'default'}>
                  {verified.watermarkEnforced ? '已强制开启' : '未开启'}
                </Tag>
              </Descriptions.Item>
              <Descriptions.Item label="过期时间">{verified.expiresAt}</Descriptions.Item>
            </Descriptions>
          </div>
        )}
      </Card>
    </div>
  )
}
