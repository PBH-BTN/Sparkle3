import '@/composables/useTheme'
import { init } from '@faststats/web'
import { errorTracking } from '@faststats/web/error'
import { webVitals } from '@faststats/web/web-vitals'
import * as Sentry from '@sentry/vue'
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import '@arco-design/web-vue/es/message/style/css'
import './styles/main.css'
import App from './App.vue'
import router from './router'
import { installChunkRecovery } from './router/chunkRecovery'
import { scheduleChunkPreload } from './router/chunkPreload'
import i18n from './i18n'

const SENTRY_DSN = 'https://2ccf7688d6224d8596f824209ceb845a@error.pbh-btn.com/4'

function redactSensitiveRequest<T extends Sentry.Event>(event: T): T {
  const request = event.request
  if (!request) return event
  if (request.headers) {
    const sanitizedHeaders: Record<string, string> = {}
    for (const [key, value] of Object.entries(request.headers)) {
      const lower = key.toLowerCase()
      if (lower === 'authorization' || lower === 'x-xsrf-token' || lower === 'cookie') {
        continue
      }
      sanitizedHeaders[key] = value
    }
    request.headers = sanitizedHeaders
  }
  if (request.url) {
    const [path] = request.url.split('?', 2)
    if (path && path.includes('/api/ui/exports/') && path.endsWith('/download')) {
      request.url = path
      delete request.query_string
    }
  }
  return event
}

init({
  siteKey: 'ae21273607c94220b3ad7a32ff5dc5e5',
  consent: 'anonymous',
  extensions: [errorTracking(), webVitals()],
})

const app = createApp(App)

Sentry.init({
  app,
  dsn: SENTRY_DSN,
  environment: import.meta.env.MODE,
  integrations: [
    Sentry.browserTracingIntegration({ router }),
  ],
  tracesSampleRate: 0.05,
  beforeSend(event) {
    return redactSensitiveRequest(event)
  },
  beforeSendTransaction(event) {
    return redactSensitiveRequest(event)
  },
})

app.use(createPinia())
installChunkRecovery(router)
app.use(router)
app.use(i18n)
app.mount('#app')

if (import.meta.env.PROD) {
  void router.isReady().then(scheduleChunkPreload, () => undefined)
}
