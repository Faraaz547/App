# DualMind for Android

[Download the Android APK](dist/DualMind.apk?raw=true) · [View the app screenshot](dist/DualMind.png)

A personal, bring-your-own-key MCQ and coding assistant. Android 10+ with an up-to-date Android System WebView. Runs the bundled interface on the phone and all AI inference at Google or Groq. No app account, proxy, analytics or embedded provider credentials.

## Use

1. Install DualMind.apk on your Android phone. This is a locally signed development build for sideloading. Keep the signing key private if building updates.
2. Open **API keys**. Use the provider links to create a Gemini API key in Google AI Studio and a Groq API key in Groq Console. Paste each into its own field, press **Save**, then **Test**. Test sends a short generation request and consumes quota. You can replace or remove each key here. The status dot indicates both keys are stored, not that the providers are online.
3. Model IDs are editable. The defaults are gemini-flash-latest and openai/gpt-oss-120b. Existing model choices are preserved. If Gemini returns HTTP 404 on Test, the app requests the Gemini model list. You can also tap **Find models** after saving the key. Choose a Flash model with free quota, then **Save** and **Test**. The list shows models supporting generation, not pricing or quota. For Groq, enter the chat model ID from your provider console. GPT-OSS is hosted by Groq, separate from ChatGPT. Consumer subscriptions do not cover API calls. Only use projects with billing disabled if you want free usage. The app cannot enforce provider pricing or bypass quotas.
4. Choose Auto, MCQ or Code, type a question, or attach photos. **Read images** sends compressed JPEG images to Gemini together for transcription. Correct errors in the resulting text and tap **Solve**. Only text goes to Groq. Device memory and provider request limits apply. One saved key also works for text questions.
5. Compare streamed responses. Agreement only refers to matching answer labels. In Accurate and Learning modes conflicting or unparsed results and coding answers normally trigger an extra Gemini review. Deep always requests review when both models finish. Fast and Answer only skip it. Review sends both answers to Gemini. Generated code is never executed. Check answers independently.
6. Follow-ups include recent text context. Start a new question for an independent conversation. The last 40 saved conversations are stored in private WebView local storage, including transcriptions and answers. Disable new history in Settings or delete existing records with History → Clear all. Images are not stored in history. Camera captures use a temporary private cache file. Selected gallery originals remain on the device.

## Android implementation

The packaged WebView serves only bundled resources. The native Java bridge protects API keys with AES-GCM and Android Keystore. The app uses HTTPS with fixed provider URLs and sends keys only to the respective provider. API keys entered through the UI are cleared from the input on save. Your keyboard and clipboard may retain what you enter. Review provider data policies before sending sensitive information.

## Build

Use a JDK 21, Android SDK platform 35, Android build tools 35.0.0 and zip. Set ANDROID_HOME to the SDK directory and run:

    ./build.sh

Or set ANDROID_JAR and BUILD_TOOLS explicitly. The script creates build/DualMind.apk and verifies its signature. For personal development it generates a local debug keystore under build/ if missing. Supply KEYSTORE and KS_PASS to use a private keystore with a matching key password. Never distribute the keystore. No Gradle or runtime npm dependencies.

## Interface testing

For desktop development serve web/ with a local HTTP server. The browser fallback keeps keys in memory until reload. Test using Playwright with Chromium. Install playwright as a development tool, then install its Chromium browser or point CHROME at an existing Chromium binary.

    node tests/smoke.cjs
    node tests/bridge.cjs

Tests simulate provider responses and the Android bridge, including streaming, access failures and cancellation. To check the APK's bundled pages, unpack assets/ from the APK and set WEB to that directory. Device tests for Android Keystore, the camera, file picking and real model availability require Android and valid provider keys.
