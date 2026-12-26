import { chromium, expect } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { randomUUID } from 'node:crypto'

const tls = Boolean(process.env.SPARKLE_ADMIN_TEST_KEYSTORE)
const base = (tls ? 'https' : 'http') + '://127.0.0.1:17799'
const dir = '../build/reports/social'
await mkdir(dir, { recursive: true })
const browser = await chromium.launch()
try {
  const context = await browser.newContext({ locale: 'zh-CN', ignoreHTTPSErrors: tls })
  const login = await context.request.get(base + '/__admin-test/login?role=admin', { maxRedirects: 0 })
  expect(login.status()).toBe(302)
  expect((await context.cookies()).some(c => c.name === 'sparkle-admin-test-role')).toBeTruthy()
  await context.route('**/*', route => new URL(route.request().url()).origin === base ? route.continue() : route.abort())
  const page = await context.newPage()
  page.setDefaultTimeout(7000)
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await page.addInitScript(() => localStorage.setItem('sparkle-locale', 'zh-CN'))
  await page.goto(base + '/admin/social-login', { waitUntil: 'networkidle' })
  const origin = page.getByPlaceholder('https://btn.example.org', { exact: true })
  if (!(await origin.inputValue())) {
    const value = tls ? base : 'https://btn.example.org'
    await origin.fill(value + '/')
    const saved = page.waitForResponse(r => r.url().endsWith('/callback-base') && r.request().method() === 'PUT')
    await page.getByRole('button', { name: '保存', exact: true }).click()
    expect((await saved).status()).toBe(200)
    await page.reload({ waitUntil: 'networkidle' })
    await expect(origin).toHaveValue(value)
  }
  for (const width of [1280, 390]) {
    await page.setViewportSize({ width, height: 860 })
    for (const [name, path] of Object.entries({ methods: '/user/settings/login-methods', deletion: '/user/settings/account', providers: '/admin/social-login' })) {
      await page.goto(base + path, { waitUntil: 'networkidle' })
      await page.screenshot({ path: dir + '/' + name + width + '.png' })
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(width)
      if (name === 'deletion') await expect(page.locator('.binding-row')).toHaveCount(0)
    }
    await page.getByText('添加登录方式', { exact: true }).first().click()
    const drawer = page.locator('.arco-drawer').filter({ hasText: '提供者类型' })
    await expect(drawer).toBeVisible()
    const key = 'test-' + randomUUID().slice(0, 8)
    await drawer.locator('.arco-form-item').filter({ hasText: '实例标识' }).locator('input').fill(key)
    await drawer.locator('.arco-form-item').filter({ hasText: 'Client ID' }).locator('input').fill('test-client')
    await drawer.locator('input[type="password"]').fill('test-only-' + randomUUID())
    await page.waitForTimeout(400)
    await page.screenshot({ path: dir + '/drawer' + width + '.png' })
    const saved = page.waitForResponse(r => r.url().endsWith('/configs') && r.request().method() === 'POST')
    await drawer.getByText('保存草稿').click()
    expect((await saved).status()).toBe(200)
    await expect(page.getByText(key, { exact: true })).toBeVisible()
    const versions = await (await context.request.get(base + '/api/admin/social-login/configs')).json()
    const draft = versions.find(v => v.key === key)
    expect(draft.configured).toBe(true)
    expect(draft.active).toBe(false)
    expect(JSON.stringify(draft)).not.toContain('test-only-')
    await page.getByText(key, { exact: true }).click()
    await page.screenshot({ path: dir + '/versions' + width + '.png' })
    console.log('PASS draft and layout', width)
  }
  await page.goto(base + '/login?directory=' + 'a'.repeat(43), { waitUntil: 'networkidle' })
  await expect(page.locator('input[type=password]')).toBeVisible()
  await context.clearCookies()
  const brands = ['GitHub', 'Microsoft', 'Telegram', 'Discord', 'Steam', 'Google', 'X', 'Facebook', 'WeChat', 'QQ', 'Afdian', 'Flarum', 'OIDC', 'OpenID2', 'LDAP']
  await page.route('**/api/ui/social-login', route => route.fulfill({
    json: brands.map(name => ({ name, key: name.toLowerCase(), brand: name.toLowerCase() })),
  }))
  for (const width of [1280, 390]) {
    await page.setViewportSize({ width, height: 860 })
    await page.addInitScript(mode => {
      localStorage.setItem('sparkle:theme', mode)
      localStorage.setItem('sparkle-locale', mode === 'dark' ? 'en-US' : 'zh-CN')
    }, width === 390 ? 'dark' : 'light')
    await page.goto(base + '/login', { waitUntil: 'networkidle' })
    const buttons = page.locator('.provider-content')
    await expect(buttons).toHaveCount(brands.length)
    for (const name of brands) {
      await expect(buttons.locator('[data-brand="' + name.toLowerCase() + '"] svg')).toBeVisible()
    }
    expect(await buttons.evaluateAll(nodes => nodes.every(node =>
      Math.abs(node.lastElementChild.getBoundingClientRect().left -
        node.firstElementChild.getBoundingClientRect().right - 12) < 1))).toBe(true)
    await page.screenshot({ path: dir + '/login' + width + '.png', fullPage: true })
    console.log('PASS icons and spacing', width)
  }
  expect(errors).toEqual([])
} finally {
  await browser.close()
}
