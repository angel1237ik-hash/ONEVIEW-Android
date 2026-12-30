# ONEVIEW — Direct APK Download & Installation Guide

ONEVIEW is a native Android Kotlin + Jetpack Compose application (`com.oneview.app`). Every green CI build on `main` automatically publishes a **direct-install raw APK** to a public rolling GitHub Release (no GitHub sign-in and no zip extraction required).

## One-Tap Direct Install on Your Android Phone

1. **Download the APK Directly:**
   - **[Download ONEVIEW-latest-debug.apk](https://github.com/angel1237ik-hash/ONEVIEW-Android/releases/download/latest-debug/ONEVIEW-latest-debug.apk)**
   - Verified live (`HTTP 200`, `application/vnd.android.package-archive`, `20,888,308` bytes) from [GitHub Actions Run `#52772086231`](https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52772086231) (`913e20aa0f`).

2. **Install on Your Device:**
   - Tap the downloaded `ONEVIEW-latest-debug.apk` notification or open it from your Downloads folder.
   - If prompted, enable **"Install unknown apps"** for your browser or file manager.
   - Tap **Install**, then **Open**.

3. **Instant Browser Install (PWA Alternative):**
   - Open the ONEVIEW web app on your phone and tap **Install app** on the Home screen (or **Settings → Install on mobile**) to add it directly to your home screen for offline use on Android or iOS.

## Alternative: Local Android Studio Build
1. Clone: `git clone https://github.com/angel1237ik-hash/ONEVIEW-Android.git`
2. Open `/android/` in Android Studio (Panda/Narwhal or newer).
3. Run on a connected device or choose **Build → Build APK(s)**.
