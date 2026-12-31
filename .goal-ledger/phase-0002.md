# phase-0002 — Network memory caps, credential eviction, lookalike-number guard & secret UI hygiene (C-07, C-09, C-08)

- Status: done
- Owner: executor
- Depends on: phase-0001
- Goal: Cap HTTP response & SSE buffer memory and evict forgotten admin credentials (C-07), guard against cross-country lookalike numbers in conversations (C-09), and keep all connection secrets out of `rememberSaveable` + set `FLAG_SECURE` on secret dialogs (C-08 / F-28).
- Done when: `Connection.kt` caps response bodies at 16 MiB and error bodies at 64 KiB, `GatewayClient.events` uses a bounded buffer (e.g. 256), `Remotes` evicts removed/forgotten phones (clearing `once`) when a phone or admin login is removed, `Conversations.key` compares full E.164 numbers when normalized E.164 is known and `ThreadScreen` visibly warns when the reply number differs from earlier messages in the thread, `ConnectionForm.rememberSecret` uses `remember` for `ConnectionKind.MESSAGES` too, secret-display dialogs use `SecureFlagPolicy.SecureOn`, and all tests + lint pass.
- Pattern to follow: `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/Connection.kt:69-95`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/GatewayClient.kt:62-95`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/manage/Remote.kt:195-211`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/sync/Conversations.kt:15-45`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/ui/ConnectionForm.kt:275-290`

## Context
- C-07:
  1. `Connection.kt`: replace unbounded `body?.string()` with a bounded read helper (`readUpTo(response.body, MAX_BODY_BYTES)` with `MAX_BODY_BYTES = 16 * 1024 * 1024` for normal responses, throwing `IOException("Response from gateway is too large")` if exceeded, and `MAX_ERROR_BYTES = 64 * 1024` inside `errorFor(response)`).
  2. `GatewayClient.kt`: replace `.buffer(Channel.UNLIMITED)` on line 93 with `.buffer(256)` (bounded SSE buffer; also cap individual SSE event data if needed).
  3. `Remote.kt` (`Remotes`): add `fun evict(phoneId: String)` (removes `all.remove(phoneId)` and clears its `once = null` / stops polling) and `fun retainOnly(activeIds: Set<String>)`, and wire eviction wherever a phone is forgotten or its admin login is cleared (inspect `Sessions.kt` and `manage/` callers to wire cleanly). Also check `PhoneStore.kt`'s `lost` false-positive bug if in scope — keep `PhoneStore.kt` out of scope unless needed for eviction.
- C-09:
  1. `Conversations.kt`: in `Conversations.key(address, normalized)`: when `normalized != null && normalized.startsWith("+")` (known E.164 with country code), return the full normalized E.164 digits with `+` (e.g. `"+639171234567"`, NOT `digits.takeLast(10)`) so `+19171234567` and `+639171234567` NEVER merge into the same conversation! Keep the last-10-digits fallback only when `normalized == null` (unknown country). Check existing `ConversationsTest.kt` to see how `key()` is tested and update/add tests covering two E.164 numbers from different countries with identical last 10 digits staying separate!
  2. `ThreadScreen.kt`: if `messages` in a thread contain more than one distinct raw `phoneNumber` (e.g. fallback non-E.164 thread where sender number changed), show a clear notice banner showing the exact `replyTo` number replies will go to.
- C-08 / F-28:
  1. `ConnectionForm.kt:280-282`: change `rememberSecret` to use `remember { mutableStateOf(start.orEmpty()) }` for BOTH `ConnectionKind.MESSAGES` and `ConnectionKind.MANAGE` so API keys and CF-Access secrets are never serialized into Android `savedInstanceState`.
  2. In `manage/Parts.kt:69` (the `Once` secret dialog inside `Dialogs(remote: Remote)`): add `securePolicy = SecureFlagPolicy.SecureOn` to its existing `DialogProperties` so newly shown secrets are excluded from screenshots/recents.
- Planner answers to escalation:
  1. Yes — update `ConversationsTest.kt:50` to pass `normalized = "+49301234567"` on both sides (since `Contacts.conversationKey` passes normalized E.164 when Android provides it, and `normalized == null` stays on the last-10-digits fallback so `one number written different ways` stays green).
  2. Accept that old 10-digit read marks stop matching new E.164 keys — no `ReadState` migration needed (old 10-digit marks can't distinguish lookalike country codes anyway, and baseline marks stay read).
  3. Yes — `manage/Parts.kt` replaces `manage/Dialogs.kt` in `Scope: In`; add `securePolicy = SecureFlagPolicy.SecureOn` on `manage/Parts.kt:69`.
  4. Do not add a streaming per-SSE-event byte cap below `okhttp-sse` in this phase.
- Run Gradle with `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`.

## Scope
- In: `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/Connection.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/api/GatewayClient.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/manage/Remote.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/manage/Parts.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/sync/Sessions.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/sync/Conversations.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/ui/ThreadScreen.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/ui/ConnectionForm.kt`, `app/src/main/java/io/github/jpbaking/smsgateway/companion/CompanionApp.kt`, `app/src/test/java/io/github/jpbaking/smsgateway/companion/`
- Out: `backup/`, `updater/`, `design/`, `shared-commit.txt`

## Sub-tasks
1. [done] Add 16 MiB response cap and 64 KiB error-body cap in `Connection.kt`, replace `Channel.UNLIMITED` with `.buffer(256)` in `GatewayClient.kt`, and add `Remotes.evict` / `retainOnly` in `Remote.kt` wired into phone-forget / admin-removal flows — done when: unit tests verify oversized response throws `IOException` and `Remotes.evict` clears cached credentials.
2. [done] Update `Conversations.key` in `Conversations.kt` to compare full E.164 when `normalized` is E.164 (keeping last-10-digits fallback when `normalized == null`), show a reply-number notice in `ThreadScreen.kt` when a thread has multiple distinct raw sender numbers, and add unit tests proving different country codes with identical last 10 digits stay separate — done when: `:app:testDebugUnitTest` passes with new conversation tests green.
3. [done] Change `rememberSecret` in `ConnectionForm.kt` to always use in-memory `remember`, and add `securePolicy = SecureFlagPolicy.SecureOn` to the `Once` dialog `DialogProperties` in `manage/Parts.kt` — done when: `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` passes cleanly.

## Verify
```sh
ANDROID_HOME=/opt/homebrew/share/android-commandlinetools ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

## Escalate when
- Changing `Conversations.key` for E.164 breaks an existing `ConversationsTest` or `ReadState` assumption → stop, set `Status: needs-human — reason: existing ConversationsTest conflict: <details>`
- Phone forget / admin removal is wired in a UI file outside `Scope: In` → stop, set `Status: needs-human — reason: eviction hook needed in <path>`

## Log
- (append-only, one line per event)
- sub-task 1: capped bodies (16 MiB, errors truncated at 64 KiB), SSE buffer 256 with trySendBlocking (plain trySend would drop texts when full), Remotes.evict/retainOnly wired through Sessions.state in CompanionApp
- sub-task 2: changed Conversations.key as written; an existing test broke, which is an escalation condition. Stopped before the ThreadScreen notice and new tests. The key change is kept, so that one test is red
- planner answer: (1) update ConversationsTest.kt:50 to pass normalized on both sides; (2) accept one-time unread reset for old 10-digit read marks without ReadState migration; (3) replaced manage/Dialogs.kt with manage/Parts.kt in Scope: In for SecureOn; (4) skip streaming SSE byte cap; returned phase-0002 and sub-task 2 to [todo] and resumed sub-low-comp-p2
- sub-task 2: resumed with the planner answers: ConversationsTest passes normalized on both sides, added 3 conversation tests, and ThreadScreen shows a notice with the exact reply number if the raw numbers differ
- sub-task 3: rememberSecret always uses remember (its kind parameter is gone), and the Once dialog in Parts.kt has SecureFlagPolicy.SecureOn

## Evidence
- (append-only: command → observed result)
- sub-task 1: `./gradlew :app:testDebugUnitTest --tests '*GatewayClientTest' --tests '*RemotesTest' --tests '*AdminClientTest' --tests '*GatewaySyncTest'` → BUILD SUCCESSFUL
- sub-task 2: `./gradlew :app:testDebugUnitTest --tests '*ConversationsTest'` → FAILED, 8 tests, 1 failure: ComparisonFailure at ConversationsTest.kt:50, expected 9301234567 but was +49301234567
- phase Verify: not run, as the phase stopped at sub-task 2
- sub-task 2: `./gradlew --parallel :app:testDebugUnitTest` → BUILD SUCCESSFUL, 94 tests, 0 failures (ConversationsTest 11)
- sub-task 3 and phase Verify: `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` → BUILD SUCCESSFUL, 94 tests, 0 failures, lint 0 errors and 13 warnings
