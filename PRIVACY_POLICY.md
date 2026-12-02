# Privacy Policy — J.H. Medicine (Horinadighi Branch)

**Effective Date:** November 28, 2026  
**Policy Version:** `2026.11.28`  
**Data Controller / Branch Operator:** Jashim Uddin, Sahen Sah J.H. Medicine Center — Horinadighi Branch, Solaiman Building, Harinadighi  
**Contact Email:** `jashed7118@gmail.com`  
**Phone:** `01812901786`

---

## 1. Scope and Product Purpose

**J.H. Medicine** is a single-branch offline digital medicine due and collection register built strictly for **Horinadighi Branch** (`Solaiman Building, Harinadighi`). All data processing happens locally on your Android device. There is no third-party advertising SDK, behavioral analytics tracker, or remote cloud server operated by the application.

## 2. Information Processed and Stored

### A. Account & Access Information
- Username, display name, phone number, role (`Owner` or `Viewer`), branch assignment (`br_main`), PBKDF2-HMAC-SHA256 salted passcode hash, and lockout/login timestamps.
- **Purpose:** Local role-based authentication and protecting the Horinadighi medicine due register against unauthorized edits.

### B. Legal Consent & Preference Records (`consent_records`)
- Separately stored records for **Terms of Service acceptance**, **Privacy Policy acknowledgement**, and optional **Marketing Communications consent**.
- Stored fields: internal consent record ID, user ID, username snapshot, consent type, decision status (`Granted`, `Declined`, or `Withdrawn`), document version (`2026.11.28`), capture screen source, device timezone ID, exact timestamp in milliseconds, and withdrawal timestamp (when withdrawn).
- **Important Legal Distinction:** Acknowledging this Privacy Policy confirms that you have read how local data is handled; it is recorded separately from Terms acceptance and optional Marketing consent.

### C. Customer & Medicine Ledger Records
- Customer name, phone number, phone type label, optional email address, optional Android contact reference (`sourceContactId`, `sourceLookupKey`), due entries, payments received, notes, and SHA-256 tamper-evident audit logs.
- **Purpose:** Replacing the physical due notebook to track medicine delivered on credit, partial/full collections, remaining balances, and financial integrity.

### D. Device Contacts (`READ_CONTACTS`)
- **Accessed only on explicit user action** when opening the in-app Contact Picker or syncing a linked party.
- Only contacts you explicitly select are saved into the local `customers` table. Contact lists are never uploaded or shared off-device.

### E. Local Encrypted Backups & Exports
- Backups are encrypted locally using **AES-256-GCM** (backed by Android Keystore on Android devices) and stored only inside app-private storage (`files/backups/`).
- CSV/PDF exports (`files/exports/`) are generated only when initiated by an authorized user and shared only via the Android system share sheet (`FileProvider`) to an app you select.
- Android automatic cloud backup (`android:allowBackup`) is disabled (`false`), and database, shared preferences, backup, and export directories are excluded from cloud backup and device-to-device transfer rules.

### F. Network State & Reminder Intents
- `ACCESS_NETWORK_STATE` is checked only to inspect connectivity status and manage the local offline sync queue state; no customer data is transmitted to external analytics or ad servers.
- Payment reminders open your device's chosen SMS (`smsto:`) or WhatsApp (`https://wa.me/`) application via explicit Android intents. You review and send messages directly in that app.

## 3. Marketing Communications

- Marketing or promotional communication consent is **strictly optional** and **unchecked by default**.
- You may use all core due and collection register features regardless of whether you decline marketing communications.
- You can grant, decline, or withdraw marketing consent at any time inside **Settings → Privacy, consent and disclosures**.

## 4. Account Deletion and Data Retention

You may delete your account in **Settings → Account and profile → Delete account**, or request deletion externally by emailing `jashed7118@gmail.com`:

- **Immediate Deletion:** Your login credentials (`users` entry), personal profile fields stored on that user record, all stored legal/marketing `consent_records` for your account, and your active session are deleted immediately inside an atomic database transaction.
- **Branch Ledger Retention (Viewer or Co-Owner Accounts):** Shop customer profiles, medicine due entries, payment receipts, and anonymized audit trail entries (`Horinadighi Branch`) are retained for shop accounting integrity and tamper-evident audit compliance.
- **Sole Owner Account Deletion:** Because Horinadighi Branch requires an authorized Owner, deleting the sole remaining Owner account either requires adding another Owner first or confirming a **Complete Shop Data Wipe**, which removes all local ledger entries, customers, reminders, backups, exports, consent records, and user accounts.

## 5. Security Safeguards

- PBKDF2-HMAC-SHA256 (`100,000` iterations for newly seeded/created/updated passcodes, plus 16-byte `SecureRandom` salt) with constant-time digest comparison and 5-attempt lockout throttling on both login and re-authentication.
- Strict Role-Based Access Control (Owner vs Read-only Viewer) enforced across navigation routes and repository operations.
- AES-256-GCM local backups, canonical path confinement checks, CSV formula-injection neutralization, and SHA-256 chained audit logs.

---

**Copyright © 2026 Jashed**
