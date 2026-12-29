import type {
  AvatarVisibility,
  NavigationIcon,
  PointsVisibility,
  UserRole,
  UsernameVisibility,
} from './types'

export interface AdminPendingBadgesResponse {
  badges: Record<string, number>
  pages: Record<string, number>
}

export interface RuleWindow {
  startsAt: string | null
  endsAt: string | null
}

export interface BanRuleCoverage {
  choices: (RuleWindow & { id: string; category: string })[]
  matches: Record<string, { source: string; category?: string | null }[]>
}

export interface OperationAuditQuery {
  from?: string
  to?: string
  actorId?: string
  role?: string
  module?: string
  operation?: string
  outcome?: string
  targetType?: string
  targetId?: string
  requestId?: string
  anonymized?: string
  page?: number
  size?: number
}

export interface OperationAuditEntry {
  id: string
  occurredAt: string
  requestId: string
  role: string
  module: string
  operation: string
  action: string
  outcome: 'SUCCEEDED' | 'SUBMITTED' | 'REJECTED' | 'FAILED' | 'SKIPPED'
  targetType: string
  actorId: string | null
  targetId: string | null
  actorAnonymized: boolean
  targetAnonymized: boolean
}

export interface DataExportSettings {
  maxRows: number
  maxFileMiB: number
  retentionHours: number
  downloadMbps: number
  dailySlots: number
  poolMiB: number
  promptZh: string
  promptEn: string
}

export interface AdminPage<T> {
  records: T[]
  current: number
  size: number
  total: number
  pages: number
}

export interface HeartbeatApplicationMatch {
  appId: string
  appComment: string
  ownerId: string
  ownerNickname: string
  matchedIpCount: number
  lastSeenAt: string
}

export interface HeartbeatIpMatch {
  ip: string
  appId: string
  appComment: string
  ownerId: string
  ownerNickname: string
  firstSeenAt: string
  lastSeenAt: string
}

export interface BanSubmissionAppRank {
  appId: string
  replayBatches: number
  replays: number
}

export interface BanSubmissionEvent {
  id: string
  appId: string
  peerNetwork: string
  peerPort: number
  moduleName: string
  ruleName: string | null
  firstSeen: string
  lastSeen: string
  peakWindows: number
  replays: number
  suppressed: number
  status: 'replayed' | 'observing' | 'blocking' | 'quiet'
}

export interface SystemSample {
  timestamp: number
  cpuUsage: number
  memoryUsage: number
  memoryUsed: number
  memoryTotal: number
  diskUsage: number
  diskUsed: number
  diskTotal: number
}

export interface JvmInfo {
  availableProcessors: number
  systemLoadAverage: number
  uptimeMillis: number
  heapUsed: number
  heapMax: number
  threadCount: number
  javaVersion: string
}

export interface ModuleMetric {
  key: string
  value: number
}

export interface AdminDashboard {
  current: SystemSample
  history: SystemSample[]
  modules: ModuleMetric[]
  jvm: JvmInfo
  generatedAt: string
}

export type TaskGroup = 'ANALYSIS' | 'STATISTICS' | 'MAINTENANCE' | 'SYNC' | 'STARTUP'
export type TaskKind = 'SCHEDULED' | 'ASYNC'
export type TaskScheduleType =
  | 'CRON'
  | 'FIXED_RATE'
  | 'FIXED_DELAY'
  | 'INTERVAL'
  | 'EVENT'
  | 'STARTUP'
export type TaskRunResult = 'SUCCESS' | 'FAILED' | 'SKIPPED'

export interface BackgroundTaskRun {
  trigger: string
  result: TaskRunResult
  startedAt: string
  finishedAt: string
  durationMs: number
  message: string | null
}

export interface BackgroundTaskStatus {
  id: string
  group: TaskGroup
  kind: TaskKind
  scheduleType: TaskScheduleType
  moduleId: string | null
  moduleEnabled: boolean | null
  manualExecutable: boolean
  nameKey: string
  descriptionKey: string
  schedule: string
  enabled: boolean
  runningCount: number
  nextRunAt: string | null
  lastStartedAt: string | null
  lastFinishedAt: string | null
  currentDurationMs: number
  lastDurationMs: number
  lastTrigger: string | null
  lastResult: TaskRunResult | null
  lastMessage: string | null
  lastError: string | null
  scheduleError: string | null
  recentRuns: BackgroundTaskRun[]
}

export interface BackgroundTaskStatusResponse {
  tasks: BackgroundTaskStatus[]
  generatedAt: string
}

export interface TaskTriggerResponse {
  taskId: string
  started: boolean
}

export interface HomepageStatisticsModuleConfig {
  module: string
  enabled: boolean
  refreshIntervalMinutes: number
}

export interface HomepageStatisticsModuleStatus extends HomepageStatisticsModuleConfig {
  running: boolean
  lastStartedAt: string | null
  lastFinishedAt: string | null
  nextRefreshAt: string | null
  lastDurationMs: number
  trigger: 'SCHEDULED' | 'MANUAL' | null
  triggeredBy: number | null
  lastError: string | null
}

export interface HomepageStatisticsAdminResponse {
  modules: HomepageStatisticsModuleStatus[]
  generatedAt: string
}

export interface HomepageStatisticsConfigUpdate {
  modules: HomepageStatisticsModuleConfig[]
}

export interface ModerationUser {
  id: string
  nickname: string | null
  registerAt: string
  bannedAt: string | null
  bannedReason: string | null
  unbanAt: string | null
}

export interface AdminUser extends ModerationUser {
  email: string
  nickname: string
  avatarUrl: string
  roles: UserRole[]
  avatarVisibility: AvatarVisibility
  usernameVisibility: UsernameVisibility
  pointsVisibility: PointsVisibility
  lastLoginAt: string
  githubLogin: string | null
  scoreBytes: string
}

export interface AdminUserQuery {
  page: number
  size: number
  keyword?: string
  role?: string
  status?: string
}

export interface AdminUserInput {
  email: string
  nickname: string
  avatarUrl: string
  roles: UserRole[]
  previousRoles?: UserRole[]
  avatarVisibility: AvatarVisibility
  usernameVisibility: UsernameVisibility
  pointsVisibility: PointsVisibility
}

export interface AdminApplication {
  id: number
  appId: string
  comment: string
  ownerId: number
  ownerNickname: string | null
  ownerEmail: string | null
  createdAt: string
  lastSeenAt: string | null
  bannedAt: string | null
  bannedReason: string | null
  unbanAt: string | null
  btnBypass: boolean | null
  installationId: string | null
  lastUserAgent: string | null
  banCount: string | null
}

export interface AdminApplicationQuery {
  page: number
  size: number
  keyword?: string
  ownerId?: number
  status?: string
  banDays?: 1 | 3 | 7
}

export interface AdminApplicationInput {
  ownerId: number
  comment: string
  btnBypass?: boolean | null
}

export interface AdminApplicationCredentials {
  application: AdminApplication
  appId: string
  appSecret: string
}

export interface ManualRule extends RuleWindow {
  tagName?: string | null
  id: number
  type: RuleType
  category: string
  content: string
}

export type RuleType =
  | 'ip_denylist'
  | 'ip_tag'
  | 'ip_tag_allowlist'
  | 'ip_tag_permissivelist'
  | 'ip_permissivelist'
  | 'peer_id'
  | 'client_name'
  | 'port'
  | 'script'

export interface RuleSummary {
  type: RuleType
  count: number
}

export interface AdminRuleQuery {
  page: number
  size: number
  keyword?: string
  type?: string
}

export interface RuleInput extends RuleWindow {
  type: RuleType
  category: string
  content: string
}

export interface GeoIpCityBlacklistEntry {
  id: number
  countryCode: string
  province: string
  city: string
  enabled: boolean
  ipv4CidrCount: number
  ipv6CidrCount: number
  lastGeneratedAt: string | null
  createdAt: string
  updatedAt: string
  createdBy: number | null
  updatedBy: number | null
}

export interface GeoIpCityBlacklistInput {
  countryCode: string
  province: string
  city: string
  enabled: boolean
}

export interface GeoIpCityBlacklistGenerationStatus {
  running: boolean
  lastStartedAt: string | null
  lastFinishedAt: string | null
  lastDurationMs: number
  enabledEntries: number
  ipv4CidrCount: number
  ipv6CidrCount: number
  trigger: 'MANUAL' | 'SCHEDULED' | null
  triggeredBy: number | null
  lastError: string | null
}

export interface GeoIpPermissiveEntry {
  id: number
  countryCode: string
  province: string
  city: string
  enabled: boolean
  ipv4Count: number
  ipv6Count: number
  lastGeneratedAt: string | null
  createdAt: string
  updatedAt: string
  createdBy: number | null
  updatedBy: number | null
}

export interface GeoIpPermissiveInput {
  countryCode: string
  province: string
  city: string
  enabled: boolean
}

export interface GeoIpPermissiveToggleInput {
  moduleEnabled?: boolean
  deliveryEnabled?: boolean
}

export interface GeoIpPermissiveStatus {
  running: boolean
  lastStartedAt: string | null
  lastFinishedAt: string | null
  lastDurationMs: number
  enabledEntries: number
  ipv4Count: number
  ipv6Count: number
  trigger: 'MANUAL' | 'SCHEDULED' | null
  triggeredBy: number | null
  lastError: string | null
  moduleEnabled: boolean
  deliveryEnabled: boolean
}

export interface RuntimeConfig {
  protocolMinVersion: number
  protocolMaxVersion: number
  queryIpPowCaptcha: boolean
  clientDiscoveryEnabled: boolean
  swarmStatisticsEnabled: boolean
  swarmStatisticsWindowDays: number
  homepageNetworkTrafficEnabled: boolean
  homepageReportedStaffOnly: boolean
  homepageConfirmedStaffOnly: boolean
  homepageActivityStaffOnly: boolean
  homepageAverageLossStaffOnly: boolean
  homepageTotalLossStaffOnly: boolean
  userContactEmailSubjectTemplate: string
  userContactEmailBodyTemplate: string
}

export type MailSecurity = 'NONE' | 'STARTTLS' | 'SSL'

export interface MailSenderSettings {
  address: string
  name: string
}

export interface SmtpMailSettings {
  enabled: boolean
  host: string
  port: number
  username: string
  security: MailSecurity
  auth: boolean
  connectionTimeoutSeconds: number
  readTimeoutSeconds: number
  writeTimeoutSeconds: number
  fromAddress: string
  fromName: string
}

export interface Pop3MailSettings {
  enabled: boolean
  host: string
  port: number
  username: string
  security: MailSecurity
  replyAddress: string
  pollIntervalSeconds: number
  connectionTimeoutSeconds: number
  maxMessagesPerPoll: number
}

export interface MailIngestionStatus {
  running: boolean
  lastScanAt: string | null
  lastSuccessAt: string | null
  nextScanAt: string | null
  lastImported: number
  lastSkipped: number
  lastFailed: number
  totalImported: number
  lastError: string | null
}

export interface MailSettings {
  smtp: SmtpMailSettings
  pop3: Pop3MailSettings
  systemSender: MailSenderSettings
  userSender: MailSenderSettings
  smtpPasswordConfigured: boolean
  pop3PasswordConfigured: boolean
  ingestion: MailIngestionStatus
}

export interface MailAuditSettings {
  enabled: boolean
  bccAddress: string
}

export interface MailAuditEntry {
  id: string
  sentAt: string
  fromAddress: string
  recipientAddress: string
  subject: string
  blindCopied: boolean
}

export interface MailSettingsUpdate {
  smtpEnabled: boolean
  smtpHost: string
  smtpPort: number
  smtpUsername: string
  smtpPassword: string | null
  clearSmtpPassword: boolean
  smtpSecurity: MailSecurity
  smtpAuth: boolean
  smtpConnectionTimeoutSeconds: number
  smtpReadTimeoutSeconds: number
  smtpWriteTimeoutSeconds: number
  smtpFromAddress: string
  smtpFromName: string
  pop3Enabled: boolean
  pop3Host: string
  pop3Port: number
  pop3Username: string
  pop3Password: string | null
  clearPop3Password: boolean
  pop3Security: MailSecurity
  pop3ReplyAddress: string
  pop3PollIntervalSeconds: number
  pop3ConnectionTimeoutSeconds: number
  pop3MaxMessagesPerPoll: number
  systemSender?: MailSenderSettings
  userSender?: MailSenderSettings
}

export interface MailTestResult {
  success: boolean
  message: string
}

export interface UserContactEmailAudit {
  id: number
  senderId: string
  senderNickname: string | null
  senderEmail: string | null
  recipientId: string
  recipientNickname: string | null
  recipientEmail: string | null
  subject: string
  senderIp: string | null
  senderUserAgent: string | null
  sentAt: string
}

export type AnnouncementLevel = 'GREEN' | 'YELLOW' | 'BLUE' | 'RED'
export type AnnouncementPlacement = 'GLOBAL_TOP' | 'HOME_HERO'

export interface Announcement {
  id: number
  level: AnnouncementLevel
  placement: AnnouncementPlacement
  titleZh: string
  titleEn: string
  contentZh: string
  contentEn: string
  enabled: boolean
  dismissible: boolean
  sortOrder: number
  startsAt: string | null
  endsAt: string | null
  createdAt: string
  updatedAt: string
  updatedBy: number | null
}

export interface AnnouncementInput {
  sendInbox: boolean
  level: AnnouncementLevel
  placement: AnnouncementPlacement
  titleZh: string
  titleEn: string
  contentZh: string
  contentEn: string
  enabled: boolean
  dismissible: boolean
  sortOrder: number
  startsAt: string | null
  endsAt: string | null
}

export interface AdminNavigationItem {
  id: string
  builtIn: boolean
  labelZh: string
  labelEn: string
  href: string
  icon: NavigationIcon
  sortOrder: number
  enabled: boolean
  openInNewTab: boolean
  createdAt: string
  updatedAt: string
  updatedBy: number | null
}

export interface NavigationItemInput {
  labelZh: string
  labelEn: string
  href: string
  icon: NavigationIcon
  sortOrder: number
  enabled: boolean
  openInNewTab: boolean
}

export interface AnalyseModuleField {
  field: string
  key: string
  type:
    | 'boolean'
    | 'integer'
    | 'long'
    | 'decimal'
    | 'duration-hours'
    | 'bytes-gib'
    | 'bytes-gb'
    | 'cron'
    | 'text'
    | 'uid-list'
  value: string
  restartRequired: boolean
}

export interface AnalyseModule {
  id: string
  enabled: boolean
  fields: AnalyseModuleField[]
}

export interface AnalyseModuleUpdate {
  values: Record<string, string>
}

export interface AnalyseModuleRunResult {
  module: string
  started: boolean
}

export interface StoragePolicy {
  enabled: boolean
  after: string | null
  afterDays: number | null
  scheduleHours: number | null
  nextStart: string | null
}

export interface TableStorage {
  policyEditable: boolean
  schemaName: string
  tableName: string
  qualifiedName: string
  hypertable: boolean
  compressionEnabled: boolean
  compressionMode: 'NONE' | 'COMPRESSION' | 'COLUMNSTORE'
  timeColumn: string | null
  timeType: string | null
  estimatedRows: number
  chunks: number
  compressedChunks: number
  heapBytes: number
  indexBytes: number
  toastBytes: number
  totalBytes: number
  uncompressedBytes: number
  compressedBytes: number
  segmentBy: string | null
  orderBy: string | null
  compressionPolicy: StoragePolicy
  retentionPolicy: StoragePolicy
}

export interface StorageOverview {
  timescaleVersion: string | null
  tableCount: number
  hypertableCount: number
  totalBytes: number
  uncompressedBytes: number
  compressedBytes: number
  tables: TableStorage[]
}

export interface CompressionPolicyInput {
  enabled: boolean
  compressAfterDays: number
  scheduleHours: number
  segmentBy: string
  orderBy: string
}

export interface RetentionPolicyInput {
  enabled: boolean
  dropAfterDays: number
  scheduleHours: number
}

export interface BanHistoryDeletePreview {
  cutoff: string
  hypertable: boolean
  chunks: number
  compressedChunks: number
  estimatedRows: number | null
  oldestRangeStart: string | null
  newestRangeEnd: string | null
}

export interface BanHistoryDeleteResult {
  cutoff: string
  affectedChunks: number
  deletedRows: number | null
  message: string
}

export type VersionAlertSeverity = 'INFO' | 'WARNING' | 'SECURITY'

export interface VersionAlertRule {
  id: string
  name: string
  enabled: boolean
  product: string
  versionRequirement: string
  severity: VersionAlertSeverity
  subject: string
  body: string
  oncePerUser: boolean
  createdAt: string
  updatedAt: string
  updatedBy: number | null
}

export interface VersionAlertRuleInput {
  name: string
  enabled: boolean
  product: string
  versionRequirement: string
  severity: VersionAlertSeverity
  subject: string
  body: string
  oncePerUser: boolean
}

export interface VersionAlertMatch {
  matched: boolean
  product: string
  version: string | null
  versionRequirement: string
  userAgent: string
}

export interface VersionAlertDelivery {
  id: string
  ruleId: string
  ruleName: string
  userId: number | null
  email: string
  nickname: string | null
  product: string
  version: string
  userAgent: string
  status: 'SENT' | 'FAILED'
  error: string | null
  trigger: 'AUTOMATIC' | 'TEST'
  sentAt: string
}

export interface DatabaseConfigEntry {
  key: string
  group: string
  value: string | null
  valueType: 'string' | 'boolean' | 'number'
  sensitive: boolean
  hotReload: boolean
  environmentOverride: boolean
  source: 'yaml' | 'database' | 'redis-migration' | string
  updatedAt: string
  updatedBy: number | null
}

export interface DatabaseConfigSummary {
  total: number
  yamlEntries: number
  databaseEntries: number
  sensitiveEntries: number
  hotReloadEntries: number
  groups: string[]
  lastUpdatedAt: string | null
}

export interface ConfigMigrationResult {
  scanned: number
  inserted: number
  updated: number
  skipped: number
  completedAt: string
}

export interface BtnConfigField {
  key: string
  section: string
  field: string
  valueType:
    | 'boolean'
    | 'integer'
    | 'decimal'
    | 'endpoint'
    | 'url'
    | 'algorithm'
    | 'text'
    | 'list'
    | 'time_zone'
    | 'email'
    | 'secret'
    | 'cron'
  value: string | null
  defaultValue: string
  min: number | null
  max: number | null
  sensitive: boolean
  valueConfigured: boolean
  hotReload: boolean
  environmentOverride: boolean
  source: string
  updatedAt: string | null
}

export interface BtnConfigView {
  fields: BtnConfigField[]
  updatedAt: string | null
}

export interface GithubSyncSource {
  id: string
  kind: 'DENY' | 'ALLOW' | 'PERMISSIVE' | 'IP_TAG'
  defaultFileName: string
  available: boolean
  label?: string | null
}

export interface GithubSyncTarget {
  id: number
  name: string
  repositoryOwner: string
  repositoryName: string
  branchName: string
  filePath: string
  enabled: boolean
  sourceIds: string[]
  createdAt: string
  updatedAt: string
  lastAttemptAt: string | null
  lastSuccessAt: string | null
  lastError: string | null
  lastCommitSha: string | null
}

export interface GithubSyncTargetInput {
  name: string
  repositoryOwner: string
  repositoryName: string
  branchName: string
  filePath: string
  enabled: boolean
  sourceIds: string[]
}

export interface GithubSyncSettings {
  schedule: string
  tokenConfigured: boolean
  sources: GithubSyncSource[]
  targets: GithubSyncTarget[]
}

export interface GithubSyncUpdateSettings {
  schedule: string
  personalAccessToken?: string
  clearToken?: boolean
}

export interface FlarumIntegrationSettings {
  tokenConfigured: boolean
  updatedAt: string | null
  updatedBy: number | null
}

export interface FlarumIntegrationUpdateSettings {
  token?: string
  clearToken?: boolean
}

export interface GithubSyncTargetRunResult {
  targetId: number
  targetName: string
  success: boolean
  message: string
  commitSha: string | null
}

export interface GithubSyncRunResult {
  total: number
  succeeded: number
  failed: number
  results: GithubSyncTargetRunResult[]
}

export interface StaffMessageInput {
  subject: string
  content: string
  category: import('./types').NotificationCategory
  recipientId: number | null
  systemIdentity: boolean
  forceEmail: boolean
}

export interface StaffMessageResult {
  recipients: number
  dispatchId: string
  remainingToday: number
}

export type CommunityGroupType = 'GITHUB' | 'LINK'

export interface CommunityGithubTeamInput {
  slug: string
  name: string
}

export interface CommunityGroupInput {
  slug: string
  type: CommunityGroupType
  titleZh: string
  titleEn: string
  descriptionZh: string
  descriptionEn: string
  url: string
  githubOrganization: string
  enabled: boolean
  sortOrder: number
  teams: CommunityGithubTeamInput[]
}

export interface CommunityGroupAdmin {
  id: number
  slug: string
  type: CommunityGroupType
  titleZh: string
  titleEn: string
  descriptionZh: string
  descriptionEn: string
  url: string | null
  githubOrganization: string | null
  enabled: boolean
  sortOrder: number
  teams: CommunityGithubTeamInput[]
  createdAt: string
  updatedAt: string
  updatedBy: number | null
}

export interface CommunityGroupsSettings {
  tokenConfigured: boolean
  apiBaseUrl: string
  groups: CommunityGroupAdmin[]
}

export interface CommunityGithubTeamValidation {
  id: number
  slug: string
  name: string
}

export interface CommunityGithubTeamValidationResult {
  organization: string
  teams: CommunityGithubTeamValidation[]
}

export interface AfdianAdminDonation {
  outTradeNo: string
  afdianUserId: string
  afdianUserName: string | null
  planId: string | null
  planTitle: string | null
  totalAmount: string
  showAmount: string
  status: number
  remark: string | null
  createdAt: string | null
  syncedAt: string
}

export interface AfdianAdminBinding {
  btnUserId: number
  btnNickname: string
  afdianUserId: string
  afdianName: string | null
  afdianAvatar: string | null
  boundOrderNo: string
  boundAt: string
  lastSyncedAt: string | null
  lastError: string | null
  totalAmount: string
  donationCount: number
}

export interface AfdianSettings {
  userId: string
  tokenConfigured: boolean
  webhookSecretConfigured: boolean
  configured: boolean
  apiBaseUrl: string
  syncEnabled: boolean
  baseCurrency: string
  lastSyncedAt: string | null
  bindings: AfdianAdminBinding[]
  recentDonations: AfdianAdminDonation[]
  recentLicenses: AfdianAdminLicense[]
}

export interface SupporterSettings {
  thresholdCny: string
}

export interface LicenseSettings {
  donationLicenseAmount: string
  validYears: number
  privateKeyConfigured: boolean
  baseCurrency: string
}

export interface AfdianAdminLicense {
  licenseId: string
  btnUserId: number | null
  btnNickname: string
  afdianUserId: string
  sourceType: string
  sourceOrderNo: string | null
  planId: string | null
  consumedAmount: string
  issuedAt: string
  expireAt: string
  revokedAt: string | null
  revokedReason: string | null
}

export interface AfdianMessageImportStatus {
  state: 'IDLE' | 'RUNNING' | 'COMPLETED' | 'FAILED'
  dialogs: number
  messages: number
  imported: number
  duplicates: number
  unmatched: number
  reconciled: number
  conflicts: number
}

export interface AfdianPendingLicense {
  licenseId: string
  externalUserId: string
  issuedAt: string
}

export interface AfdianSyncResult {
  success: boolean
  pages: number
  ordersSeen: number
  completedOrders: number
  bindingsUpdated: number
  message: string
}

export type MemberPlatformCode =
  | 'PATREON'
  | 'KOFI'
  | 'MIANBAODUO'
  | 'LIANDONG'

export interface MemberPlatformConfig {
  provider: MemberPlatformCode
  supported: boolean
  enabled: boolean
  historySync: boolean
  webhook: boolean
  documentationUrl: string | null
  configFields: string[]
  accountId: string | null
  accessTokenConfigured: boolean
  webhookTokenConfigured: boolean
  ready: boolean
  currency: string
  exchangeRate: string
  bindingCount: number
  transactionCount: number
  lastSyncedAt: string | null
  lastRunStatus: 'RUNNING' | 'COMPLETED' | 'INCOMPLETE' | 'FAILED' | null
  lastRunAt: string | null
  lastRunError: string | null
}

export interface MemberPlatformSyncOutcome {
  provider: MemberPlatformCode
  success: boolean
  records: number
  remoteCount: number
  message: string | null
}

export interface MemberPlatformSettings {
  providers: MemberPlatformConfig[]
  baseCurrency: string
  exchangeRateApiUrl: string
}

export interface MemberTransactionAdmin {
  id: number
  provider: MemberPlatformCode | 'AFDIAN'
  transactionId: string
  externalUserId: string
  externalUserName: string | null
  type: 'PRODUCT' | 'DONATION' | string
  sku: string | null
  productName: string | null
  amount: string
  currency: string
  amountCny: string
  amountBase: string
  baseCurrency: string
  status: string
  occurredAt: string | null
  remotePresent: boolean
  licenseConsumed: boolean
  firstSeenAt: string | null
  lastReconciledAt: string | null
  lastChangedAt: string | null
}

export interface MemberTransactionPage {
  items: MemberTransactionAdmin[]
  total: number
  page: number
  size: number
}

export interface MemberLicenseAdmin {
  licenseId: string
  btnUserId: string | null
  btnNickname: string | null
  provider: MemberPlatformCode | 'AFDIAN'
  sourceType: 'PRODUCT' | 'DONATION'
  sourceOrderNo: string | null
  planId: string | null
  consumedAmount: string
  consumedCurrency?: string | null
  status: 'ACTIVE' | 'EXPIRED' | 'REVOKED'
  slotReturned: boolean
  issuedAt: string
  startAt: string
  expireAt: string
  revokedAt: string | null
  revokedReason: string | null
}

export interface MemberLicensePage {
  items: MemberLicenseAdmin[]
  total: number
  page: number
  size: number
  baseCurrency: string
}

export interface MemberSyncRun {
  id: number
  provider: MemberPlatformCode | 'AFDIAN'
  status: 'RUNNING' | 'COMPLETED' | 'INCOMPLETE' | 'FAILED'
  startedAt: string
  completedAt: string | null
  pagesFetched: number
  recordsSeen: number
  insertedCount: number
  updatedCount: number
  unchangedCount: number
  missingCount: number
  errorMessage: string | null
}

export interface MemberAuditEvent {
  id: number
  syncRunId: number
  provider: MemberPlatformCode | 'AFDIAN'
  transactionId: string
  eventType: 'CREATED' | 'UPDATED' | 'MISSING_REMOTE' | 'RESTORED_REMOTE'
  changedFields: string[]
  createdAt: string
}

export interface MemberReconciliation {
  runs: MemberSyncRun[]
  events: MemberAuditEvent[]
}

export interface AiModerationSettings {
  enabled: boolean
  baseUrl: string
  apiKeyConfigured: boolean
  model: string
  rubric: string
  timeoutSeconds: number
  maxAttempts: number
  moderateAvatars: boolean
}

export interface IpQueryCommentSettings {
  commentsEnabled: boolean
  commentsVisible: boolean
  maxLength: number
  hourlyLimit: number
}

export interface AiModerationMetrics {
  pending: number
  running: number
  approved: number
  rejected: number
  failed: number
}

export interface AiModerationJob {
  id: number
  contentType: 'COMMENT' | 'USERNAME' | 'AVATAR'
  contentRefId: number
  contentVersion: number
  subjectUserId: number | null
  status: string
  attemptCount: number
  maxAttempts: number
  providerModel: string | null
  rejectionReason: string | null
  lastError: string | null
  createdAt: string
  completedAt: string | null
}

export interface ContentModerationSettings {
  version: string
  enabled: boolean
  words: string
  activeVersion: string
  swarmHits: number
  banHits: number
}

export interface ModerationQueue {
  metrics: AiModerationMetrics
  recentJobs: AiModerationJob[]
  generatedAt: string
}

export interface AiModerationAdmin extends ModerationQueue {
  settings: AiModerationSettings
  comments: IpQueryCommentSettings
}

export interface AiModerationSettingsInput {
  enabled: boolean
  baseUrl: string
  apiKey?: string
  clearApiKey: boolean
  model: string
  rubric: string
  timeoutSeconds: number
  maxAttempts: number
  moderateAvatars: boolean
}

export interface ModerationTestResult {
  approved: boolean
  reason: string
  categories: string[]
  confidence: number
}

export type CommentModerationStatus =
  | 'PENDING'
  | 'APPROVED'
  | 'REJECTED'
  | 'FAILED'

export interface AdminCommentRow {
  id: number
  network: string
  parentCommentId: number | null
  authorUserId: string | null
  authorNickname: string | null
  authorAvatarUrl: string | null
  content: string
  revision: number
  moderationStatus: CommentModerationStatus
  moderationReason: string | null
  reviewGeneration: number
  authorIp: string | null
  authorUserAgent: string | null
  anonymized: boolean
  deleted: boolean
  latestJobStatus: string | null
  createdAt: string
  updatedAt: string
  deletedAt: string | null
}

export interface AdminCommentRevision {
  revision: number
  content: string
  moderationStatus: CommentModerationStatus
  moderationReason: string | null
  editorUserId: string | null
  editorNickname: string | null
  editorIp: string | null
  editorUserAgent: string | null
  createdAt: string
}

export interface AdminCommentDetail {
  comment: AdminCommentRow
  revisions: AdminCommentRevision[]
}

export interface AdminCommentQuery {
  page: number
  size: number
  keyword?: string
  scope?: string
  status?: string
  includeDeleted?: boolean
}

export interface AdminCommentCreateInput {
  network: string
  content: string
  authorUserId?: string
  moderationStatus?: string
  moderationReason?: string
}

export interface AdminCommentUpdateInput {
  revision?: number
  content?: string
  moderationStatus?: string
  moderationReason?: string
}

export interface LicenseRevocationInput {
  returnSlot?: boolean
  delete?: boolean
  licenseId?: string
  licenseKey?: string
  reason: string
}

export interface LicenseRevocationPage {
  items: { fingerprint: string; reason: string; revokedAt: string; revokedBy: string }[]
  total: number
  page: number
  size: number
}

export type RetentionTargetType = 'BAN_HISTORY' | 'SWARM_TRACKER'

export type RetentionLogicOperator = 'AND' | 'OR'

export type RetentionConditionOperator =
  | 'EQUALS'
  | 'NOT_EQUALS'
  | 'PREFIX'
  | 'CONTAINS'
  | 'NOT_CONTAINS'
  | 'IS_EMPTY'
  | 'IS_NOT_EMPTY'
  | 'GREATER_THAN'
  | 'GREATER_THAN_OR_EQUAL'
  | 'LESS_THAN'
  | 'LESS_THAN_OR_EQUAL'

export interface RetentionFilterNode {
  type: 'GROUP' | 'CONDITION'
  operator: string
  children?: RetentionFilterNode[] | null
  field?: string | null
  value?: string | null
  caseSensitive?: boolean | null
}

export interface DataRetentionRule {
  id: number
  targetType: RetentionTargetType
  name: string
  enabled: boolean
  priority: number
  retentionMs: number
  filterExpression: RetentionFilterNode
  createdAt: string
  updatedAt: string
}

export interface SaveDataRetentionRuleInput {
  targetType: RetentionTargetType
  name: string
  enabled: boolean
  priority: number
  retentionMs: number
  filterExpression: RetentionFilterNode
}

export interface IpTagCategory {
  id: number
  name: string
  icon?: string | null
  tagCount: number
}
export interface IpTagCategoryEdit {
  name: string
  icon?: string | null
}
export type IpTagInfo = import('./types').IpTag & {
  id: number
  revision: number
  subscribed: boolean
  ruleCount: number
  updatedAt: string | null
  categoryId?: number | null
  categoryName?: string | null
  effectiveIcon?: string | null
}
export type IpTagSubscription = { id: number; host: string; count: number; type?: 'url' | 'asn' }
export type IpTagEdit = import('./types').IpTag & {
  networks: string[]
  revision?: number
  subscriptionUrls?: string[]
  subscriptionAsns?: string[]
  keepSubscriptions?: number[]
  categoryId?: number | null
}
export type IpTagDetail = IpTagEdit & { subscriptions: IpTagSubscription[] }

export interface IpTagSettings {
  autoApproveThreshold: number
  userTagExpireMs: number
}

export interface UserIpTagSubmission {
  id: number
  tagId: number
  tagName: string
  tagColor: string
  tagApproved: boolean
  categoryId?: number | null
  categoryName?: string | null
  effectiveIcon?: string | null
  subnet: string
  userId: number
  username?: string | null
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  createdAt: string
  expiresAt?: string | null
  supporterCount: number
}

export interface UserIpTagSubmissionList {
  records: UserIpTagSubmission[]
  total: number
}

export interface ClientFeature {
  group: number
  matchAll: boolean
  priority: number
  mode: 'AZ' | 'MAINLINE' | 'SHADOW' | 'SPECIAL' | 'SIMPLE' | 'PREFIX' | 'NAME'
  feature: string
  client: string
  requiredPeer: string
  requiredName: string
}

export interface ClientFeatures {
  revision: number
  rules: ClientFeature[]
}

export interface PluginMenuItem {
  id: string
  labelZh: string
  labelEn: string
  icon?: string | null
  order: number
}

export interface PluginSummary {
  id: string
  name: string
  version: string
  description?: string | null
  author?: string | null
  state: 'LOADED' | 'ENABLED' | 'FAILED' | 'DISABLED'
  errorMessage?: string | null
  loadedAt?: string | null
  hasUi: boolean
  hasHttpApi: boolean
  menus: PluginMenuItem[]
}

export interface PluginListResponse {
  enabled: boolean
  directory: string
  plugins: PluginSummary[]
}

export interface ReadOnlyIpTagProviderInfo {
  providerId: string
  pluginId: string
  categoryName?: string | null
  name: string
  color: string
  icon?: string | null
  enabled: boolean
  entryCount: number
  updatedAt?: string | null
}

export interface LoginButton {
  brand?: string | null
  key: string
  name: string
  iconUrl: string | null
  backgroundColor: string | null
  textColor: string | null
}

export interface LoginState {
  brand?: string | null
  key: string
  name: string
  enabled: boolean
}

export interface LoginConfig {
  key: string
  name: string
  type: string
  callback: string
  settings: Record<string, string>
}
export interface LoginVersion extends LoginConfig {
  version: number
  verified: boolean
  active: boolean
  configured: boolean
}

export interface BtExtensionSettings {
  catalog: boolean
  fillName: boolean
  visible: boolean
  enabled: boolean
  minutes: number
  seconds: number
  trackers: string[]
  nodes: { url: string; token: string | null }[]
  metadataWorkers: number
  metadataQueue: number
  announceConcurrency: number
  announceQueue: number
  observedQueue: number
  dhtPeers: number
  trackerPeers: number
  handshakeConcurrency: number
  metadataDialSeconds: number
  metadataPieceSeconds: number
  metadataTotalSeconds: number
  trackerTimeoutSeconds: number
  dhtAnnounceSeconds: number
  handshakeTimeoutSeconds: number
}

export interface AdminTorrentItem {
  id: number
  torrentIdentifier: string
  infoHash: string | null
  torrentName: string | null
  size: number | null
  privateTorrent: boolean | null
  lastSeenAt: string | null
  tags: string[]
}

export interface AdminTorrentPage {
  records: AdminTorrentItem[]
  current: number
  size: number
  total: number
  availableTags: string[]
}

export interface AdminTorrentUpdateRequest {
  torrentName: string | null
  size: number | null
  privateTorrent: boolean | null
  tags: string[]
}

export interface BtClassifierRule {
  enabled: boolean
  any: string[]
  all: string[]
  exclude: string[]
  extensions: string[]
  minMiB?: number | null
  maxMiB?: number | null
  tags: string[]
  stop: boolean
}

export interface BtClassifier {
  enabled: boolean
  tags: string[]
  rules: BtClassifierRule[]
}

export interface AdminSignatureSettings {
  mode: import('./types').SignatureGlobalMode
  fixedImageUrl: string
  fixedCardToken: string
  cacheTtlSeconds: number
  maxCardsPerUser: number
}

export type ExternalRendererDeliveryMode = 'PROXY' | 'DIRECT_REDIRECT'

export interface ExternalRendererNodeView {
  id: string
  name: string
  baseUrl: string
  publicBaseUrl: string
  deliveryMode: ExternalRendererDeliveryMode
  secretConfigured: boolean
  baseWeight: number
  timeoutMs: number
  enabled: boolean
  successRate: number
  effectiveWeight: number
  totalRequests: string
  failedRequests: string
  ewmaLatencyMs: number
  inCooldown: boolean
  cooldownUntilEpochMs: number
  updatedAt: string
}

export interface ExternalRendererNodeRequest {
  name: string
  baseUrl: string
  publicBaseUrl: string
  deliveryMode: ExternalRendererDeliveryMode
  secretKey?: string
  baseWeight: number
  timeoutMs: number
  enabled: boolean
}

export interface ExternalRendererTestResult {
  reachable: boolean
  httpStatus: number
  latencyMs: number
  version: string | null
  metadataStore: string | null
  defaultFormat: string | null
  cachedArtifacts: number
  activeRenders: number
  maxConcurrency: number
  queueDepth: number
  error: string | null
}

export interface AdminSignatureTemplateView {
  id: string
  code: string
  name: string
  description: string
  width: number
  height: number
  scaleFactor: number
  outputFormat: string
  slots: import('./types').SignatureSlotSchema[]
  htmlTemplate: string
  cssContent: string
  jsContent: string
  builtIn: boolean
  enabled: boolean
  sortOrder: number
  version: number
  updatedAt: string
}

export interface AdminSignatureTemplateRequest {
  code: string
  name: string
  description: string
  width: number
  height: number
  scaleFactor: number
  outputFormat: string
  slots: import('./types').SignatureSlotSchema[]
  htmlTemplate: string
  cssContent: string
  jsContent: string
  enabled: boolean
  sortOrder: number
}

export interface AbuseIpDbRateLimit {
  limit: number | null
  remaining: number | null
  resetAt: string | null
  retryAfterSeconds: number | null
  observedAt: string
}

export interface AbuseIpDbSettings {
  apiKeyConfigured: boolean
  queryEnabled: boolean
  maxAgeInDays: number
  cacheTtlSeconds: number
  timeoutMs: number
  reportEnabled: boolean
  reportDryRun: boolean
  reportCooldownHours: number
  reportExcludeAllowlist: boolean
  autoSingleEnabled: boolean
  autoSingleDailyCap: number
  autoBulkEnabled: boolean
  autoBulkCron: string
  quotaReserveThreshold: number
  defaultCategories: number[]
  defaultCommentTemplate: string
  rateLimit: AbuseIpDbRateLimit | null
}

export interface AbuseIpDbUpdateSettings {
  apiKey?: string
  clearApiKey: boolean
  queryEnabled: boolean
  maxAgeInDays: number
  cacheTtlSeconds: number
  timeoutMs: number
  reportEnabled: boolean
  reportDryRun: boolean
  reportCooldownHours: number
  reportExcludeAllowlist: boolean
  autoSingleEnabled: boolean
  autoSingleDailyCap: number
  autoBulkEnabled: boolean
  autoBulkCron: string
  quotaReserveThreshold: number
  defaultCategories: number[]
  defaultCommentTemplate: string
}

export interface AbuseIpDbCategory {
  id: number
  name: string
  recommendedForBtn: boolean
}

export interface AbuseIpDbPlaceholder {
  name: string
  token: string
  sampleValue: string
}

export interface AbuseIpDbRuleProviderOption {
  id: string
  name: string
}

export interface AbuseIpDbTagOption {
  id: number
  name: string
  categoryName: string | null
  subscribed: boolean
}

export interface AbuseIpDbTagCategoryOption {
  id: number
  name: string
  tagCount: number
}

export interface AbuseIpDbMetadata {
  categories: AbuseIpDbCategory[]
  placeholders: AbuseIpDbPlaceholder[]
  ruleProviders: AbuseIpDbRuleProviderOption[]
  ruleCategories: string[]
  ipTags: AbuseIpDbTagOption[]
  ipTagCategories: AbuseIpDbTagCategoryOption[]
  rateLimit: AbuseIpDbRateLimit | null
}

export interface AbuseIpDbTemplate {
  id: number
  name: string
  categories: number[]
  commentTemplate: string
  sortOrder: number
  createdAt: string
  updatedAt: string
}

export interface AbuseIpDbTemplateInput {
  name: string
  categories: number[]
  commentTemplate: string
  sortOrder: number
}

export interface AbuseIpDbPolicy {
  id: number
  name: string
  enabled: boolean
  sourceType: 'RULE_PROVIDER' | 'RULE_CATEGORY' | 'IP_TAG' | 'IP_TAG_CATEGORY' | string
  sourceKey: string
  submitMode: 'AUTO_BULK' | 'AUTO_SINGLE' | string
  categories: number[]
  commentTemplate: string | null
  minBanCount: number
  minDistinctApps: number
  banWindowHours: number
  includeUserTags: boolean
  includeSubscriptions: boolean
  createdAt: string
  updatedAt: string
}

export interface AbuseIpDbPolicyInput {
  name: string
  enabled: boolean
  sourceType: string
  sourceKey: string
  submitMode: string
  categories: number[]
  commentTemplate: string | null
  minBanCount: number
  minDistinctApps: number
  banWindowHours: number
  includeUserTags: boolean
  includeSubscriptions: boolean
}

export interface AbuseIpDbBatch {
  id: number
  mode: string
  policyId: number | null
  triggerSource: string
  dryRun: boolean
  status: string
  totalCount: number
  submittedCount: number
  skippedCount: number
  failedCount: number
  rateLimitRemaining: number | null
  errorSummary: string | null
  operatorId: string | null
  createdAt: string
  finishedAt: string | null
}

export interface AbuseIpDbRecord {
  id: number
  batchId: number
  policyId: number | null
  ip: string
  sourceType: string
  sourceName: string | null
  categories: number[]
  comment: string | null
  status: string
  errorSummary: string | null
  operatorId: string | null
  createdAt: string
  reportedAt: string | null
}

export interface AbuseIpDbManualSingleRequest {
  ip: string
  categories: number[]
  comment?: string | null
  templateId?: number | null
  ignoreCooldown: boolean
}

export interface AbuseIpDbManualBulkRequest {
  inputMode: 'MANUAL' | 'RULE_PROVIDER' | 'RULE_CATEGORY' | 'IP_TAG' | 'IP_TAG_CATEGORY' | string
  rawIps?: string | null
  sourceKey?: string | null
  includeUserTags: boolean
  includeSubscriptions: boolean
  categories: number[]
  commentTemplate?: string | null
  ignoreCooldown: boolean
  banWindowHours: number
}

export interface AbuseIpDbPreviewItem {
  input: string
  ip: string | null
  sourceType: string
  sourceName: string | null
  status: string
  comment: string | null
  reason: string | null
}

export interface AbuseIpDbBulkPreviewResponse {
  totalCount: number
  readyCount: number
  skippedAllowlist: number
  skippedCooldown: number
  skippedCidr: number
  skippedNonPublic: number
  invalidCount: number
  items: AbuseIpDbPreviewItem[]
  truncated: boolean
}
