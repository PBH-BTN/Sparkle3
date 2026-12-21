import { test } from 'node:test'
import { chromium, expect } from '@playwright/test'
import { preview } from 'vite'

test('moderators can edit shared requirements and suspicious discoveries show a warning', async (t) => {
  const server = await preview({ preview: { host: '127.0.0.1', port: 0 } })
  t.after(() => server.close())
  const origin = `http://127.0.0.1:${server.httpServer.address().port}`
  const browser = await chromium.launch()
  t.after(() => browser.close())
  const page = await browser.newPage()
  page.setDefaultTimeout(10000)
  await page.addInitScript(() => localStorage.setItem('sparkle-locale', 'zh-CN'))
  let snapshot = { revision: 1, rules: [
    { group: 0, matchAll: false, mode: 'AZ', feature: 'KT', client: 'KTorrent', requiredPeer: '', requiredName: '' },
    { group: 0, matchAll: false, mode: 'PREFIX', feature: '-KT', client: 'KTorrent', requiredPeer: '', requiredName: '' },
  ] }
  await page.route('**/*', route => {
    const req = route.request()
    const { origin: host, pathname } = new URL(req.url())
    if (host !== origin) return route.abort()
    if (!pathname.startsWith('/api/')) return route.continue()
    if (pathname === '/api/ui/session') return route.fulfill({ json: {
      authenticated: true, user: { id: '1', nickname: 'Tester', moderator: true, roles: ['moderator'] }, navigation: [],
    } })
    if (pathname === '/api/admin/client-features') {
      if (req.method() === 'PUT') snapshot = { ...req.postDataJSON(), revision: 2 }
      return route.fulfill({ json: snapshot })
    }
    if (pathname === '/api/clientdiscovery/query') return route.fulfill({ json: {
      current: 1, size: 20, pages: 1, total: 2,
      records: [true, false].map((suspicious, hash) => ({
        hash, peerId: '-KT1234-', peerClientName: suspicious ? 'Other' : 'KTorrent', clientType: 'KTorrent', suspicious,
      })),
    } })
    if (pathname.includes('announcements')) return route.fulfill({ json: [] })
    return route.fulfill({ json: { enabled: false, clientTypes: [], records: [], count: 0 } })
  })
  await page.goto(origin + '/admin/btn/client-features')
  await page.getByRole('button', { name: '编辑', exact: true }).click()
  const dialog = page.locator('.arco-modal')
  await dialog.getByText('组合', { exact: true }).click()
  await expect(dialog.getByText('必须命中组内全部特征才能识别。')).toBeVisible()
  await dialog.getByRole('button', { name: '添加识别组' }).click()
  await expect(dialog.locator('.set')).toHaveCount(2)
  await dialog.locator('.set').last().locator('input.arco-input').last().fill('-KX')
  await dialog.locator('.arco-form-item').last().locator('input').fill('KTorrent')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog).not.toBeVisible()
  expect(snapshot.rules.map(rule => rule.matchAll)).toEqual([true, true, false])
  expect(snapshot.rules.map(rule => rule.group)).toEqual([0, 0, 1])
  expect(snapshot.rules[2].feature).toBe('-KX')
  expect(snapshot.rules.map(rule => rule.requiredName)).toEqual(['KTorrent', 'KTorrent', 'KTorrent'])
  await page.setViewportSize({ width: 390, height: 844 })
  await page.reload()
  await expect(page.locator('.table-card')).toContainText('KTorrent')
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390)
  await page.setViewportSize({ width: 1440, height: 900 })
  await page.goto(origin + '/client-discovery')
  await expect(page.locator('.table-card .arco-tag-arcoblue')).toHaveText('KTorrent')
  const warning = page.locator('.table-card .arco-tag-gold')
  await expect(warning).toHaveText('KTorrent')
  await warning.hover()
  await expect(page.getByText('客户端报告的特征存疑', { exact: true })).toBeVisible()
})
