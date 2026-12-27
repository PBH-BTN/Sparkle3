import { request, ApiError } from '@/api/http'

export async function pluginRequest(target: Window, pluginId: string, event: MessageEvent) {
  const { action, id, input } = event.data || {}
  if (typeof action !== 'string') return
  if (!Number.isSafeInteger(id) || !/^[a-zA-Z0-9-]+$/.test(action)) return
  try {
    const result = await request('/api/ui/plugins/' + encodeURIComponent(pluginId) + '/actions/' + action,
      { method: 'POST', body: JSON.stringify(input) }, { notifyOnError: false })
    target.postMessage({ id, result }, location.origin)
  } catch (error) {
    target.postMessage({ id, error: error instanceof ApiError ? error.status || 500 : 500 }, location.origin)
  }
}
