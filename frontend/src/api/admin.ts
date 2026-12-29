import { request } from './http'
import type { ImpersonationActionResponse } from './types'
import type {
  AdminPendingBadgesResponse,
  ClientFeatures,
  IpTagCategory,
  IpTagCategoryEdit,
  IpTagInfo,
  IpTagEdit,
  IpTagDetail,
  IpTagSettings,
  UserIpTagSubmissionList,
  BanRuleCoverage,
  RuleWindow,
  OperationAuditEntry,
  OperationAuditQuery,
  LicenseRevocationInput,
  LicenseRevocationPage,
  Announcement,
  AnnouncementInput,
  AiModerationAdmin,
  ModerationQueue,
  ContentModerationSettings,
  AiModerationSettingsInput,
  AnalyseModule,
  AfdianSettings,
  AfdianSyncResult,
  AfdianMessageImportStatus,
  AfdianPendingLicense,
  AnalyseModuleRunResult,
  AnalyseModuleUpdate,
  AdminNavigationItem,
  AdminApplication,
  AdminApplicationCredentials,
  AdminApplicationInput,
  AdminApplicationQuery,
  AdminCommentCreateInput,
  AdminCommentDetail,
  AdminCommentQuery,
  AdminCommentRow,
  AdminCommentUpdateInput,
  AdminDashboard,
  AdminPage,
  AdminRuleQuery,
  AdminUser,
  ModerationUser,
  DataExportSettings,
  AdminUserInput,
  AdminUserQuery,
  BackgroundTaskStatusResponse,
  BanHistoryDeletePreview,
  BanHistoryDeleteResult,
  BanSubmissionEvent,
  BanSubmissionAppRank,
  BtnConfigView,
  CompressionPolicyInput,
  ConfigMigrationResult,
  CommunityGroupAdmin,
  CommunityGroupInput,
  CommunityGroupsSettings,
  CommunityGithubTeamValidationResult,
  DatabaseConfigEntry,
  DatabaseConfigSummary,
  DataRetentionRule,
  FlarumIntegrationSettings,
  FlarumIntegrationUpdateSettings,
  HomepageStatisticsAdminResponse,
  HomepageStatisticsConfigUpdate,
  IpQueryCommentSettings,
  GeoIpCityBlacklistEntry,
  GeoIpCityBlacklistGenerationStatus,
  GeoIpCityBlacklistInput,
  GeoIpPermissiveEntry,
  GeoIpPermissiveInput,
  GeoIpPermissiveStatus,
  GeoIpPermissiveToggleInput,
  GithubSyncRunResult,
  GithubSyncSettings,
  GithubSyncTarget,
  GithubSyncTargetInput,
  GithubSyncTargetRunResult,
  GithubSyncUpdateSettings,
  HeartbeatApplicationMatch,
  HeartbeatIpMatch,
  LicenseSettings,
  SupporterSettings,
  MailAuditEntry,
  MailAuditSettings,
  MailIngestionStatus,
  MailSettings,
  MailSettingsUpdate,
  MailTestResult,
  ManualRule,
  MemberPlatformConfig,
  MemberPlatformSettings,
  MemberPlatformSyncOutcome,
  MemberLicensePage,
  MemberReconciliation,
  MemberTransactionPage,
  ModerationTestResult,
  NavigationItemInput,
  RetentionPolicyInput,
  RetentionTargetType,
  RuleInput,
  RuleSummary,
  RuntimeConfig,
  SaveDataRetentionRuleInput,
  StorageOverview,
  StaffMessageInput,
  StaffMessageResult,
  TableStorage,
  TaskTriggerResponse,
  UserContactEmailAudit,
  PluginListResponse,
  PluginSummary,
  ReadOnlyIpTagProviderInfo,
  VersionAlertDelivery,
  VersionAlertMatch,
  VersionAlertRule,
  VersionAlertRuleInput,
} from './adminTypes'

function queryString(values: object) {
  const params = new URLSearchParams()
  Object.entries(values as Record<string, string | number | undefined>).forEach(([key, value]) => {
    if (value !== undefined && value !== '') {
      params.set(key, String(value))
    }
  })
  const query = params.toString()
  return query ? `?${query}` : ''
}

const tagPath = '/api/admin/ip-tags'
const classifierPath = '/api/admin/bt-extensions/classifier'
type BtClassifier = import('./adminTypes').BtClassifier

export const adminApi = {
  btClassifier: () => request<BtClassifier>(classifierPath),
  saveBtClassifier: (body: BtClassifier) =>
    request<BtClassifier>(classifierPath, { method: 'PUT', body: JSON.stringify(body) }, { notifyOnError: false }),
  previewBtClassifier: (classifier: BtClassifier, name: string, sizeMiB: number) =>
    request<string[]>(classifierPath + '/preview', {
      method: 'POST', body: JSON.stringify({ classifier, name, sizeMiB }),
    }, { notifyOnError: false }),
  btClassifierTags: (id: string) =>
    request<string[]>(classifierPath + '/torrents/' + encodeURIComponent(id)),
  btExtensions: () => request<import('./adminTypes').BtExtensionSettings>('/api/admin/bt-extensions'),
  saveBtExtensions: (body: import('./adminTypes').BtExtensionSettings) =>
    request<import('./adminTypes').BtExtensionSettings>('/api/admin/bt-extensions', {
      method: 'PUT', body: JSON.stringify(body),
    }, { notifyOnError: false }),
  torrents: (params: { keyword?: string; tag?: string; privateTorrent?: boolean | null; page?: number; size?: number }) => {
    const query = new URLSearchParams()
    if (params.keyword) query.set('keyword', params.keyword)
    if (params.tag) query.set('tag', params.tag)
    if (params.privateTorrent !== undefined && params.privateTorrent !== null) {
      query.set('privateTorrent', String(params.privateTorrent))
    }
    query.set('page', String(params.page ?? 1))
    query.set('size', String(params.size ?? 20))
    return request<import('./adminTypes').AdminTorrentPage>('/api/admin/torrents?' + query.toString())
  },
  updateTorrent: (id: number, body: import('./adminTypes').AdminTorrentUpdateRequest) =>
    request<import('./adminTypes').AdminTorrentItem>(`/api/admin/torrents/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnError: false }),
  clientFeatures: () => request<ClientFeatures>('/api/admin/client-features'),
  saveClientFeatures: (body: ClientFeatures) =>
    request<ClientFeatures>('/api/admin/client-features', { method: 'PUT', body: JSON.stringify(body) }, { notifyOnError: false }),
  deleteUnknownClients: () =>
    request<{ deleted: number }>('/api/admin/client-discovery/unknown', { method: 'DELETE' }),
  ipTags: (page = 1, categoryId?: number | null) => {
    const params = new URLSearchParams({ page: String(page) })
    if (categoryId !== undefined && categoryId !== null) params.set('categoryId', String(categoryId))
    return request<{ records: IpTagInfo[]; total: number; refreshingIds: number[] }>(tagPath + '?' + params.toString())
  },
  ipTagCategories: () => request<IpTagCategory[]>(tagPath + '/categories'),
  createIpTagCategory: (data: IpTagCategoryEdit) =>
    request<IpTagCategory>(tagPath + '/categories', {
      method: 'POST', body: JSON.stringify(data),
    }, { notifyOnError: false }),
  updateIpTagCategory: (id: number, data: IpTagCategoryEdit) =>
    request<void>(tagPath + '/categories/' + id, {
      method: 'PUT', body: JSON.stringify(data),
    }, { notifyOnError: false }),
  deleteIpTagCategory: (id: number) =>
    request<void>(tagPath + '/categories/' + id, { method: 'DELETE' }, { notifyOnError: false }),
  batchMoveIpTags: (ids: number[], categoryId: number | null) =>
    request<void>(tagPath + '/batch/move', {
      method: 'POST', body: JSON.stringify({ ids, categoryId }),
    }, { notifyOnError: false }),
  batchDeleteIpTags: (ids: number[]) =>
    request<void>(tagPath + '/batch/delete', {
      method: 'POST', body: JSON.stringify({ ids }),
    }, { notifyOnError: false }),
  ipTagSubmissions: (page = 1, status = 'PENDING') =>
    request<UserIpTagSubmissionList>(`${tagPath}/submissions?page=${page}&status=${encodeURIComponent(status)}`),
  approveIpTagSubmissions: (ids: number[]) =>
    request<void>(tagPath + '/submissions/approve', {
      method: 'POST', body: JSON.stringify({ ids }),
    }, { notifyOnError: false }),
  rejectIpTagSubmissions: (ids: number[]) =>
    request<void>(tagPath + '/submissions/reject', {
      method: 'POST', body: JSON.stringify({ ids }),
    }, { notifyOnError: false }),
  ipTagSettings: () => request<IpTagSettings>(tagPath + '/settings'),
  updateIpTagSettings: (settings: IpTagSettings) =>
    request<IpTagSettings>(tagPath + '/settings', {
      method: 'PUT', body: JSON.stringify(settings),
    }, { notifyOnError: false }),
  ipTag: (id: number) => request<IpTagDetail>(tagPath + '/' + id),
  saveIpTag: (data: IpTagEdit, id?: number) =>
    request<void>(id ? tagPath + '/' + id : tagPath, {
      method: id ? 'PUT' : 'POST', body: JSON.stringify(data),
    }, { notifyOnError: false }),
  appendIpTag: (id: number, networks: string[]) =>
    request<void>(tagPath + '/' + id + '/members', {
      method: 'POST', body: JSON.stringify({ networks }),
    }, { notifyOnError: false }),
  refreshIpTag: (id: number) =>
    request<void>(tagPath + '/' + id + '/refresh', { method: 'POST' }, { notifyOnError: false }),
  deleteIpTag: ({ id, revision }: IpTagInfo) =>
    request<void>(tagPath + '/' + id + '?revision=' + revision, { method: 'DELETE' }),
  banRuleCoverage: (networks: string[]) =>
    request<BanRuleCoverage>('/api/admin/ban-ranking/rules/coverage', {
      method: 'POST', body: JSON.stringify({ networks }),
    }, { notifyOnError: false }),
  addBanRule: (networks: string[], target: { id: string } | (RuleWindow & { category: string })) =>
    request<{ id: string; added: number }>('/api/admin/ban-ranking/rules' + ('id' in target ? '/' + target.id : ''), {
      method: 'POST', body: JSON.stringify('id' in target ? { networks } : { networks, ...target }),
    }, { notifyOnError: false }),
  operationAudit: (query: OperationAuditQuery) =>
    request<AdminPage<OperationAuditEntry>>(`/api/admin/audit-logs${queryString(query)}`),
  btnConfigEditors: () => request<Record<string, string>>('/api/admin/btn/editors'),
  settingsSection: (section: string) => request<Record<string, string | number | boolean>>(`/api/admin/settings/${encodeURIComponent(section)}`),
  updateSettingsSection: (section: string, body: object) => request<Record<string, string | number | boolean>>(`/api/admin/settings/${encodeURIComponent(section)}`, { method: 'PUT', body: JSON.stringify(body) }),
  btnConfigGroup: (group: string) => request<BtnConfigView>(`/api/admin/btn/groups/${encodeURIComponent(group)}`),
  updateBtnConfigGroup: (group: string, values: Record<string, string>) => request<BtnConfigView>(`/api/admin/btn/groups/${encodeURIComponent(group)}`, { method: 'PUT', body: JSON.stringify({ values }) }, { notifyOnSuccess: false }),
  exportSettings: () => request<DataExportSettings>('/api/admin/exports'),
  updateExportSettings: (body: DataExportSettings) =>
    request<DataExportSettings>('/api/admin/exports', { method: 'PUT', body: JSON.stringify(body) }),
  dashboard: () => request<AdminDashboard>('/api/admin/dashboard'),
  heartbeatApplications: (query: { ip: string; page: number; size: number }) =>
    request<AdminPage<HeartbeatApplicationMatch>>(
      `/api/admin/heartbeat-lookup${queryString(query)}`, {}, { notifyOnError: false },
    ),
  heartbeatIps: (query: { appId: string; page: number; size: number }) =>
    request<AdminPage<HeartbeatIpMatch>>(
      `/api/admin/heartbeat-lookup/ips${queryString(query)}`, {}, { notifyOnError: false },
    ),
  banSubmissions: (query: {
    page: number
    size: number
    appId?: string
    kind?: string
    status?: string
    since?: string
    until?: string
  }) => request<AdminPage<BanSubmissionEvent>>(`/api/admin/ban-submissions${queryString(query)}`),
  clearBanSubmissions: () =>
    request<{ deleted: number }>('/api/admin/ban-submissions', { method: 'DELETE' }),
  banSubmissionRanking: () => request<BanSubmissionAppRank[]>('/api/admin/ban-submissions/ranking'),
  taskStatus: () => request<BackgroundTaskStatusResponse>('/api/admin/tasks'),
  runTask: (id: string) =>
    request<TaskTriggerResponse>(`/api/admin/tasks/${encodeURIComponent(id)}/run`, {
      method: 'POST',
    }),

  homepageStatistics: () =>
    request<HomepageStatisticsAdminResponse>('/api/admin/homepage-statistics'),
  updateHomepageStatisticsConfig: (body: HomepageStatisticsConfigUpdate) =>
    request<HomepageStatisticsAdminResponse>('/api/admin/homepage-statistics/config', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  refreshHomepageStatistics: (module = 'all') =>
    request<HomepageStatisticsAdminResponse>('/api/admin/homepage-statistics/refresh', {
      method: 'POST',
      body: JSON.stringify({ module }),
    }),

  users: (query: AdminUserQuery) =>
    request<AdminPage<AdminUser>>(`/api/admin/users${queryString(query)}`),
  moderationUsers: (query: Omit<AdminUserQuery, 'role'>) =>
    request<AdminPage<ModerationUser>>('/api/admin/users/moderation' + queryString(query)),
  moderateUserSuspension: (id: string, banned: boolean, reason?: string, unbanAt?: string | null) =>
    request<ModerationUser>('/api/admin/users/moderation/' + encodeURIComponent(id) + '/ban', {
      method: 'POST',
      body: JSON.stringify({ banned, reason, unbanAt }),
    }),
  createUser: (body: AdminUserInput) =>
    request<AdminUser>('/api/admin/users', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateUser: (id: string, body: AdminUserInput) =>
    request<AdminUser>(`/api/admin/users/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  setUserBanned: (id: string, banned: boolean, reason?: string, unbanAt?: string | null) =>
    request<AdminUser>(`/api/admin/users/${encodeURIComponent(id)}/ban`, {
      method: 'POST',
      body: JSON.stringify({ banned, reason, unbanAt }),
    }),
  adjustUserPoints: (id: string, amount: string, reason: string) =>
    request<AdminUser>(`/api/admin/users/${encodeURIComponent(id)}/points`, {
      method: 'POST',
      body: JSON.stringify({ amount, reason }),
    }),
  deleteUser: (id: string) =>
    request<void>(`/api/admin/users/${encodeURIComponent(id)}`, {
      method: 'DELETE',
    }),

  applications: (query: AdminApplicationQuery) =>
    request<AdminPage<AdminApplication>>(`/api/admin/userapps${queryString(query)}`),
  createApplication: (body: AdminApplicationInput) =>
    request<AdminApplicationCredentials>('/api/admin/userapps', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateApplication: (id: number, body: AdminApplicationInput) =>
    request<AdminApplication>(`/api/admin/userapps/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  setApplicationBanned: (id: number, banned: boolean, reason?: string, unbanAt?: string | null) =>
    request<AdminApplication>(`/api/admin/userapps/${id}/ban`, {
      method: 'POST',
      body: JSON.stringify({ banned, reason, unbanAt }),
    }),
  resetApplicationSecret: (id: number) =>
    request<AdminApplicationCredentials>(`/api/admin/userapps/${id}/reset-secret`, {
      method: 'POST',
    }),
  deleteApplication: (id: number) =>
    request<void>(`/api/admin/userapps/${id}`, {
      method: 'DELETE',
    }),

  rules: (query: AdminRuleQuery) =>
    request<AdminPage<ManualRule>>(`/api/admin/rules${queryString(query)}`),
  ruleSummary: () => request<RuleSummary[]>('/api/admin/rules/summary'),
  createRule: (body: RuleInput) =>
    request<ManualRule>('/api/admin/rules', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateRule: (id: number, body: RuleInput) =>
    request<ManualRule>(`/api/admin/rules/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  deleteRule: (id: number) =>
    request<void>(`/api/admin/rules/${id}`, {
      method: 'DELETE',
    }),
  generatedRules: (type?: 'ip_denylist' | 'ip_tag' | 'ip_tag_allowlist' | 'ip_tag_permissivelist' | 'ip_permissivelist') =>
    request<string>(
      type ? `/api/admin/rules/generated-content?type=${encodeURIComponent(type)}` : '/api/admin/rules/generated-content',
      {},
      { responseType: 'text' },
    ),

  geoIpCityBlacklist: () =>
    request<GeoIpCityBlacklistEntry[]>('/api/admin/geoip-city-blacklist'),
  geoIpCityBlacklistStatus: () =>
    request<GeoIpCityBlacklistGenerationStatus>('/api/admin/geoip-city-blacklist/status'),
  refreshGeoIpCityBlacklist: () =>
    request<GeoIpCityBlacklistGenerationStatus>('/api/admin/geoip-city-blacklist/refresh', {
      method: 'POST',
    }),
  createGeoIpCityBlacklistEntry: (body: GeoIpCityBlacklistInput) =>
    request<GeoIpCityBlacklistEntry>('/api/admin/geoip-city-blacklist', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateGeoIpCityBlacklistEntry: (id: number, body: GeoIpCityBlacklistInput) =>
    request<GeoIpCityBlacklistEntry>(`/api/admin/geoip-city-blacklist/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  deleteGeoIpCityBlacklistEntry: (id: number) =>
    request<void>(`/api/admin/geoip-city-blacklist/${id}`, {
      method: 'DELETE',
    }),
  generatedGeoIpCityBlacklistContent: (id: number) =>
    request<{ content: string }>(
      `/api/admin/geoip-city-blacklist/${id}/generated-content`,
    ),

  geoIpPermissive: () =>
    request<GeoIpPermissiveEntry[]>('/api/admin/geoip-permissive'),
  geoIpPermissiveStatus: () =>
    request<GeoIpPermissiveStatus>('/api/admin/geoip-permissive/status'),
  updateGeoIpPermissiveToggles: (body: GeoIpPermissiveToggleInput) =>
    request<GeoIpPermissiveStatus>('/api/admin/geoip-permissive/toggles', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  refreshGeoIpPermissive: () =>
    request<GeoIpPermissiveStatus>('/api/admin/geoip-permissive/refresh', {
      method: 'POST',
    }),
  createGeoIpPermissiveEntry: (body: GeoIpPermissiveInput) =>
    request<GeoIpPermissiveEntry>('/api/admin/geoip-permissive', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateGeoIpPermissiveEntry: (id: number, body: GeoIpPermissiveInput) =>
    request<GeoIpPermissiveEntry>(`/api/admin/geoip-permissive/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  deleteGeoIpPermissiveEntry: (id: number) =>
    request<void>(`/api/admin/geoip-permissive/${id}`, {
      method: 'DELETE',
    }),
  generatedGeoIpPermissiveContent: (id: number) =>
    request<{ content: string }>(
      `/api/admin/geoip-permissive/${id}/generated-content`,
    ),

  config: () => request<RuntimeConfig>('/api/admin/config'),
  updateConfig: (body: RuntimeConfig) =>
    request<RuntimeConfig>('/api/admin/config', {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  mailSettings: () => request<MailSettings>('/api/admin/mail/settings'),
  mailAudit: (page: number, size: number) =>
    request<AdminPage<MailAuditEntry>>(`/api/admin/mail/audit${queryString({ page, size })}`, {}, { notifyOnError: false }),
  mailAuditSettings: () => request<MailAuditSettings>('/api/admin/mail/audit/settings', {}, { notifyOnError: false }),
  updateMailAuditSettings: (body: MailAuditSettings) =>
    request<MailAuditSettings>('/api/admin/mail/audit/settings', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnError: false, notifyOnSuccess: false }),
  updateMailSettings: (body: MailSettingsUpdate) =>
    request<MailSettings>('/api/admin/mail/settings', {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  testSmtp: (recipient: string) =>
    request<MailTestResult>('/api/admin/mail/settings/test-smtp', {
      method: 'POST',
      body: JSON.stringify({ recipient }),
    }),
  testPop3: () =>
    request<MailTestResult>('/api/admin/mail/settings/test-pop3', {
      method: 'POST',
    }),
  scanMail: () =>
    request<MailIngestionStatus>('/api/admin/mail/settings/scan', {
      method: 'POST',
    }),
  clearTrafficRankingCache: () =>
    request<{ cleared: boolean }>('/api/admin/settings/statistics/clear-cache', {
      method: 'POST',
    }),
  startImpersonation: (uid: string | number) =>
    request<ImpersonationActionResponse>(
      `/api/admin/impersonation/start/${encodeURIComponent(String(uid))}`,
      { method: 'POST' },
    ),
  userContactEmails: (page: number, size: number, keyword = '') =>
    request<AdminPage<UserContactEmailAudit>>(
      `/api/admin/user-contact-emails${queryString({ page, size, keyword })}`,
    ),

  announcements: () => request<Announcement[]>('/api/admin/notices'),
  createAnnouncement: (body: AnnouncementInput) =>
    request<Announcement>('/api/admin/notices', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateAnnouncement: (id: number, body: AnnouncementInput) =>
    request<Announcement>(`/api/admin/notices/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  deleteAnnouncement: (id: number) =>
    request<void>(`/api/admin/notices/${id}`, {
      method: 'DELETE',
    }),

  navigation: () => request<AdminNavigationItem[]>('/api/admin/navigation'),
  createNavigationItem: (body: NavigationItemInput) =>
    request<AdminNavigationItem>('/api/admin/navigation', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateNavigationItem: (id: string, body: NavigationItemInput) =>
    request<AdminNavigationItem>(`/api/admin/navigation/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  deleteNavigationItem: (id: string) =>
    request<void>(`/api/admin/navigation/${encodeURIComponent(id)}`, {
      method: 'DELETE',
    }),

  analyseModules: () => request<AnalyseModule[]>('/api/admin/modules'),
  updateAnalyseModule: (id: string, body: AnalyseModuleUpdate) =>
    request<AnalyseModule>(`/api/admin/modules/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  runAnalyseModule: (id: string) =>
    request<AnalyseModuleRunResult>(
      `/api/admin/modules/${encodeURIComponent(id)}/run`,
      { method: 'POST' },
    ),

  storage: () => request<StorageOverview>('/api/admin/storage/tables'),
  updateCompressionPolicy: (
    schema: string,
    table: string,
    body: CompressionPolicyInput,
  ) =>
    request<TableStorage>(
      `/api/admin/storage/hypertables/${encodeURIComponent(schema)}/${encodeURIComponent(table)}/compression-policy`,
      {
        method: 'PUT',
        body: JSON.stringify(body),
      },
      { notifyOnSuccess: false },
    ),
  storageTable: (schema: string, table: string) =>
    request<TableStorage>(
      `/api/admin/storage/hypertables/${encodeURIComponent(schema)}/${encodeURIComponent(table)}`,
    ),
  updateRetentionPolicy: (schema: string, table: string, body: RetentionPolicyInput) =>
    request<TableStorage>(
      `/api/admin/storage/hypertables/${encodeURIComponent(schema)}/${encodeURIComponent(table)}/retention-policy`,
      {
        method: 'PUT',
        body: JSON.stringify(body),
      },
      { notifyOnSuccess: false },
    ),
  retentionRules: (targetType?: RetentionTargetType) =>
    request<DataRetentionRule[]>(`/api/admin/retention-rules${queryString({ targetType })}`),
  createRetentionRule: (body: SaveDataRetentionRuleInput) =>
    request<DataRetentionRule>('/api/admin/retention-rules', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateRetentionRule: (id: number, body: SaveDataRetentionRuleInput) =>
    request<DataRetentionRule>(`/api/admin/retention-rules/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  deleteRetentionRule: (id: number) =>
    request<void>(`/api/admin/retention-rules/${id}`, {
      method: 'DELETE',
    }),
  previewBanHistoryDelete: (cutoff: string) =>
    request<BanHistoryDeletePreview>('/api/admin/storage/ban-history/preview-delete', {
      method: 'POST',
      body: JSON.stringify({ cutoff }),
    }),
  deleteBanHistory: (cutoff: string, confirmation: string) =>
    request<BanHistoryDeleteResult>('/api/admin/storage/ban-history/delete', {
      method: 'POST',
      body: JSON.stringify({ cutoff, confirmation }),
    }),

  versionAlerts: () => request<VersionAlertRule[]>('/api/admin/version-alerts'),
  createVersionAlert: (body: VersionAlertRuleInput) =>
    request<VersionAlertRule>('/api/admin/version-alerts', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateVersionAlert: (id: string, body: VersionAlertRuleInput) =>
    request<VersionAlertRule>(`/api/admin/version-alerts/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  deleteVersionAlert: (id: string) =>
    request<void>(`/api/admin/version-alerts/${encodeURIComponent(id)}`, {
      method: 'DELETE',
    }),
  matchVersionAlert: (id: string, userAgent: string) =>
    request<VersionAlertMatch>(
      `/api/admin/version-alerts/${encodeURIComponent(id)}/match`,
      {
        method: 'POST',
        body: JSON.stringify({ userAgent }),
      },
    ),
  testVersionAlert: (id: string, recipient: string, userAgent: string) =>
    request<VersionAlertDelivery>(
      `/api/admin/version-alerts/${encodeURIComponent(id)}/test`,
      {
        method: 'POST',
        body: JSON.stringify({ recipient, userAgent }),
      },
    ),
  versionAlertDeliveries: (limit = 100) =>
    request<VersionAlertDelivery[]>(`/api/admin/version-alerts/deliveries?limit=${limit}`),

  databaseConfig: (keyword = '', group = '') =>
    request<DatabaseConfigEntry[]>(
      `/api/admin/database-config${queryString({ keyword, group })}`,
    ),
  databaseConfigSummary: () =>
    request<DatabaseConfigSummary>('/api/admin/database-config/summary'),
  migrateDatabaseConfig: () =>
    request<ConfigMigrationResult>('/api/admin/database-config/migrate', {
      method: 'POST',
    }),
  updateDatabaseConfig: (key: string, value: string) =>
    request<DatabaseConfigEntry>('/api/admin/database-config', {
      method: 'PUT',
      body: JSON.stringify({ key, value }),
    }, { notifyOnSuccess: false }),
  btnConfig: () => request<BtnConfigView>('/api/admin/btn'),
  updateBtnConfig: (values: Record<string, string>) =>
    request<BtnConfigView>('/api/admin/btn', {
      method: 'PUT',
      body: JSON.stringify({ values }),
    }),
  githubSync: () => request<GithubSyncSettings>('/api/admin/github-sync'),
  updateGithubSyncSettings: (body: GithubSyncUpdateSettings) =>
    request<GithubSyncSettings>('/api/admin/github-sync/settings', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  createGithubSyncTarget: (body: GithubSyncTargetInput) =>
    request<GithubSyncTarget>('/api/admin/github-sync/targets', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateGithubSyncTarget: (id: number, body: GithubSyncTargetInput) =>
    request<GithubSyncTarget>(`/api/admin/github-sync/targets/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  deleteGithubSyncTarget: (id: number) =>
    request<void>(`/api/admin/github-sync/targets/${id}`, {
      method: 'DELETE',
    }),
  runGithubSync: () =>
    request<GithubSyncRunResult>('/api/admin/github-sync/run', {
      method: 'POST',
    }),
  runGithubSyncTarget: (id: number) =>
    request<GithubSyncTargetRunResult>(`/api/admin/github-sync/targets/${id}/run`, {
      method: 'POST',
    }),
  flarumIntegration: () =>
    request<FlarumIntegrationSettings>('/api/admin/flarum-integration'),
  updateFlarumIntegration: (body: FlarumIntegrationUpdateSettings) =>
    request<FlarumIntegrationSettings>('/api/admin/flarum-integration/token', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  sendStaffMessage: (body: StaffMessageInput) =>
    request<StaffMessageResult>('/api/admin/messages', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  communityGroups: () =>
    request<CommunityGroupsSettings>('/api/admin/community-groups'),
  updateCommunityGroupSettings: (body: {
    personalAccessToken?: string
    clearToken?: boolean
    apiBaseUrl: string
  }) =>
    request<CommunityGroupsSettings>('/api/admin/community-groups/settings', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  createCommunityGroup: (body: CommunityGroupInput) =>
    request<CommunityGroupAdmin>('/api/admin/community-groups', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateCommunityGroup: (id: number, body: CommunityGroupInput) =>
    request<CommunityGroupAdmin>(`/api/admin/community-groups/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  deleteCommunityGroup: (id: number) =>
    request<void>(`/api/admin/community-groups/${id}`, {
      method: 'DELETE',
    }),
  validateCommunityGithubTeams: (organization: string, teamSlugs: string[]) =>
    request<CommunityGithubTeamValidationResult>(
      '/api/admin/community-groups/validate-teams',
      {
        method: 'POST',
        body: JSON.stringify({ organization, teamSlugs }),
      },
    ),
  afdianSettings: () => request<AfdianSettings>('/api/admin/afdian'),
  afdianMessageImportStatus: () =>
    request<AfdianMessageImportStatus>('/api/admin/afdian/message-license-import'),
  afdianPendingLicenses: () =>
    request<AfdianPendingLicense[]>('/api/admin/afdian/message-license-import/pending'),
  matchAfdianImportedLicense: (body: { licenseId: string; orderId: string }) =>
    request<void>('/api/admin/afdian/message-license-import/match', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  startAfdianMessageImport: (body: { authToken: string; verificationPrivateKey?: string }) =>
    request<AfdianMessageImportStatus>('/api/admin/afdian/message-license-import', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateAfdianSettings: (body: {
    userId: string
    accessToken?: string
    clearToken?: boolean
    webhookSecret?: string
    clearWebhookSecret?: boolean
    apiBaseUrl: string
    syncEnabled: boolean
  }) =>
    request<AfdianSettings>('/api/admin/afdian/settings', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  syncAfdian: () =>
    request<AfdianSyncResult>('/api/admin/afdian/sync', {
      method: 'POST',
    }),
  memberPlatformSettings: () =>
    request<MemberPlatformSettings>('/api/admin/memberships'),
  supporterSettings: () =>
    request<SupporterSettings>('/api/admin/memberships/supporter'),
  updateSupporterSettings: (body: SupporterSettings) =>
    request<SupporterSettings>('/api/admin/memberships/supporter', {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  membershipLicenseSettings: () =>
    request<LicenseSettings>('/api/admin/memberships/license'),
  updateMembershipLicenseSettings: (body: {
    donationLicenseAmount: string
    validYears: number
    privateKey?: string
    clearPrivateKey?: boolean
  }) =>
    request<LicenseSettings>('/api/admin/memberships/license', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  updateMemberPlatform: (
    provider: string,
    body: {
      enabled: boolean
      accountId: string
      accessToken?: string
      clearAccessToken?: boolean
      webhookToken?: string
      clearWebhookToken?: boolean
      currency: string
      exchangeRate: string
    },
  ) =>
    request<MemberPlatformConfig>(`/api/admin/memberships/${provider}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  updateMembershipCurrency: (body: {
    baseCurrency: string
    exchangeRateApiUrl: string
    donationLicenseAmount?: string
  }) =>
    request<{
      baseCurrency: string
      exchangeRateApiUrl: string
      recalculatedTransactions: number
    }>(
      '/api/admin/memberships/currency',
      {
        method: 'PUT',
        body: JSON.stringify(body),
      },
      { notifyOnSuccess: false },
    ),
  syncMemberPlatforms: () =>
    request<{ synchronizedProviders: number }>('/api/admin/memberships/sync', {
      method: 'POST',
    }),
  syncMemberPlatform: (provider: string) =>
    request<MemberPlatformSyncOutcome>(
      `/api/admin/memberships/${encodeURIComponent(provider)}/sync`,
      { method: 'POST' },
    ),
  memberPlatformTransactions: (params: {
    provider?: string
    keyword?: string
    type?: string
    status?: string
    remotePresent?: boolean
    occurredFrom?: string
    occurredTo?: string
    page?: number
    size?: number
  }) => {
    const search = new URLSearchParams()
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null && value !== '') {
        search.set(key, String(value))
      }
    })
    return request<MemberTransactionPage>(
      `/api/admin/memberships/transactions?${search.toString()}`,
    )
  },
  memberPlatformReconciliation: (params: {
    provider?: string
    limit?: number
  }) => {
    const search = new URLSearchParams()
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null && value !== '') {
        search.set(key, String(value))
      }
    })
    return request<MemberReconciliation>(
      `/api/admin/memberships/reconciliation?${search.toString()}`,
    )
  },
  revokeLicense: (body: LicenseRevocationInput) =>
    request<void>('/api/admin/memberships/license-revocations', { method: 'POST', body: JSON.stringify(body) }),
  licenseRevocations: (page: number) =>
    request<LicenseRevocationPage>(
      '/api/admin/memberships/license-revocations?page=' + page,
    ),
  memberPlatformLicenses: (params: {
    btnUserId?: string
    provider?: string
    keyword?: string
    status?: string
    sourceType?: string
    page?: number
    size?: number
  }) => {
    const search = new URLSearchParams()
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null && value !== '') {
        search.set(key, String(value))
      }
    })
    return request<MemberLicensePage>(
      `/api/admin/memberships/licenses?${search.toString()}`,
    )
  },
  contentModeration: () =>
    request<ContentModerationSettings>('/api/admin/content-moderation'),
  saveContentModeration: (payload: Pick<ContentModerationSettings, 'version' | 'enabled' | 'words'>) =>
    request<ContentModerationSettings>('/api/admin/content-moderation', {
      method: 'PUT',
      body: JSON.stringify(payload),
    }, { notifyOnSuccess: false }),
  aiModeration: () =>
    request<AiModerationAdmin>('/api/admin/ai-moderation'),
  moderationQueue: () =>
    request<ModerationQueue>('/api/admin/ai-moderation/queue'),
  updateAiModeration: (body: AiModerationSettingsInput) =>
    request<AiModerationAdmin>('/api/admin/ai-moderation/settings', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  updateIpQueryComments: (body: IpQueryCommentSettings) =>
    request<AiModerationAdmin>('/api/admin/ai-moderation/comments', {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  testAiModeration: (content: string) =>
    request<ModerationTestResult>('/api/admin/ai-moderation/test', {
      method: 'POST',
      body: JSON.stringify({ content }),
    }),
  requeueAllIpQueryComments: () =>
    request<{ jobsCreated: number }>(
      '/api/admin/ai-moderation/comments/requeue',
      { method: 'POST' },
    ),
  retryAiModerationJobs: (contentType?: string) => {
    const search = contentType
      ? `?contentType=${encodeURIComponent(contentType)}`
      : ''
    return request<{ jobsCreated: number }>(
      `/api/admin/ai-moderation/jobs/retry${search}`,
      { method: 'POST' },
    )
  },
  ipQueryComments: (params: AdminCommentQuery) => {
    const search = new URLSearchParams()
    search.set('page', String(params.page))
    search.set('size', String(params.size))
    if (params.keyword) search.set('keyword', params.keyword)
    if (params.scope) search.set('scope', params.scope)
    if (params.status) search.set('status', params.status)
    if (params.includeDeleted) search.set('includeDeleted', 'true')
    return request<AdminPage<AdminCommentRow>>(
      `/api/admin/ip-query-comments?${search.toString()}`,
    )
  },
  ipQueryComment: (id: number) =>
    request<AdminCommentDetail>(`/api/admin/ip-query-comments/${id}`),
  createIpQueryComment: (body: AdminCommentCreateInput) =>
    request<AdminCommentDetail>('/api/admin/ip-query-comments', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateIpQueryComment: (id: number, body: AdminCommentUpdateInput) =>
    request<AdminCommentDetail>(`/api/admin/ip-query-comments/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  deleteIpQueryComment: (id: number) =>
    request<AdminCommentDetail>(`/api/admin/ip-query-comments/${id}`, {
      method: 'DELETE',
    }),
  restoreIpQueryComment: (id: number) =>
    request<AdminCommentDetail>(
      `/api/admin/ip-query-comments/${id}/restore`,
      { method: 'POST' },
    ),
  reauditIpQueryComment: (id: number) =>
    request<AdminCommentDetail>(
      `/api/admin/ip-query-comments/${id}/reaudit`,
      { method: 'POST' },
    ),
  plugins: () => request<PluginListResponse>('/api/admin/plugins', {}, { notifyOnError: false }),
  plugin: (pluginId: string) =>
    request<PluginSummary>(`/api/admin/plugins/${encodeURIComponent(pluginId)}`, {}, { notifyOnError: false }),
  ipTagProviders: () =>
    request<ReadOnlyIpTagProviderInfo[]>('/api/admin/ip-tags/providers', {}, { notifyOnError: false }),
  pendingBadges: () =>
    request<AdminPendingBadgesResponse>('/api/admin/pending-badges', {}, { notifyOnError: false }),

  abuseIpDbSettings: () =>
    request<import('./adminTypes').AbuseIpDbSettings>('/api/admin/abuseipdb/settings'),
  updateAbuseIpDbSettings: (body: import('./adminTypes').AbuseIpDbUpdateSettings) =>
    request<import('./adminTypes').AbuseIpDbSettings>('/api/admin/abuseipdb/settings', {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  testAbuseIpDbConnection: () =>
    request<{ ok: boolean; message: string; rateLimit: import('./adminTypes').AbuseIpDbRateLimit | null }>(
      '/api/admin/abuseipdb/test-connection',
      { method: 'POST' },
    ),
  abuseIpDbMetadata: () =>
    request<import('./adminTypes').AbuseIpDbMetadata>('/api/admin/abuseipdb/metadata'),
  previewAbuseIpDbTemplate: (body: {
    template?: string | null
    ip?: string | null
    sourceType?: string | null
    ruleName?: string | null
    tagName?: string | null
    banWindowHours?: number | null
  }) =>
    request<{ rendered: string; length: number }>('/api/admin/abuseipdb/templates/preview', {
      method: 'POST',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  abuseIpDbTemplates: () =>
    request<import('./adminTypes').AbuseIpDbTemplate[]>('/api/admin/abuseipdb/templates'),
  createAbuseIpDbTemplate: (body: import('./adminTypes').AbuseIpDbTemplateInput) =>
    request<import('./adminTypes').AbuseIpDbTemplate>('/api/admin/abuseipdb/templates', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateAbuseIpDbTemplate: (id: number, body: import('./adminTypes').AbuseIpDbTemplateInput) =>
    request<import('./adminTypes').AbuseIpDbTemplate>(`/api/admin/abuseipdb/templates/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  deleteAbuseIpDbTemplate: (id: number) =>
    request<void>(`/api/admin/abuseipdb/templates/${id}`, { method: 'DELETE' }),
  abuseIpDbPolicies: () =>
    request<import('./adminTypes').AbuseIpDbPolicy[]>('/api/admin/abuseipdb/policies'),
  createAbuseIpDbPolicy: (body: import('./adminTypes').AbuseIpDbPolicyInput) =>
    request<import('./adminTypes').AbuseIpDbPolicy>('/api/admin/abuseipdb/policies', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateAbuseIpDbPolicy: (id: number, body: import('./adminTypes').AbuseIpDbPolicyInput) =>
    request<import('./adminTypes').AbuseIpDbPolicy>(`/api/admin/abuseipdb/policies/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  deleteAbuseIpDbPolicy: (id: number) =>
    request<void>(`/api/admin/abuseipdb/policies/${id}`, { method: 'DELETE' }),
  submitAbuseIpDbSingle: (body: import('./adminTypes').AbuseIpDbManualSingleRequest) =>
    request<{ batch: import('./adminTypes').AbuseIpDbBatch; record: import('./adminTypes').AbuseIpDbRecord }>(
      '/api/admin/abuseipdb/reports/single',
      { method: 'POST', body: JSON.stringify(body) },
    ),
  previewAbuseIpDbBulk: (body: import('./adminTypes').AbuseIpDbManualBulkRequest) =>
    request<import('./adminTypes').AbuseIpDbBulkPreviewResponse>('/api/admin/abuseipdb/reports/bulk/preview', {
      method: 'POST',
      body: JSON.stringify(body),
    }, { notifyOnSuccess: false }),
  submitAbuseIpDbBulk: (body: import('./adminTypes').AbuseIpDbManualBulkRequest) =>
    request<import('./adminTypes').AbuseIpDbBatch>('/api/admin/abuseipdb/reports/bulk', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  abuseIpDbBatches: (page: number, size: number) =>
    request<AdminPage<import('./adminTypes').AbuseIpDbBatch>>(
      `/api/admin/abuseipdb/batches${queryString({ page, size })}`,
    ),
  abuseIpDbBatchRecords: (batchId: number, page: number, size: number, status = '') =>
    request<AdminPage<import('./adminTypes').AbuseIpDbRecord>>(
      `/api/admin/abuseipdb/batches/${batchId}/records${queryString({ page, size, status })}`,
    ),
  retryAbuseIpDbBatch: (batchId: number) =>
    request<import('./adminTypes').AbuseIpDbBatch>(`/api/admin/abuseipdb/batches/${batchId}/retry`, {
      method: 'POST',
    }),
}

export const loginButtons = () => request<import('./adminTypes').LoginButton[]>('/api/ui/social-login')
export const saveLoginButtons = (buttons: import('./adminTypes').LoginButton[]) =>
  request<void>('/api/admin/social-login/buttons', { method: 'PUT', body: JSON.stringify(buttons) })

export const loginStates = () => request<import('./adminTypes').LoginState[]>('/api/admin/social-login')
export const toggleLogin = (key: string, enabled: boolean) =>
  request<void>('/api/admin/social-login/' + encodeURIComponent(key) + '/enabled?enabled=' + enabled,
    { method: 'PUT' }, { notifyOnError: false })

export const loginCandidates = () => request<import('./types').LoginBinding[]>('/api/admin/social-login/candidates')
export const verifyLogin = (key: string) =>
  request<void>('/api/admin/social-login/' + encodeURIComponent(key) + '/verify', { method: 'POST' }, { notifyOnError: false })

const socialConfigs = '/api/admin/social-login/configs'
export const loginCatalog = {
  health: () => request<Record<string, boolean>>(socialConfigs + '/health'),
  discover: (issuer: string) => request<Record<string, string>>(socialConfigs + '/discover',
    { method: 'POST', body: JSON.stringify({ issuer }) }, { notifyOnError: false }),
  saveBase: (origin: string) => request<{ origin: string }>(socialConfigs + '/callback-base',
    { method: 'PUT', body: JSON.stringify({ origin }) }, { notifyOnError: false }),
  base: () => request<{ origin: string }>(socialConfigs + '/callback-base'),
  list: () => request<import('./adminTypes').LoginVersion[]>(socialConfigs),
  save: (draft: import('./adminTypes').LoginConfig & { secret: string }) =>
    request<number>(socialConfigs, { method: 'POST', body: JSON.stringify(draft) }, { notifyOnError: false }),
  impact: (key: string) => request<{ bound: number; stranded: number }>(socialConfigs + '/' + encodeURIComponent(key) + '/impact'),
  archive: (key: string) => request<void>(socialConfigs + '/' + encodeURIComponent(key), { method: 'DELETE' }, { notifyOnError: false }),
  action: (key: string, version: number, action: 'verify' | 'publish') =>
    request<void>(socialConfigs + '/' + encodeURIComponent(key) + '/' + version + '/' + action,
      { method: action === 'verify' ? 'POST' : 'PUT' }, { notifyOnError: false }),
}

export const adminExternalRendererApi = {
  list: () => request<import('./adminTypes').ExternalRendererNodeView[]>('/api/admin/external-renderers'),
  create: (data: import('./adminTypes').ExternalRendererNodeRequest) =>
    request<import('./adminTypes').ExternalRendererNodeView>('/api/admin/external-renderers', {
      method: 'POST',
      body: JSON.stringify(data),
    }),
  update: (id: string, data: import('./adminTypes').ExternalRendererNodeRequest) =>
    request<import('./adminTypes').ExternalRendererNodeView>(
      `/api/admin/external-renderers/${encodeURIComponent(id)}`,
      { method: 'PUT', body: JSON.stringify(data) },
    ),
  remove: (id: string) =>
    request<void>(`/api/admin/external-renderers/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  test: (id: string) =>
    request<import('./adminTypes').ExternalRendererTestResult>(
      `/api/admin/external-renderers/${encodeURIComponent(id)}/test`,
      { method: 'POST' },
    ),
}

export const adminSignatureApi = {
  settings: () => request<import('./adminTypes').AdminSignatureSettings>('/api/admin/signatures/settings'),
  updateSettings: (data: import('./adminTypes').AdminSignatureSettings) =>
    request<import('./adminTypes').AdminSignatureSettings>('/api/admin/signatures/settings', {
      method: 'PUT',
      body: JSON.stringify(data),
    }),
  clearCache: () =>
    request<{ deletedKeys: number }>('/api/admin/signatures/cache/clear', { method: 'POST' }),
  templates: () => request<import('./adminTypes').AdminSignatureTemplateView[]>('/api/admin/signatures/templates'),
  createTemplate: (data: import('./adminTypes').AdminSignatureTemplateRequest) =>
    request<import('./adminTypes').AdminSignatureTemplateView>('/api/admin/signatures/templates', {
      method: 'POST',
      body: JSON.stringify(data),
    }),
  updateTemplate: (id: string, data: import('./adminTypes').AdminSignatureTemplateRequest) =>
    request<import('./adminTypes').AdminSignatureTemplateView>(
      `/api/admin/signatures/templates/${encodeURIComponent(id)}`,
      { method: 'PUT', body: JSON.stringify(data) },
    ),
  deleteTemplate: (id: string) =>
    request<void>(`/api/admin/signatures/templates/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  resetTemplate: (id: string) =>
    request<import('./adminTypes').AdminSignatureTemplateView>(
      `/api/admin/signatures/templates/${encodeURIComponent(id)}/reset`,
      { method: 'POST' },
    ),
  previewTemplate: (data: import('./adminTypes').AdminSignatureTemplateRequest) =>
    request<{ dataUri: string }>('/api/admin/signatures/templates/preview', {
      method: 'POST',
      body: JSON.stringify(data),
    }, { notifyOnError: false }),
}
