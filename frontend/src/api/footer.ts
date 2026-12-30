import { request } from './http'

export type FooterAudience = 'AUTHENTICATED' | 'MODERATOR' | 'ADMIN'

export interface FooterLink {
  labelZh: string
  labelEn: string
  href: string
}

export interface FooterSupportButton extends FooterLink {
  iconUrl: string
}

export type FooterRightSidebarBlockType = 'BADGE' | 'ICON_ROW' | 'TEXT'

export interface FooterRightSidebarIconItem {
  icon: string
  iconUrl: string
  labelZh: string
  labelEn: string
  href: string
}

export interface FooterRightSidebarBlock {
  type: FooterRightSidebarBlockType
  badgePreset: string
  iconUrl: string
  labelZh: string
  labelEn: string
  href: string
  items: FooterRightSidebarIconItem[]
}

export interface FooterColumn {
  titleZh: string
  titleEn: string
  links: FooterLink[]
}

export interface FooterMetricSetting {
  key: FooterMetricKey
  enabled: boolean
  audience: FooterAudience
}

export type FooterMetricKey =
  | 'loadAverage'
  | 'cpu'
  | 'memory'
  | 'systemUptime'
  | 'serverUptime'
  | 'diskIo'
  | 'network'
  | 'httpRps'
  | 'sqlQps'
  | 'redisQps'
  | 'httpApiAverage'
  | 'httpApiP99'
  | 'httpPingAverage'
  | 'httpPingP99'
  | 'httpOtherAverage'
  | 'httpOtherP99'

export interface FooterConfig {
  supportButtons: FooterSupportButton[]
  rightSidebarBlocks: FooterRightSidebarBlock[]
  disclaimerZh: string
  disclaimerEn: string
  disclaimerAudience: FooterAudience
  icp: string
  icpAudience: FooterAudience
  columns: FooterColumn[]
  columnsAudience: FooterAudience
  timeAudience: FooterAudience
  loginAudience: FooterAudience
  buildInfoAudience: FooterAudience
  performanceMetrics: FooterMetricSetting[]
}

export interface FooterHttpPerformance {
  apiAverageMillis: number | null
  apiP99Millis: number | null
  btnPingAverageMillis: number | null
  btnPingP99Millis: number | null
  otherAverageMillis: number | null
  otherP99Millis: number | null
}

export interface FooterPerformance {
  loadAverage1: number | null
  loadAverage5: number | null
  loadAverage15: number | null
  cpuPercent: number | null
  memoryPercent: number | null
  systemUptimeSeconds: number | null
  serverUptimeSeconds: number | null
  diskIoReadBytesPerSecond: number | null
  diskIoWriteBytesPerSecond: number | null
  networkReceiveBytesPerSecond: number | null
  networkTransmitBytesPerSecond: number | null
  httpRequestsPerSecond: number | null
  sqlQueriesPerSecond: number | null
  redisQueriesPerSecond: number | null
  httpResponses: FooterHttpPerformance | null
}

export interface FooterWorldTime {
  serverEpochMillis: number
  serverTimeZone: string
}

export interface FooterVisitor {
  ip: string
  geo: string | null
  system: string | null
  browser: string | null
  proxyProvider: 'CLOUDFLARE' | 'TENCENT_EDGEONE' | 'DIRECT' | 'RELAY'
}

export interface FooterBuildInfo {
  branch: string | null
  commit: string | null
  commitShort: string | null
  builtAt: string | null
}

export interface FooterResponse {
  supportButtons: FooterSupportButton[]
  rightSidebarBlocks: FooterRightSidebarBlock[]
  disclaimerZh: string | null
  disclaimerEn: string | null
  icp: string | null
  columns: FooterColumn[]
  worldTime: FooterWorldTime | null
  performance: FooterPerformance | null
  visitor: FooterVisitor | null
  buildInfo: FooterBuildInfo | null
}

export const footerApi = {
  get: () => request<FooterResponse>('/api/ui/footer'),
  config: () => request<FooterConfig>('/api/admin/footer-config'),
  updateConfig: (body: FooterConfig) =>
    request<FooterConfig>('/api/admin/footer-config', {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
}
