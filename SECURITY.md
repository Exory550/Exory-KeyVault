# Security Policy

## Supported versions

Only the latest release receives security fixes.

## Reporting a vulnerability

Please do not open a public issue for security problems. Use **Report a vulnerability** in the **Security** tab of this repository (GitHub private vulnerability reporting).

Include:

- the app version (Settings, About section) and your Android version
- steps to reproduce and the impact you observed
- no real vaults, master passwords, or personal data

Reports are handled on a best-effort basis by a single maintainer, with no guaranteed response time. Reporters are credited in the release notes if they wish.

## Scope

In scope: opening a vault without the master password, leaks of secrets through the clipboard, Autofill, the content provider, or intents, and flaws in KDBX handling.

Out of scope: compromised or rooted devices, attacks that need physical access to an unlocked vault, and the limitations already listed under "Known limitations" in the README.
