# نقشهٔ پروژه DriveB

## ساختار کلی
- `app/src/main/java/ir/driveb/app/App.kt` — کلاس Application: راه‌اندازی ConnectionManager، ToolSettings، StreamProxy، ToolsWorkers، Room و مخازن.
- `MainActivity.kt` — Activity اصلی: قفل برنامه (PIN/الگو/اثر انگشت)، قفل سرور، مخفی‌سازی در Recents، تب‌های پایین (خانه، انتقال‌ها، ابزارها، گاوصندوق، تنظیمات)، مسیر مرورگر و مسیر پنل VPS.
- `model/Models.kt` — مدل‌های داده از جمله `ProtocolType` (FTP, FTPS, SFTP, WEBDAV, S3) و `ServerConfig` (با `region` برای S3).

## لایهٔ داده
- `data/CryptoManager.kt` — رمزنگاری AES-256-GCM با AndroidKeyStore، `PinHasher` (PBKDF2) برای PIN و الگو.
- `data/SettingsRepository.kt` — تنظیمات با DataStore؛ شامل `hideInRecents`، `patternHash`، زبان، تم، رنگ، قفل.
- `data/ServerRepository.kt` + `data/local/` — Room برای سرورها.
- `data/remote/` — کلاینت‌های FTP/FTPS (`FtpRemoteClient`)، SFTP، WebDAV، `S3RemoteClient` (امضای SigV4) و `ConnectionManager`.

## انتقال و فایل
- `transfer/` — `TransferManager`، سرویس پیش‌زمینه و آپلود از URL.
- `util/` — `LocalStorage` و `Format`، `ArchiveManager`، `PublicLinks`، `DirectoryCache` (کش محدود پوشه‌ها).
- `ui/screens/` — `ServersScreen`، `ServerEditScreen`، `BrowserScreen`/`BrowserViewModel`، `MediaPlayerDialog`، `PdfPreviewDialog`، `PatternLockScreen`، `LockScreen`، `SettingsScreen`، `TransfersScreen`، `VaultScreen`.

## تب ابزارها (`tools/`)
- `ToolsScreen.kt` — هاب ابزارها، `ToolsPage` و انتخاب سرور برای VPS.
- `ToolsCommon.kt` — قالب صفحه `ToolsPage`، `ServerChips`، `OutputBlock`، اشتراک و کپی.
- `ToolSettings.kt` — ذخیرهٔ محلی تنظیمات ابزارها: پایش‌ها، پروفایل‌ها، TOTP، فایل‌های ستاره/برچسب، تلگرام و بله، قفل سرورها، توکن Cloudflare، پوشه‌های خروجی/پشتیبان.
- `ToolsServerOpsScreens.kt` — صفحه‌های «عملیات سرور» (مدیر دانلود، دانلود زمان‌بندی‌شده، داکر، نصب‌کننده، گواهی‌ها، ترافیک، دیسک، عملیات گروهی، دستورهای ذخیره‌شده، همگام‌سازی).
- `ToolsBackupScreens.kt` + `BackupManager.kt` — پشتیبان ZIP، همگام‌سازی دوطرفه، آپلود خودکار، انتقال سرور به سرور.
- `ToolsMonitorScreens.kt` + `NetTools.kt` + `Notifications.kt` + `TelegramClient.kt` — پایش آپ‌تایم/SSL، هشدار منابع، ابزارهای شبکه، اعلان‌ها، تلگرام و بله. `BaleClient.kt` کلاینت ربات بله (tapi.bale.ai) است.
- `ToolsNetScreens.kt` + `CloudflareClient.kt` — ابزارهای شبکه و کلادفلر.
- `ToolsMoreScreens.kt` — جستجوی سراسری، مقایسه متن، رمزگذاری/رمزگشایی، QR، TOTP، پروفایل‌ها، قفل سرورها، پشتیبان رمزگذاری‌شده، یکپارچه‌سازی‌ها.
- `TotpAndQr.kt` — TOTP، QR و Diff.
- `GlobalSearch.kt`، `FileCrypto.kt`، `DocumentText.kt`، `StreamProxy.kt`، `ToolsWorkers.kt` — جستجو، رمزنگاری فایل، استخراج متن، پروکسی استریم محلی و Workerهای زمان‌بندی‌شده (WorkManager).

## پنل سرور (`vps/`)
- `SshManager.kt` — اجرای دستور روی SFTP/SSH.
- `ServerOpsCommands.kt` — دستورها و پارسرهای «عملیات سرور»: مدیر دانلود (aria2/qBittorrent/Transmission)، yt-dlp، داکر، نصب یک‌کلیکی برنامه‌ها، Let's Encrypt، vnStat، دیسک و پاک‌سازی، rsync/rclone و آرشیو روی سرور.
- `VpsCommands.kt` — دستورها و پارسرها (داشبورد، پروسه‌ها، سرویس‌ها، لاگ‌ها، فایروال، کاربران، کرون، MySQL، دیسک).
- `VpsViewModel.kt` و `VpsScreen.kt` — وضعیت و صفحه‌های پنل.

## ساخت و انتشار
- `.github/workflows/build.yml` — بیلد و انتشار APK/AAB روی `main` با تگ `v1.0.0-b<run>` و حذف ریلیزهای قبلی.
- `README.md`، `store/description-myket-fa.txt`، `docs/privacy.html` — مستندات و متن‌های فروشگاه.
