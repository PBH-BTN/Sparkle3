import { request } from './http'
import type {
  DataExportCategory,
  DataExportOptions,
  AccountDeletionReauthenticationResponse,
  AccountDeletionStatus,
  Announcement,
  ApplicationCredentials,
  BanRankingFilters,
  BanRankingPage,
  BanHistoryQuery,
  BanHistoryRecord,
  ClientDiscoveryOptions,
  ClientDiscoveryQuery,
  ClientDiscoveryRecord,
  ContactEmailRequest,
  ContactEmailResult,
  CreatedUserApiToken,
  DailyBanTrends,
  DailyIpFlags,
  DailyTraffic,
  FilterOptions,
  GithubRegistrationResult,
  GithubCommunityJoinResult,
  GithubCommunityStatus,
  CommunityGroup,
  FeatureAvailability,
  GeoIpAsnOption,
  GeoIpFilterOptions,
  GeoIpWorldCityOption,
  HomeCompanionStatisticsResponse,
  HomeNetworkStatisticsResponse,
  HomeStats,
  ImpersonationActionResponse,
  InboxPage,
  MemberProviderBinding,
  IpQueryResult,
  IpQueryLookupResponse,
  IpCommentPage,
  IpComment,
  MailUnsubscribeOption,
  NotificationPreferencesResponse,
  NotificationPreference,
  PageResponse,
  PbhLicense,
  PbhLicenseAvailability,
  PointsLogPage,
  PointsOverview,
  PointsRankingResponse,
  PrivacySettings,
  PrivacyResponse,
  PendingGithubRegistration,
  PublicUserProfileResponse,
  RankingResponse,
  TrafficRank,
  RulePreviewResponse,
  SelectableRuleset,
  SessionResponse,
  SubmissionRecord,
  SubmissionType,
  SendMessageResult,
  SwarmTrackerQuery,
  SwarmTrackerRecord,
  SwarmPeerInsightsResponse,
  BanPeerInsightsResponse,
  StatisticsSource,
  UpdateUserApplicationPayload,
  UserApiToken,
  UserApplication,
  UserProfileResponse,
  UnreadMessageCount,
} from './types'

function postQuery<T, Q = never>(url: string, body: unknown) {
  return request<PageResponse<T, Q>>(url, {
    method: 'POST',
    body: JSON.stringify(body),
  }, { notifyOnError: false })
}

export const uiApi = {
  btExtensions: (days: number) =>
    request<import('./types').BtExtensionTrend>(`/api/ui/statistics/bt-extensions?days=${days}`),
  exportOptions: (language: string) =>
    request<DataExportOptions>(`/api/ui/exports/options?language=${encodeURIComponent(language)}`),
  requestExport: (body: { category: DataExportCategory; filters: Record<string, unknown>; language: string }) =>
    request<{ id: string }>('/api/ui/exports', { method: 'POST', body: JSON.stringify(body) }),
  submissions: (query: { type: SubmissionType; days: number; page: number; size: number }) =>
    request<PageResponse<SubmissionRecord>>('/api/ui/submissions?' + new URLSearchParams({
      type: query.type, days: String(query.days), page: String(query.page), size: String(query.size),
    })),
  session: () => request<SessionResponse>('/api/ui/session'),
  stopImpersonation: () =>
    request<ImpersonationActionResponse>('/api/ui/impersonation/stop', {
      method: 'POST',
    }),
  apiTokens: () => request<UserApiToken[]>('/api/ui/api-tokens', {}, { notifyOnError: false }),
  createApiToken: (body: { name: string; expiresAt: string | null }) =>
    request<CreatedUserApiToken>('/api/ui/api-tokens', {
      method: 'POST',
      body: JSON.stringify(body),
    }, { notifyOnError: false }),
  revokeApiToken: (id: string) =>
    request<void>(`/api/ui/api-tokens/${encodeURIComponent(id)}`, { method: 'DELETE' }, { notifyOnError: false }),
  features: () => request<FeatureAvailability>('/api/ui/features'),
  geoIpOptions: () => request<GeoIpFilterOptions>('/api/ui/geoip/options', {}, { notifyOnError: false }),
  searchGeoIpAsns: (q = '', limit = 200, offset = 0) =>
    request<GeoIpAsnOption[]>(
      `/api/ui/geoip/asns?${new URLSearchParams({ q, offset: String(offset), limit: String(limit) })}`,
      {},
      { notifyOnError: false },
    ),
  searchGeoIpCities: (country = '', q = '', limit = 50) =>
    request<GeoIpWorldCityOption[]>(`/api/ui/geoip/cities?${new URLSearchParams({ country, q, limit: String(limit) })}`, {}, { notifyOnError: false }),
  searchGeoIpIsps: (q = '', limit = 50) =>
    request<string[]>(`/api/ui/geoip/isps?${new URLSearchParams({ q, limit: String(limit) })}`, {}, { notifyOnError: false }),
  home: () => request<HomeStats>('/api/ui/home'),
  homeIpFlags: (from: string, to: string) =>
    request<DailyIpFlags[]>(`/api/ui/home/ip-flags?${new URLSearchParams({ from, to })}`, {
      signal: AbortSignal.timeout(15_000),
    }),
  homeBanTrends: (from: string, to: string) =>
    request<DailyBanTrends[]>(`/api/ui/home/ban-trends?${new URLSearchParams({ from, to })}`, {
      signal: AbortSignal.timeout(15_000),
    }),
  homeNetworkStatistics: (days: number, source: StatisticsSource) =>
    request<HomeNetworkStatisticsResponse>(
      `/api/ui/statistics/home?days=${days}&source=${encodeURIComponent(source)}`,
    ),
  homeCompanionStatistics: () =>
    request<HomeCompanionStatisticsResponse>('/api/ui/statistics/companion'),
  rulePreview: () => request<RulePreviewResponse>('/api/ui/rules/preview'),
  dailyTraffic: (page: number, size: number) => request<PageResponse<DailyTraffic>>(`/api/ui/user/traffic?page=${page}&size=${size}`),
  networkTraffic: (days: number) => request<DailyTraffic[]>(`/api/ui/user/traffic/network?days=${days}`),
  career: (uid: string) => request<{ metrics: Record<string, string> } | null>(`/api/ui/user/career/${uid}`),
  profile: () => request<UserProfileResponse>('/api/ui/user/profile'),
  pointsOverview: () => request<PointsOverview>('/api/ui/points/overview'),
  pointsLogs: (page: number, size: number) =>
    request<PointsLogPage>(`/api/ui/points/logs?page=${page}&size=${size}`),
  publicProfile: (uid: string) =>
    request<PublicUserProfileResponse>(`/api/ui/user/profile/${encodeURIComponent(uid)}`),
  sendContactEmail: (uid: string, body: ContactEmailRequest) =>
    request<ContactEmailResult>(
      `/api/ui/user/profile/${encodeURIComponent(uid)}/email`,
      {
        method: 'POST',
        body: JSON.stringify(body),
      },
    ),
  sendMessage: (uid: string, subject: string, content: string) =>
    request<SendMessageResult>(
      `/api/ui/user/profile/${encodeURIComponent(uid)}/message`,
      {
        method: 'POST',
        body: JSON.stringify({ subject, content }),
      },
    ),
  privacy: () => request<PrivacyResponse>('/api/ui/user/privacy'),
  updatePrivacy: (body: PrivacySettings) =>
    request<PrivacyResponse>('/api/ui/user/privacy', {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  notifications: () =>
    request<NotificationPreferencesResponse>('/api/ui/notifications/preferences'),
  updateNotifications: (
    preferences: Array<
      Pick<NotificationPreference, 'category' | 'inboxEnabled' | 'emailEnabled'>
    >,
  ) =>
    request<NotificationPreferencesResponse>('/api/ui/notifications/preferences', {
      method: 'PUT',
      body: JSON.stringify({ preferences }),
    }),
  inbox: (page: number, size: number, unreadOnly = false) =>
    request<InboxPage>(
      `/api/ui/messages?page=${page}&size=${size}&unreadOnly=${unreadOnly}`,
    ),
  messageConversation: (id: number, page = 1) =>
    request<InboxPage>(`/api/ui/messages/${id}/conversation?page=${page}&size=20`),
  unreadMessageCount: () =>
    request<UnreadMessageCount>('/api/ui/messages/unread-count'),
  markMessageRead: (id: number) =>
    request<void>(`/api/ui/messages/${id}/read`, { method: 'POST' }),
  markAllMessagesRead: () =>
    request<void>('/api/ui/messages/read-all', { method: 'POST' }),
  clearReadMessages: () =>
    request<void>('/api/ui/messages/read', { method: 'DELETE' }),
  deleteMessage: (id: number) =>
    request<void>(`/api/ui/messages/${id}`, { method: 'DELETE' }),
  communityGroups: () => request<CommunityGroup[]>('/api/ui/community-groups'),
  communityGroupGithubStatus: (id: number) =>
    request<GithubCommunityStatus>(`/api/ui/community-groups/${id}/github-status`),
  joinCommunityGithubGroup: (id: number) =>
    request<GithubCommunityJoinResult>(`/api/ui/community-groups/${id}/join`, {
      method: 'POST',
    }),
  memberPlatforms: () =>
    request<MemberProviderBinding[]>('/api/ui/memberships'),
  bindMemberPlatform: (provider: string, proof: string) =>
    request<MemberProviderBinding>(
      `/api/ui/memberships/${encodeURIComponent(provider)}/bind`,
      {
        method: 'POST',
        body: JSON.stringify({ proof }),
      },
    ),
  unbindMemberPlatform: (provider: string) =>
    request<void>(`/api/ui/memberships/${encodeURIComponent(provider)}`, {
      method: 'DELETE',
    }),
  membershipLicenses: () =>
    request<PbhLicenseAvailability>('/api/ui/memberships/licenses'),
  generateMembershipLicense: () =>
    request<PbhLicense>('/api/ui/memberships/licenses', {
      method: 'POST',
    }),
  accountDeletionStatus: () =>
    request<AccountDeletionStatus>('/api/ui/account-deletion'),
  beginAccountDeletionReauthentication: (instance: string) =>
    request<AccountDeletionReauthenticationResponse>('/api/ui/account-deletion/reauthorize?instance=' + encodeURIComponent(instance), {
      method: 'POST',
    }),
  pendingGithubRegistration: () =>
    request<PendingGithubRegistration>('/api/ui/registration'),
  completeGithubRegistration: () =>
    request<GithubRegistrationResult>('/api/ui/registration', {
      method: 'POST',
    }),
  logout: () =>
    request<void>('/api/ui/logout', {
      method: 'POST',
    }),
  userAppBypassIps: (appId: string) => request<import('./types').ApplicationBypassIp[]>(`/api/ui/userapps/${encodeURIComponent(appId)}/bypass-ips`),
  userApps: () => request<UserApplication[]>('/api/ui/userapps'),
  userAppRulesets: () => request<SelectableRuleset[]>('/api/ui/userapps/rulesets'),
  createUserApp: (comment: string) =>
    request<ApplicationCredentials>('/api/ui/userapps', {
      method: 'POST',
      body: JSON.stringify({ comment }),
    }),
  updateUserApp: (appId: string, body: UpdateUserApplicationPayload) =>
    request<UserApplication>(`/api/ui/userapps/${encodeURIComponent(appId)}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  resetUserAppSecret: (appId: string) =>
    request<ApplicationCredentials>(`/api/ui/userapps/${encodeURIComponent(appId)}/reset-secret`, {
      method: 'POST',
    }),
  deleteUserApp: (appId: string) =>
    request<void>(`/api/ui/userapps/${encodeURIComponent(appId)}`, {
      method: 'DELETE',
    }),
  ranking: () => request<RankingResponse>('/api/ui/ranking'),
  trafficRank: () => request<TrafficRank>('/api/ui/ranking/self', {}, { notifyOnError: false }),
  pointsRanking: () => request<PointsRankingResponse>('/api/ui/ranking/points'),
  announcements: (placement: Announcement['placement'] = 'GLOBAL_TOP') =>
    request<Announcement[]>(`/api/ui/notices?placement=${encodeURIComponent(placement)}`),
  ipQueryWidget: (search: string) => request<IpQueryResult>(`/ping/queryIp/widget/data${search}`),
  ipQueryLookup: (query: string) =>
    request<IpQueryLookupResponse>(
      `/api/ui/ip-query/lookup?query=${encodeURIComponent(query)}`,
    ),
  ipQueryComments: (scope: string, page: number, size: number) =>
    request<IpCommentPage>(
      `/api/ui/ip-query/comments?scope=${encodeURIComponent(scope)}&page=${page}&size=${size}`,
    ),
  createIpQueryComment: (
    scope: string,
    content: string,
    parentId: number | null = null,
  ) =>
    request<IpComment>('/api/ui/ip-query/comments', {
      method: 'POST',
      body: JSON.stringify({ scope, content, parentId }),
    }),
  updateIpQueryComment: (id: number, content: string, revision: number) =>
    request<IpComment>(`/api/ui/ip-query/comments/${id}`, {
      method: 'PUT',
      body: JSON.stringify({ content, revision }),
    }),
  deleteIpQueryComment: (id: number) =>
    request<void>(`/api/ui/ip-query/comments/${id}`, {
      method: 'DELETE',
    }),
}

export const historyApi = {
  banRanking: (body: { filters?: BanRankingFilters; snapshot?: string; refresh?: boolean; page?: number }) =>
    request<BanRankingPage>('/api/ui/ban-ladder/query', { method: 'POST', body: JSON.stringify(body) }, { notifyOnError: false }),
  exportBanRanking: (id: string) =>
    request<Blob>('/api/ui/ban-ladder/export/' + id, { method: 'POST' }, { responseType: 'blob', notifyOnError: false }),
  queryBanHistory: (body: BanHistoryQuery) =>
    postQuery<BanHistoryRecord, Pick<BanHistoryQuery, 'populateTimeStart' | 'populateTimeEnd'>>('/api/banhistory/query', {
      ...body, stringifyLongs: true,
    }),
  banHistoryOptions: () => request<FilterOptions>('/api/banhistory/options'),
  queryClientDiscovery: (body: ClientDiscoveryQuery) =>
    postQuery<ClientDiscoveryRecord>('/api/clientdiscovery/query', body),
  clientDiscoveryOptions: () => request<ClientDiscoveryOptions>('/api/clientdiscovery/options'),
  querySwarmTracker: (body: SwarmTrackerQuery) =>
    postQuery<SwarmTrackerRecord>('/api/swarmtracker/query', { ...body, stringifyLongs: true }),
  swarmPeerInsights: (days: number) =>
    request<SwarmPeerInsightsResponse>(`/api/ui/peer-insights/swarm?days=${days}`),
  banPeerInsights: (days: number) =>
    request<BanPeerInsightsResponse>(`/api/ui/peer-insights/ban?days=${days}`),
}

export const mailUnsubscribeApi = {
  options: (token: string) => request<MailUnsubscribeOption[]>(
    '/api/ui/mail-unsubscribe', { headers: { 'X-Unsubscribe-Token': token } }),
  save: (token: string, categories: string[]) => request<void>('/api/ui/mail-unsubscribe', {
    method: 'POST', headers: { 'X-Unsubscribe-Token': token }, body: JSON.stringify({ categories }),
  }),
}

export const ipTagApi = {
  categories: () => request<import('./types').UserIpTagCategory[]>('/api/ui/ip-tags/categories'),
  options: () => request<import('./types').UserIpTagOption[]>('/api/ui/ip-tags/options'),
  submit: (data: import('./types').UserIpTagSubmit) =>
    request<import('./types').UserIpTagSubmitResult>('/api/ui/ip-tags/submit', {
      method: 'POST',
      body: JSON.stringify(data),
    }, { notifyOnError: false }),
}

export const getLoginBindings = () => request<import('./types').LoginBinding[]>('/api/ui/login-bindings')
export const beginLoginBinding = (key: string) =>
  request<void>('/api/ui/login-bindings/' + encodeURIComponent(key), { method: 'POST' }, { notifyOnError: false })

export const unlinkLogin = (key: string) =>
  request<void>('/api/ui/login-bindings/' + encodeURIComponent(key), { method: 'DELETE' }, { notifyOnError: false })

export const verifyRegistrationEmail = (email: string) =>
  request<void>('/api/ui/social-registration/verify', { method: 'POST', body: JSON.stringify({ email }) }, { notifyOnError: false })
export const registerIdentity = (email: string, nickname: string, code: string) =>
  request<void>('/api/ui/social-registration/complete', {
    method: 'POST', body: JSON.stringify({ email, nickname, code }),
  }, { notifyOnError: false })

export const directoryLogin = (state: string, username: string, password: string) =>
  request<{ url: string }>('/login/directory', { method: 'POST', body: JSON.stringify({ state, username, password }) })

export const signatureApi = {
  catalog: () => request<import('./types').SignatureCatalogResponse>('/api/ui/signatures/catalog'),
  list: () => request<import('./types').SignatureCardListResponse>('/api/ui/signatures'),
  create: (data: import('./types').SignatureCardRequest) =>
    request<import('./types').SignatureCardView>('/api/ui/signatures', {
      method: 'POST',
      body: JSON.stringify(data),
    }),
  update: (id: string, data: import('./types').SignatureCardRequest) =>
    request<import('./types').SignatureCardView>(`/api/ui/signatures/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(data),
    }),
  resetToken: (id: string) =>
    request<import('./types').SignatureCardView>(
      `/api/ui/signatures/${encodeURIComponent(id)}/reset-token`,
      { method: 'POST' },
    ),
  remove: (id: string) =>
    request<void>(`/api/ui/signatures/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  preview: (data: import('./types').SignaturePreviewRequest) =>
    request<import('./types').SignaturePreviewResponse>('/api/ui/signatures/preview', {
      method: 'POST',
      body: JSON.stringify(data),
    }, { notifyOnError: false }),
  embed: (id: string) =>
    request<import('./types').SignatureEmbedCodesView>(
      `/api/ui/signatures/${encodeURIComponent(id)}/embed`,
    ),
}
