# Changelog

## 1.0.0-beta.1

- New app icon
- Standard icon set (24 icons) and a two-tab icon picker
- Delete now asks for confirmation; buttons are ordered Edit, Close, Delete
- Fixed: favorites, group and tag filters no longer combine

First beta release.

- KDBX 4 vault with Argon2id and AES-256, compatible with KeePassDX and KeePassXC
- Full-featured entries: image icons, tags, favorites, file attachments, TOTP, password history
- Nested groups and search, favorite, group and tag filters
- Autofill for apps and browsers with phishing protection
- Biometric unlock, auto-lock, lock on screen off, and a delay after wrong passwords
- Offline Health Check
- Rotating automatic backups, shareable encrypted backups, and opening `.kdbx` files from other apps
- 8 languages and right-to-left layout
- Stable-signature builds through GitHub Actions
- Autofill verifies the browser's signing certificate
- Clipboard is also cleared on Android 8
- Password and TOTP editor fields use a password keyboard
- Malformed KDBX files and TOTP URIs are handled safely
