import { Message } from '@arco-design/web-vue'
import i18n from '@/i18n'

export class ApiError extends Error {
  notified = false
  status: number
  payload: unknown

  constructor(message: string, status: number, payload?: unknown) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.payload = payload
  }
}

// The record pages display errors inline. Only known validation messages are safe to show.
export function peerQueryError(error: unknown) {
  if (error instanceof ApiError) {
    if (error.status === 0) return i18n.global.t('common.networkError')
    const { payload } = error
    if (error.status === 400 && payload && typeof payload === 'object' && 'message' in payload) {
      const code = payload.message
      if (typeof code === 'string') {
        const key = code.startsWith('ban_history_range_') ? `banHistory.${code}` : `peerFilters.${code}`
        if (i18n.global.te(key)) return i18n.global.t(key)
      }
    }
  }
  return i18n.global.t('common.requestFailed')
}

function isJsonResponse(response: Response) {
  return response.headers.get('content-type')?.includes('application/json')
}

function readCookie(name: string) {
  const prefix = `${name}=`
  const entry = document.cookie.split('; ').find((cookie) => cookie.startsWith(prefix))
  return entry ? entry.slice(prefix.length) : null
}

async function performRequest<T>(url: string, init: RequestInit = {}, responseType?: RequestOptions['responseType']): Promise<T> {
  const headers = new Headers(init.headers)
  const accept = responseType === 'blob' ? 'application/zip, application/json' : 'application/json'
  headers.set('Accept', responseType === 'text' ? 'text/plain, application/json;q=0.9' : accept)
  if (init.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  const method = (init.method ?? 'GET').toUpperCase()
  if (!['GET', 'HEAD', 'TRACE', 'OPTIONS'].includes(method)) {
    const csrfToken = readCookie('XSRF-TOKEN')
    if (csrfToken) {
      headers.set('X-XSRF-TOKEN', decodeURIComponent(csrfToken))
    }
  }

  const response = await fetch(url, {
    ...init,
    headers,
    credentials: 'same-origin',
  })

  if (response.status === 401) {
    window.dispatchEvent(new CustomEvent('sparkle:unauthorized'))
  }

  if (response.ok && responseType === 'blob') {
    if (!response.headers.get('content-type')?.includes('application/zip')) {
      throw new ApiError(i18n.global.t('common.invalidResponse'), response.status)
    }
    return await response.blob() as T
  }

  if (response.ok && responseType === 'text' && response.headers.get('content-type')?.includes('text/plain')) {
    return await response.text() as T
  }

  let payload: unknown = null
  if (response.status !== 204 && isJsonResponse(response)) {
    try {
      payload = await response.json()
    } catch {
      throw new ApiError(i18n.global.t('common.invalidResponse'), response.status)
    }
  }
  if (!response.ok) {
    const message =
      payload && typeof payload === 'object' && 'message' in payload
        && typeof payload.message === 'string' && payload.message.trim()
        ? String(payload.message)
        : i18n.global.t('common.requestFailed')
    const exportMessage = `exports.${message}`
    const banHistoryMessage = `banHistory.${message}`
    const translated = message === 'content_moderation_rejected'
      ? i18n.global.t('common.contentModerationRejected')
      : message === 'user_roles_changed'
        ? i18n.global.t('admin.users.rolesChanged')
        : message.startsWith('ban_history_range_') && i18n.global.te(banHistoryMessage)
          ? i18n.global.t(banHistoryMessage)
          : message.startsWith('export_') && i18n.global.te(exportMessage) ? i18n.global.t(exportMessage) : message
    throw new ApiError(translated, response.status, payload)
  }

  if (response.status === 204) {
    return undefined as T
  }
  return payload as T
}

export function notifyRequestError(error: unknown, fallback: string) {
  if (error instanceof ApiError) {
    if (error.notified) return
    error.notified = true
  }
  Message.error({
    id: 'api-request-error',
    content: error instanceof Error && error.message ? error.message : fallback,
    duration: 5000,
    closable: true,
  })
}

interface RequestOptions {
  responseType?: 'blob' | 'text'
  notifyOnError?: boolean
  notifyOnSuccess?: boolean
}

export async function request<T>(url: string, init: RequestInit = {}, options: RequestOptions = {}): Promise<T> {
  let result: T
  try {
    result = await performRequest<T>(url, init, options.responseType)
  } catch (error) {
    const failure = error instanceof ApiError
      ? error
      : new ApiError(i18n.global.t('common.networkError'), 0)
    if (options.notifyOnError !== false) notifyRequestError(failure, i18n.global.t('common.requestFailed'))
    throw failure
  }

  // Admin POST actions include previews and connection tests with their own results.
  const adminSave = url.startsWith('/api/admin/') && ['PUT', 'PATCH'].includes(init.method?.toUpperCase() ?? '')
  if (options.notifyOnSuccess ?? adminSave) Message.success(i18n.global.t('admin.common.updated'))
  return result
}
