import afdianSupportSvg from '@/assets/footer-badges/afdian-support.svg'
import bmcDefaultYellowPng from '@/assets/footer-badges/bmc-default-yellow.png'
import patreonBecomeAPatronPng from '@/assets/footer-badges/patreon-become-a-patron.png'
import kofiSupportBluePng from '@/assets/footer-badges/kofi-support-blue.png'
import kofiSupportRedPng from '@/assets/footer-badges/kofi-support-red.png'
import kofiSupportDarkPng from '@/assets/footer-badges/kofi-support-dark.png'
import paypalDonatePillSvg from '@/assets/footer-badges/paypal-donate-pill.svg'
import paypalDonateLgGif from '@/assets/footer-badges/paypal-donate-lg.gif'
import paypalDonateCcLgGif from '@/assets/footer-badges/paypal-donate-cc-lg.gif'

export type FooterBadgePresetId =
  | 'afdian'
  | 'buymeacoffee'
  | 'patreon'
  | 'kofi-blue'
  | 'kofi-red'
  | 'kofi-dark'
  | 'paypal-pill'
  | 'paypal-donate'
  | 'paypal-donate-cc'

export interface FooterBadgePreset {
  id: FooterBadgePresetId
  nameZh: string
  nameEn: string
  defaultLabelZh: string
  defaultLabelEn: string
  defaultHrefPlaceholder: string
  imageUrl: string
}

export const FOOTER_BADGE_PRESETS: readonly FooterBadgePreset[] = [
  {
    id: 'afdian',
    nameZh: '爱发电',
    nameEn: 'Afdian',
    defaultLabelZh: '在爱发电支持我们',
    defaultLabelEn: 'Support us on Afdian',
    defaultHrefPlaceholder: 'https://ifdian.net/a/your-id',
    imageUrl: afdianSupportSvg,
  },
  {
    id: 'buymeacoffee',
    nameZh: 'Buy Me a Coffee（黄色）',
    nameEn: 'Buy Me a Coffee (Yellow)',
    defaultLabelZh: '在 Buy Me a Coffee 支持我们',
    defaultLabelEn: 'Buy me a coffee',
    defaultHrefPlaceholder: 'https://www.buymeacoffee.com/your-id',
    imageUrl: bmcDefaultYellowPng,
  },
  {
    id: 'patreon',
    nameZh: 'Patreon（Become a Patron）',
    nameEn: 'Patreon (Become a Patron)',
    defaultLabelZh: '在 Patreon 支持我们',
    defaultLabelEn: 'Become a Patron',
    defaultHrefPlaceholder: 'https://www.patreon.com/your-id',
    imageUrl: patreonBecomeAPatronPng,
  },
  {
    id: 'kofi-blue',
    nameZh: 'Ko-fi（蓝色）',
    nameEn: 'Ko-fi (Blue)',
    defaultLabelZh: '在 Ko-fi 支持我们',
    defaultLabelEn: 'Support me on Ko-fi',
    defaultHrefPlaceholder: 'https://ko-fi.com/your-id',
    imageUrl: kofiSupportBluePng,
  },
  {
    id: 'kofi-red',
    nameZh: 'Ko-fi（橙红）',
    nameEn: 'Ko-fi (Orange Red)',
    defaultLabelZh: '在 Ko-fi 支持我们',
    defaultLabelEn: 'Support me on Ko-fi',
    defaultHrefPlaceholder: 'https://ko-fi.com/your-id',
    imageUrl: kofiSupportRedPng,
  },
  {
    id: 'kofi-dark',
    nameZh: 'Ko-fi（深色）',
    nameEn: 'Ko-fi (Dark)',
    defaultLabelZh: '在 Ko-fi 支持我们',
    defaultLabelEn: 'Support me on Ko-fi',
    defaultHrefPlaceholder: 'https://ko-fi.com/your-id',
    imageUrl: kofiSupportDarkPng,
  },
  {
    id: 'paypal-pill',
    nameZh: 'PayPal（高清矢量金黄胶囊）',
    nameEn: 'PayPal (Vector Gold Pill)',
    defaultLabelZh: '通过 PayPal 捐赠',
    defaultLabelEn: 'Donate with PayPal',
    defaultHrefPlaceholder: 'https://www.paypal.com/donate/?hosted_button_id=...',
    imageUrl: paypalDonatePillSvg,
  },
  {
    id: 'paypal-donate',
    nameZh: 'PayPal（官方 Donate 原图）',
    nameEn: 'PayPal (Official Donate GIF)',
    defaultLabelZh: '通过 PayPal 捐赠',
    defaultLabelEn: 'Donate with PayPal',
    defaultHrefPlaceholder: 'https://www.paypal.com/donate/?hosted_button_id=...',
    imageUrl: paypalDonateLgGif,
  },
  {
    id: 'paypal-donate-cc',
    nameZh: 'PayPal（官方 Donate + 信用卡原图）',
    nameEn: 'PayPal (Official Donate + Cards GIF)',
    defaultLabelZh: '通过 PayPal 捐赠',
    defaultLabelEn: 'Donate with PayPal',
    defaultHrefPlaceholder: 'https://www.paypal.com/donate/?hosted_button_id=...',
    imageUrl: paypalDonateCcLgGif,
  },
] as const

const presetMap = new Map<string, FooterBadgePreset>(
  FOOTER_BADGE_PRESETS.map((preset) => [preset.id, preset]),
)

export function getFooterBadgePreset(preset?: string | null): FooterBadgePreset | undefined {
  if (!preset) return undefined
  return presetMap.get(preset)
}

export function resolveBadgeImageUrl(preset?: string | null, iconUrl?: string | null): string {
  const matched = getFooterBadgePreset(preset)
  if (matched) return matched.imageUrl
  return iconUrl?.trim() ?? ''
}

export function isExternalBadgeImage(preset?: string | null, iconUrl?: string | null): boolean {
  if (getFooterBadgePreset(preset)) return false
  const url = iconUrl?.trim() ?? ''
  return /^https?:\/\//i.test(url)
}
