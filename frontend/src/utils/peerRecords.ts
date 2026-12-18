import type { BanHistoryRecord, GeoIpField, GeoIpFilter, GeoIpFilterField, PeerTextMatchMode } from '@/api/types'
import type { FieldRule } from '@arco-design/web-vue'

export function integerFilterRule(message: string): FieldRule<string> {
  return {
    validator(value, done) {
      const digits = value?.trim()
      if (!digits || (/^\d{1,19}$/.test(digits) && BigInt(digits) <= 9223372036854775807n)) {
        done()
      } else {
        done(message)
      }
    },
  }
}

export function defaultPeerText() {
  return {
    peerId: '',
    peerIdMatchMode: 'PREFIX' as PeerTextMatchMode,
    peerClientName: '',
    peerClientNameMatchMode: 'CONTAINS' as PeerTextMatchMode,
  }
}

export function peerTextFilters(form: ReturnType<typeof defaultPeerText>) {
  const peerId = form.peerId.trim() || undefined
  const peerClientName = form.peerClientName.trim() || undefined
  return {
    peerId,
    peerIdMatchMode: peerId ? form.peerIdMatchMode : undefined,
    peerClientName,
    peerClientNameMatchMode: peerClientName ? form.peerClientNameMatchMode : undefined,
  }
}

export type TimeRange = Array<number | string | Date>

export function queryTime(value: TimeRange[number] | undefined) {
  return value == null ? undefined : new Date(value).toISOString()
}

export function shortModuleName(name: string | null) {
  if (!name) return 'N/A'
  const prefix = 'com.ghostchu.peerbanhelper.module.impl.rule.'
  return name.startsWith(prefix) ? name.slice(prefix.length) : name
}

export function geoIpDetails(data: BanHistoryRecord['peerGeoip']) {
  return {
    countryIso: data?.country?.iso,
    countryName: data?.country?.name,
    cityIso: data?.city?.iso,
    cityName: data?.city?.name,
    cnProvince: data?.city?.cnProvince,
    cnCity: data?.city?.cnCity,
    cnDistricts: data?.city?.cnDistricts,
    isp: data?.network?.isp,
    netType: data?.network?.netType,
    asNumber: data?.as?.number,
    asOrganization: data?.as?.organization,
    asIpAddress: data?.as?.ipAddress,
    asNetworkAddress: data?.as?.network?.ipAddress,
    asNetworkPrefixLength: data?.as?.network?.prefixLength,
  } satisfies Record<GeoIpField, string | number | undefined>
}

export const geoIpFields = Object.keys(geoIpDetails(null)) as GeoIpField[]

export const geoIpFilterFields: GeoIpFilterField[] = [
  'countryIso', 'cityIso', 'asNumber', 'isp', 'netType',
]

export function geoIpFilters(draft: GeoIpFilter) {
  const filters: GeoIpFilter = {}
  for (const key of geoIpFilterFields) {
    const value = draft[key]?.trim()
    if (value) filters[key] = value
  }
  return Object.keys(filters).length ? filters : undefined
}

export function geoIp(record: Pick<BanHistoryRecord, 'peerGeoip'>) {
  if (!record.peerGeoip) return 'N/A'
  const country = record.peerGeoip.country?.iso || record.peerGeoip.country?.name
  const province = record.peerGeoip.city?.cnProvince
  const city = record.peerGeoip.city?.cnCity || record.peerGeoip.city?.name
  const isp = record.peerGeoip.network?.isp?.replace(
    /^中国(?=电信|联通|移动|广电)/,
    '',
  )
  const parts = [country, province, city, isp]
    .filter((value): value is string => Boolean(value))
    .filter((value, index, values) => values.indexOf(value) === index)
  return parts.join(', ') || 'N/A'
}

