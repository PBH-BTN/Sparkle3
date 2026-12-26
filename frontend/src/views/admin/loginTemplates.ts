type Fields = Record<string, string>

function oauth(authorization: string, token: string, userinfo: string, scope: string, subject = 'id'): Fields {
  return { authorization, token, userinfo, scope, subject, auth: 'post', pkce: 'true' }
}

function oidc(issuer: string, authorization: string, token: string, jwks: string): Fields {
  return { ...oauth(authorization, token, '', 'openid profile email', 'sub'), issuer, jwks, auth: 'basic' }
}

export const templates: Record<string, Fields> = {
  GITHUB: oauth('https://github.com/login/oauth/authorize', 'https://github.com/login/oauth/access_token', 'https://api.github.com/user', 'read:user'),
  MICROSOFT: { ...oidc('https://login.microsoftonline.com/common/v2.0', 'https://login.microsoftonline.com/common/oauth2/v2.0/authorize',
    'https://login.microsoftonline.com/common/oauth2/v2.0/token', 'https://login.microsoftonline.com/common/discovery/v2.0/keys'), auth: 'post' },
  GOOGLE: oidc('https://accounts.google.com', 'https://accounts.google.com/o/oauth2/v2/auth', 'https://oauth2.googleapis.com/token',
    'https://www.googleapis.com/oauth2/v3/certs'),
  DISCORD: oauth('https://discord.com/oauth2/authorize', 'https://discord.com/api/oauth2/token', 'https://discord.com/api/users/@me', 'identify'),
  TELEGRAM: { ...oidc('https://oauth.telegram.org', 'https://oauth.telegram.org/auth', 'https://oauth.telegram.org/token',
    'https://oauth.telegram.org/.well-known/jwks.json'), scope: 'openid profile' },
  X: { ...oauth('https://x.com/i/oauth2/authorize', 'https://api.x.com/2/oauth2/token', 'https://api.x.com/2/users/me',
    'users.read tweet.read', 'data.id'), auth: 'basic' },
  FACEBOOK: oauth('https://www.facebook.com/dialog/oauth', 'https://graph.facebook.com/oauth/access_token',
    'https://graph.facebook.com/me', 'public_profile'),
  WECHAT: { ...oauth('https://open.weixin.qq.com/connect/qrconnect', 'https://api.weixin.qq.com/sns/oauth2/access_token', '', 'snsapi_login', 'openid'), pkce: 'false' },
  QQ: { ...oauth('https://graph.qq.com/oauth2.0/authorize', 'https://graph.qq.com/oauth2.0/token', 'https://graph.qq.com/oauth2.0/me', 'get_user_info', 'openid'), pkce: 'false' },
  AFDIAN: { ...oauth('https://afdian.com/oauth2/authorize', 'https://afdian.com/api/oauth2/access_token', '', 'basic', 'data.user_id'), pkce: 'false' },
  STEAM: { authorization: 'https://steamcommunity.com/openid/login', prefix: 'https://steamcommunity.com/openid/id/', subject: 'claimed_id' },
  FLARUM: oidc('', '', '', ''),
  OAUTH2: oauth('', '', '', ''),
  OIDC: oidc('', '', '', ''),
  OPENID2: { authorization: '', prefix: '', subject: 'claimed_id' },
  LDAP: { authorization: '', base: '', bind: '', filter: '(uid={0})', subject: 'entryUUID', group: '' },
}

export const brands: Record<string, string> = {
  GITHUB: 'GitHub', MICROSOFT: 'Microsoft', GOOGLE: 'Google', DISCORD: 'Discord', TELEGRAM: 'Telegram',
  X: 'X', FACEBOOK: 'Facebook', STEAM: 'Steam', FLARUM: 'Flarum', QQ: 'QQ',
  OAUTH2: 'OAuth 2.0', OIDC: 'OpenID Connect', OPENID2: 'OpenID 2.0', LDAP: 'LDAP / Active Directory',
}
