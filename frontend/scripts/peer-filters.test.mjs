import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { chromium, expect } from '@playwright/test'
import { preview } from 'vite'

let server, browser, origin
const dates = { populateTimeStart: '2026-06-01T00:00:00Z', populateTimeEnd: '2026-06-08T00:00:00Z' }
const large = '9007199254740993'
const torrentDetails = { identifier: 'a1b2'.repeat(16), size: '1610612736' }

before(async () => {
  server = await preview({ preview: { host: '127.0.0.1', port: 0 } })
  origin = `http://127.0.0.1:${server.httpServer.address().port}`
  browser = await chromium.launch()
})
after(async () => {
  await browser?.close()
  await server?.close()
})

async function open(t, path, locale = 'en-US') {
  const page = await browser.newPage({ timezoneId: 'Asia/Shanghai', hasTouch: true })
  t.after(() => page.close())
  page.setDefaultTimeout(10000)
  await page.addInitScript((language) => localStorage.setItem('sparkle-locale', language), locale)
  const endpoint = `/api${path.replaceAll('-', '')}/query`
  let failure
  await page.route('**/*', (route) => {
    const url = new URL(route.request().url())
    if (url.origin !== origin) return route.abort()
    if (!url.pathname.startsWith('/api/')) return route.continue()
    if (url.pathname === '/api/ui/session') {
      return route.fulfill({ json: {
        authenticated: true, user: { id: '1', nickname: 'Viewer', roles: ['supporter'] }, navigation: [],
      } })
    }
    if (url.pathname === endpoint) {
      const { page: current, size } = route.request().postDataJSON()
      if (failure) {
        const message = failure
        failure = undefined
        return route.fulfill({ status: 400, json: { message } })
      }
      return route.fulfill({ json: {
        current, size, total: 200, pages: Math.ceil(200 / size),
        records: [{ id: 1, hash: 1, peerId: '-qB5070-', torrentId: large, torrentDetails, peerGeoip: {
          country: { iso: 'US' }, as: { number: 64512, network: { prefixLength: 24 } },
        } }],
        appliedFilters: path === '/banhistory' ? dates : undefined,
      } })
    }
    if (url.pathname.endsWith('/options')) {
      return route.fulfill({ json: { moduleNames: [], clientTypes: [], slotsAvailable: true, prompt: 'Export?' } })
    }
    if (url.pathname.includes('announcements')) return route.fulfill({ json: [] })
    return route.fulfill({ json: { id: '1', enabled: false, records: [], count: 0 } })
  })
  await page.goto(origin + path)
  const card = page.locator('.filter-card')
  const table = page.locator('.table-card')
  await expect(table.getByText('-qB5070-', { exact: true })).toBeVisible()
  const field = (label) => card.locator('.arco-form-item').filter({ has: page.getByText(label, { exact: true }) })
  const input = (label) => field(label).locator('input.arco-input')
  async function submit(button = card.locator('button[type=submit]'), target = endpoint) {
    const [response] = await Promise.all([
      page.waitForResponse((res) => new URL(res.url()).pathname === target),
      button.click(),
    ])
    return response.request().postDataJSON()
  }
  return { page, table, card, field, input, submit, fail: (message) => { failure = message } }
}

for (const path of ['/banhistory', '/swarm-tracker']) {
  test(path + ' displays precise torrent metadata on hover and focus', async (t) => {
    const { page, table } = await open(t, path)
    const id = table.getByText(large, { exact: true })
    await id.hover()
    const popup = page.locator('.torrent-details:visible')
    await expect(popup.locator('dd')).toHaveText([large, torrentDetails.identifier, '1.5 GiB'])
    await page.mouse.move(0, 0)
    await expect(popup).toHaveCount(0)
    await page.setViewportSize({ width: 375, height: 812 })
    await id.focus()
    await expect(popup).toBeVisible()
    expect(await popup.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true)
  })
}

test('torrent metadata in submissions and both IP lookup views', async (t) => {
  const { page } = await open(t, '/swarm-tracker', 'zh-CN')
  const records = [{ id: 1, torrent: large, torrent_details: torrentDetails }]
  const section = { total: 1, duration: 3600000, records }
  const activity = { bans: section, swarms: section, labels: [] }
  await page.route('**/api/ui/submissions?*', route => route.fulfill({ json: {
    records: [{ id: '1', torrentId: large, torrentDetails }], current: 1, total: 1, size: 20,
  } }))
  await page.route('**/ping/queryIp/widget/data?*', route => route.fulfill({ json: activity }))
  await page.route('**/api/ui/ip-query/lookup?*', route => route.fulfill({ json: {
    canonicalCidr: '192.0.2.1/32', ipVersion: 4, totalAddresses: '1', flags: [],
    commentScopes: [], commentAccess: { visible: false }, activity,
  } }))
  for (const path of ['/user/submissions', '/ping/queryIp/widget?ip=192.0.2.1', '/ip-query?q=192.0.2.1']) {
    await page.goto(origin + path)
    if (path.startsWith('/ip-query')) {
      await page.addStyleTag({ content: '.activity-card * { transition: none !important }' })
      const headers = page.locator('.activity-card .arco-collapse-item-header')
      await headers.first().click()
      await headers.nth(1).click()
    }
    const cells = page.locator('.torrent-id')
    await expect(cells).toHaveCount(path.startsWith('/user') ? 1 : 2)
    for (const cell of await cells.all()) {
      await cell.evaluate(el => el.scrollIntoView({ block: 'center', inline: 'center' }))
      await cell.hover()
      const popup = page.locator('.torrent-details:visible')
      await expect(popup.locator('dd'), path).toHaveText([large, torrentDetails.identifier, '1.5 GiB'])
      await page.mouse.move(0, 0)
      await expect(popup).toHaveCount(0)
    }
  }
})

test('ban ladder keeps row checkboxes fully visible and supports page selection', async (t) => {
  const page = await browser.newPage()
  t.after(() => page.close())
  const records = ['192.0.2.1', '192.0.2.2'].map(network => ({ network, version: 4, bans: 1 }))
  const responses = {
    '/api/ui/session': { authenticated: true, user: { id: '1', nickname: 'Moderator', moderator: true }, navigation: [] },
    '/api/ui/ban-ladder/query': {
      snapshot: { id: '1', bans: 2, ipv4: 2, ipv6: 0 }, records, leaders: records, ipTags: {},
      current: 1, size: 20, total: 2, pages: 1,
    },
    '/api/admin/ban-ranking/rules/coverage': { matches: {}, choices: [] },
  }
  await page.route('**/*', route => {
    const url = new URL(route.request().url())
    if (url.origin !== origin) return route.abort()
    if (!url.pathname.startsWith('/api/')) return route.continue()
    return route.fulfill({ json: responses[url.pathname] ?? { records: [], moduleNames: [], enabled: false } })
  })
  await page.goto(origin + '/ban-ladder')
  const table = page.locator('.table-card')
  const icons = table.locator('td .arco-checkbox-icon')
  await expect(icons).toHaveCount(2)
  for (const width of [1440, 375]) {
    await page.setViewportSize({ width, height: 820 })
    const icon = icons.first()
    await icon.scrollIntoViewIfNeeded()
    expect(await icon.evaluate(el => {
      const box = el.getBoundingClientRect()
      const cell = el.closest('.arco-table-td-content').getBoundingClientRect()
      return box.width === box.height && box.left >= cell.left && box.right <= cell.right
    })).toBe(true)
    await icon.click()
    const checked = table.locator('td input:checked')
    await expect(checked).toHaveCount(1)
    const selectAll = table.locator('.selection .arco-checkbox')
    await selectAll.click()
    await expect(checked).toHaveCount(2)
    await selectAll.click()
    await expect(checked).toHaveCount(0)
  }
})

test('swarm table scrollbar stays behind the sticky navigation', async (t) => {
  const { page, table } = await open(t, '/swarm-tracker')
  await page.addStyleTag({ content: 'body { padding-bottom: 100vh }' })
  await table.locator('.arco-table').hover()
  const track = table.locator('.arco-scrollbar-track-direction-horizontal')
  await expect(track).toBeVisible()
  const thumb = await track.locator('.arco-scrollbar-thumb').boundingBox()
  await page.mouse.move(thumb.x + 10, thumb.y + 7)
  await page.mouse.down()
  await page.mouse.move(thumb.x + 80, thumb.y + 7)
  await page.mouse.up()
  await expect.poll(() => table.locator('.arco-scrollbar-container').first().evaluate(el => el.scrollLeft)).toBeGreaterThan(0)

  const coveredByHeader = await track.evaluate((element) => {
    const { left, bottom } = element.getBoundingClientRect()
    window.scrollBy(0, bottom - 40)
    return document.elementFromPoint(left + 10, 35)?.closest('.app-header') != null
  })
  assert.equal(coveredByHeader, true)
})

test('pagination, retry and export keep the submitted filters and effective date range', async (t) => {
  const { page, card, table, input, submit, fail } = await open(t, '/banhistory')
  await input('Peer ID').fill(' -qB ')
  await input('Rule').fill('match')
  await input('Description').fill('hit')
  await input('Torrent ID').fill(large)
  const first = await submit()
  await input('Peer ID').fill('draft')
  const second = await submit(table.locator('.arco-pagination-item').filter({ hasText: /^2$/ }))
  assert.deepEqual(second, { ...first, page: 2, ...dates })
  assert.equal(first.torrentId, large)
  assert.equal(first.skipCount, undefined)
  assert.equal(first.ruleMatchMode, 'CONTAINS')
  assert.equal(first.descriptionMatchMode, 'CONTAINS')
  fail('peer_filter_ip_invalid')
  await submit(table.locator('.arco-pagination-item').filter({ hasText: /^3$/ }))
  await expect(table.locator('.arco-alert')).toContainText('IP')
  await expect(table.getByText('No ban records found')).toHaveCount(0)
  const exportButton = card.getByRole('button', { name: 'Export' })
  await expect(exportButton).toBeDisabled()
  const retried = await submit(table.getByRole('button', { name: 'Retry' }))
  assert.deepEqual(retried, { ...first, page: 3, ...dates })
  await exportButton.click()
  const exported = await submit(page.getByRole('button', { name: 'Start export' }), '/api/ui/exports')
  const { page: _, size, stringifyLongs, ...expected } = retried
  assert.equal(stringifyLongs, true)
  assert.deepEqual(exported.filters, expected)
})

for (const path of ['/banhistory', '/client-discovery', '/swarm-tracker']) {
  test(`${path} restores the sort indicator when retrying a failed page`, async (t) => {
    const { table, submit, fail } = await open(t, path)
    const header = table.locator('th').filter({ hasText: /^Peer ID$/ })
    const arrows = header.locator('.arco-table-sorter-icon')
    const sorted = await submit(header.locator('.arco-table-sorter'))
    assert.equal(sorted.sortBy, 'peer_id')
    assert.equal(sorted.sortOrder, 'asc')
    await expect(arrows.first()).toHaveClass(/sorter-icon-active/)
    fail('peer_filter_invalid')
    const failed = await submit(table.locator('.arco-pagination-item').filter({ hasText: /^2$/ }))
    await expect(table.locator('.arco-alert')).toBeVisible()
    await expect(header).toHaveCount(0)
    const retry = await submit(table.getByRole('button', { name: 'Retry' }))
    assert.deepEqual(retry, { ...sorted, page: 2 })
    assert.deepEqual(retry, failed)
    await expect(arrows.first()).toHaveClass(/sorter-icon-active/)
    const descending = await submit(header.locator('.arco-table-sorter'))
    assert.equal(descending.sortOrder, 'desc')
    await expect(arrows.last()).toHaveClass(/sorter-icon-active/)
    const cleared = await submit(header.locator('.arco-table-sorter'))
    assert.notEqual(cleared.sortBy, 'peer_id')
    await expect(header.locator('.arco-table-sorter-icon-active')).toHaveCount(0)
  })

  test(`${path} sends independent match modes only for populated filters`, async (t) => {
    const { page, card, field, input, submit } = await open(t, path)
    await input('Peer ID').fill(' -qB ')
    await input('Client name').fill(' N/A ')
    const first = await submit()
    assert.equal(first.peerId, '-qB')
    assert.equal(first.peerClientName, 'N/A')
    assert.equal(first.peerIdMatchMode, 'PREFIX')
    assert.equal(first.peerClientNameMatchMode, 'CONTAINS')
    for (const [label, mode] of [['Peer ID', 'Contains'], ['Client name', 'Prefix']]) {
      const control = field(label).locator('.arco-select input')
      await control.focus()
      await expect(control).toBeFocused()
      await expect(control).toHaveAccessibleName(new RegExp(`^Match mode for ${label}\\b`))
      await field(label).locator('.arco-select').click()
      await page.locator('.arco-select-dropdown:visible').getByText(mode, { exact: true }).click()
      await expect(page.locator('.arco-select-dropdown:visible')).toHaveCount(0)
    }
    assert.deepEqual(await submit(), { ...first, peerIdMatchMode: 'CONTAINS', peerClientNameMatchMode: 'PREFIX' })
    const reset = await submit(card.getByRole('button', { name: 'Reset' }))
    assert.deepEqual(reset, {
      page: 1, size: first.size, sortBy: first.sortBy, sortOrder: first.sortOrder,
      ...(path !== '/client-discovery' && { stringifyLongs: true }),
      ...(path === '/banhistory' && { skipCount: true }),
    })
    await expect(field('Peer ID').locator('.arco-select')).toContainText('Prefix')
    await expect(field('Client name').locator('.arco-select')).toContainText('Contains')
    await page.setViewportSize({ width: 375, height: 812 })
    assert.ok(await card.evaluate((el) => el.scrollWidth <= el.clientWidth))
  })
}

test('localized match modes can be reached and selected by keyboard', async (t) => {
  const { page, card, input, submit } = await open(t, '/banhistory', 'zh-CN')
  await input('Peer ID').fill('qB')
  await page.keyboard.press('Shift+Tab')
  await expect(card.getByRole('textbox', { name: /^Peer ID匹配方式/ })).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(page.locator('.arco-select-dropdown:visible')).toBeVisible()
  await page.keyboard.press('ArrowDown')
  await page.keyboard.press('Enter')
  await page.keyboard.press('Tab')
  await expect(input('Peer ID')).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(card.getByRole('textbox', { name: /^客户端名称匹配方式/ })).toBeFocused()
  assert.equal((await submit()).peerIdMatchMode, 'CONTAINS')
})

test('swarm filters keep byte counts, separate IDs from hashes and convert percentages', async (t) => {
  const { field, input, submit, table, fail } = await open(t, '/swarm-tracker', 'zh-CN')
  await input('种子 ID').fill(large)
  await input('Info Hash').fill('a'.repeat(40))
  await input('从 Peer 获取流量（≥）').fill(large)
  await input('发送到 Peer 流量（≥）').fill('0')
  await field('Peer 进度').locator('input').first().fill('0')
  await field('Peer 进度').locator('input').last().fill('33.33')
  await field('用户进度').locator('input').last().fill('100')
  fail('peer_filter_range_invalid')
  const body = await submit()
  assert.equal(body.infoHash, 'a'.repeat(40))
  assert.equal(body.torrentId, large)
  assert.equal(body.fromPeerTraffic, large)
  assert.equal(body.toPeerTraffic, '0')
  assert.equal(body.peerProgressMin, 0)
  assert.equal(body.peerProgressMax, 0.3333)
  assert.equal(body.userProgressMax, 1)
  assert.equal(body.userProgressMin, undefined)
  await expect(table.locator('.arco-alert')).toContainText('范围')
})

test('reset clears integer validation errors', async (t) => {
  const { card, field, input, submit } = await open(t, '/swarm-tracker')
  await input('Torrent ID').fill('9223372036854775808')
  await card.locator('button[type=submit]').click()
  await expect(field('Torrent ID')).toContainText('whole number')
  await submit(card.getByRole('button', { name: 'Reset' }))
  await expect(field('Torrent ID')).not.toContainText('whole number')
})

test('swarm dates use both boundaries and convert local time to UTC', async (t) => {
  const { page, field, submit } = await open(t, '/swarm-tracker')
  for (const [label, day] of [['First seen', '01'], ['Last seen', '03']]) {
    const inputs = field(label).locator('input')
    await inputs.first().click()
    await inputs.first().fill(`2026-06-${day} 10:20:30`)
    await inputs.last().click()
    await inputs.last().fill(`2026-06-${day} 12:34:56`)
    const confirm = page.locator('.arco-picker-btn-confirm:visible')
    await confirm.click()
    await expect(confirm).toHaveCount(0)
  }
  const body = await submit()
  assert.equal(body.firstTimeSeenAfter, '2026-06-01T02:20:30.000Z')
  assert.equal(body.firstTimeSeenBefore, '2026-06-01T04:34:56.000Z')
  assert.equal(body.lastTimeSeenAfter, '2026-06-03T02:20:30.000Z')
  assert.equal(body.lastTimeSeenBefore, '2026-06-03T04:34:56.000Z')
  await page.setViewportSize({ width: 375, height: 812 })
  await field('First seen').locator('input').first().click()
  const popup = page.locator('.arco-picker-range-container:visible')
  await expect(popup).toBeVisible()
  const bounds = await popup.boundingBox()
  assert.ok(bounds.x >= 0 && bounds.x + bounds.width <= 375)
})

for (const path of ['/banhistory', '/swarm-tracker']) {
  test(`${path} combines GeoIP filters and exports the submitted values`, async (t) => {
    const { page, card, input, submit, table } = await open(t, path)
    await table.getByText('US', { exact: true }).hover()
    await expect(page.locator('.arco-popover-content')).toContainText('64512')
    await card.getByText('GeoIP filters', { exact: true }).click()
    await expect(card.locator('details input')).toHaveCount(14)
    await input('Country code').fill(' US ')
    await input('City name').fill('  ')
    await input('ASN').fill('64512')
    await input('ISP').fill('N/A')
    const first = await submit()
    assert.deepEqual(first.geoIp, { countryIso: 'US', asNumber: '64512', isp: 'N/A' })
    assert.equal(first.skipCount, undefined)
    await input('ASN').fill('64513')
    const second = await submit(table.locator('.arco-pagination-item').filter({ hasText: /^2$/ }))
    assert.deepEqual(second.geoIp, first.geoIp)
    await card.getByRole('button', { name: 'Export' }).click()
    const exported = await submit(page.getByRole('button', { name: 'Start export' }), '/api/ui/exports')
    assert.deepEqual(exported.filters.geoIp, first.geoIp)
    const reset = await submit(card.getByRole('button', { name: 'Reset' }))
    assert.equal(reset.geoIp, undefined)
    await expect(input('ASN')).toHaveValue('')
    await page.setViewportSize({ width: 375, height: 812 })
    assert.ok(await card.evaluate((el) => el.scrollWidth <= el.clientWidth))
    await table.getByText('US', { exact: true }).tap()
    await expect(page.locator('.arco-popover-content:visible')).toContainText('64512')
  })
}
