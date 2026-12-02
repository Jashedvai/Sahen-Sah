# Security Summary

**Application:** J.H. Medicine — Horinadighi Branch (`Solaiman Building, Harinadighi`)  
**Scope:** Privacy, Consent Management, Account Deletion, Store Disclosures, Overlay Side Navigation, Owner Passcode (`901786`), Dashboard FAB & Recent Activity, and Full-Register Summary Report  
**Build & Test Status:** `compile_applet` **SUCCEEDED**; `gradle :app:testDebugUnitTest` **62/62 tests PASSED** across 11 suites (`0` failures, `0` errors, `0` skipped).

---

## 1. Privacy, Consent, Store Disclosures & UI Changes Implemented

1. **Unchecked-by-Default, Unbundled Consent (`LegalConsentGateScreen.kt`, `SecurityEntities.kt`, `AuthRepository.kt`)**
   - Added `ConsentRecordEntity` (`consent_records` table in Room v5 via `DatabaseMigrations.MIGRATION_4_5`, zero fabricated/pre-seeded rows).
   - `LegalConsentGateScreen` renders three **unchecked-by-default**, separate consent cards:
     - **Accept Terms and Conditions** (`TERMS_OF_SERVICE`, required)
     - **Acknowledge Privacy Policy** (`PRIVACY_POLICY_ACK`, clearly labeled as notice acknowledgement, required)
     - **Receive promotional updates and offers** (`MARKETING_COMMUNICATIONS`, strictly optional)
   - Silence, inactivity, or declining Terms/Privacy signs the user out (`logout()`). Declining Marketing is recorded as `Declined` and allows full register use; `canSendMarketingCommunications(userId)` checks latest `Granted` status.
   - Each decision stores `userId`, `usernameSnapshot`, `consentType`, `status`, `documentVersion` (`2026.11.28`), `sourceMethod`, device `timezoneId`, `recordedAtMillis`, and `withdrawnAtMillis`.

2. **Account Deletion & Data Retention Controls (`AuthRepository.kt`, `SettingsScreen.kt`, `PrivacyAccountDialogs.kt`, `DatabaseSeeder.kt`)**
   - Accessible under **Settings → Account and profile → Delete account**, with passcode re-authentication, sole-Owner vs Viewer retention explanations, and external request contact (`jashed7118@gmail.com`).
   - Deleting a Viewer / non-sole account immediately deletes the `users` row and `consent_records` for that user, retains the Horinadighi Branch ledger + anonymized audit trail, revokes `_session`, and prevents `DatabaseSeeder` from recreating deleted accounts on restart.
   - Deleting the sole Owner requires adding another Owner or checking explicit **Complete Shop Data Wipe**, which deletes all local ledgers, customers, reminders, `backups/`, `exports/`, consents, and credentials, and surfaces `Create owner account` onboarding cleanly on `LoginScreen`.

3. **Truthful Privacy Policy & Store Disclosures (`/PRIVACY_POLICY.md`, `/STORE_PRIVACY_DISCLOSURES.md`, `LegalDialogsAndGate.kt`)**
   - Strictly aligned with `app/build.gradle.kts`, `AndroidManifest.xml`, and repository code (100% offline Room + DataStore, AES-256-GCM local backups, on-demand `READ_CONTACTS`, `ACCESS_NETWORK_STATE`, manual `smsto:`/`wa.me` intents; no ads, analytics, crash telemetry, or developer servers).
   - Readable in-app from both `LoginScreen`, `LegalConsentGateScreen`, and `SettingsScreen`.

4. **Overlay Side Navigation (`MainActivity.kt`)**
   - Replaced tablet `PermanentNavigationDrawer` with a unified overlay `ModalNavigationDrawer` across all screen sizes, added `BackHandler` to close an open drawer on back press, and kept the menu button accessible on top-level tabs.

---

## 2. Security Audit Findings & Remediations

| Area | Finding Identified | Remediation Applied | File(s) |
|---|---|---|---|
| **Backup Leakage** | `android:allowBackup="true"` permitted OS cloud/ADB backup of local DB/prefs. | Set `android:allowBackup="false"` and excluded `database`, `sharedpref`, `backups/`, `exports/` in XML rules. | `AndroidManifest.xml`, `backup_rules.xml`, `data_extraction_rules.xml` |
| **Credential Hardening** | Login form pre-filled `"123456"` and displayed passcode hint; PBKDF2 used 10k iterations. | Removed passcode pre-fill and hint in `LoginScreen`; added `PBKDF2WithHmacSHA256` 100k iterations (`v2$100000$...`) for seeded/new/updated accounts while preserving legacy verify compatibility; added in-app Change Passcode flow. | `LoginScreen.kt`, `PasswordHasher.kt`, `DatabaseSeeder.kt`, `AuthRepository.kt` |
| **Brute-Force & Session Checks** | `verifyCurrentUserReauth` lacked lockout throttling; `SecurityRepository` read session without expiry/active-DB checks. | Added 5-attempt failure counter, 60s lockout, and `"Failed re-authentication"` audit logging in `verifyCurrentUserReauth`; added `AuthenticatedSession.isExpired()` + `requireValidSession()` checks. | `AuthRepository.kt`, `RbacGuard.kt`, `SecurityRepository.kt` |
| **IDOR & Account Resurrection** | Account deletion needed strict self-vs-Owner IDOR enforcement and protection against `DatabaseSeeder` recreating deleted Viewer. | Enforced Owner + `MANAGE_USERS` check when `targetUserId != current.user.id`; restricted `ensureTwoUserBaseline` to legacy multi-role DBs only. | `AuthRepository.kt`, `DatabaseSeeder.kt` |
| **Keystore Fallback** | Deterministic AES fallback could mask `AndroidKeyStore` failures on production devices. | Restricted deterministic fallback strictly to `Build.FINGERPRINT == "robolectric"`; throws `SecurityException` on real Android hardware if Keystore fails. | `CryptoBackupManager.kt` |
| **Path Traversal** | `CryptoBackupManager` and `ReportExporter` built filenames from raw prefixes/paths without canonical containment checks. | Sanitized filenames (`[^A-Za-z0-9_-]`) and verified `canonicalPath.startsWith(root.canonicalPath + File.separator)`. | `CryptoBackupManager.kt`, `ReportExporter.kt` |
| **CSV Formula Injection** | `ReportExporter.escapeCsv` did not neutralize leading spreadsheet formula characters (`=`, `+`, `-`, `@`, `\t`, `\r`). | Prefixed leading formula triggers with `'` before quoting in CSV exports. | `ReportExporter.kt` |
| **Attachment Validation** | `createExpense` allowed any `content://` filename regardless of dangerous extensions or traversal chars. | Rejected `..`, `/`, `\` and blocked `.apk`, `.dex`, `.jar`, `.so`, `.sh`, `.exe`, `.js`, `.html` extensions even on `content://`. | `AccountingRepository.kt` |
| **Payment Callback Verification** | Used non-constant-time `equals(ignoreCase=true)` without blank-secret, replay-window, or nonce checks. | Switched to `MessageDigest.isEqual` on normalized UTF-8 hex bytes, rejected blank secrets, and added defaulted replay timestamp (`<= 5 min`) & nonce tracking. | `PaymentGatewaySandbox.kt` |
| **Ledger Relational & Numeric Bounds** | Reversals and partial collections dropped `customerId`; monetary inputs lacked upper overflow guard. | Preserved `customerId` on `reverseTransaction` and `collectDuePayment`; enforced `1L..RbacGuard.MAX_LEDGER_PAISA` and string length limits. | `AccountingRepository.kt`, `RbacGuard.kt` |

---

## 3. PoC Verification

All 62 unit and Robolectric tests (`gradle :app:testDebugUnitTest --console=plain`) and APK compilation (`compile_applet`) passed after the final code changes:

- `PrivacyAndSecurityAuditTests` (6 tests, 0 failures):
  1. Unchecked-by-default unbundled consent storage (`TERMS_OF_SERVICE`, `PRIVACY_POLICY_ACK`, `MARKETING_COMMUNICATIONS`), timezone & version tracking, marketing opt-in/withdrawal (`canSendMarketingCommunications`), and session revocation on Privacy withdrawal.
  2. Declining required Terms forces sign-out (`session == null`) and prevents completion.
  3. Viewer IDOR attempt to delete `usr_owner` rejected with `RbacAuthorizationException`; 5 failed re-auth attempts trigger `lockedUntil` lockout; Viewer self-deletion removes user + consents while keeping Horinadighi ledger intact and resisting `DatabaseSeeder` resurrection; sole-Owner deletion blocked without wipe confirmation and succeeds completely with `wipeShopDataConfirmed = true`, followed by clean Owner re-creation.
  4. `PasswordHasher` v2 100k + legacy 10k verify; `CryptoBackupManager` rejects `../outside.ssb`; `ReportExporter` confines path and neutralizes `=CMD`, `+2+5`, `@SUM`; `AccountingRepository` preserves `customerId`, rejects `MAX_LEDGER_PAISA + 1`, and blocks `.apk` attachment; `PaymentGatewaySandbox` rejects blank secret, stale replay timestamp, and duplicate nonce.
  5. `DatabaseMigrations.MIGRATION_4_5` creates `consent_records` cleanly from v4 with 0 fabricated rows.
  6. Owner passcode `'901786'` authenticates via salted 100k-iteration PBKDF2, rejects legacy `"123456"`, and automatically rotates untouched legacy default installs while leaving custom passcodes untouched.
- `DashboardAndSummaryUiRobolectricTest` (3 tests, 0 failures):
  1. `TransactionSummaryFormatter` handles empty registers and active/reversed transaction totals cleanly.
  2. `LoginScreen` masks password input (`PasswordVisualTransformation`) with zero hardcoded passcodes in UI code.
  3. `DashboardScreen` lists recent financial transactions, provides the `FloatingActionButton` to navigate to `TransactionEntryScreen`, and opens `TransactionSummaryDialog` showing the formatted text summary of all recorded transactions.
- Existing regression suites: `AccountingDomainTests` (10), `AppStartupCompatibilityRobolectricTest` (6), `CollectionRegisterTests` (10), `ContactsIntegrationTests` (8), `NavigationSecurityTests` (6), `PerformanceOptimizationTests` (6), `SecurityBackupRobolectricTest` (5), `ExampleRobolectricTest` (1), `ExampleUnitTest` (1) — **all 100% passing**.

---

## 4. Verification Status Matrix

| Control / Check Domain | Status | Evidence / Rationale |
|---|---|---|
| Consent Management (Unchecked, Unbundled, Versioned, Withdrawable) | **PASS** | `LegalConsentGateScreen.kt`, `AuthRepository.kt`, `PrivacyAndSecurityAuditTests` |
| Account Deletion & Shop Retention Safeguards | **PASS** | `AuthRepository.deleteAccount`, `SettingsScreen.kt`, `PrivacyAndSecurityAuditTests` |
| Truthful Privacy Policy & Play/App Store Disclosures | **PASS** | `/PRIVACY_POLICY.md`, `/STORE_PRIVACY_DISCLOSURES.md`, `LegalDialogsAndGate.kt` |
| Authentication, Brute-Force Lockout & Session Controls | **PASS** | PBKDF2 100k v2, `verifyCurrentUserReauth` 5-attempt lockout, `requireValidSession()` |
| RBAC & IDOR Route/Action Authorization | **PASS** | `NavigationSecurityTests`, `PrivacyAndSecurityAuditTests`, `RbacGuard` |
| Input Validation, Path Confinement & CSV Injection Defense | **PASS** | `CryptoBackupManager`, `ReportExporter`, `AccountingRepository` + PoC assertions |
| Backup Exclusion & Local Encryption Config | **PASS** | `android:allowBackup="false"`, XML exclusions, AES-256-GCM + `SecurityBackupRobolectricTest` |
| Overlay Side Navigation UI | **PASS** | Unified `ModalNavigationDrawer` + `BackHandler` in `MainActivity.kt`; APK compiled cleanly |
| Physical Device AndroidKeyStore & Live Touch UI | **NOT TESTED** | No Android Emulator or ADB available in container execution environment; verified via Robolectric + APK build |
| HTTP Server, Cookies, CORS, CSP/HSTS, SQL RLS | **NOT APPLICABLE** | Offline single-branch Android app with no HTTP backend server or browser session cookies |
