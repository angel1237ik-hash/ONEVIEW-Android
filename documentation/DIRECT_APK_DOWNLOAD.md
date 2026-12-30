# ONEVIEW — Direct APK Download & Installation Guide

ONEVIEW is a native Android Kotlin + Jetpack Compose application (`com.oneview.app`). Because Android applications must be built by the Android SDK and Gradle (which run on GitHub Actions `ubuntu-latest`), the compiled Debug APK (`app-debug.apk`, **19.3 MB**) is generated and signed automatically during every green CI build.

## How to Install Directly on Your Android Phone

1. **Open the Latest Verified Green GitHub Actions Run:**
   - [GitHub Actions Run `#52582978341`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52582978341)

2. **Download the APK Artifact:**
   - Log into your GitHub account (`angel1237ik-hash`).
   - Scroll to the bottom of the run page to the **Artifacts** section.
   - Click on **`oneview-debug-apk`** to download the ZIP file.

3. **Install on Your Android Device:**
   - Unzip the downloaded archive to get **`app-debug.apk`**.
   - Transfer `app-debug.apk` to your Android phone (via USB, Google Drive, WhatsApp, or Telegram).
   - Tap the APK file on your phone. If prompted, enable **"Install from unknown sources"** for your file manager or browser.
   - Tap **Install** to open ONEVIEW!

---

## Alternative: Local Android Studio Build
If you have Android Studio (Panda/Narwhal or newer) installed on your computer:
1. Clone your repository:
   ```bash
   git clone https://github.com/angel1237ik-hash/ONEVIEW-Android.git
   ```
2. Open the `/android/` directory in Android Studio.
3. Click **Build -> Build Bundle(s) / APK(s) -> Build APK(s)** or connect your phone via USB and click **Run** (▶) to install directly.
