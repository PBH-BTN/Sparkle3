import { createI18n } from 'vue-i18n'
import { request } from '@/api/http'
import { footerMessages } from './footer'
import zhCN from './locales/zh-CN'
import enUS from './locales/en-US'

export type AppLocale = 'zh-CN' | 'en-US'

export const supportedLocales: Array<{ value: AppLocale; label: string }> = [
  { value: 'zh-CN', label: '简体中文' },
  { value: 'en-US', label: 'English' },
]

const localeStorageKey = 'sparkle-locale'

function resolveInitialLocale(): AppLocale {
  const savedLocale = localStorage.getItem(localeStorageKey)
  if (savedLocale === 'zh-CN' || savedLocale === 'en-US') {
    return savedLocale
  }
  return navigator.language.toLowerCase().startsWith('zh') ? 'zh-CN' : 'en-US'
}

export const initialLocale = resolveInitialLocale()

const i18n = createI18n({
  legacy: false,
  locale: initialLocale,
  fallbackLocale: 'zh-CN',
  messages: {
    'zh-CN': { ...zhCN, ...footerMessages['zh-CN'] },
    'en-US': { ...enUS, ...footerMessages['en-US'] },
  },
})

let pluginI18nLoaded = false
let pluginI18nPromise: Promise<void> | null = null

export function loadPluginI18n(): Promise<void> {
  if (pluginI18nLoaded) {
    return Promise.resolve()
  }
  if (pluginI18nPromise) {
    return pluginI18nPromise
  }
  pluginI18nPromise = request<Record<string, Record<string, unknown>>>(
    '/api/ui/plugins/i18n',
    {},
    { notifyOnError: false },
  )
    .then((payload) => {
      if (payload && typeof payload === 'object') {
        for (const locale of ['zh-CN', 'en-US'] as const) {
          const messages = payload[locale]
          if (messages && typeof messages === 'object') {
            i18n.global.mergeLocaleMessage(locale, messages)
          }
        }
      }
      pluginI18nLoaded = true
    })
    .catch(() => undefined)
    .finally(() => {
      pluginI18nPromise = null
    })
  return pluginI18nPromise
}

export function setLocale(locale: AppLocale) {
  i18n.global.locale.value = locale
  localStorage.setItem(localeStorageKey, locale)
  document.documentElement.lang = locale
  document.title = i18n.global.t('app.title')
}

setLocale(initialLocale)

export default i18n
