<p align="center"><img src="brand/lds-companion-logo.svg" alt="" width="120"></p>

<h1 align="center">LDS Companion</h1>

**The texts of your [LazyDroidSMS](https://github.com/LazyDroidSMS/lazy-droid-sms) phone, as chats on the phone you
carry.** LazyDroidSMS turns a spare Android phone into an SMS gateway. With this app you read its texts on another phone,
and answer them from there.

[![CI](https://github.com/LazyDroidSMS/lds-companion/actions/workflows/ci.yml/badge.svg)](https://github.com/LazyDroidSMS/lds-companion/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/LazyDroidSMS/lds-companion?include_prereleases)](https://github.com/LazyDroidSMS/lds-companion/releases)
![Android 9+](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)
[![License](https://img.shields.io/badge/license-BSD--3--Clause-blue)](LICENSE)

Until version 1.4.0 it was called **Gateway SMS** and came with the releases of SMS Gateway for Android, which is now
LazyDroidSMS. Update as usual: it's the same app, and keeps your settings.

## What it does

- **Conversations**, with names and photos from the contacts of your phone, and what you haven't read yet
- **Several gateway phones**, each with its own conversations. One tap switches between them, and shows what is new on the
  others. Where you write a text, it says which phone it goes out from
- **Manages the gateway too**, if you want: status, statistics, API keys, webhooks, the tunnel, settings, backups and updates,
  through the [admin page](https://github.com/LazyDroidSMS/lazy-droid-sms/blob/main/docs/admin.md) of LazyDroidSMS 1.5.0 or newer
- **Answers on the right SIM**: the one the other person has texted, unless you pick another
- **New chats** with a contact or any number
- **The status of each text**: sent, delivered, or why it failed
- **Live**, while the app is open. Closed, it does nothing in the background
- **From anywhere**, if your gateway has a [Cloudflare Tunnel](https://github.com/LazyDroidSMS/lazy-droid-sms/blob/main/docs/tunnel.md)
  or a VPN, also behind Cloudflare Access
- **Backup, restore and updates** in the app
- **Dark or light**, or whatever your phone uses

It only shows the texts of the gateway. The SMS of the phone it runs on stay out of it. It speaks only to your gateway,
and to GitHub when it looks for updates. No accounts, no tracking.

## Install

You need Android 9 or newer, and a phone with LazyDroidSMS.

1. Download the newest `lds-companion-<version>.apk` from the
   [Releases page](https://github.com/LazyDroidSMS/lds-companion/releases/latest) on the phone you carry, and open it.
2. On the gateway phone, create an API key under **Connect → API keys**.
3. Enter the address of the gateway and the key in this app.

The **[user guide](https://github.com/LazyDroidSMS/lazy-droid-sms/blob/main/docs/companion.md)** has every step, and what to
do if something doesn't work.

## Contributing

Bug reports, fixes and ideas are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) says how to build the app.

## License

[BSD 3-Clause](LICENSE) © Joseph Baking. The titles in the app are in the font
[Space Grotesk](https://github.com/floriankarsten/space-grotesk), under the
[SIL Open Font License](design/SPACE-GROTESK-LICENSE.txt).
