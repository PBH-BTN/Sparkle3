import { chromium, expect } from '@playwright/test'
import { createServer } from 'node:https'
import { createServer as createTcpServer } from 'node:net'
import { createServer as createTlsServer } from 'node:tls'
import { readFile } from 'node:fs/promises'
import { randomUUID, createHash, generateKeyPairSync, sign } from 'node:crypto'

const base = 'https://127.0.0.1:17799'
const issuer = 'https://127.0.0.1:17800'
const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 })
const key = 'oidc-' + randomUUID().slice(0, 8)
const client = randomUUID()
const secret = randomUUID()
const grants = new Map()
const encode = data => Buffer.from(JSON.stringify(data)).toString('base64url')
let subject = 'fixture-identity'
let badNonce = false
const tls = {
  pfx: await readFile(process.env.SPARKLE_ADMIN_TEST_KEYSTORE),
  passphrase: process.env.SPARKLE_ADMIN_TEST_PASSWORD,
}
// One local LDAP entry. Keep all fixture messages below the short BER length limit.
function field(tag, ...parts) {
  const bytes = Buffer.concat(parts.map(part => Buffer.from(part)))
  if (bytes.length > 127) throw new Error('LDAP test message too large')
  return Buffer.concat([Buffer.from([tag, bytes.length]), bytes])
}
const dn = 'uid=test,dc=test'
const success = field(10, [0])
const ldap = createTlsServer(tls, socket => {
  socket.on('data', request => {
    const offset = request[1] < 128 ? 2 : 2 + (request[1] & 127)
    const id = request.subarray(offset, offset + 3)
    const op = request[offset + 3]
    const done = tag => socket.write(field(48, id, field(tag, success, field(4), field(4))))
    if (op === 99) {
      const attr = field(48, field(4, 'entryUUID'), field(49, field(4, subject)))
      socket.write(field(48, id, field(100, field(4, dn), field(48, attr))))
      done(101)
    } else if (op === 96 && request.includes(dn) && request.includes(secret)) {
      done(97)
    } else socket.end()
  })
})
if (process.env.SPARKLE_SOCIAL_ALLOWED_ORIGINS?.includes('ldaps://127.0.0.1:17801')) {
  await new Promise(resolve => ldap.listen(17801, '127.0.0.1', resolve))
}
let verificationCode
const smtp = createTcpServer(socket => {
  socket.setEncoding('utf8')
  socket.write('220 localhost SMTP ready\r\n')
  let body = ''
  let data = false
  socket.on('data', chunk => {
    if (data) {
      body += chunk
      if (!body.endsWith('\r\n.\r\n')) return
      const payload = body.split('\r\n\r\n').slice(1).join('\r\n\r\n')
      const decoded = /transfer-encoding: base64/i.test(body)
        ? Buffer.from(payload, 'base64').toString() : payload.replace(/=\r\n/g, '')
      verificationCode = decoded.match(/Verification code: (\d{6})/)?.[1]
      data = false
    } else if (chunk.startsWith('DATA')) {
      data = true
      return socket.write('354 Continue\r\n')
    } else if (chunk.startsWith('QUIT')) return socket.end('221 Bye\r\n')
    socket.write('250 OK\r\n')
  })
})
if (process.env.SPARKLE_TEST_LOCAL_SMTP === 'true') {
  await new Promise(resolve => smtp.listen(17802, '127.0.0.1', resolve))
}
const server = createServer(tls, async (req, res) => {
  const { pathname, searchParams } = new URL(req.url, issuer)
  res.setHeader('Content-Type', 'application/json')
  if (pathname === '/openid') {
    if (req.method === 'POST') {
      let body = ''
      for await (const chunk of req) body += chunk
      const valid = new URLSearchParams(body).get('openid.mode') === 'check_authentication'
      return res.end('is_valid:' + valid)
    }
    const target = new URL(searchParams.get('openid.return_to'))
    if (target.origin !== base) return res.writeHead(400).end()
    const signed = {
      op_endpoint: issuer + '/openid', return_to: target.href, assoc_handle: 'test',
      response_nonce: new Date().toISOString().split('.')[0] + 'Z' + randomUUID(),
      claimed_id: issuer + '/id/12345678901234567', identity: issuer + '/id/12345678901234567',
    }
    for (const [k, v] of Object.entries({ ...signed, mode: 'id_res', ns: 'http://specs.openid.net/auth/2.0',
      signed: Object.keys(signed).join(','), sig: 'test' })) target.searchParams.set('openid.' + k, v)
    return res.writeHead(302, { Location: target.href }).end()
  }
  if (pathname === '/profile' && req.headers.authorization === 'Bearer ' + client) {
    return res.end(JSON.stringify({ data: { id: subject } }))
  }
  if (pathname === '/auth') {
    const code = randomUUID()
    const target = new URL(searchParams.get('redirect_uri'))
    if (target.origin !== base || searchParams.get('client_id') !== client) return res.writeHead(400).end()
    grants.set(code, searchParams)
    target.searchParams.set('code', code)
    target.searchParams.set('state', searchParams.get('state'))
    return res.writeHead(302, { Location: target.href }).end()
  }
  if (pathname === '/keys') return res.end(JSON.stringify({ keys: [
    { ...publicKey.export({ format: 'jwk' }), kid: 'local', alg: 'RS256', use: 'sig' },
  ] }))
  if (pathname === '/token') {
    let body = ''
    for await (const chunk of req) body += chunk
    const params = new URLSearchParams(body)
    const grant = grants.get(params.get('code'))
    grants.delete(params.get('code'))
    if (!grant || params.get('client_secret') !== secret ||
      createHash('sha256').update(params.get('code_verifier')).digest('base64url') !== grant.get('code_challenge')) {
      return res.writeHead(401).end()
    }
    if (grant.get('scope') === 'profile') return res.end(JSON.stringify({ access_token: client }))
    const now = Math.floor(Date.now() / 1000)
    const input = encode({ alg: 'RS256', kid: 'local' }) + '.' +
      encode({ iss: issuer, sub: subject, aud: client, iat: now, exp: now + 300, nonce: badNonce ? 'other' : grant.get('nonce') })
    return res.end(JSON.stringify({ id_token: input + '.' + sign('sha256', Buffer.from(input), privateKey).toString('base64url') }))
  }
  return res.writeHead(404).end()
})
await new Promise(resolve => server.listen(17800, '127.0.0.1', resolve))
const browser = await chromium.launch()
const context = await browser.newContext({ ignoreHTTPSErrors: true })
const page = await context.newPage()
page.setDefaultTimeout(10000)
try {
  const response = await context.request.get(base + '/__admin-test/login?role=admin', { maxRedirects: 0 })
  expect(response.status()).toBe(302)
  expect((await context.cookies()).some(c => c.name === 'sparkle-admin-test-role')).toBeTruthy()
  await page.goto(base + '/admin/social-login', { waitUntil: 'networkidle' })
  async function api(path, method = 'GET', data) {
    const token = (await context.cookies()).find(c => c.name === 'XSRF-TOKEN')?.value
    const result = await context.request.fetch(base + '/api/' + path, {
      method, data, maxRedirects: 0, headers: { 'X-XSRF-TOKEN': decodeURIComponent(token ?? '') },
    })
    expect(result.status(), method + ' ' + path).toBeLessThan(300)
    return result
  }
  const configs = 'admin/social-login/configs'
  if (ldap.listening) {
    const instance = 'directory-' + randomUUID().slice(0, 8)
    const settings = { authorization: 'ldaps://127.0.0.1:17801', base: 'dc=test', filter: '(uid={0})', subject: 'entryUUID' }
    await api(configs, 'POST', { key: instance, type: 'LDAP', name: 'Directory', callback: '/auth/callback/' + instance, settings })
    await api(configs + '/' + instance + '/1/verify', 'POST')
    await page.goto(base + '/login/social/' + instance, { waitUntil: 'networkidle' })
    await page.locator('input[autocomplete=username]').fill('test')
    await page.locator('input[type=password]').fill(secret)
    await page.locator('button[type=submit]').click()
    await page.waitForURL(base + '/admin/social-login')
    await api(configs + '/' + instance, 'DELETE')
    console.log('PASS directory bind over TLS')
  }
  for (const type of ['OAUTH2', 'OPENID2', 'STEAM']) {
    const instance = type.toLowerCase() + '-' + randomUUID().slice(0, 8)
    const settings = type === 'OAUTH2'
      ? { authorization: issuer + '/auth', token: issuer + '/token', client, scope: 'profile',
          userinfo: issuer + '/profile', subject: 'data.id' }
      : { authorization: issuer + '/openid', prefix: issuer + '/id/', subject: 'claimed_id' }
    await api(configs, 'POST', { key: instance, type, name: type, callback: '/auth/callback/' + instance, secret, settings })
    await api(configs + '/' + instance + '/1/verify', 'POST')
    await page.goto(base + '/login/social/' + instance, { waitUntil: 'networkidle' })
    expect(new URL(page.url()).pathname, type).toBe('/admin/social-login')
    await api(configs + '/' + instance + '/1/publish', 'PUT')
    await api(configs + '/' + instance, 'DELETE')
    console.log('PASS local provider', type)
  }
  const version = await (await api(configs, 'POST', {
    key, name: key, type: 'OIDC', secret, callback: '/auth/callback/' + key,
    settings: { client, issuer, scope: 'openid', subject: 'sub', token: issuer + '/token', jwks: issuer + '/keys',
      authorization: issuer + '/auth', registration: 'true' },
  })).json()
  const config = configs + '/' + key + '/' + version
  const start = () => page.goto(base + '/login/social/' + key, { waitUntil: 'networkidle' })
  await api(config + '/verify', 'POST')
  await start()
  expect(new URL(page.url()).pathname).toBe('/admin/social-login')
  await api(config + '/publish', 'PUT')
  await api('admin/social-login/' + key + '/enabled?enabled=true', 'PUT')
  await api('ui/login-bindings/' + key, 'POST')
  await start()
  expect(new URL(page.url()).pathname).toBe('/user/settings/login-methods')
  console.log('PASS verify, publish, enable and bind')
  await context.clearCookies()
  await page.goto(base + '/login', { waitUntil: 'networkidle' })
  await page.getByRole('button', { name: new RegExp(key) }).click()
  await page.waitForURL(base + '/')
  expect((await (await api('ui/session')).json()).user.id.toString()).toBe('90001')
  console.log('PASS sign-in without fixture identity')
  const initial = await (await api('ui/social-login')).json()
  const chosen = initial.find(b => b.key === key)
  const reordered = [{ ...chosen, backgroundColor: '#123456', textColor: '#ffffff' },
    ...initial.filter(b => b.key !== key)]
  await api('admin/social-login/buttons', 'PUT', reordered)
  try {
    const current = await (await api('ui/social-login')).json()
    expect(current[0].key).toBe(key)
    expect(current[0].backgroundColor).toBe('#123456')
    expect(current[0].textColor).toBe('#ffffff')
    const token = (await context.cookies()).find(c => c.name === 'XSRF-TOKEN')
    const deny = await context.request.put(base + '/api/admin/social-login/' + key + '/enabled?enabled=false',
      { headers: { 'X-XSRF-TOKEN': decodeURIComponent(token.value) } })
    expect(deny.status()).toBe(409)
    console.log('PASS custom button order, colors and sign-in fallback guard')
  } finally {
    await api('admin/social-login/buttons', 'PUT', initial)
  }
  await context.clearCookies()
  badNonce = true
  await start()
  expect(new URL(page.url()).pathname).toBe('/oauth/error')
  console.log('PASS invalid nonce rejected')
  badNonce = false
  subject = 'new-identity'
  await start()
  expect(new URL(page.url()).pathname).toBe('/register')
  await expect(page.locator('input').first()).toBeVisible()
  console.log('PASS new identity registration form')
  if (smtp.listening) {
    const fields = page.locator('form input')
    await fields.nth(0).fill('User' + randomUUID().slice(0, 8))
    await fields.nth(1).fill(key + '@example.org')
    const sent = page.waitForResponse(r => r.url().endsWith('/social-registration/verify'))
    await page.locator('.arco-input-group button').click()
    expect((await sent).ok()).toBeTruthy()
    expect(Boolean(verificationCode)).toBeTruthy()
    await fields.nth(2).fill(verificationCode)
    const completed = page.waitForResponse(r => r.url().endsWith('/social-registration/complete'))
    await page.locator('button[type=submit]').click()
    expect((await completed).ok()).toBeTruthy()
    await page.waitForURL(base + '/')
    const account = (await (await api('ui/session')).json()).user.id
    expect(account.toString()).not.toBe('90001')
    await context.clearCookies()
    await start()
    expect((await (await api('ui/session')).json()).user.id).toBe(account)
    console.log('PASS email verification, account creation and repeat sign-in')
  }
} finally {
  await browser.close()
  server.close()
  if (smtp.listening) smtp.close()
  if (ldap.listening) ldap.close()
}
