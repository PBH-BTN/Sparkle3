export const IPV4_TAG_PREFIXES = [32, 24, 16] as const
export const IPV6_TAG_PREFIXES = [128, 64, 60, 56, 52, 50, 48, 32] as const

export function isIpv6Network(value: string): boolean {
  return value.includes(':')
}

export function stripNetworkPrefix(value: string): string {
  const slash = value.indexOf('/')
  return slash >= 0 ? value.slice(0, slash) : value
}

export function detectDefaultPrefixes(networks: string[]): { v4: number; v6: number } {
  let v4 = 32
  let v6 = 128
  for (const item of networks) {
    const trimmed = item.trim()
    const slash = trimmed.indexOf('/')
    if (slash < 0) continue
    const parsed = Number.parseInt(trimmed.slice(slash + 1), 10)
    if (Number.isNaN(parsed)) continue
    if (isIpv6Network(trimmed) && (IPV6_TAG_PREFIXES as readonly number[]).includes(parsed)) {
      v6 = parsed
    } else if (!isIpv6Network(trimmed) && (IPV4_TAG_PREFIXES as readonly number[]).includes(parsed)) {
      v4 = parsed
    }
  }
  return { v4, v6 }
}

export function applyTagPrefixes(networks: string[], ipv4Prefix: number, ipv6Prefix: number): string[] {
  return networks.map((item) => {
    const trimmed = item.trim()
    if (!trimmed) return ''
    const host = stripNetworkPrefix(trimmed)
    if (isIpv6Network(host)) {
      return ipv6Prefix === 128 ? host : `${host}/${ipv6Prefix}`
    }
    return ipv4Prefix === 32 ? host : `${host}/${ipv4Prefix}`
  }).filter(Boolean)
}
