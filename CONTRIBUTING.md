# Contributing

Bug reports, fixes and ideas are welcome. Open an [issue](https://github.com/LazyDroidSMS/lds-companion/issues) before you
start on something big. For security problems, please use a
[private advisory](https://github.com/LazyDroidSMS/lds-companion/security/advisories/new) instead.

## Build

You need **JDK 25** and the **Android SDK**. Android Studio installs the SDK and can download the JDK.

```sh
./gradlew assembleDebug                      # APK in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest lintDebug        # unit tests and Android's own checks
```

Debug builds install as a separate app next to a release build. CI attaches one to every pull request.

```
app/src/main/java/io/github/jpbaking/smsgateway/companion/
├── CompanionApp.kt      app-wide singletons; connects only while the app is visible
├── api/                 OkHttp clients for the gateway API with its event stream and for the admin API, certificate pinning
├── sync/                one session for each phone: connection, message store, conversations, SIM choice for replies
├── contacts/            contact names and photos, contact search
├── data/                the saved phones (encrypted), and what has been read on each
├── manage/              the screens that use the admin API of a phone
└── ui/                  Jetpack Compose screens
```

The [API](https://github.com/LazyDroidSMS/lazy-droid-sms/blob/main/docs/api.md) and the
[user guide](https://github.com/LazyDroidSMS/lazy-droid-sms/blob/main/docs/companion.md) belong to LazyDroidSMS. The **?**
buttons open the guide by file name and heading: look for `openHelp(...)`.

**Don't change anything in `design/`, `backup/` and `updater/` here.** They are shared with LazyDroidSMS, and these folders
are copies. Their home is [there](https://github.com/LazyDroidSMS/lazy-droid-sms). After a change is merged, its
`scripts/copy-shared.sh` copies them here. CI compares the two, so a change made only here fails.

The application ID, the package names and the names of backup files come from the former name of the project. They have to
stay: with another application ID, Android would see another app, and nobody could update.

## Guidelines

- **Android 9 (API 28) is the minimum.** Test on it and on the newest version, and say in the pull request what you tested.
- **Never store secrets in plaintext.** `SecretBox` encrypts them.
- **Always do both looks**, dark and light. Colors come from `design/` and nowhere else.
- **No background service.** The app connects only while it's open.
- **Never the wrong phone.** Screens get the `Session` they were opened for, and never ask for "the phone in use" when they
  send something.

## Releases (maintainers)

Push a version tag. The release workflow builds a signed APK, checks which key signed it, and publishes it with its checksum
and a proof of where it was built. To check that: `gh attestation verify lds-companion-*.apk -R LazyDroidSMS/lds-companion`.
The versions are apart from those of LazyDroidSMS.

| Tag | Published as |
| --- | --- |
| `v1.5.0-beta.1` | Pre-release |
| `v1.5.0` | Full release |

To test the signing without publishing, start the workflow by hand: `gh workflow run release.yml`.

Versions up to 1.4.0 look for updates in the repository of LazyDroidSMS. So each release there brings the newest release of
this app along. Publish here first if both are due.

### The signing key

Android installs an update only if it has the same signature as the installed app. This app comes from the repository of
LazyDroidSMS, so it's signed with the same key. How to add it is
[described there](https://github.com/LazyDroidSMS/lazy-droid-sms/blob/main/CONTRIBUTING.md#one-time-signing-setup). These
repository secrets hold a copy for the workflow: `SIGNING_KEYSTORE_BASE64`, `SIGNING_KEYSTORE_PASSWORD`,
`SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`.

The certificate's SHA-256 fingerprint is public. The workflow compares every build with it:

```text
8d9c517179fc0f19b97509a57774de71cde96098d084e83c0fd0a739c2ad738e
```

To check an APK yourself: `apksigner verify --print-certs lds-companion-<version>.apk`.

## License

By contributing, you agree that your contributions are licensed under the project's [BSD 3-Clause License](LICENSE).
