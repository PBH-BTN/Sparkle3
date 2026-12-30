export const pointsModuleIds = [
  'points-settings',
  'points-fixed-rules',
  'points-dynamic-rules',
  'points-dynamic',
] as const

export const taskManagedModuleIds = [
  'ip-tag-subscriptions',
  'btn-heartbeat-ip-scan',
  'swarm-peer-distribution',
  'ban-peer-distribution',
  'career-deduplication-cleanup',
  'ban-submission-cleanup',
  'admin-metrics-cleanup',
] as const

export const reportingRiskModuleIds = [
  'btnbypass-conflict-alert',
  'btn-app-geoip-risk',
] as const

export const pointsModuleIdSet = new Set<string>(pointsModuleIds)
export const taskManagedModuleIdSet = new Set<string>(taskManagedModuleIds)
export const reportingRiskModuleIdSet = new Set<string>(reportingRiskModuleIds)
