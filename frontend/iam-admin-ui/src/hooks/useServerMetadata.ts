import { useEffect, useState } from 'react'
import { fetchFieldSchema, fetchPageSchema } from '@/api/client/navigation'
import type { FieldDefinition, FieldSchema, PageSchema } from '@/api/client/navigation'

interface CacheEntry<T> {
  value: T | null
  expiresAt: number
}

const SUCCESS_CACHE_TTL_MS = 5 * 60_000
const FAILURE_RETRY_TTL_MS = 15_000

const pageSchemaCache = new Map<string, CacheEntry<PageSchema>>()
const fieldSchemaCache = new Map<string, CacheEntry<FieldSchema>>()
let cacheEpoch = 0

/** 清除页面与字段元数据缓存（递增 epoch 以丢弃登出/切换前仍在途的旧请求响应，DEF-127）。 */
export function clearMetadataCache(): void {
  cacheEpoch += 1
  pageSchemaCache.clear()
  fieldSchemaCache.clear()
}

function getFreshCached<T>(cache: Map<string, CacheEntry<T>>, key: string, now = Date.now()): CacheEntry<T> | undefined {
  const entry = cache.get(key)
  if (!entry) return undefined
  if (entry.expiresAt <= now) {
    cache.delete(key)
    return undefined
  }
  return entry
}

/**
 * 纯函数判定页面操作是否允许显示（DEF-046 Fail-Closed）。
 * 元数据尚未加载或拉取失败时默认返回 false（隐藏写操作按钮，保留只读视图），
 * 避免降级期间误导用户并配合短 TTL 自动重试。
 */
export function evaluatePageOperation(schema: PageSchema | null, operationId: string): boolean {
  if (!schema) return false
  return schema.operations.some((op) => op.operationId === operationId)
}

/**
 * 服务端驱动页面元数据 Hook（SPEC 20 & SPEC 47 §7 / DEF-046）
 * 动态加载操作按钮集合与列配置，离线/异常时按 Fail-Closed 默认隐藏写操作并在短 TTL 后允许重试。
 */
export function usePageSchema(pageKey: string) {
  const cached = getFreshCached(pageSchemaCache, pageKey)
  const [schema, setSchema] = useState<PageSchema | null>(() => cached?.value ?? null)
  const [loading, setLoading] = useState<boolean>(!cached)

  useEffect(() => {
    const fresh = getFreshCached(pageSchemaCache, pageKey)
    if (fresh) {
      setSchema(fresh.value)
      setLoading(false)
      return
    }

    let isMounted = true
    const capturedEpoch = cacheEpoch
    setLoading(true)

    fetchPageSchema(pageKey)
      .then((res) => {
        if (capturedEpoch !== cacheEpoch) return
        const ttl = res ? SUCCESS_CACHE_TTL_MS : FAILURE_RETRY_TTL_MS
        pageSchemaCache.set(pageKey, { value: res, expiresAt: Date.now() + ttl })
        if (isMounted) {
          setSchema(res)
          setLoading(false)
        }
      })
      .catch(() => {
        if (capturedEpoch !== cacheEpoch) return
        pageSchemaCache.set(pageKey, { value: null, expiresAt: Date.now() + FAILURE_RETRY_TTL_MS })
        if (isMounted) {
          setSchema(null)
          setLoading(false)
        }
      })

    return () => {
      isMounted = false
    }
  }, [pageKey])

  const hasOperation = (operationId: string): boolean => evaluatePageOperation(schema, operationId)

  return {
    schema,
    loading,
    hasOperation,
    operations: schema?.operations ?? [],
    columns: schema?.columns ?? [],
  }
}

/**
 * 服务端驱动字段元数据 Hook（SPEC 20 & SPEC 47 §7 / DEF-046）
 * 动态加载实体字段的 sensitive、maskable 等安全元数据，失败结果仅短 TTL 缓存以支持自动恢复。
 */
export function useFieldSchema(resourceType: string) {
  const cached = getFreshCached(fieldSchemaCache, resourceType)
  const [schema, setSchema] = useState<FieldSchema | null>(() => cached?.value ?? null)
  const [loading, setLoading] = useState<boolean>(!cached)

  useEffect(() => {
    const fresh = getFreshCached(fieldSchemaCache, resourceType)
    if (fresh) {
      setSchema(fresh.value)
      setLoading(false)
      return
    }

    let isMounted = true
    const capturedEpoch = cacheEpoch
    setLoading(true)

    fetchFieldSchema(resourceType)
      .then((res) => {
        if (capturedEpoch !== cacheEpoch) return
        const ttl = res ? SUCCESS_CACHE_TTL_MS : FAILURE_RETRY_TTL_MS
        fieldSchemaCache.set(resourceType, { value: res, expiresAt: Date.now() + ttl })
        if (isMounted) {
          setSchema(res)
          setLoading(false)
        }
      })
      .catch(() => {
        if (capturedEpoch !== cacheEpoch) return
        fieldSchemaCache.set(resourceType, { value: null, expiresAt: Date.now() + FAILURE_RETRY_TTL_MS })
        if (isMounted) {
          setSchema(null)
          setLoading(false)
        }
      })

    return () => {
      isMounted = false
    }
  }, [resourceType])

  const getField = (fieldKey: string): FieldDefinition | undefined => {
    return schema?.fields.find((f) => f.fieldKey === fieldKey)
  }

  const isSensitive = (fieldKey: string): boolean => {
    return getField(fieldKey)?.sensitive ?? false
  }

  const isMaskable = (fieldKey: string): boolean => {
    return getField(fieldKey)?.maskable ?? false
  }

  return {
    schema,
    loading,
    getField,
    isSensitive,
    isMaskable,
    fields: schema?.fields ?? [],
  }
}
