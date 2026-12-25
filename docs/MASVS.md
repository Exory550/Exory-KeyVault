# MASVS v2 self-assessment

**Scope:** source code review of commit `6e691e4` plus the parser, autofill, clipboard and keyboard hardening that followed.
**Not done:** dynamic testing on a device, penetration testing, merged-manifest and APK inspection, or an independent audit. This is not a certification.

Status: **Pass** (met in code), **Partial** (gaps listed), **Fail** (not met), **N/A**.

## Storage

| Control | Status | Evidence and gaps |
| --- | --- | --- |
| STORAGE-1 Secure storage of sensitive data | Pass | Vault and backups are KDBX 4 in app-private storage (`Vault.kt`). The biometric blob in SharedPreferences is AES-GCM encrypted. Attachments saved by the user are plaintext (documented). |
| STORAGE-2 Prevention of data leakage | Partial | `allowBackup="false"`, no logging, clipboard flagged sensitive on API 33+ and cleared after a delay on all supported versions; entry password and TOTP fields request a password keyboard. Gaps: the pending clipboard clear is lost if the process dies; background clipboard behaviour is not verified on a device; the notes field uses a normal keyboard. |

## Cryptography

| Control | Status | Evidence and gaps |
| --- | --- | --- |
| CRYPTO-1 Strong cryptography | Pass | Argon2id (64 MiB, t=3, p=2), AES-256-CBC or ChaCha20 with HMAC-SHA256 block authentication, `SecureRandom`. ChaCha20 is implemented in the app (`Kdbx.kt`); covered by round-trip tests only, no RFC 8439 vector test. |
| CRYPTO-2 Key management | Partial | Transformed key zeroed on lock; biometric key in Android Keystore. Gaps: master password passes through `String`; composite and derived block keys are not zeroed. |

## Authentication

| Control | Status | Evidence and gaps |
| --- | --- | --- |
| AUTH-1 Remote authentication | N/A | No server or account. |
| AUTH-2 Local authentication | Pass | `BIOMETRIC_STRONG` bound to a `CryptoObject`; key invalidated on new enrolment (`Biometrics.kt`). The wrong-password delay is bypassable (documented). |
| AUTH-3 Additional authentication for sensitive operations | Partial | Changing the master password verifies the current one. Export, share, restore and delete need only an unlocked vault (exports stay encrypted). |

## Network

| Control | Status | Evidence and gaps |
| --- | --- | --- |
| NETWORK-1 Secure traffic | N/A | No `INTERNET` permission in the source manifest. |
| NETWORK-2 Certificate pinning | N/A | No network traffic. |

## Platform

| Control | Status | Evidence and gaps |
| --- | --- | --- |
| PLATFORM-1 Secure IPC | Partial | Provider not exported, read-only, strict file name pattern. Autofill auth activity not exported. Web domains are trusted only from browsers whose signing certificate matches a pinned fingerprint (`Match.kt`). Gaps: the list needs manual updates; apps are matched by package name only. |
| PLATFORM-2 Secure WebViews | N/A | No WebView. |
| PLATFORM-3 Secure UI | Partial | `FLAG_SECURE` on by default, passwords masked. Gap: no protection against overlay/tapjacking. |

## Code quality

| Control | Status | Evidence and gaps |
| --- | --- | --- |
| CODE-1 Up-to-date platform version | Partial | `minSdk` 26, `targetSdk` 34; newer Android releases exist. |
| CODE-2 Update enforcement | Fail | No mechanism (the app is offline). |
| CODE-3 No known vulnerable components | Partial | Dependabot and CodeQL configured; results not yet reviewed and dependencies date from 2024. |
| CODE-4 Input validation | Partial | KDBX header parser now bounds field lengths and reports `KdbxError`; fuzzed in CI. Gaps: a crafted file can request up to 1 GiB / 100 Argon2 iterations before authentication; gzip payload size is unlimited; file pickers read the whole file before the 50 MB check; import replaces the vault after at most a signature check (a backup is kept); the `disallow-doctype-decl` XML feature fails silently and its effect on Android is unverified. |

## Resilience

The threat model excludes compromised devices; these are deliberately not implemented.

| Control | Status | Evidence and gaps |
| --- | --- | --- |
| RESILIENCE-1 Platform integrity | Fail | No root or integrity checks. |
| RESILIENCE-2 Anti-tampering | Fail | Only Android signature verification. |
| RESILIENCE-3 Anti-static analysis | Fail | R8 shrinking only; the source is public. |
| RESILIENCE-4 Anti-dynamic analysis | Fail | No anti-debugging or anti-hooking. |

## Privacy

| Control | Status | Evidence and gaps |
| --- | --- | --- |
| PRIVACY-1 Data minimisation | Pass | No data collection. The launcher `<queries>` entry exposes installed launchable apps to the app, used for icon picking. |
| PRIVACY-2 Prevent user identification | Pass | No identifiers or telemetry. |
| PRIVACY-3 Transparency | Pass | `PRIVACY.md` and README state the behaviour and limitations. |
| PRIVACY-4 User control over data | Pass | Data is local; export, delete entries and backups, or uninstall. |

## Other observation

`Vault.save()` ignores the result of `tmp.renameTo(file)`, so a failed write would go unreported.
