# مدیر FTP (FTP Manager)

نرم‌افزار اندروید مدیریت سرورهای FTP / FTPS / SFTP و مدیریت فایل، با رابط کاربری فارسی، راست‌به‌چپ، تم سبزآبی–آبی و کارت‌های گرد (الهام‌گرفته از ظاهر اسکرین‌شات‌های مرجع).

> نام بسته (applicationId): `ir.ftpmanager.app` — حداقل نسخه اندروید: 8.0 (API 26) — هدف: API 35

---

## ✨ قابلیت‌ها

### اتصال و مدیریت سرور
- پشتیبانی از سه پروتکل: **FTP**، **FTPS** (صراحتاً TLS و Implicit TLS) و **SFTP** (کلید خصوصی OpenSSH/PEM با رمز اختیاری)
- اتصال سریع (Quick Connect) با انتخاب پروتکل، هاست، پورت، نام کاربری و رمز
- افزودن، ویرایش و حذف سرور با نام نمایشی، گروه‌بندی و مسیر شروع دلخواه (مثل `/public_html`)
- حالت Passive و Implicit TLS قابل تنظیم برای هر سرور
- تست اتصال قبل از ذخیره و نمایش مسیر جاری و تعداد آیتم‌ها
- علامت‌گذاری سرورهای محبوب (⭐) و نمایش بالای لیست
- جستجوی سرور بر اساس نام، هاست یا گروه
- قطع اتصال دستی سرورها

### امنیت
- رمز عبور، کلید خصوصی و رمز کلید هر سرور با **AES-256-GCM** و کلید داخل **AndroidKeyStore** رمزنگاری و ذخیره می‌شوند (Room/دیتابیس محلی)
- **قفل برنامه** با رمز ۴ رقمی (هش PBKDF2-HMAC-SHA256)
- **ورود با اثر انگشت** (BiometricPrompt؛ اثر انگشت یا قفل صفحه دستگاه)
- **قفل خودکار** بعد از خروج از برنامه: فوری / ۱ / ۵ / ۱۵ دقیقه
- امکان تغییر رمز ۴ رقمی از تنظیمات
- `allowBackup=false` و عدم ارسال داده به بیرون

### مرورگر فایل دوطرفه (سرور ↔ حافظه داخلی)
- دو پنل «سرور» و «حافظه محلی» با جابه‌جایی سریع
- پیمایش پوشه‌ها، بازگشت به پوشه بالاتر، نمایش مسیر جاری
- جستجو در پوشه جاری
- مرتب‌سازی صعودی/نزولی (پوشه‌ها ابتدا)
- نمایش/مخفی‌کردن فایل‌های مخفی (`.htaccess` و…)
- آیکون و رنگ اختصاصی برای هر نوع فایل (تصویر، ویدیو، موسیقی، آرشیو، PDF، کد، متن و…)
- نمایش حجم، تاریخ تغییر و سطح دسترسی هر فایل
- **عملیات فایل روی سرور:** ساخت پوشه، ساخت فایل، تغییر نام، حذف (رفتاری بازگشتی برای پوشه‌ها)، تغییر سطح دسترسی (`CHMOD` مثل 755/644)
- **انتخاب چندتایی** با نگه‌داشتن (Long Press)، انتخاب همه، لغو انتخاب
- **دانلود** فایل‌ها و پوشه‌ها (به‌صورت بازگشتی) از سرور به حافظه داخلی
- **آپلود** از حافظه داخلی و از حافظه گوشی (File Picker سیستم / SAF) با پشتیبانی از چند فایل
- **انتقال (Move)** بین سرور و حافظه محلی در هر دو جهت، همراه با پوشه‌ها
- **پیش‌نمایش** تصویر و فایل‌های متنی/کد قبل از دانلود یا بعد از انتخاب

### انتقال‌ها (Transfer Manager)
- صف انتقال با اجرای هم‌زمان تا ۳ فایل
- نمایش پیشرفت، حجم انجام‌شده/کل، **سرعت لحظه‌ای** و وضعیت هر انتقال
- لغو، تلاش مجدد (Retry) و پاک‌کردن تاریخچه
- ادامه کار در پس‌زمینه با **Foreground Service** و نوتیفیکیشن پیشرفت (نوع dataSync)
- دانلود امن: ابتدا در فایل `.part` و سپس تغییر نام نهایی
- جلوگیری از بازنویسی با نام‌گذاری خودکار «نام (1)»

### تنظیمات
- تم: سیستم / روشن / تیره
- قفل برنامه، اثر انگشت، زمان قفل خودکار
- نمایش فایل‌های مخفی
- **پشتیبان‌گیری و بازیابی سرورها** در قالب فایل JSON (خروجی و ورودی)
- نمایش فضای اشغال‌شده حافظه داخلی برنامه و اطلاعات نسخه

### ظاهر
- طراحی RTL کامل فارسی، تم سبزآبی–آبی با گرادیانت، کارت‌های گرد، گوشه‌های نرم
- تم روشن و تیره
- ناوبری پایین با سه تب: سرورها، انتقال‌ها (با نشان تعداد انتقال فعال)، تنظیمات

---

## 🧱 پشته فناوری
- Kotlin 2.0.21، Jetpack Compose (BOM 2024.12.01، Material 3)
- Android Gradle Plugin 8.7.3، Gradle 8.11.1، KSP
- Room 2.6.1 (دیتابیس سرورها)، DataStore Preferences (تنظیمات)
- Apache Commons Net 3.11.1 (FTP/FTPS)
- JSch (mwiede) 0.2.17 (SFTP)
- Coil 2.7.0 (پیش‌نمایش تصویر)
- androidx.biometric 1.1.0
- kotlinx.serialization (پشتیبان JSON)

## 📁 ساختار پروژه
```
app/src/main/java/ir/ftpmanager/app/
├── App.kt                     # کلاس Application (دیتابیس، ریپوها، TransferManager)
├── MainActivity.kt            # Activity اصلی، تم، قفل، تب‌ها
├── model/Models.kt            # ServerConfig, RemoteFile, ProtocolType ...
├── data/
│   ├── CryptoManager.kt       # رمزنگاری AES-GCM و هش PIN
│   ├── ServerRepository.kt
│   ├── SettingsRepository.kt
│   ├── local/ServerEntity.kt  # Room
│   └── remote/                # FtpRemoteClient, SftpRemoteClient, ConnectionManager
├── transfer/                  # TransferManager, TransferService, مدل‌ها
├── ui/
│   ├── theme/Theme.kt
│   ├── components/Components.kt
│   └── screens/               # Servers, ServerEdit, Browser, Transfers, Settings, Lock
└── util/LocalStorage.kt       # حافظه داخلی، فرمت‌دهی حجم/سرعت/تاریخ
```

---

## 🛠 ساخت و بیلد

پیش‌نیاز روی سیستم بیلد (یا سرور):
- JDK 17
- Android SDK با Platform 35 و Build-Tools 35 (از طریق Android Studio یا Command-line Tools)
- متغیر محیطی `ANDROID_HOME` یا فایل `local.properties` با مقدار `sdk.dir=...`

دستورها:
```bash
./gradlew assembleDebug        # خروجی: app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # خروجی APK ریلیز
./gradlew bundleRelease        # خروجی AAB ریلیز (برای مایکت/بازار)
```

> در محیط کانتینری فعلی، بیلد اندروید و Gradle مجاز نیست (منابع محدود است) و برای ساخت APK/AAB باید دستورها روی سرور SSH اجرا شوند.

### امضای دیجیتال (برای انتشار در مایکت و بازار)

1. ساخت keystore (یک بار، محفوظ نگه دارید و گم نکنید):
```bash
keytool -genkeypair -v -keystore ftpmanager-release.jks -keyalg RSA -keysize 2048 \
  -validity 10000 -alias ftpmanager -storepass <رمز-کی‌استور> -keypass <رمز-کی>
```
2. فایل `keystore.properties` در ریشه پروژه بسازید:
```properties
storeFile=ftpmanager-release.jks
storePassword=<رمز-کی‌استور>
keyAlias=ftpmanager
keyPassword=<رمز-کی>
```
3. بیلد ریلیز:
```bash
./gradlew assembleRelease
./gradlew bundleRelease
```
فایل `keystore.properties` و `*.jks` در `.gitignore` هستند و هرگز در گیت قرار نمی‌گیرند.

### انتشار در مایکت و بازار
- **مایکت:** پنل توسعه‌دهنده مایکت (developer.myket.ir) — APK یا AAB ریلیز را آپلود کنید؛ به آیکون، اسکرین‌شات، توضیحات و رده‌بندی سنی نیاز دارد.
- **بازار:** پنل توسعه‌دهنده کافه‌بازار (cafebazaar.ir/developers) — APK امضا شده (و در صورت پشتیبانی AAB) را آپلود کنید.
- نام فارسی برنامه در `res/values-fa/strings.xml` («مدیر FTP») قرار دارد؛ برای تغییر نام به دلخواه، همان‌جا و در `res/values/strings.xml` ویرایش کنید.
- پیش از انتشار نهایی، `applicationId` را در `app/build.gradle.kts` به شناسه دلخواه خود (مثلاً `ir.yourname.ftpmanager`) تغییر دهید و `versionCode` را برای هر نسخه جدید افزایش دهید.
- آیکون برنامه در `res/drawable/ic_launcher_foreground.xml` و `res/mipmap-anydpi-v26/` قابل تغییر است.

---

## 🔭 ایده‌های توسعه آینده (اختیاری)
- پشتیبانی از WebDAV و S3
- مدیر دانلود داخلی با ادامه دانلود (Resume) و پخش‌کننده داخلی ویدیو/موسیقی
- رمزگذاری فایل مخفی (Vault) مشابه Solid Explorer
- ویرایشگر متن و کد داخل برنامه
- مدیر آرشیو (ZIP/استخراج)
- اتصال هم‌زمان به چند سرور به‌صورت تب‌های جداگانه
- تاریخچه دانلود و آپلود، میان‌بر فایل‌های موردعلاقه
- پشتیبانی از کلیدهای هاردور/Passkey برای ورود سریع‌تر
- ذخیره تنظیمات قفل و رمز در Backup رمزگذاری‌شده
