import assert from 'node:assert/strict'
import { test } from 'node:test'
import { chromium, expect } from '@playwright/test'
import { preview } from 'vite'

// Run against the production bundle with pnpm --dir frontend test:public-profile.
test('profile navigation keeps the displayed user, draft and recipient together', async (t) => {
  const server = await preview({ preview: { host: '127.0.0.1', port: 0 } })
  t.after(() => server.close())
  const origin = `http://127.0.0.1:${server.httpServer.address().port}`
  const browser = await chromium.launch()
  t.after(() => browser.close())
  const page = await browser.newPage({ viewport: { width: 1440, height: 960 } })
  await page.addInitScript(() => localStorage.setItem('sparkle-locale', 'en-US'))
  const first = '101'
  const second = '9007199254740993'
  const releaseFirst = Promise.withResolvers()
  const sent = []
  let delayFirst = false
  await page.route('**/*', async (route) => {
    const { origin: target, pathname } = new URL(route.request().url())
    if (target !== origin) return route.abort()
    if (!pathname.startsWith('/api/')) return route.continue()
    if (pathname === '/api/ui/session') {
      return route.fulfill({ json: {
        authenticated: true, user: { id: '1', nickname: 'Viewer' }, traffic: null,
        navigation: [{ id: 'second', labelEn: 'Second profile', href: `/user/profile/0${second}` }],
      } })
    }
    if (pathname.endsWith('/message')) {
      sent.push({ pathname, ...route.request().postDataJSON() })
      return route.fulfill({ json: { remainingToday: 4 } })
    }
    if (pathname.startsWith('/api/ui/user/profile/')) {
      // The API parses the numeric path and returns the canonical decimal string.
      const id = BigInt(pathname.split('/').pop()).toString()
      if (delayFirst && id === first) await releaseFirst.promise
      return route.fulfill({ json: {
        id, nickname: id === first ? 'Alice' : 'Bob', canSendMessage: true,
        privacy: { lifetimeTrafficVisibility: 'HIDDEN' },
      } })
    }
    if (pathname.includes('announcements')) return route.fulfill({ json: [] })
    if (pathname.includes('/career/')) return route.fulfill({ json: null })
    return route.fulfill({ json: { records: [], count: 0 } })
  })

  await page.goto(`${origin}/user/profile/${first}`)
  const heading = page.locator('.profile-copy h2')
  const compose = page.getByRole('button', { name: 'Send direct message', exact: true })
  await expect(heading).toHaveText('Alice')
  await page.getByText('Second profile', { exact: true }).first().click()
  await expect(heading).toHaveText('Bob')
  await compose.click()
  const modal = page.locator('.arco-modal')
  await modal.locator('input').fill('Old draft')
  delayFirst = true
  try {
    await Promise.all([
      page.waitForRequest((r) => r.url().endsWith(`/api/ui/user/profile/${first}`)),
      page.goBack(),
    ])
    await expect(modal).toHaveCount(0)
    await expect(heading).toHaveCount(0)
    await expect(compose).toHaveCount(0)
    await page.goForward()
    await expect(heading).toHaveText('Bob')
  } finally {
    releaseFirst.resolve()
  }
  await page.waitForLoadState('networkidle')
  await expect(heading).toHaveText('Bob')
  await compose.click()
  await expect(modal.locator('input')).toHaveValue('')
  await modal.locator('input').fill('Hello Bob')
  await modal.locator('textarea').fill('Test message')
  await modal.getByRole('button', { name: 'Send direct message', exact: true }).click()
  await expect(modal).toHaveCount(0)
  assert.deepEqual(sent, [{
    pathname: `/api/ui/user/profile/${second}/message`, subject: 'Hello Bob', content: 'Test message',
  }])
})
