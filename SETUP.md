# Setup

The app needs two free registrations before cloud storage works: one at Google (Google Drive) and one at Microsoft
(OneDrive). "This phone only" and Connect AI work without them.

This repository is public. Never commit keystores, passwords or `local.properties`.

## 1. Google Drive

You don't put any Google ID in the app. Google knows the app by its package name and its SHA-1.

### Find the SHA-1
Debug builds, in a terminal on the PC that builds the app:

```bash
keytool -list -v -keystore "%USERPROFILE%\.android\debug.keystore" -alias androiddebugkey -storepass android
```

Use `~/.android/debug.keystore` on Mac or Linux. If `keytool` is not found, it is in the `bin` folder of the Java that
comes with Android Studio (`jbr\bin`). Every PC has its own debug SHA-1.

Release builds, with your own keystore file and alias:

```bash
keytool -list -v -keystore my-release.jks -alias my-alias
```

If you publish on Google Play, Google signs the app again. Then you also need the SHA-1 from Play Console, on the
"App signing" page.

### Make the project
1. Open https://console.cloud.google.com and create a project, for example "AI Agent".
2. Go to **APIs & Services > Library**, find **Google Drive API** and press **Enable**.

### Set up the consent screen
1. Go to **APIs & Services > OAuth consent screen** (Google also calls it "Google Auth Platform").
2. Enter the app name and your support email. Choose **External** as the audience.
3. Open **Data Access**, press **Add or remove scopes** and add only this one:
   `https://www.googleapis.com/auth/drive.appdata`
   It opens only the app's own hidden folder. Google lists it as non-sensitive.
4. Open **Audience**. While the app is in **Testing**, add the Google accounts that may log in as test users.
   Press **Publish app** when everyone should be able to log in.

### Add the Android app
1. Go to **Clients** (or **Credentials**) and create an **OAuth client ID** of type **Android**.
2. Package name: `com.aiagent.app`
3. SHA-1: the debug one.
4. Do the same again for the release SHA-1, and for the Play one if you have it. One client per SHA-1.

Changes can take some minutes to work.

## 2. OneDrive

1. Open https://entra.microsoft.com and go to **App registrations > New registration**.
   If Microsoft says you need a directory, make a free Azure account first.
2. Name: "AI Agent".
3. Supported account types: the option with **any organizational directory and personal Microsoft accounts**.
4. Register, then open **Authentication > Add a platform > Mobile and desktop applications**.
5. Add this custom redirect URI, exactly as written: `com.aiagent.app://oauth`
6. Open **API permissions > Add a permission > Microsoft Graph > Delegated permissions** and add:
   `Files.ReadWrite.AppFolder`, `User.Read` and `offline_access`
7. Don't create a client secret. A phone app can't keep one safe.
8. Copy the **Application (client) ID** from the overview page into `local.properties`, next to `sdk.dir`:

```properties
MS_CLIENT_ID=your-client-id
```

Build the app again after this change.

## 3. AI

Nothing to register. In the app, open **Settings > Connect AI** and log in to OpenRouter. The account needs credits for
paid models.

## If login fails

| Message | What to check |
|---|---|
| Google sign-in isn't set up for this build yet | The package name or SHA-1 doesn't match an Android client |
| Google sign-in failed | Drive API is enabled, and your account is a test user or the app is published |
| OneDrive isn't set up for this build yet | `MS_CLIENT_ID` is missing in `local.properties` |
| Microsoft shows a redirect URI error | The redirect URI is exactly `com.aiagent.app://oauth` under Mobile and desktop |
