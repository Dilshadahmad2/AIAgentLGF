# AI Agent: private AI chat app

Android defaults (stack, versions, no tests, tell the plan first) are in `docs/android-defaults.md`. Follow them.

## Idea
The user asks any AI, but private details never leave the phone. They are swapped for placeholders like `[EMAIL_1]`
before sending and swapped back in the reply. There is no server of ours. Chats are encrypted and kept in the
user's own Google Drive (hidden app folder) or OneDrive (app folder).

## Rules that must hold
- Only `ChatRepository` sends text to an AI, and only after `PrivacyMasker`. Every turn is masked again from the real text.
- The placeholder map is stored encrypted with the chat and is never sent.
- The chat key goes to the cloud only locked with the password and with the recovery code (`VaultFile`). Check that the
  folder belongs to our key (`CloudVault.check`) before every upload. We can't reset a lost password.
- No HTTP logging. AI login tokens and keys stay on the phone, sealed by Android Keystore.
- Attached files are read on the phone. Only their masked text is sent, never the file or its name.
- The main AI login is OpenRouter (OAuth PKCE, callback on 127.0.0.1). Don't add login with Claude.ai accounts:
  Anthropic doesn't permit it in third-party apps.
- Markdown links and images in replies stay plain text: opening one could leak a restored value.

## Where things are
- `core:privacy` detection and masking
- `core:security` AES-GCM and Android Keystore
- `core:files` text from images, PDF and Word files, on the phone
- `core:network` AI clients and cloud folders
- `core:data` chats, vault key, sync, sign-in
- `feature:auth`, `feature:chat`, `feature:settings` screens

## Next, in this order
1. Small on-device detection model for names, companies and places
2. `SETUP.md`: Google Cloud and Azure app registration (`MS_CLIENT_ID` in `local.properties`)
