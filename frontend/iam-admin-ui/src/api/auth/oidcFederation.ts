import http from '@/api/client/http'

export interface OidcClientItem {
  id: string
  tenantId: string
  clientId: string
  clientName: string
  confidential: boolean
  redirectUris: string[]
  grantTypes: string[]
  scopes: string[]
  pkceRequired: boolean
  status: 'ACTIVE' | 'DISABLED' | string
  createdAt: string
}

export interface RegisteredOidcClient {
  client: OidcClientItem
  clientSecret?: string | null
}

export interface IdentityProviderItem {
  id: string
  tenantId: string
  providerCode: string
  providerType: 'OIDC' | 'SAML2' | 'WEWORK' | 'DINGTALK' | 'FEISHU' | 'LDAP' | string
  displayName: string
  issuerUrl?: string | null
  clientId?: string | null
  clientSecretRef?: string | null
  metadataUrl?: string | null
  enabled: boolean
  autoProvisionScim: boolean
  updatedAt: string
}

export async function listOidcClients(): Promise<OidcClientItem[]> {
  const { data } = await http.get<OidcClientItem[]>('/admin/v1/auth/oidc/clients')
  return data
}

export async function registerOidcClient(payload: {
  clientId: string
  clientName: string
  confidential?: boolean
  redirectUris: string[]
  grantTypes?: string[]
  scopes?: string[]
  pkceRequired?: boolean
}): Promise<RegisteredOidcClient> {
  const { data } = await http.post<RegisteredOidcClient>('/admin/v1/auth/oidc/clients', payload)
  return data
}

export async function disableOidcClient(clientId: string): Promise<{ code: string; disabled: boolean }> {
  const { data } = await http.post<{ code: string; disabled: boolean }>(
    `/admin/v1/auth/oidc/clients/${clientId}/disable`,
    {},
  )
  return data
}

export async function listIdentityProviders(): Promise<IdentityProviderItem[]> {
  const { data } = await http.get<IdentityProviderItem[]>('/admin/v1/auth/identity-providers')
  return data
}

export async function upsertIdentityProvider(
  providerCode: string,
  payload: {
    providerType: string
    displayName: string
    issuerUrl?: string
    clientId?: string
    clientSecretRef?: string
    metadataUrl?: string
    enabled: boolean
    autoProvisionScim?: boolean
  },
): Promise<IdentityProviderItem> {
  const { data } = await http.put<IdentityProviderItem>(
    `/admin/v1/auth/identity-providers/${providerCode}`,
    payload,
  )
  return data
}

export async function disableIdentityProvider(
  providerCode: string,
): Promise<{ code: string; disabled: boolean }> {
  const { data } = await http.post<{ code: string; disabled: boolean }>(
    `/admin/v1/auth/identity-providers/${providerCode}/disable`,
    {},
  )
  return data
}
