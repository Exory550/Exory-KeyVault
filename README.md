# Exory KeyVault

An **offline Android password manager** built on the **KDBX 4** database format, compatible with KeePassDX and KeePassXC. No account, no server, no internet permission.

> **Status: beta.** The app has not had an independent security audit. Always keep an exported `.kdbx` backup outside your phone.

## Screenshots

<p align="center">
  <img src="docs/screenshots/01-lock.png" width="190" alt="Unlock screen">
  <img src="docs/screenshots/02-list-menu.png" width="190" alt="Entry list and menu">
  <img src="docs/screenshots/03-new-entry.png" width="190" alt="New entry form">
</p>
<p align="center">
  <img src="docs/screenshots/04-generator.png" width="190" alt="Password generator">
  <img src="docs/screenshots/05-entry-detail.png" width="190" alt="Entry details with attachments">
  <img src="docs/screenshots/06-settings-backups.png" width="190" alt="Settings: backups and autofill">
</p>

All screenshots use dummy data.

## Features

- Entries with username, password, URL, notes, image icon (from your gallery or an installed app), tags, favorites, file attachments, and TOTP (2FA) codes
- Nested groups (add, rename, move, delete) and search with combined filters
- Per-entry password history
- Password generator (random characters or passphrases from the EFF wordlist)
- Android Autofill for apps and browsers (Chrome, Firefox, Brave, and others)
- Biometric unlock (the key is protected by the Android Keystore)
- Offline Health Check: reused, weak, commonly used, and old passwords
- Rotating automatic backups, shareable encrypted backups, `.kdbx` import and export
- Interface in 8 languages: English, Bahasa Indonesia, Español, Français, Deutsch, Português, العربية (right-to-left), 中文

## Security design

- **Database:** KDBX 4. New vaults use Argon2id (64 MiB, 3 iterations, parallelism 2) and AES-256 with HMAC-SHA256 block authentication. Imported vaults keep their own settings (Argon2d or Argon2id; AES-256 or ChaCha20).
- **No network:** the app requests no internet permission and has no telemetry. `allowBackup` is disabled.
- **Locking:** the vault locks when you leave the app (configurable delay) and when the screen turns off. Keys and data are cleared from memory on lock.
- **Clipboard and screen:** copied secrets are flagged sensitive (Android 13+) and cleared automatically. Screenshots are blocked by default.
- **Biometrics:** the master password is encrypted with AES-GCM under an Android Keystore key that requires biometric authentication and is invalidated when new biometrics are enrolled.
- **Autofill:** a web domain is trusted only when it comes from a known browser. Apps are matched by package name. Manual picks show a warning.
- **Sharing backups:** uses a read-only content provider with no temporary copies.

## Known limitations

- No independent security audit yet
- No protection against a compromised device, malicious root access, or hostile accessibility services
- The master password you type passes through JVM `String` objects, which cannot be reliably wiped from memory
- The delay after wrong passwords is only a soft safeguard (it can be bypassed by changing the clock or clearing app data)
- Files saved with "Save to..." (attachments) are stored unencrypted at the location you choose
- Not supported: key files, KDBX 3.1, AES-KDF, Twofish

## Install

Download the APK from the **Releases** page, compare its SHA-256 and the signing certificate fingerprint with the values in the release notes, then install it. Updates install only over builds signed with the same key.

## Build from source

Builds run on GitHub Actions (`.github/workflows`). For an APK with a stable signature, set three repository secrets: `KS_B64` (a PKCS12 keystore, base64-encoded), `KS_PASSWORD`, and `KS_ALIAS`. Without them the build falls back to the debug key, and the resulting APK cannot update official releases.

To publish a release:

```
git tag v1.0.0-beta.1
git push origin v1.0.0-beta.1
```

Tags containing a hyphen (for example `-beta.1`) are marked as pre-releases automatically.

## Compatibility

Vaults from KeePassXC or KeePassDX can be imported (KDBX 4 only), and the reverse works too. Favorites are stored as the `favorit` tag, icons as custom icons, TOTP as the `otp` field, and app links as `KP2A_URL_n` fields (`androidapp://package.name`).

## Development

Parts of this app were developed with the help of Claude, an AI assistant by Anthropic. Changes are tested by the maintainer.

## License

GPL-3.0-only. Copyright (C) 2026 Exory550. Third-party components are listed in `THIRD_PARTY.md`.

## Support the project

If you find this project useful, you can support its development. Thank you!

- [SociaBuzz](https://sociabuzz.com/exory/tribe)
- [Saweria](https://saweria.co/exory)

Donations are voluntary and unlock no extra features.
