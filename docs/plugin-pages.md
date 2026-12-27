# Signed-in plugin pages

A plugin opts in by implementing `UserPagePlugin`. The host discovers enabled instances and lists their localized navbar entries at `GET /api/ui/plugins`. The default browser route is `/plugins/{id}`. An optional segment is passed to the embedded page as its URL fragment. A plugin can return a moderator entry segment via `moderatorPage()`. This grants no server permissions.

Only install trusted JARs. All packaged assets below the plugin UI root are readable by authenticated accounts at `/api/ui/plugins/{id}/assets/**`. Keep secrets out of bundles. Administrative endpoints still require their original authorization.

Send a same-origin message from the plugin frame to its parent with `{type: 'sparkle:plugin:action', id, action, input}`. Use a unique integer request ID and an alphanumeric or hyphenated action name. The parent uses the normal HTTP wrapper with CSRF and sends a JSON POST to `/api/ui/plugins/{id}/actions/{action}`. The response message carries the ID and either result or error status. Both frames must check origin and source. To switch subpages send `{action: 'navigate', input: '2026-12'}`.

The host refreshes the account, suspension and role flags on every action. Check the supplied Viewer inside the plugin for each operation. Plugins own write auditing and idempotency because read queries share the dispatcher. For charges call PointsService.spend inside the same host transaction as the corresponding mutation. A failed debit throws HTTP 409 and rolls the transaction back.

The same-origin WebSocket at `/api/ui/plugins/{id}/updates` broadcasts binary public updates to connected signed-in viewers. Never put account data or management actions in its payload. Use authenticated HTTP for private data. Include a revision and resync on reconnect or gaps. Disable broadcasts and close connections when unloading.

Rebuild Sparkle3 and publish the Java API via the Gradle wrapper's publishToMavenLocal task before building a plugin. The board plugin documents its own installation and schema.
