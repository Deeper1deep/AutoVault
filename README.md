# AutoVault

An offline "automatic vault" for your phone's photos and videos. Every new photo and video is copied into the app's private storage and encrypted. Deleting the original from the gallery does not delete the copy.

[العربية](#العربية)

## What it does

- Copies each new image and video as soon as it appears in Android's media library. A background watcher keeps running while the app is closed, and a 15-minute check catches anything missed.
- Encrypts every copy with AES-256-GCM, using a key that stays inside the Android Keystore.
- Shows the copies newest first, with preview, **Restore to gallery** (`Pictures/AutoVault`, `Movies/AutoVault`) and **Delete copy**.
- Lets you pause, resume, or run a copy pass by hand.
- Locks with a 6-digit PIN and optional fingerprint. **There is no PIN recovery.**
- Lets you choose which folders are copied, and export or import a password-protected `.avbackup` file.
- Keeps photos and videos on the phone. The internet permission is used only to check GitHub for an update and download it.

## What it cannot do

- **It cannot write into Samsung Secure Folder / Knox.** A normal app has no access to it, which is why the copies live inside this app.
- It does not copy photos and videos that were on the phone before you granted access. Only new ones.
- **Uninstalling the app or clearing its data destroys every copy** unless you exported a backup first. A forgotten backup password cannot be recovered either.
- Restored photos may have lost their GPS location: Android hides it from apps without an extra permission that AutoVault does not ask for.
- A file deleted before AutoVault copies it (within a few seconds of being taken) cannot be saved.
- Aggressive battery savers can delay background copying. **Force stop** in system settings stops it until you open the app again.
- Very large videos take a while, because encryption runs through the Keystore. Copies need as much free space as the originals.

## Permissions

| Permission | Why |
|---|---|
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` (Android 13+) | See new photos and videos so they can be copied |
| `READ_MEDIA_VISUAL_USER_SELECTED` (Android 14+) | Detect "Select photos only" and ask you to switch to **Allow all**; partial access cannot see new camera photos |
| `READ_EXTERNAL_STORAGE` (Android 10–12 only) | The same, on older Android versions |
| `POST_NOTIFICATIONS` (optional) | A silent note per saved copy that disappears after 5 seconds |
| `RECEIVE_BOOT_COMPLETED` | Start watching again after a reboot |
| `FOREGROUND_SERVICE`, `..._DATA_SYNC`, `..._SPECIAL_USE` | The background watcher. `dataSync` on Android 10–13; `specialUse` on 14+, where `dataSync` is limited to six hours a day |
| `INTERNET` | Checking for and downloading updates only |
| `REQUEST_INSTALL_PACKAGES` | Opening the downloaded update; Android always asks you to confirm |
| `USE_BIOMETRIC`, `USE_FINGERPRINT` | Fingerprint unlock |
| `WAKE_LOCK` | Finishing a copy with the screen off |
| `ACCESS_NETWORK_STATE` | Added by Android's WorkManager library |

While the watcher is on, a silent "AutoVault is running" notification stays in the shade. Turning it off in Settings means copies only happen while the app is open (the 15-minute check may be delayed by Android).

## Install the APK

1. Open the **Actions** tab of this repository (sign in to GitHub).
2. Open the latest successful **Android CI** run.
3. Under **Artifacts**, download **AutoVault-release-apk** and unzip it.
4. Open `AutoVault-<version>.apk` on the phone and allow installing from that source.

> **Coming from the 1.0 debug build:** the release APK is signed with a different key, so uninstall the old app first. That deletes its vault, so restore your copies to the gallery before you do.

## How it works

| Part | Role |
|---|---|
| JobScheduler content-URI job | Wakes on MediaStore changes and re-schedules itself |
| WorkManager (every 15 min) | Safety net |
| Foreground service with a ContentObserver | Instant copying, also while the app is closed |
| Boot receiver | Re-arms after reboot or update (content-URI jobs cannot be persisted by Android) |

Files are encrypted in 1 MiB chunks, each with its own random 12-byte IV, so large videos never have to fit in memory. The first IV is stored with the file's database record.

---

<div dir="rtl">

## العربية

خزنة تلقائية تعمل دون إنترنت لصور وفيديوهات هاتفك. كل صورة أو فيديو جديد يُنسخ إلى التخزين الخاص بالتطبيق ويُشفّر، وحذف الأصل من المعرض لا يحذف النسخة.

### ماذا يفعل

- ينسخ كل صورة وفيديو جديد فور ظهوره حتى والتطبيق مغلق، مع فحص احتياطي كل 15 دقيقة.
- قفل برمز من 6 أرقام وبصمة اختيارية. **لا توجد طريقة لاستعادة الرمز.**
- اختيار المجلدات المنسوخة، وتصدير واستيراد ملف `.avbackup` محمي بكلمة مرور.
- يشفّر كل نسخة بخوارزمية AES-256-GCM بمفتاح محفوظ داخل Android Keystore.
- يعرض النسخ من الأحدث، مع المعاينة و**الاستعادة إلى المعرض** و**حذف النسخة**.
- يمكنك إيقافه مؤقتًا أو استئنافه أو تشغيل النسخ يدويًا.
- الصور والفيديوهات تبقى على الهاتف. إذن الإنترنت يُستخدم فقط للبحث عن تحديث وتنزيله.

### ما لا يستطيع فعله

- **لا يستطيع الكتابة في المجلد الآمن من سامسونج (Secure Folder / Knox).** التطبيقات العادية لا تملك هذا الوصول، ولذلك تبقى النسخ داخل هذا التطبيق.
- لا ينسخ الصور والفيديوهات الموجودة قبل منح الإذن، بل الجديدة فقط.
- **حذف التطبيق أو مسح بياناته يمحو كل النسخ** ما لم تصدّر نسخة احتياطية قبلها. ولا يمكن استعادة كلمة مرورها إن نُسيت.
- قد تفقد الصور المستعادة بيانات الموقع الجغرافي، لأن أندرويد يحجبها دون إذن إضافي لا يطلبه التطبيق.
- الملف الذي يُحذف قبل أن يُنسخ (خلال ثوانٍ من التقاطه) لا يمكن إنقاذه.
- موفّرات البطارية الصارمة قد تؤخر النسخ، و**الإيقاف الإجباري** يوقفه حتى تفتح التطبيق مجددًا.
- الفيديوهات الكبيرة جدًا تستغرق وقتًا، وكل نسخة تحتاج مساحة بحجم الأصل.

### الأذونات وسببها

| الإذن | السبب |
|---|---|
| الصور والفيديوهات (أندرويد 13+) | رؤية الملفات الجديدة لنسخها |
| الوصول الجزئي (أندرويد 14+) | اكتشاف اختيار «صور محددة» وطلب **السماح بالكل**، لأن الوصول الجزئي لا يرى صور الكاميرا الجديدة |
| قراءة التخزين (أندرويد 10–12 فقط) | الغرض نفسه على الإصدارات الأقدم |
| الإشعارات (اختياري) | إشعار صامت لكل نسخة يختفي بعد 5 ثوانٍ |
| التشغيل بعد الإقلاع | استئناف المراقبة بعد إعادة التشغيل |
| الخدمة الأمامية | استمرار النسخ والتطبيق مغلق، مع إشعار دائم صامت |
| الإنترنت | البحث عن التحديثات وتنزيلها فقط |
| تثبيت الحزم | فتح التحديث المنزّل، ويطلب أندرويد تأكيدك دائمًا |
| البصمة | فتح القفل |
| `WAKE_LOCK` و`ACCESS_NETWORK_STATE` | إتمام النسخ والشاشة مطفأة، ومتطلبات مكتبة WorkManager |

### تثبيت التطبيق

1. افتح تبويب **Actions** في المستودع بعد تسجيل الدخول إلى GitHub.
2. افتح أحدث تشغيل ناجح باسم **Android CI**.
3. من قسم **Artifacts** نزّل **AutoVault-release-apk** وفك الضغط.
4. افتح `AutoVault-<version>.apk` على الهاتف واسمح بالتثبيت من هذا المصدر.

> **من نسخة 1.0 التجريبية:** النسخة الجديدة موقّعة بمفتاح مختلف، فاحذف القديمة أولًا. الحذف يمحو خزنتها، فاستعد نسخك إلى المعرض قبل ذلك.

</div>
