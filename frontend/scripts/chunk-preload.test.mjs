import assert from 'node:assert/strict'
import { readdir } from 'node:fs/promises'
import { test } from 'node:test'
import { chromium } from '@playwright/test'
import { preview } from 'vite'

// Run after pnpm --dir frontend build. Use server middleware so Chromium keeps its HTTP cache.
test('idle preload covers the production bundle without executing routes', async t => {
  const assets = (await readdir('../build/generated/frontend/assets'))
    .filter(name => /\.(css|js)$/.test(name)).map(name => '/assets/' + name)
  const requests = []
  const api = []
  let documents = 0
  let failed = false
  const server = await preview({
    preview: { host: '127.0.0.1', port: 0, headers: {
      'Cache-Control': 'public, max-age=31536000, immutable',
      'Content-Security-Policy': "connect-src 'self'",
    } },
    plugins: [{
      name: 'observe-preload',
      configurePreviewServer(server) {
        server.middlewares.use((req, res, next) => {
          if (req.headers['sec-fetch-dest'] === 'document') documents++
          if (req.url.startsWith('/api/')) {
            api.push(req.url)
            res.setHeader('Content-Type', 'application/json')
            return res.end('{"authenticated":false}')
          }
          if (!assets.includes(req.url)) return next()
          requests.push(req.url)
          if (!failed && req.url.startsWith('/assets/Admin') && req.url.endsWith('.js')) {
            failed = true
            res.writeHead(503)
            return res.end()
          }
          setTimeout(next, 20)
        })
      },
    }],
  })
  t.after(() => server.close())
  const browser = await chromium.launch()
  t.after(() => browser.close())
  const page = await browser.newPage()
  await page.addInitScript(() => {
    window.requestIdleCallback = callback => { window.runPreload = callback }
  })
  const start = 'http://127.0.0.1:' + server.httpServer.address().port + '/account-deletion'
  await page.goto(start)
  await page.waitForSelector('.result-page')
  await page.waitForFunction(() => !!window.runPreload)
  assert.ok(requests.length < assets.length)
  assert.ok(!requests.some(path => path.includes('OAuthErrorView')))
  const initialApi = [...api]
  const count = await page.evaluate(() => {
    window.runPreload()
    return document.querySelectorAll('link[fetchpriority=low]').length
  })
  assert.equal(count, 4)
  await page.waitForFunction(() => !document.querySelector('link[fetchpriority=low]'))
  assert.equal(failed, true)
  assert.equal(documents, 1)
  assert.deepEqual(api, initialApi)
  assert.deepEqual(new Set(requests), new Set(assets))
  const before = requests.length
  const navigate = () => {
    history.pushState({}, '', '/oauth/error')
    dispatchEvent(new PopStateEvent('popstate'))
  }
  await page.evaluate(navigate)
  await page.waitForSelector('.oauth-page')
  assert.deepEqual(requests.slice(before), [])
  assert.equal(documents, 1)

  // Fresh context with native idle scheduling. Navigation must not wait for the queue.
  requests.length = 0
  const fresh = await browser.newPage()
  await fresh.goto(start)
  await fresh.waitForSelector('link[fetchpriority=low]', { state: 'attached' })
  await fresh.evaluate(navigate)
  await fresh.waitForSelector('.oauth-page')
  assert.ok(requests.length < assets.length)
  await fresh.waitForFunction(() => !document.querySelector('link[fetchpriority=low]'))
  assert.deepEqual(new Set(requests), new Set(assets))
  assert.equal(documents, 2)
})
