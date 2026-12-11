# Firebase, Google Sign-In & Cloud Firestore Setup

Automate Tasks uses a **local-first hybrid storage architecture** combining a local SQLite database (`AutomateLocalDatabase`) with optional Google Sign-In and Cloud Firestore sync (`FirestoreSyncRepository`).

The app builds and runs fully offline without Firebase configured; follow the steps below when you are ready to enable Google Sign-In and cloud sync.

---

## 1. Create or Select a Firebase Project & Register Android App

1. Open the [Firebase Console](https://console.firebase.google.com/) and create a new project (or select an existing one).
2. Click **Add app** -> **Android** and enter:
   - **Android package name:** `com.automatetasks.app`
   - **App nickname (optional):** `Automate Tasks`
   - **Debug / Release SHA-1 signing certificate fingerprint:** Required for Google Sign-In (Credential Manager / OAuth 2.0).
     You can retrieve your debug SHA-1 fingerprint with:
     ```bash
     ./gradlew signingReport
     ```
     or using `keytool` on your keystore.

## 2. Download and Place `google-services.json`

1. Download the generated `google-services.json` file from Firebase Console (**Project Settings -> Your apps**).
2. Place it at:
   ```text
   app/google-services.json
   ```
3. `app/build.gradle.kts` automatically detects `app/google-services.json` and applies the `com.google.gms.google-services` plugin when present (and skips it cleanly when absent so offline/CI builds still succeed).

> **Tip:** If you use a custom Web Client ID for Credential Manager Google Sign-In, you can optionally set it in **Profile & Settings -> Account & Cloud Database** (`google_web_client_id_hint`); otherwise the `default_web_client_id` generated from `google-services.json` is used automatically.

## 3. Enable Google Sign-In & Create Cloud Firestore

1. In Firebase Console, go to **Authentication -> Sign-in method** and enable the **Google** provider (select a project support email).
   - `firebase.json` in the repository root already pre-configures `auth.providers.googleSignIn` (`oAuthBrandDisplayName: "Automate Tasks"`).
2. Go to **Firestore Database -> Create database**, select your preferred region, and start in production mode (rules will be deployed in the next step).

## 4. Deploy Firestore Security Rules & Auth Config

From the repository root, log in (if needed) and deploy `firestore.rules` and auth provider configuration using the Firebase CLI:

```bash
npx -y firebase-tools@latest login
npx -y firebase-tools@latest use <your-firebase-project-id>
npx -y firebase-tools@latest deploy --only firestore:rules,auth
```

## 5. How the Hybrid Offline-First Architecture Works

- **Local SQLite (`AutomateLocalDatabase`):**
  - Always active on-device, even when `app/google-services.json` is absent or the device has no network connection.
  - Stores automation rules, execution state, scenes, and sync metadata locally for instant startup and zero-latency execution.
- **Cloud Firestore (`FirestoreSyncRepository`):**
  - Activates automatically once `app/google-services.json` is present and the user signs in with Google.
  - Syncs user-scoped automation data to Cloud Firestore (`users/{uid}/...`) when online or when **Sync to Cloud** is triggered in **Profile & Settings**, while preserving local SQLite as the authoritative offline cache.
