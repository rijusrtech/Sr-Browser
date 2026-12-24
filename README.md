# SR Browser

GeckoView (Firefox ইঞ্জিন) ভিত্তিক Android ব্রাউজার। প্যাকেজ: `com.srbrowser.app`, Android 10+।

## অবস্থা
- বিশুদ্ধ লজিক (ঠিকানা/সার্চ, URL ম্যাচিং, userscript হেডার, ZIP নিরাপত্তা): ৪টি ইউনিট টেস্ট পাশ।
- Android অংশ এখনো **কম্পাইল বা ডিভাইসে পরীক্ষা করা হয়নি**। প্রথম বিল্ডে error আসতে পারে।

## ফোন থেকেই APK বানানো (GitHub Actions)
1. github.com-এ নতুন repository বানান।
2. এই ZIP খুলে সব ফাইল (লুকানো `.github` ফোল্ডারসহ) আপলোড করুন। ব্রাউজারে `.github` আপলোড না হলে
   "Add file → Create new file"-এ নাম দিন `.github/workflows/build.yml` এবং ভেতরের লেখা পেস্ট করুন।
3. **Actions** ট্যাবে "Build SR Browser" চালু হবে। সবুজ হলে নিচের `SR-Browser-debug-apk` ডাউনলোড করুন।
4. বেশিরভাগ ফোনে `app-arm64-v8a-debug.apk`; পুরনো ৩২-বিট ফোনে `app-armeabi-v7a-debug.apk`।
5. লাল হলে ব্যর্থ ধাপের লাল লেখা কপি করে পাঠান।

## কম্পিউটারে
Android Studio-তে ফোল্ডারটি খুলুন (JDK 17+, Gradle 9.9.3)। wrapper jar না থাকলে একবার `gradle wrapper --gradle-version 9.9.3`।

    ./gradlew testDebugUnitTest assembleDebug
    ./gradlew connectedDebugAndroidTest      # ফোন সংযুক্ত থাকলে

APK: `app/build/outputs/apk/debug/`

## Release APK সাইন করা
    keytool -genkeypair -v -keystore sr.jks -keyalg RSA -keysize 4096 -validity 10000 -alias sr
    export SR_KEYSTORE=/পূর্ণ/পাথ/sr.jks SR_STORE_PASSWORD=... SR_KEY_ALIAS=sr SR_KEY_PASSWORD=...
    ./gradlew assembleRelease
APK: `app/build/outputs/apk/release/`। keystore ফাইল ও পাসওয়ার্ড কখনো GitHub-এ দেবেন না।

## এক্সটেনশনের সীমাবদ্ধতা
- এটি Kiwi-র মতো Chromium নয়। Chrome-এর সব এক্সটেনশন চলবে না।
- ইঞ্জিনে পূর্ণ ইনস্টল হয় শুধু **Mozilla-সাইন করা** প্যাকেজ। নিজের এক্সটেনশন addons.mozilla.org-এ
  "On your own" (unlisted) হিসেবে জমা দিলে সাইন করা `.xpi` পাওয়া যায়।
- সাইন না করা ZIP **সামঞ্জস্য মোডে** চলে: শুধু content script ও CSS; background, popup, storage, chrome.* নয়।
- Userscript-এ `GM_addStyle`, `GM_info`, `unsafeWindow` আছে; অন্য GM API ও `@require` নেই।
- userscript/CSS শুধু মূল ফ্রেমে চলে, iframe-এ নয়। `document-start` স্ক্রিপ্ট সামান্য দেরিতে চলতে পারে।

## অন্য সীমা
- অ্যাপ জোর করে বন্ধ হলে চলমান ডাউনলোড ব্যর্থ হয় (কোনো background service নেই)।
- সাইটের ক্যামেরা/মাইক/লোকেশন অনুরোধ এই সংস্করণে সমর্থিত নয়।
- ডেটাবেস: Room-এর বদলে Android-এর নিজস্ব SQLite (কম নির্ভরতা)।

## JSON কনফিগ
    {
      "type": "sr-config",
      "settings": { "desktopMode": true, "theme": "dark" },
      "stylesheets": [ { "name": "Dark", "matches": ["https://example.com/*"], "css": "body{background:#000}" } ],
      "userscriptSettings": [ { "name": "My Script", "sites": ["https://example.com/*"] } ]
    }
