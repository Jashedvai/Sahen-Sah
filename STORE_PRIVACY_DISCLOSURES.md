# App Store & Google Play Privacy Disclosures — J.H. Medicine

**App Name:** J.H. Medicine  
**Branch Scope:** Horinadighi Branch (`Solaiman Building, Harinadighi`)  
**Document Version:** `2026.11.28`  
**Contact:** `jashed7118@gmail.com` · `01812901786`

---

## 1. Google Play Data Safety Form Mapping

Based on an actual inspection of `app/build.gradle.kts`, `AndroidManifest.xml`, Room entities, DataStore preferences, and active repository code:

| Category | Declaration |
|---|---|
| **Does the app collect or share required user data off-device?** | **No.** All operational data is processed and stored locally on-device (`Room` + `DataStore` + AES-256-GCM local `.ssb` files). |
| **Third-party Analytics, Advertising, or Crash SDKs** | **None.** No Firebase Analytics, Crashlytics, AdMob, or third-party tracking SDKs are compiled into the app. |
| **Is all data encrypted in transit?** | **Not applicable for app-operated servers** — the app makes no outbound telemetry or API uploads. User-initiated reminders launch external SMS/WhatsApp intents handled by those apps. |
| **Encryption at rest** | **Yes** for backup archives (**AES-256-GCM** with Android Keystore key protection). Android auto-backup (`android:allowBackup`) is set to **`false`**, with `database`, `sharedpref`, `backups/`, and `exports/` excluded in XML backup/extraction rules. |
| **Does the app provide an account deletion mechanism?** | **Yes.** Available inside the app under **Settings → Account and profile → Delete account**, with passcode re-authentication, immediate removal of user credentials and consent records, and an external request path via `jashed7118@gmail.com`. |

### On-Device Data Types Accessed (Not Transmitted Off-Device)
- **Contacts (`android.permission.READ_CONTACTS`):** Accessed on demand via `ContactsContract` only when the user opens the Contact Picker to import a party. Zero-storage/zero-upload off device.
- **Personal / Financial Register Info (Owner-entered):** Party names, phone numbers, optional emails, medicine due amounts, payment receipts, expenses, and user credentials (`users`, `consent_records`) stored solely in local encrypted/app-private Room SQLite storage.
- **Device App Activity (`audit_logs`, `consent_records`):** Timestamped local ledger changes and user legal consent records stored strictly on-device.

---

## 2. Apple App Store Privacy Nutrition Label Mapping (Reference Parity)

- **Data Not Collected (by Developer Servers):** The developer does not collect data from this app to remote servers.
- **Data Used to Track You:** **None.**
- **Data Linked to You (Local Device Only):**
  - *Contact Info:* User/Customer name, phone number, optional email (app functionality only).
  - *Financial Info:* Shop medicine dues, payments, expenses (app functionality only).
  - *Identifiers:* Local `userId`, `customerId`, and consent record IDs (`app functionality`).
- **Optional Marketing Purpose:** Explicitly disabled unless the user ticks the optional unchecked Marketing Communications box in the Consent Gate or enables the Marketing switch in Settings.

---

**Copyright © 2026 Jashed**
