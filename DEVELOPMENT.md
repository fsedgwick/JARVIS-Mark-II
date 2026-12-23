# Development notes

## Build app locally

To successfully build and run the application through Android Studio, you need to configure it with your own HuggingFace Developer Application ([official doc](https://huggingface.co/docs/hub/oauth#creating-an-oauth-app)). This is required for the model download functionality to work correctly.

After you've created a developer application:

1. In [`ProjectConfig.kt`](https://github.com/google-ai-edge/gallery/blob/main/Android/src/app/src/main/java/com/google/ai/edge/gallery/common/ProjectConfig.kt), replace the placeholders for `clientId` and `redirectUri` with the values from your HuggingFace developer application.

1. In [`app/build.gradle.kts`](https://github.com/google-ai-edge/gallery/blob/c1b50e160a66d5ea2ec2d8d8e63088b3cc0761bc/Android/src/app/build.gradle.kts#L41-L44), modify the `manifestPlaceholders["appAuthRedirectScheme"]` value to match the redirect URL you configured in your HuggingFace developer application.

## Tablet signing for Build JARVIS APK

The manual workflow distributes a debug APK for personal testing. Keep its signing key separate from production keys. Local and emulator builds keep their normal debug signing.

To compare two unexpired GitHub APK artifacts, supply their numeric workflow run IDs separated by a space in the optional comparison input. This only verifies certificates and writes the results to the run summary. Leave the input empty to build.

Android updates need a compatible signing key. If the original single-entry PKCS12 keystore is available, reuse it with its original password. A certificate or APK alone cannot restore a private key. Keep the installed app and its data intact while investigating a mismatch. A new key starts a separate signing history and cannot update an installation signed by an unrelated key.

For a new signing history only, use a trusted computer with JDK 21, Bash, OpenSSL and GitHub CLI authenticated as a repository administrator. In a private directory outside the checkout, create a keystore once. Choose a strong unique password when prompted and keep encrypted backups of the file and password separately.

```bash
umask 077
keytool -genkeypair -storetype PKCS12 -keystore jarvis.p12 -alias jarvis \
  -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=JARVIS Tablet"
```

Provision GitHub Actions once from that directory. These commands assume a single key named jarvis with the same password as the store. Check the target repository first. Never replace existing signing credentials without checking the original certificate. Only run builds on trusted branches.

```bash
set -eo pipefail
repo=fsedgwick/JARVIS-Mark-II
digest=$(keytool -exportcert -keystore jarvis.p12 -alias jarvis | openssl dgst -sha256 -r | cut -d' ' -f1)
gh variable set JARVIS_CERT_SHA256 -R "$repo" --body "$digest"
openssl base64 -A -in jarvis.p12 | gh secret set JARVIS_KEYSTORE_BASE64 -R "$repo"
gh secret set JARVIS_STORE_PASSWORD -R "$repo"
```

Enter the keystore password at the final hidden prompt. Compare the first two build summaries against your saved SHA-256 fingerprint before relying on updates. Never put the keystore or password in chat, source control, logs or artifacts.
