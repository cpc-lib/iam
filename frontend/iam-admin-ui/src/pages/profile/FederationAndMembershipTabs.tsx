import { PlusOutlined, ReloadOutlined, StopOutlined } from '@ant-design/icons'
import {
  Alert,
  App,
  Button,
  Card,
  Empty,
  Form,
  Input,
  Modal,
  Popconfirm,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Typography,
} from 'antd'
import type { TableColumnsType } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { resolveErrorMessage } from '@/api/client/errors'
import {
  disableIdentityProvider,
  disableOidcClient,
  listIdentityProviders,
  listOidcClients,
  registerOidcClient,
  upsertIdentityProvider,
  type IdentityProviderItem,
  type OidcClientItem,
} from '@/api/auth/oidcFederation'
import {
  listMyTenantMemberships,
  type UserTenantMembershipItem,
} from '@/api/identity/memberships'

export function MyMembershipsTab() {
  const { message } = App.useApp()
  const [items, setItems] = useState<UserTenantMembershipItem[]>([])
  const [loading, setLoading] = useState(false)

  const load = useCallback(async () => {
    setLoading(true)
    try {
      setItems(await listMyTenantMemberships())
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }, [message])

  useEffect(() => {
    void load()
  }, [load])

  const columns: TableColumnsType<UserTenantMembershipItem> = [
    { title: '自然人全局 ID', dataIndex: 'personId', width: 170 },
    { title: '归属租户 ID', dataIndex: 'tenantId', width: 140 },
    { title: '租户内用户 ID', dataIndex: 'userId', width: 170 },
    { title: '成员角色', dataIndex: 'membershipRole', width: 120, render: (v: string) => <Tag color="blue">{v}</Tag> },
    {
      title: '默认租户',
      dataIndex: 'isDefault',
      width: 100,
      render: (v: boolean) => (v ? <Tag color="green">默认</Tag> : '-'),
    },
    { title: '状态', dataIndex: 'status', width: 100, render: (v: string) => <Tag>{v}</Tag> },
  ]

  return (
    <Card
      title="自然人跨租户成员关系（Global Person Membership）"
      extra={
        <Button icon={<ReloadOutlined />} onClick={() => void load()}>
          刷新
        </Button>
      }
    >
      {items.length === 0 && !loading ? (
        <Empty description="当前账号尚未关联跨租户自然人身份" />
      ) : (
        <Table<UserTenantMembershipItem>
          rowKey="id"
          size="small"
          loading={loading}
          dataSource={items}
          columns={columns}
          pagination={false}
        />
      )}
    </Card>
  )
}

export function OidcAndFederationTab() {
  const { message } = App.useApp()
  const [clients, setClients] = useState<OidcClientItem[]>([])
  const [providers, setProviders] = useState<IdentityProviderItem[]>([])
  const [loading, setLoading] = useState(false)
  const [clientModalOpen, setClientModalOpen] = useState(false)
  const [idpModalOpen, setIdpModalOpen] = useState(false)
  const [createdSecret, setCreatedSecret] = useState<string | null>(null)
  const [clientForm] = Form.useForm()
  const [idpForm] = Form.useForm()

  const loadAll = useCallback(async () => {
    setLoading(true)
    try {
      const [c, p] = await Promise.all([listOidcClients(), listIdentityProviders()])
      setClients(c)
      setProviders(p)
    } catch {
      setClients([])
      setProviders([])
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void loadAll()
  }, [loadAll])

  const handleRegisterClient = async () => {
    try {
      const values = await clientForm.validateFields()
      const redirectUris = String(values.redirectUris)
        .split(/[\n,]/)
        .map((s) => s.trim())
        .filter(Boolean)
      const res = await registerOidcClient({
        clientId: values.clientId.trim(),
        clientName: values.clientName.trim(),
        confidential: Boolean(values.confidential),
        redirectUris,
        pkceRequired: values.pkceRequired ?? true,
      })
      if (res.clientSecret) {
        setCreatedSecret(res.clientSecret)
      }
      setClientModalOpen(false)
      clientForm.resetFields()
      message.success('OIDC 应用客户端注册成功')
      void loadAll()
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    }
  }

  const handleSaveIdp = async () => {
    try {
      const values = await idpForm.validateFields()
      await upsertIdentityProvider(values.providerCode.trim(), {
        providerType: values.providerType,
        displayName: values.displayName.trim(),
        issuerUrl: values.issuerUrl || undefined,
        clientId: values.clientId || undefined,
        clientSecretRef: values.clientSecretRef || undefined,
        metadataUrl: values.metadataUrl || undefined,
        enabled: Boolean(values.enabled),
        autoProvisionScim: Boolean(values.autoProvisionScim),
      })
      setIdpModalOpen(false)
      idpForm.resetFields()
      message.success('外部身份源配置已保存')
      void loadAll()
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    }
  }

  return (
    <Space direction="vertical" style={{ width: '100%' }} size="middle">
      <Card
        title="OIDC / OAuth2 接入应用（Authorization Code + PKCE S256）"
        extra={
          <Space>
            <Button icon={<ReloadOutlined />} onClick={() => void loadAll()}>
              刷新
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={() => setClientModalOpen(true)}>
              注册 OIDC 应用
            </Button>
          </Space>
        }
      >
        <Table<OidcClientItem>
          rowKey="id"
          size="small"
          loading={loading}
          dataSource={clients}
          pagination={false}
          columns={[
            { title: 'Client ID', dataIndex: 'clientId', width: 160 },
            { title: '应用名称', dataIndex: 'clientName', width: 180 },
            {
              title: '安全约束',
              key: 'sec',
              width: 180,
              render: (_, r) => (
                <Space size={4}>
                  {r.pkceRequired && <Tag color="blue">PKCE S256</Tag>}
                  <Tag>{r.confidential ? '机密客户端' : '公开客户端'}</Tag>
                </Space>
              ),
            },
            {
              title: '状态',
              dataIndex: 'status',
              width: 100,
              render: (s: string) => <Tag color={s === 'ACTIVE' ? 'green' : 'default'}>{s}</Tag>,
            },
            {
              title: '操作',
              key: 'act',
              width: 90,
              render: (_, r) =>
                r.status === 'ACTIVE' ? (
                  <Popconfirm
                    title="确认停用该 OIDC 客户端？"
                    onConfirm={async () => {
                      await disableOidcClient(r.clientId)
                      message.success('已停用')
                      void loadAll()
                    }}
                  >
                    <Button type="link" danger size="small" icon={<StopOutlined />}>
                      停用
                    </Button>
                  </Popconfirm>
                ) : (
                  '-'
                ),
            },
          ]}
        />
      </Card>

      <Card
        title="外部企业身份源联邦（OIDC / SAML 2.0 / 企微 / 钉钉 / 飞书 / LDAP + SCIM 2.0）"
        extra={
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setIdpModalOpen(true)}>
            配置外部身份源
          </Button>
        }
      >
        <Table<IdentityProviderItem>
          rowKey="id"
          size="small"
          loading={loading}
          dataSource={providers}
          pagination={false}
          columns={[
            { title: '编码', dataIndex: 'providerCode', width: 140 },
            { title: '类型', dataIndex: 'providerType', width: 110, render: (v: string) => <Tag color="purple">{v}</Tag> },
            { title: '展示名称', dataIndex: 'displayName', width: 180 },
            {
              title: 'SCIM 同步',
              dataIndex: 'autoProvisionScim',
              width: 100,
              render: (v: boolean) => (v ? <Tag color="cyan">已开启</Tag> : '关闭'),
            },
            {
              title: '状态',
              dataIndex: 'enabled',
              width: 90,
              render: (v: boolean) => <Tag color={v ? 'green' : 'default'}>{v ? '启用' : '停用'}</Tag>,
            },
            {
              title: '操作',
              key: 'act',
              width: 90,
              render: (_, r) =>
                r.enabled ? (
                  <Popconfirm
                    title="确认停用该外部身份源？"
                    onConfirm={async () => {
                      await disableIdentityProvider(r.providerCode)
                      message.success('已停用')
                      void loadAll()
                    }}
                  >
                    <Button type="link" danger size="small">
                      停用
                    </Button>
                  </Popconfirm>
                ) : (
                  '-'
                ),
            },
          ]}
        />
      </Card>

      <Modal
        title="注册 OIDC / OAuth2 应用"
        open={clientModalOpen}
        onOk={handleRegisterClient}
        onCancel={() => setClientModalOpen(false)}
        destroyOnClose
      >
        <Form form={clientForm} layout="vertical" initialValues={{ pkceRequired: true, confidential: false }}>
          <Form.Item name="clientId" label="Client ID" rules={[{ required: true }]}>
            <Input placeholder="例如：crm-web-app" />
          </Form.Item>
          <Form.Item name="clientName" label="应用名称" rules={[{ required: true }]}>
            <Input placeholder="例如：企业 CRM 门户" />
          </Form.Item>
          <Form.Item name="redirectUris" label="回调白名单（每行或逗号分隔，仅限 https:// 或 http://localhost）" rules={[{ required: true }]}>
            <Input.TextArea rows={2} placeholder="https://crm.example.com/oidc/callback" />
          </Form.Item>
          <Form.Item name="pkceRequired" label="强制 PKCE S256（推荐开启）" valuePropName="checked">
            <Switch />
          </Form.Item>
          <Form.Item name="confidential" label="机密客户端（生成一次性 Client Secret）" valuePropName="checked">
            <Switch />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title="配置外部企业身份源"
        open={idpModalOpen}
        onOk={handleSaveIdp}
        onCancel={() => setIdpModalOpen(false)}
        destroyOnClose
      >
        <Form form={idpForm} layout="vertical" initialValues={{ providerType: 'OIDC', enabled: true, autoProvisionScim: false }}>
          <Form.Item name="providerCode" label="身份源编码" rules={[{ required: true }]}>
            <Input placeholder="例如：feishu-corp" />
          </Form.Item>
          <Form.Item name="providerType" label="协议/平台类型" rules={[{ required: true }]}>
            <Select
              options={[
                { label: 'OIDC', value: 'OIDC' },
                { label: 'SAML 2.0', value: 'SAML2' },
                { label: '企业微信 (WEWORK)', value: 'WEWORK' },
                { label: '钉钉 (DINGTALK)', value: 'DINGTALK' },
                { label: '飞书 (FEISHU)', value: 'FEISHU' },
                { label: 'AD / LDAP', value: 'LDAP' },
              ]}
            />
          </Form.Item>
          <Form.Item name="displayName" label="展示名称" rules={[{ required: true }]}>
            <Input placeholder="例如：飞书企业单点登录" />
          </Form.Item>
          <Form.Item name="issuerUrl" label="Issuer / 端点 URL">
            <Input placeholder="https://open.feishu.cn" />
          </Form.Item>
          <Form.Item name="clientId" label="外部 Client ID / App ID">
            <Input />
          </Form.Item>
          <Form.Item name="clientSecretRef" label="密钥引用（KMS / 环境变量名，不落明文）">
            <Input placeholder="env:FEISHU_APP_SECRET" />
          </Form.Item>
          <Form.Item name="autoProvisionScim" label="SCIM 2.0 发现基线已就绪（/Users 与 /Groups 同步待接入）" valuePropName="checked">
            <Switch />
          </Form.Item>
          <Form.Item name="enabled" label="启用" valuePropName="checked">
            <Switch />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title="OIDC Client Secret（仅展示一次，请立即保存）"
        open={Boolean(createdSecret)}
        onOk={() => setCreatedSecret(null)}
        onCancel={() => setCreatedSecret(null)}
        cancelButtonProps={{ style: { display: 'none' } }}
      >
        <Alert
          type="warning"
          showIcon
          message="服务端仅保存 SHA-256 哈希，关闭后无法再次查看明文密钥。"
          style={{ marginBottom: 12 }}
        />
        <Typography.Paragraph copyable code>
          {createdSecret}
        </Typography.Paragraph>
      </Modal>
    </Space>
  )
}
