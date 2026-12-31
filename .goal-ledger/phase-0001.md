# phase-0001 — AdminClient path encoding, GatewayUrl hardening & backup restore validation (C-05, C-06, C-01)

- Status: done
- Owner: executor
- Depends on: none
- Goal: Eliminate cross-plane URL path traversal in `AdminClient` (C-05), fix `GatewayUrl` cleartext-warning bypasses & `localhost.*` HTTP downgrade (C-06), and validate restored backup fields + normalize fingerprints + add restore rotation reminder (C-01, C-04).
- Done when: `AdminClient` builds every URL with `HttpUrl.Builder.addPathSegment()`/`addQueryParameter()` and rejects IDs containing `/`, `\`, or `..`, `GatewayUrl` parses strictly via `toHttpUrlOrNull()` (stripping userinfo/query, fixing `127.*` & `localhost.*`), `ConnectionForm` warns when CF-Access headers are configured over `http://`, `CompanionBackupCodec.phonesIn()` validates URLs/headers/pins/`readUpTo` and `Tls.apply` calls `normalizeFingerprint`, `BackupScreen` shows a restore-time key-rotation reminder, and unit tests cover every fix.
- Pattern to follow: `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/AdminClient.kt:1-98`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/GatewayUrl.kt:1-55`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/data/CompanionBackupCodec.kt:105-131`

## Context
- Note: Do NOT touch `backup/`, `updater/`, or `design/` in this repo — they are synced from `lazy-droid-sms` by the planner via `scripts/copy-shared.sh` before this phase starts.
- C-05: `AdminClient` currently raw-interpolates `id` into `"keys/$id"`, `"webhooks/$id"`, `"messages/$id"`, and `"stats?range=$range"`. Replace path construction with a helper using `HttpUrl.Builder` (`baseUrl.toHttpUrl().newBuilder().addPathSegment("api").addPathSegment("v1")` + `addPathSegment(...)` + `addQueryParameter(...)`). Also add a `safeId(id: String): String` guard rejecting blank IDs or IDs containing `/`, `\`, or `..` (throwing `IllegalArgumentException` or `IOException` before sending any request). Apply to `Connection.request(url: HttpUrl)` (add overload or update callers in `AdminClient` and `GatewayClient`).
- C-06:
  1. `GatewayUrl.normalize(input)`: fix `url.startsWith("localhost")` so it checks host boundary (e.g. `localhost`, `localhost:...`, `localhost/...`, NOT `localhost.example.com`!). Parse strictly with `toHttpUrlOrNull()`, reject URLs with non-empty `username` or `password` (`userinfo@`), strip query parameters and fragments, and preserve path cleanly (dropping trailing `/api/v1`).
  2. `GatewayUrl.isUnencrypted(normalized)`: parse via `toHttpUrlOrNull()` and return `parsed.scheme == "http" && !isLoopbackHost(parsed.host)` where `isLoopbackHost` checks `host == "localhost" || host == "::1"` or valid IPv4 `127.0.0.0/8` (never `host.startsWith("127.")` on DNS names like `127.example.com`!).
  3. In `ConnectionForm.kt` (where cleartext warning is displayed): if `GatewayUrl.isUnencrypted(...)` and CF-Access client ID or secret is non-blank, mention that Cloudflare Access credentials also cross the network unencrypted (or update the existing unencrypted warning text when Access fields are filled).
- C-01 (and C-04 dead `normalizeFingerprint`):
  1. In `Tls.kt`: call `normalizeFingerprint(pinnedSha256)` when applying a pin so uncolonized/lowercase pins from backups match properly.
  2. In `CompanionBackupCodec.kt` (`phonesIn`): validate every restored phone: normalize `baseUrl` via `GatewayUrl.normalize()` (reject null), check `apiKey` is non-blank and matches `sendable(apiKey)` (no control/header-breaking chars), validate `accessClientId`/`accessClientSecret` with `sendable(...)` if present, validate `pinnedSha256` via `Tls.normalizeFingerprint(...)` if present (reject invalid fingerprint), and validate `readUpTo` size cap (e.g. `<= 10_000` entries) and phone names via `Phones.problem(...)` (check `PhoneStore.kt` / `Phones.kt` for exact signature).
  3. In `BackupScreen.kt`: in the restore confirmation dialog, add a concise reminder that restoring brings back the backup's API keys and Cloudflare Access secrets, and if the backup file was stored in a shared or cloud-synced folder, rotate those keys/tokens afterwards.
- Run Gradle with `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`.

## Scope
- In: `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/AdminClient.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/Connection.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/GatewayUrl.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/Tls.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/data/CompanionBackupCodec.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/ui/ConnectionForm.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/ui/BackupScreen.kt`, `app/src/test/java/io/github/jpbaking/smsgateway/companion/`
- Out: `backup/`, `updater/`, `design/`, `shared-commit.txt`

## Sub-tasks
1. [done] Refactor `AdminClient.kt` (and add `HttpUrl` overload on `Connection.request`) to build every URL via `HttpUrl.Builder.addPathSegment()` / `addQueryParameter()` and reject IDs containing `/`, `\`, or `..` before sending — done when: a unit test proves `deleteMessage("../keys/k1")` is rejected without sending `DELETE /api/v1/keys/k1`.
2. [done] Harden `GatewayUrl.normalize` and `GatewayUrl.isUnencrypted` in `GatewayUrl.kt` using `toHttpUrlOrNull()`, rejecting `userinfo@`, stripping query/fragment, checking host boundary on `localhost` and real IPv4 `127.0.0.0/8` loopback, and expand the cleartext warning in `ConnectionForm.kt` when CF-Access credentials are set on `http://` — done when: unit tests confirm `localhost.example.com` gets `https://`, `http://127.example.com` is unencrypted, and `http://localhost:pass@evil.com` is rejected/warned.
3. [done] Wire `Tls.normalizeFingerprint` into `Tls.apply` (`Tls.kt`), validate all restored fields (`baseUrl`, `apiKey`, Access secrets, `pinnedSha256`, `readUpTo` bounds) in `CompanionBackupCodec.phonesIn`, and add the restore-time rotation reminder in `BackupScreen.kt` — done when: unit tests confirm malformed restored URLs, CRLF keys, and bad fingerprints throw `BackupException`, and lowercase/uncolonized pins match.

## Verify
```sh
ANDROID_HOME=/opt/homebrew/share/android-commandlinetools ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

## Escalate when
- Any existing unit test depends on `GatewayUrl.normalize` preserving query strings or userinfo → stop, set `Status: needs-human — reason: existing GatewayUrl test conflict`
- A file in `backup/`, `updater/`, or `design/` needs edits → stop, set `Status: needs-human — reason: shared module change required`

## Log
- (append-only, one line per event)
- sub-task 1: AdminClient builds every URL from HttpUrl path segments and query parameters; safeId() refuses blank IDs, ".", and IDs with "/", "\" or ".." before any request; Connection got url() and an HttpUrl overload of request(); GatewayClient.kt is not in Scope: In, so it keeps the String overload (its paths are constants and numbers)
- sub-task 2: GatewayUrl parses with toHttpUrlOrNull(), refuses userinfo, drops query and fragment, checks the host boundary of localhost and real 127.0.0.0/8; ConnectionForm adds the Cloudflare Access credentials to the http:// warning (unencryptedWarning()). normalize() now returns the canonical form of the address (host in lowercase, no default port)
- sub-task 3: Tls.apply normalizes the pin (one that is no fingerprint pins nothing, so only system trust is left); phonesIn cleans up and checks address, keys, Access credentials, pin, read states (up to 10,000) and names (Phones.problem); restoredPhones compares normalized addresses, so a phone keeps its admin login; BackupScreen has the rotation reminder
- phase verification passed; phase done

## Evidence
- (append-only: command → observed result)
- sub-task 1: `./gradlew :app:testDebugUnitTest --tests "*AdminClientTest" --tests "*GatewayClientTest"` → BUILD SUCCESSFUL; AdminClientTest 11 tests, GatewayClientTest 7 tests, 0 failures. `an ID never becomes another address` calls deleteMessage("../keys/k1") and six other methods with bad IDs: all throw, 0 requests sent
- sub-task 2: `./gradlew :app:testDebugUnitTest --tests "*GatewayUrlTest"` → BUILD SUCCESSFUL, 12 tests, 0 failures: localhost.example.com gets https://, http://127.example.com is unencrypted, http://localhost:pass@evil.com is refused. (A first run stopped before compiling, because ANDROID_HOME was not set in that shell.)
- sub-task 3: `./gradlew :app:testDebugUnitTest --tests "*CompanionBackupCodecTest" --tests "*TlsPinningTest"` → BUILD SUCCESSFUL; 9 and 11 tests, 0 failures: malformed addresses, CRLF in keys and bad fingerprints throw BackupException, and a lowercase pin without colons is accepted over real HTTPS. The reminder text has no unit test; it is compiled and linted only
- Verify: `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` → exit 0, BUILD SUCCESSFUL in 24s; 82 tests, 0 failures, 0 skipped; lint 0 errors, 13 warnings
