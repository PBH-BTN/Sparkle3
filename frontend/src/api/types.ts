export interface ApplicationBypassIp {
  ip: string
  peerGeoip: BanHistoryRecord['peerGeoip']
}

export interface DailyIpFlags {
  day: string
  counts: Record<string, number>
}

export interface DailyBanTrends {
  day: string
  counts: Record<string, number>
}

export interface UserApiToken {
  id: string
  name: string
  prefix: string
  createdAt: string
  expiresAt: string | null
}

export interface CreatedUserApiToken extends UserApiToken {
  token: string
}

export interface DailyTraffic {
  day: string
  metrics: Record<string, string>
}

export type AvatarVisibility = 'ORIGINAL' | 'BLURRED' | 'HIDDEN'
export type UsernameVisibility = 'FULL' | 'BLURRED'
export type PointsVisibility = 'SHOW' | 'HIDDEN'
export type LifetimeTrafficVisibility = 'SHOW' | 'HIDDEN'

export interface PrivacySettings {
  avatarVisibility: AvatarVisibility
  usernameVisibility: UsernameVisibility
  pointsVisibility: PointsVisibility
  lifetimeTrafficVisibility: LifetimeTrafficVisibility
}

export type UserRole = 'user' | 'supporter' | 'moderator' | 'admin'

export type DataExportCategory = 'BANS' | 'CLIENTS' | 'SWARM' | 'TRAFFIC' | 'SUBMISSIONS'

export interface DataExportOptions {
  slotsAvailable: number
  prompt: string
}

export interface SessionUser {
  id: string
  nickname: string
  email: string
  avatarUrl: string
  registerAt: string | null
  bannedAt: string | null
  bannedReason: string | null
  unbanAt: string | null
  role: UserRole
  roles: UserRole[]
  admin: boolean
  moderator: boolean
  privacy: PrivacySettings
  nicknameModerationStatus?: ModerationStatus | null
  avatarModerationStatus?: ModerationStatus | null
  nicknameModerationReason?: string | null
  avatarModerationReason?: string | null
}

export type ModerationStatus =
  | 'PENDING'
  | 'APPROVED'
  | 'REJECTED'
  | 'FAILED'

export interface TrafficSummary {
  sentTrafficSelfReport: number
  receivedTrafficSelfReport: number
  sentTrafficOtherAck: number
  receivedTrafficOtherAck: number
  lastUpdateAt: string | null
  windowDays: number
}

export type NavigationIcon =
  | 'palette'
  | 'home'
  | 'apps'
  | 'ban'
  | 'search'
  | 'swarm'
  | 'rules'
  | 'ranking'
  | 'link'
  | 'file'
  | 'dashboard'

export interface NavigationItem {
  id: string
  labelZh: string
  labelEn: string
  href: string
  icon: NavigationIcon
  openInNewTab: boolean
}

export interface ImpersonationView {
  active: boolean
  originalUserId: string
  originalNickname: string | null
}

export interface ImpersonationActionResponse {
  active: boolean
  targetUserId: string | null
}

export interface SessionResponse {
  authenticated: boolean
  user: SessionUser | null
  traffic: TrafficSummary | null
  navigation: NavigationItem[]
  impersonation?: ImpersonationView | null
}

export type AnnouncementPlacement = 'GLOBAL_TOP' | 'HOME_HERO'

export interface Announcement {
  id: number
  level: 'GREEN' | 'YELLOW' | 'BLUE' | 'RED'
  placement: AnnouncementPlacement
  titleZh: string
  titleEn: string
  contentZh: string
  contentEn: string
  dismissible: boolean
  startsAt: string | null
  endsAt: string | null
  updatedAt: string
}

export interface HomeStatWindows {
  allTime: number
  last30Days: number
  last14Days: number
  last7Days: number
  last24Hours: number
}

export interface HomeStats {
  enabledModules: Record<string, boolean>
  banHistory: HomeStatWindows
  userApps: HomeStatWindows
  swarmTracker: HomeStatWindows
}

export interface ChartDatum {
  name: string
  value: number
}

export interface ChartSeries {
  name: string
  values: number[]
}

export interface DistributionChart {
  data: ChartDatum[]
}

export interface StackedAreaChart {
  categories: string[]
  series: ChartSeries[]
}

export type StatisticsSource = 'ban' | 'all'

export interface HomeNetworkStatisticsResponse {
  days: number
  source: StatisticsSource
  peerIds: DistributionChart
  clientNames: DistributionChart
  clientNameTrend: StackedAreaChart
  geoCities: StackedAreaChart
  ipVersions: StackedAreaChart
  generatedAt: string
}

export interface HomeCompanionStatisticsResponse {
  companionVersions: DistributionChart
  companionIpVersions: DistributionChart
  companionGeoIp: DistributionChart
  generatedAt: string
}

export type RulePreviewType =
  | 'ip_denylist'
  | 'ip_allowlist'
  | 'ip_permissivelist'
  | 'peer_id'
  | 'client_name'
  | 'port'
  | 'script'

export interface RulePreviewEntry {
  source: string
  category: string | null
  content: string
}

export interface RulePreviewSection {
  type: RulePreviewType
  entries: RulePreviewEntry[]
}

export interface RulePreviewResponse {
  sections: RulePreviewSection[]
  generatedAt: string
}

export interface UserRelation {
  platformUserId: string
  platform: string
  platformUserEmail: string
  platformUserLogin: string
}

export interface LifetimeTraffic {
  sentTrafficSelfReport: string
  receivedTrafficSelfReport: string
  sentTrafficOtherAck: string
  receivedTrafficOtherAck: string
  trackedSince: string
  historyPartial: boolean
  updatedAt: string
}

export interface UserProfileResponse {
  user: SessionUser
  relation: UserRelation | null
  scoreBytesDisplay: string
  scoreBytesRaw: string
  lifetimeTraffic: LifetimeTraffic | null
}

export interface PointCategoryPoints {
  category: string
  pointsRaw: string
  dailyCapRaw: string | null
  enabled: boolean
}

export interface FixedPointsSummary {
  pointsTodayRaw: string
  cappedPointsTodayRaw: string
  dailyCapRaw: string
  averagePerHourRaw: number
  categories: PointCategoryPoints[]
}

export interface DynamicPointsSummary {
  pointsTodayRaw: string
  averagePerHourRaw: number
  seedUploadPointsTodayRaw: string
  downloadPointsTodayRaw: string
  hotPeerPointsTodayRaw: string
  seedUploadEnabled: boolean
  downloadEnabled: boolean
  hotPeerEnabled: boolean
}

export interface PointFeatureFlags {
  dynamicPoints: boolean
  swarmPeerInsights: boolean
  banPeerInsights: boolean
}

export interface PointsOverview {
  balanceRaw: string
  fixed: FixedPointsSummary
  dynamic: DynamicPointsSummary | null
  features: PointFeatureFlags
  generatedAt: string
}

export interface PointsBreakdownEntry {
  category: string
  // ONE_TIME is retained for ledgers created before its removal.
  component: 'FIXED' | 'ONE_TIME' | 'DYNAMIC'
  requestedPoints: number
  awardedPoints: number
  itemCount: number
  rawValue: number
}

export interface PointsLogDetails {
  breakdown?: PointsBreakdownEntry[]
  requestedTotal?: number
  reason?: string
  operatorId?: number
  deltaPoints?: number
  balanceBefore?: number
  balanceAfter?: number
}

export interface PointsLogEntry {
  id: number
  occurredAt: string
  eventType: string
  pointsRaw: string
  fixedPointsRaw: string
  dynamicPointsRaw: string
  manualPointsRaw: string
  details: PointsLogDetails
}

export interface PointsLogPage {
  records: PointsLogEntry[]
  current: number
  size: number
  total: number
  pages: number
}

export interface PeerVersionCount {
  name: string
  peers: number
}

export interface PeerTorrentSeries {
  torrentId: string
  values: number[]
}

export interface SwarmPeerInsightsResponse {
  enabled: boolean
  days: number
  ipVersions: PeerVersionCount[]
  categories: string[]
  series: PeerTorrentSeries[]
  generatedAt: string
}

export interface BanPeerInsightsResponse {
  enabled: boolean
  days: number
  ipVersions: PeerVersionCount[]
  generatedAt: string
}

export interface PublicUserProfileResponse {
  id: string
  nickname: string | null
  avatarUrl: string | null
  privacy: PrivacySettings
  scoreBytesDisplay: string | null
  scoreBytesRaw: string | null
  anonymous: boolean
  banned: boolean
  self: boolean
  canSendMessage: boolean
  canSendEmail: boolean
  lifetimeTraffic: LifetimeTraffic | null
}

export interface ContactEmailRequest {
  subject: string
  content: string
}

export interface ContactEmailResult {
  sent: boolean
  remainingToday: number
}

export interface PrivacyResponse {
  current: PrivacySettings
}

export type NotificationCategory =
  | 'DATA_EXPORT'
  | 'LEGAL_COMPLIANCE'
  | 'ACCOUNT_SECURITY'
  | 'CLIENT_SECURITY'
  | 'MAJOR_ANNOUNCEMENT'
  | 'DAILY_ANNOUNCEMENT'
  | 'CHANGELOG'
  | 'DIRECT_MESSAGE'
  | 'SOCIAL_ALERT'
  | 'GENERAL_NOTICE'

export interface NotificationPreference {
  category: NotificationCategory
  inboxEnabled: boolean
  emailEnabled: boolean
  locked: boolean
}

export interface NotificationPreferencesResponse {
  preferences: NotificationPreference[]
}

export interface InboxMessage {
  outgoing: boolean
  peerUserId: string | null
  peerDisplayName: string
  id: number
  senderDisplayName: string
  senderKind: 'USER' | 'SYSTEM' | string
  category: NotificationCategory
  subject: string
  content: string
  createdAt: string
  readAt: string | null
  read: boolean
  broadcast: boolean
  emailRequested: boolean
  emailForced: boolean
  emailStatus: 'NONE' | 'PENDING' | 'SENT' | 'FAILED' | 'SKIPPED' | string
}

export interface InboxPage extends PageResponse<InboxMessage> {}

export interface SendMessageResult {
  sent: boolean
  remainingToday: number
}

export interface UnreadMessageCount {
  count: number
}

export type CommunityGroupType = 'GITHUB' | 'LINK'

export interface CommunityGroupTeam {
  slug: string
  name: string
}

export interface CommunityGroup {
  id: number
  slug: string
  type: CommunityGroupType
  titleZh: string
  titleEn: string
  descriptionZh: string
  descriptionEn: string
  url: string | null
  githubOrganization: string | null
  teams: CommunityGroupTeam[]
  githubLinked: boolean
  githubLogin: string | null
  githubConfigured: boolean
}

export type GithubMembershipStatus =
  | 'NOT_LINKED'
  | 'NOT_MEMBER'
  | 'PENDING'
  | 'PARTIAL'
  | 'ACTIVE'
  | 'UNAVAILABLE'
  | 'ERROR'

export interface GithubTeamStatus extends CommunityGroupTeam {
  state: 'ACTIVE' | 'PENDING' | 'NONE' | string
}

export interface GithubCommunityStatus {
  groupId: number
  status: GithubMembershipStatus
  organizationState: string
  teams: GithubTeamStatus[]
  message: string | null
  checkedAt: string
}

export interface GithubCommunityJoinResult {
  status: string
  message: string
}

export interface PbhLicense {
  licenseId: string
  sourceType: 'PRODUCT' | 'DONATION' | string
  sourceOrderNo: string | null
  planId: string | null
  consumedAmount: string
  licenseKey: string
  issuedAt: string
  startAt: string
  expireAt: string
  revokedAt: string | null
  revokedReason: string | null
}

export interface PbhLicenseAvailability {
  historicalReviewRequired: boolean
  configured: boolean
  availableProductLicenses: number
  availableDonationLicenses: number
  totalAvailable: number
  donationLicenseAmount: string
  baseCurrency: string
  validYears: number
  licenses: PbhLicense[]
}

export type MemberPlatformCode =
  | 'AFDIAN'
  | 'PATREON'
  | 'KOFI'
  | 'MIANBAODUO'
  | 'LIANDONG'

export interface MemberTransaction {
  transactionId: string
  type: 'PRODUCT' | 'DONATION' | string
  sku: string | null
  productName: string | null
  amount: string
  currency: string
  amountCny: string
  amountBase: string
  baseCurrency: string
  status: string
  remotePresent: boolean
  occurredAt: string | null
}

export interface MemberProviderBinding {
  configured: boolean
  bound: boolean
  provider: MemberPlatformCode
  externalUserId: string | null
  externalUserName: string | null
  externalUserAvatar: string | null
  proof: string | null
  boundAt: string | null
  lastSyncedAt: string | null
  lastError: string | null
  totalCny: string
  totalBase: string
  baseCurrency: string
  donationCount: number
  productCount: number
  bindingCount: number
  transactions: MemberTransaction[]
}

export interface FeatureAvailability {
  afdianConfigured: boolean
  communityGroupsAvailable: boolean
  memberPlatformsConfigured: boolean
}

export interface AccountDeletionStatus {
  state: 'NONE' | 'PENDING' | 'CANCELLED' | 'COMPLETED'
  requestedAt: string | null
  coolingEndsAt: string | null
  completedAt: string | null
  cancellationReason: string | null
}

export interface AccountDeletionReauthenticationResponse {
  redirectUrl: string
}

export interface PendingGithubRegistration {
  githubLogin: string
  nickname: string
  avatarUrl: string
  email: string
}

export interface GithubRegistrationResult {
  registered: boolean
  userId: string
}

export type RuleFilterMode = 'BLACKLIST' | 'WHITELIST'

export interface SelectableRuleset {
  key: string
  type: RulePreviewType
  source: string
  category: string | null
}

export interface UpdateUserApplicationPayload {
  comment: string
  useManagedRules: boolean
  ruleFilterMode: RuleFilterMode
  ruleFilterSets: string[]
}

export interface UserApplication {
  id: number
  appId: string
  comment: string
  createdAt: string | null
  lastSeenAt: string | null
  lastUserAgent: string | null
  bannedAt: string | null
  bannedReason: string | null
  unbanAt: string | null
  btnBypass: boolean | null
  exemptIps: string[]
  heartbeatIps: string[]
  useManagedRules: boolean
  ruleFilterMode: RuleFilterMode
  ruleFilterSets: string[]
}

export interface ApplicationCredentials {
  application: UserApplication
  appId: string
  appSecret: string
}

export interface PageResponse<T, Q = never> {
  appliedFilters?: Partial<Q>
  records: T[]
  current: number
  size: number
  total: number
  pages: number
}

export type GeoIpField = 'countryIso' | 'countryName' | 'cityIso' | 'cityName'
  | 'cnProvince' | 'cnCity' | 'cnDistricts' | 'asNumber' | 'asOrganization'
  | 'asIpAddress' | 'asNetworkAddress' | 'asNetworkPrefixLength' | 'isp' | 'netType'

export type GeoIpFilterField = 'countryIso' | 'cityIso' | 'asNumber' | 'isp' | 'netType'

export type GeoIpFilter = Partial<Record<GeoIpFilterField, string>>

export interface GeoIpCountryOption {
  iso: string
  name: string
}

export interface GeoIpCnDivisionNode {
  code: number
  name: string
  fullName: string
  pinyin: string
  children: GeoIpCnDivisionNode[]
}

export interface GeoIpAsnOption {
  number: number
  organization: string
}

export interface GeoIpWorldCityOption {
  id: number
  name: string
  countryIso: string
}

export interface GeoIpFilterOptions {
  ready: boolean
  countries: GeoIpCountryOption[]
  cnDivisions: GeoIpCnDivisionNode[]
  isps: string[]
  netTypes: string[]
}

export interface IpTag {
  name: string
  color: string
  icon?: string | null
  partial?: boolean
}

export interface UserIpTagCategory {
  id: number
  name: string
  icon?: string | null
  tagCount: number
}

export interface UserIpTagOption {
  id: number
  name: string
  color: string
  categoryId?: number | null
  categoryName?: string | null
  effectiveIcon?: string | null
}

export interface UserIpTagSubmit {
  tagId?: number | null
  newTagName?: string | null
  newTagColor?: string | null
  categoryId?: number | null
  icon?: string | null
  networks: string[]
}

export interface UserIpTagSubmitResult {
  tagId: number
  tagApproved: boolean
  submitted: number
  autoApproved: number
}

export interface TorrentDetails {
  tags?: string[]
  identifier: string
  size: string | null
}

export interface BanHistoryRecord {
  ipTags: IpTag[]
  id: number
  populateTime: string
  userappId: number | null
  userappSuspended?: boolean | null
  torrentId: string | null
  torrentDetails?: TorrentDetails | null
  peerIp: string | null
  peerPort: number | null
  peerId: string | null
  peerClientName: string | null
  peerProgress: number | null
  peerFlags: string | null
  peerGeoip: {
    city?: {
      name?: string
      iso?: number
      cnProvince?: string
      cnCity?: string
      cnDistricts?: string
    }
    country?: {
      name?: string
      iso?: string
    }
    as?: {
      number?: number
      organization?: string
      ipAddress?: string
      network?: {
        ipAddress?: string
        prefixLength?: number
      }
    }
    network?: {
      isp?: string
      netType?: string
    }
  } | null
  reporterProgress: number | null
  toPeerTraffic: string | null
  fromPeerTraffic: string | null
  moduleName: string | null
  rule: string | null
  description: string | null
  structuredData: Record<string, unknown> | null
}

export type PeerTextMatchMode = 'PREFIX' | 'CONTAINS'

interface PeerTextQuery {
  peerId?: string
  peerIdMatchMode?: PeerTextMatchMode
  peerClientName?: string
  peerClientNameMatchMode?: PeerTextMatchMode
}

export type BanRankingFilters = Pick<BanHistoryQuery, 'torrentId' | 'peerIp' | 'peerPort' | 'peerId' |
  'peerIdMatchMode' | 'peerClientName' | 'peerClientNameMatchMode' | 'modules' | 'rule' | 'description' | 'geoIp'>

export interface BanRankingRow extends Pick<BanHistoryRecord, 'peerGeoip'> {
  network: string
  version: 4 | 6
  bans: number
}

export interface BanRankingPage {
  ipTags: Record<string, IpTag[]>
  snapshot: { id: string; start: string; end: string; bans: number; ipv4: number; ipv6: number; ipv4Prefix: number; ipv6Prefix: number }
  cached: boolean
  leaders: BanRankingRow[]
  records: BanRankingRow[]
  current: number
  size: number
  total: number
  pages: number
}

export interface BanHistoryQuery extends PeerTextQuery {
  modules?: string[]
  geoIp?: GeoIpFilter
  skipCount?: boolean
  populateTimeStart?: string
  populateTimeEnd?: string
  torrentId?: string
  peerIp?: string
  peerPort?: number
  moduleName?: string
  rule?: string
  ruleMatchMode?: PeerTextMatchMode
  description?: string
  descriptionMatchMode?: PeerTextMatchMode
  page: number
  size: number
  sortBy: string
  sortOrder: 'asc' | 'desc'
}

export interface FilterOptions {
  moduleNames: string[]
}

export interface ClientDiscoveryRecord {
  hash: number
  peerId: string | null
  peerClientName: string | null
  foundAt: string
  foundUserappsId: number | null
  suspicious: boolean
  clientType: string | null
  clientSemver: string | null
}

export interface ClientDiscoveryQuery extends PeerTextQuery {
  clientType?: string
  clientSemver?: string
  page: number
  size: number
  sortBy: string
  sortOrder: 'asc' | 'desc'
}

export interface ClientDiscoveryOptions {
  clientTypes: string[]
}

export interface SwarmTrackerRecord {
  ipTags: IpTag[]
  id: number
  userappId?: number | null
  userappSuspended?: boolean | null
  torrentId: string
  torrentDetails?: TorrentDetails | null
  peerIp: string | null
  peerGeoip: BanHistoryRecord['peerGeoip']
  peerPort: number | null
  peerId: string | null
  peerClientName: string | null
  peerProgress: number | null
  fromPeerTraffic: string | null
  toPeerTraffic: string | null
  flags: string | null
  firstTimeSeen: string
  lastTimeSeen: string
  userProgress: number | null
}

export interface SwarmTrackerQuery extends PeerTextQuery {
  geoIp?: GeoIpFilter
  infoHash?: string
  torrentId?: string
  peerIp?: string
  peerPort?: number
  peerProgressMin?: number
  peerProgressMax?: number
  fromPeerTraffic?: string
  toPeerTraffic?: string
  flags?: string
  firstTimeSeenAfter?: string
  firstTimeSeenBefore?: string
  lastTimeSeenAfter?: string
  lastTimeSeenBefore?: string
  userProgressMin?: number
  userProgressMax?: number
  page: number
  size: number
  sortBy: string
  sortOrder: 'asc' | 'desc'
}

export interface RankingEntry {
  rank: number
  userId: number
  displayName: string | null
  anonymous: boolean
  avatarUrl: string | null
  avatarAvailable: boolean
  banned: boolean
  sentTrafficSelfReport: number
  receivedTrafficSelfReport: number
  sentTrafficOtherAck: number
  receivedTrafficOtherAck: number
}

export interface TrafficRank {
  rank: number | null
}

export interface RankingResponse {
  self: RankingEntry | null
  entries: RankingEntry[]
}

export interface PointsRankingEntry {
  rank: number
  userId: number
  displayName: string | null
  anonymous: boolean
  avatarUrl: string | null
  avatarAvailable: boolean
  banned: boolean
  scoreBytes: string
}

export interface PointsRankingResponse {
  self: PointsRankingEntry | null
  entries: PointsRankingEntry[]
}

export interface IpQueryRecord {
  id: number
  populate_time: number
  torrent: string | null
  torrent_details?: TorrentDetails | null
  peer_ip: string
  peer_port: number
  peer_id: string
  peer_client_name: string
  peer_progress: number | null
  peer_flags: string
  reporter_progress: number | null
  to_peer_traffic: number
  from_peer_traffic: number
  module_name: string
  rule: string
  description: string
  structured_data: Record<string, unknown> | null
}

export interface IpSwarmRecord {
  id: number
  torrent: string | null
  torrent_details?: TorrentDetails | null
  peer_ip: string
  peer_port: number
  peer_id: string
  peer_client_name: string
  peer_progress: number | null
  from_peer_traffic: number
  to_peer_traffic: number
  from_peer_traffic_offset: number
  to_peer_traffic_offset: number
  flags: string
  first_time_seen: number
  last_time_seen: number
  user_progress: number
}

export interface IpQueryResult {
  color: string
  labels: string[]
  label_details?: {
    type: 'ip_denylist' | 'ip_allowlist' | 'ip_permissivelist' | 'btn_user' | 'btn_bypass' | 'ip_tag'
    color?: string | null
    source: string | null
    name: string | null
  }[]
  bans: {
    duration: number
    total: number
    records: IpQueryRecord[]
  } | null
  swarms: {
    duration: number
    total: number
    records: IpSwarmRecord[]
    concurrent_download_torrents_count: number
    concurrent_seeding_torrents_count: number
  } | null
  traffic: {
    duration: number
    to_peer_traffic: number
    from_peer_traffic: number
    share_ratio: number
  } | null
  torrents: {
    duration: number
    count: number
  } | null
}

export interface IpGeoView {
  country: string | null
  countryIso: string | null
  province: string | null
  city: string | null
  district: string | null
  asn: string | null
  asnOrganization: string | null
  asnNetwork: string | null
  isp: string | null
  networkType: string | null
}

export interface IpCommentAccess {
  visible: boolean
  publishingEnabled: boolean
  moderationEnabled: boolean
  maxLength: number
  hourlyLimit: number
}

export interface IpQueryLookupResponse {
  input: string
  normalizedAddress: string
  canonicalCidr: string
  networkAddress: string
  rangeStart: string
  rangeEnd: string
  ipVersion: number
  prefixLength: number
  totalAddresses: string
  expandedAddress: string
  binaryAddress: string
  decimalAddress: string | null
  reverseDnsName: string
  flags: string[]
  globallyRoutable: boolean
  defaultCommentScope: string
  defaultCommentPrefix: number
  commentScopes: IpCommentScopeOption[]
  geoStart: IpGeoView | null
  geoEnd: IpGeoView | null
  activity: IpQueryResult
  commentAccess: IpCommentAccess
  generatedAt: string
  abuseIpDb?: AbuseIpDbView | null
}

export interface AbuseIpDbView {
  status: 'AVAILABLE' | 'SKIPPED_CIDR' | 'SKIPPED_NON_PUBLIC' | 'RATE_LIMITED' | 'UNAVAILABLE' | string
  ipAddress: string | null
  abuseConfidenceScore: number | null
  totalReports: number | null
  numDistinctUsers: number | null
  lastReportedAt: string | null
  usageType: string | null
  isp: string | null
  domain: string | null
  hostnames: string[]
  countryCode: string | null
  isWhitelisted: boolean | null
  isTor: boolean | null
  maxAgeInDays: number
  cached: boolean
  fetchedAt: string
}

export interface IpCommentScopeOption {
  prefix: number
  scope: string
  selected: boolean
}

export interface IpCommentRevision {
  revision: number
  content: string
  moderationStatus: ModerationStatus
  moderationReason: string | null
  editorIp: string | null
  editorUserAgent: string | null
  createdAt: string
}

export interface IpComment {
  id: number
  parentId: number | null
  network: string
  authorId: string | null
  authorNickname: string | null
  authorAvatarUrl: string | null
  authorAnonymous: boolean
  authorModerationHidden: boolean
  content: string
  revision: number
  edited: boolean
  moderationStatus: ModerationStatus
  moderationReason: string | null
  authorIp: string | null
  authorUserAgent: string | null
  createdAt: string
  updatedAt: string
  self: boolean
  canEdit: boolean
  canDelete: boolean
  history: IpCommentRevision[]
}

export interface IpCommentPage {
  records: IpComment[]
  replyQuotes?: Record<number, IpCommentQuote>
  current: number
  size: number
  total: number
  pages: number
  scope: string
  access: IpCommentAccess
}

export interface IpCommentQuote {
  authorNickname: string | null
  authorModerationHidden: boolean
  excerpt: string
  createdAt: string
}

export type SubmissionType = 'bans' | 'clients' | 'swarm'

export interface SubmissionRecord {
  insertTime: string | null
  populateTime: string | null
  peerIp: string | null
  peerPort: number | null
  peerProgress: number | null
  reporterProgress: number | null
  flags: string | null
  peerGeoip: BanHistoryRecord['peerGeoip']
  rule: string | null
  description: string | null
  structuredData: Record<string, unknown> | null
  firstTimeSeen: string | null
  lastTimeSeen: string | null
  userProgress: number | null
  id: string
  application: string | null
  submittedAt: string
  peerId: string | null
  clientName: string | null
  moduleName: string | null
  clientType: string | null
  clientVersion: string | null
  torrentId: string | null
  torrentDetails?: TorrentDetails | null
  uploaded: string | null
  downloaded: string | null
}

export interface MailUnsubscribeOption {
  category: string
  emailEnabled: boolean
}

export interface LoginBinding {
  brand?: string | null
  key: string
  name: string
  enabled: boolean
  bound: boolean
}

export interface BtExtensionTrend {
  visible: boolean
  end: number
  points: { bucket: number; name: string; total: number }[]
}

export type SignatureGlobalMode = 'NORMAL' | 'FIXED_IMAGE' | 'FIXED_CARD' | 'TRANSPARENT_PIXEL'
export type SignatureVariableType = 'TEXT' | 'NUMBER' | 'BYTES' | 'DURATION' | 'IMAGE'
export type SignatureVariableCategory = 'USER' | 'CAREER' | 'VISITOR' | 'SIGNATURE_STATS'
export type SignaturePrivacyRequirement =
  | 'NONE'
  | 'NICKNAME_PUBLIC'
  | 'AVATAR_PUBLIC'
  | 'POINTS_PUBLIC'
  | 'CAREER_PUBLIC'

export interface SignatureSlotLayout {
  x: number
  y: number
  width: number
  height: number
}

export interface SignatureSlotSchema {
  slotKey: string
  label: string
  description: string
  allowedTypes: SignatureVariableType[]
  required: boolean
  defaultVariable: string
  layout: SignatureSlotLayout
}

export interface SignatureVariableDefinition {
  key: string
  category: SignatureVariableCategory
  type: SignatureVariableType
  privacyRequirement: SignaturePrivacyRequirement
  visitorDependent: boolean
  allowCdnCache: boolean
  allowBrowserCache: boolean
  sampleValue: string
}

export interface SignatureTemplateSummary {
  id: string
  code: string
  name: string
  description: string
  width: number
  height: number
  scaleFactor: number
  outputFormat: string
  slots: SignatureSlotSchema[]
}

export interface SignaturePrivacyWarning {
  slotKey: string
  variableKey: string
  requirement: SignaturePrivacyRequirement
  reasonCode: string
}

export interface SignaturePrivacyState {
  avatarVisibility: string
  usernameVisibility: string
  pointsVisibility: string
  lifetimeTrafficVisibility: string
  nicknameApproved: boolean
  avatarApproved: boolean
}

export interface SignatureCatalogResponse {
  globalMode: SignatureGlobalMode
  maxCardsPerUser: number
  cacheTtlSeconds: number
  templates: SignatureTemplateSummary[]
  variables: SignatureVariableDefinition[]
  privacy: SignaturePrivacyState
}

export interface SignatureCardView {
  id: string
  publicToken: string
  templateId: string
  templateCode: string
  templateName: string
  title: string
  slotBindings: Record<string, string>
  enabled: boolean
  viewCount: string
  clickCount: string
  usesVisitorVariables: boolean
  privacyWarnings: SignaturePrivacyWarning[]
  createdAt: string
  updatedAt: string
}

export interface SignatureCardListResponse {
  cards: SignatureCardView[]
  totalViews: string
  totalClicks: string
  maxCardsPerUser: number
}

export interface SignatureCardRequest {
  templateId: string
  title: string
  slotBindings: Record<string, string>
  enabled?: boolean
}

export interface SignaturePreviewRequest {
  cardId?: string
  templateId: string
  slotBindings: Record<string, string>
}

export interface SignaturePreviewResponse {
  dataUri: string
  privacyWarnings: SignaturePrivacyWarning[]
}

export interface SignatureEmbedCodesView {
  imageUrl: string
  clickUrl: string
  bbcode: string
  html: string
  markdown: string
  img: string
}
