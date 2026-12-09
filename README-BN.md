# Quotex Signal Pro — Android prototype

এটি একটি প্রাথমিক Android Kotlin/Jetpack Compose প্রজেক্ট। অ্যাপটি OTCFeed-এর public evaluation API থেকে Quotex OTC symbol list ও 1-minute candles পড়ার চেষ্টা করে। Quotex-এর অফিসিয়াল API নয়; provider-ও Quotex-এর সঙ্গে affiliated নয়।

## গুরুত্বপূর্ণ সীমাবদ্ধতা
- Provider-এর public docs অনুযায়ী unauthenticated evaluation access-এ সর্বশেষ ৩ দিনের data এবং প্রতি IP-তে ৬০ request/minute সীমা আছে।
- এই প্রোটোটাইপে সব উপলব্ধ Quotex OTC symbol তালিকাভুক্ত হয়, কিন্তু একবারে নির্বাচিত একটি pair-এর candle refresh হয়।
- Provider-এর access, symbol coverage, uptime ও terms পরিবর্তন হতে পারে। 401/429/ফিড সমস্যা হলে অ্যাপ `DATA UNAVAILABLE`/error status দেখাবে; fake signal বানাবে না।
- Free access-এ সব pair একসঙ্গে real-time scan নিশ্চিত নয়। এই সংস্করণের BUY/SELL logic পরীক্ষামূলক, win-rate প্রমাণিত নয়।
- কোনো auto-trading বা Quotex login/session/cookie নেই।

## APK build (cloud)
GitHub-এ এই project upload করে `main` branch push করুন। তারপর Actions → Build Android APK → Run workflow। সফল হলে `QuotexSignalPro-debug` artifact থেকে APK ডাউনলোড করুন। Debug APK কেবল নিজের পরীক্ষার জন্য; Play Store release নয়।

## Local build
Android SDK ও Java 17 সহ Gradle 8.9 ব্যবহার করে:
`gradle assembleDebug`
