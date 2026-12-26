# 社交登录部署与操作

## 升级准备

V119 为现有 GitHub 登录保留 `github` 实例和历史身份，增加配置版本、保护引用和绑定索引。
升级前备份数据库，较大的 `user_rel` 表需要预留建索引和 DDL 锁等待时间。
保留 Spring Security 的 GitHub 客户端配置。已部署客户端仍由部署环境维护凭据和回调，
后台可验证、启停和调整其按钮。只有原有 GitHub 流程支持跨域中转。

升级到 V120 后，进入「后台管理 → 运营 → 社交登录」，在「公开 HTTPS 回调域名」中填写
`https://btn.example.org` 并保存。允许显式端口，不能包含路径、参数和片段。反向代理须保留外部协议、
主机和端口。托管登录、绑定和测试均从该来源发起。保存后立即对所有节点生效，变更前请同步更新
各平台的回调地址。尚未在后台保存时兼容旧环境变量 `SPARKLE_SOCIAL_ORIGIN`。

新版本的客户端密钥和目录密码明文存入数据库，管理 API 不回显。限制数据库和备份访问权限。
新安装无需主密钥。V119 的旧密文只在读取时使用原 `SPARKLE_SOCIAL_MASTER_KEY` 解密。
如需移除旧密钥，先保存并发布新版本再切换。没有旧密钥时需重新输入凭据。回滚到旧密文版本仍需原密钥。
迁移仅追加列，不批量改写历史凭据。多节点部署应先升级全部节点再保存新配置。

| 环境变量 | 设置 |
| --- | --- |
| `SPARKLE_SOCIAL_ALLOWED_ORIGINS` | 逗号分隔的额外可信来源，例如 `https://forum.example.org,ldaps://directory.example.org:636`。精确匹配协议、主机和显式端口，不支持通配符。自建 OAuth、发现文档、JWKS 和目录服务涉及的来源均需配置 |

内置平台的标准 HTTPS 主机已列入代码白名单。自定义端点不能包含用户信息、查询串或片段。
仅允许受信任的身份服务，配合网络出站限制。不要把凭据放入普通字段或图标地址。
图标由浏览器加载，建议使用自有 HTTPS 资源。品牌图标使用 [Font Awesome Free](https://fontawesome.com/license/free)（CC BY 4.0）。

## 添加与切换

1. 管理员打开「后台管理 → 运营 → 社交登录」，添加或复制登录方式。同一供应商可以有多个实例。
   选择独立标识和回调路径，如 `/auth/callback/forum-east` 与 `/auth/callback/forum-west`。
   将界面显示的完整回调 URL 登记到对应客户端。复制不会带出原密钥。
2. 保存草稿后，使用最近五分钟内登录的管理员会话验证。浏览器必须回到同一站点和会话。
   验证成功只标记这个版本，不绑定管理员，不开放登录。发布后再开启开关。
3. 在「设置 → 登录方式」绑定本人的外部身份。不同实例的同名账号独立，邮箱相同不会合并。
   如需开放新用户注册，启用该实例的注册选项并先配置 SMTP。新身份需验证邮箱，验证码十分钟有效且只能提交一次。
4. 在启用列表用上下箭头调整顺序，编辑名称、图标、背景色和文字颜色。颜色使用六位十六进制 RGB。
5. 停用前查看可能失去登录入口的人数，并用另一个已绑定的有效实例重新登录管理员账户。
   管理员不能关闭最后一个入口。策略行锁和数据库外键保护并发切换。
   解绑同样需要近期通过其他有效身份登录，成功后撤销会话。注销再授权在「账户注销」中单独发起。
6. 更新凭据时保存新版本，留空沿用上一版本。先验证新版本，停用实例后再发布并启用。
   需要回滚时同样停用，重新发布已验证的历史版本。迁移身份来源、客户端、回调或识别字段时请新建实例。
   只有停用且没有绑定的实例才能归档，原标识与回调路径保留。

## 协议设置

| 类型 | 配置要点 |
| --- | --- |
| GitHub、Discord、X、Facebook、微信、QQ、爱发电 | 从预设开始，核对应用类型、权限和回调域名。微信使用网站扫码登录。登录不自动授予会员权益 |
| Google、Microsoft、Telegram | 使用 OpenID Connect，验证签名、签发者、受众、时效和 nonce。Microsoft 通用租户按令牌租户校验签发者 |
| [Flarum OAuth Provider](https://docs.flarum.org/extensions/oauth-provider/) | 填写论坛签发者，核对自动填入的端点或使用发现功能。此登录与 Sparkle 论坛资料同步各自独立 |
| OAuth 2.0 | 设置授权、令牌、用户信息端点及范围，选择 Basic 或 POST 和 PKCE。识别字段支持 `data.id` 等路径 |
| OpenID Connect | 设置 issuer、JWKS 和含 openid 的范围。支持 RS256 和 ES256。默认使用签名令牌中的 sub，自定义时只选不可变、唯一且不可由用户修改的标识 |
| Steam、OpenID 2.0 | 配置固定提供者端点和可信 claimed_id 前缀，服务端向该端点确认断言。仅支持此固定提供者模式 |
| LDAP / AD | 使用 LDAPS 或强制 StartTLS。设置搜索基准、绑定 DN、密码、含 `{0}` 的过滤器及稳定属性（如 entryUUID 或 objectGUID）。可限制 memberOf 组。目录证书须受 JVM 信任 |

## 运维和验证

任务中心每十分钟检查已启用入口的连通性，不自动关闭入口。探测不代表凭据或上游权限仍然有效。
绑定变更通过站内信通知。故障时优先检查回调域名、白名单和客户端设置。
如所有入口因外部故障不可访问，先确认部署的 GitHub 客户端有效且管理员已绑定该实例，
备份数据库后在维护窗口由数据库管理员执行以下恢复操作，再用无痕窗口验证。无需删除任何用户绑定。

```sql
BEGIN;
SELECT singleton FROM social_login_policy FOR UPDATE;
UPDATE social_login_provider SET enabled = true, allow_login = true
 WHERE instance_key = 'github' AND archived_at IS NULL AND active_version IS NOT NULL;
UPDATE social_login_policy SET protected_provider =
 (SELECT id FROM social_login_provider WHERE instance_key = 'github' AND usable)
 WHERE singleton;
COMMIT;
```

公开入口为 `GET /api/ui/social-login`。管理 API 位于 `/api/admin/social-login` 和其 `configs` 子路径。
本人绑定与注册接口位于 `/api/ui/login-bindings` 和 `/api/ui/social-registration`。写操作使用浏览器会话和 CSRF。
回调只消费一次，在途请求不能用于其他会话、实例或回调路径。

浏览器回归使用独立测试数据库、Redis 和 `runAdminBrowserTest`，禁止在生产环境启用测试应用。
使用本地 TLS 测试时，`SPARKLE_ADMIN_TEST_KEYSTORE` 指向含 127.0.0.1 SAN 私钥和受信证书条目的
PKCS12 文件，密码与临时测试数据库密码一致。在后台设置测试来源 `https://127.0.0.1:17799`，
额外允许 `https://127.0.0.1:17800,ldaps://127.0.0.1:17801`。在 frontend 目录执行
`node scripts/test-social-flow.mjs` 和 `node scripts/test-social-browser.mjs`。
如需同时测试邮箱注册，先在隔离环境将 SMTP 配为 127.0.0.1 端口 17802，关闭 SMTP 加密和认证，
发件地址使用 test@example.org。设置 `SPARKLE_TEST_LOCAL_SMTP=true` 后运行流程脚本，邮件仅在本机内存中接收。
这些用例会写入测试实例与绑定。上线前仍需使用各平台实际应用测试同意、拒绝、过期、撤销和回调地址。
