package ir.driveb.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import ir.driveb.app.BuildConfig
import ir.driveb.app.i18n.tr
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.TintedIconBox

private const val SUPPORT_EMAIL = "mihanp20@gmail.com"

@Composable
private fun LegalPage(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Back", "بازگشت"))
            }
            TintedIconBox(icon = icon, size = 44, iconSize = 24)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        content()
    }
}

@Composable
private fun Paragraph(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** A titled block of text used across the legal pages. */
@Composable
private fun LegalSection(
    title: String,
    body: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    SectionCard {
        SectionHeader(title = title, icon = icon)
        Spacer(Modifier.height(10.dp))
        Paragraph(body)
    }
}

@Composable
private fun SectionHeader(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            TintedIconBox(icon = icon, size = 30, iconSize = 17)
            Spacer(Modifier.width(10.dp))
        }
        SectionTitle(title, modifier = Modifier.weight(1f))
    }
}

/** Bullet list section: each item is rendered on its own line with a clean vector dot. */
@Composable
private fun BulletSection(
    title: String,
    items: List<String>,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    SectionCard {
        SectionHeader(title = title, icon = icon)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        item,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    LegalPage(
        title = tr("Privacy", "حریم خصوصی"),
        subtitle = tr("Last updated: December 2026 (Azar 1405)", "آخرین به‌روزرسانی: آذر ۱۴۰۵"),
        icon = Icons.Rounded.PrivacyTip,
        onBack = onBack
    ) {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconBox(icon = Icons.Rounded.PrivacyTip, size = 34, iconSize = 18)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        tr("Updated on", "تاریخ به‌روزرسانی"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(tr("December 2026 (Azar 1405)", "آذر ۱۴۰۵"), style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        LegalSection(
            title = tr("Summary", "خلاصه"),
            icon = Icons.Rounded.PrivacyTip,
            body = tr(
                "DriveB is a file and server manager that works entirely on your device. " +
                    "The app has no user account, does not send any information to our servers or to third parties, " +
                    "and contains no analytics tools, advertising or behavioral trackers.",
                "DriveB یک برنامه مدیریت فایل و سرور است که روی دستگاه شما کار می‌کند. " +
                    "این برنامه هیچ حساب کاربری ندارد، هیچ اطلاعاتی را به سرورهای ما یا شخص سوم ارسال نمی‌کند " +
                    "و هیچ ابزار تحلیلی، تبلیغات یا ردیاب رفتاری در آن وجود ندارد."
            )
        )

        BulletSection(
            title = tr("Data stored on your device", "اطلاعاتی که ذخیره می‌شود"),
            icon = Icons.Rounded.Storage,
            items = listOf(
                tr(
                    "Server details (name, host, port, username, password and private key) are kept only on this device, in the app's private storage.",
                    "اطلاعات سرورها (نام، آدرس، پورت، نام کاربری، رمز و کلید خصوصی) فقط روی همین دستگاه و در فضای خصوصی برنامه ذخیره می‌شود."
                ),
                tr(
                    "Server passwords, private keys and passphrases are encrypted with AES-256-GCM using a key stored in the Android Keystore; the key never leaves the device.",
                    "رمز عبور سرورها، کلیدهای خصوصی و عبارت‌های عبور آن‌ها با رمزنگاری AES-256-GCM و کلیدی که در Android Keystore دستگاه نگهداری می‌شود ذخیره می‌شوند و این کلید هرگز از دستگاه خارج نمی‌شود."
                ),
                tr(
                    "The app lock PIN is never stored as plain text; only a salted PBKDF2-HMAC-SHA256 hash is saved on the device.",
                    "رمز ورود برنامه هرگز به‌صورت متن ساده ذخیره نمی‌شود؛ فقط خروجی هش‌شده آن با PBKDF2-HMAC-SHA256 و نمک تصادفی روی دستگاه نگهداری می‌شود."
                ),
                tr(
                    "Files in the secure vault are encrypted with AES-256-GCM; downloaded files, temporary files and vault files live only on this device's storage.",
                    "فایل‌های گاوصندوق امن با AES-256-GCM رمزنگاری می‌شوند؛ فایل‌های دانلودشده، موقت‌ها و گاوصندوق فقط روی حافظه همین دستگاه قرار دارند."
                ),
                tr(
                    "Your settings (theme, language, accent color, transferred file preferences) are stored locally with Android DataStore.",
                    "تنظیمات شما (تم، زبان، رنگ اصلی و ترجیحات انتقال) به‌صورت محلی با DataStore ذخیره می‌شوند."
                ),
                tr(
                    "No data is collected or kept on our servers.",
                    "هیچ داده‌ای روی سرورهای ما جمع‌آوری یا نگهداری نمی‌شود."
                )
            )
        )

        LegalSection(
            title = tr("Server connections and links", "اتصال به سرورها و لینک‌ها"),
            icon = Icons.Rounded.WifiTethering,
            body = tr(
                "When you add a server or a direct link, the app connects to that address only to perform the action you requested " +
                    "(browsing, uploading, downloading or uploading from a URL). FTP/FTPS/SFTP/WebDAV connections are made directly " +
                    "between your device and the server you choose and do not pass through any proxy server. " +
                    "When you upload from a link, the app requests that link directly to download the file to your server.",
                "وقتی سرور یا لینک مستقیمی را اضافه می‌کنید، برنامه فقط برای انجام همان درخواست (مرور فایل، آپلود، دانلود یا آپلود از لینک) " +
                    "به آن آدرس متصل می‌شود. اتصال‌های FTP/FTPS/SFTP/WebDAV مستقیماً بین دستگاه شما و سرور انتخابی‌تان برقرار می‌شود " +
                    "و از هیچ سرور واسطی عبور نمی‌کند. در «آپلود از لینک»، برنامه همان لینک را برای دریافت فایل مستقیماً درخواست می‌کند."
            )
        )

        BulletSection(
            title = tr("App permissions", "مجوزهای برنامه"),
            icon = Icons.Rounded.VerifiedUser,
            items = listOf(
                tr(
                    "Internet: to connect to your servers and download from direct links.",
                    "اینترنت: برای اتصال به سرور و دریافت لینک‌های مستقیم."
                ),
                tr(
                    "Network state: to detect a Wi-Fi connection for the \"Wi-Fi only\" mode.",
                    "وضعیت شبکه: برای تشخیص اتصال Wi-Fi در حالت «فقط Wi-Fi»."
                ),
                tr(
                    "Notifications: to show transfer progress and upload/download completion notices.",
                    "اعلان‌ها: برای نمایش پیشرفت انتقال و اعلان پایان آپلود/دانلود."
                ),
                tr(
                    "Foreground service (data sync): to keep long transfers running while the app is in the background.",
                    "سرویس پیش‌زمینه (همگام‌سازی داده): برای ادامه انتقال‌های طولانی وقتی برنامه در پس‌زمینه است."
                ),
                tr(
                    "Fingerprint / biometrics (optional): only to unlock the app; the app never stores fingerprint data.",
                    "اثر انگشت / بیومتریک (اختیاری): فقط برای باز کردن قفل برنامه؛ اطلاعات اثر انگشت در برنامه ذخیره نمی‌شود."
                )
            )
        )

        LegalSection(
            title = tr("No tracking, analytics or ads", "بدون ردیابی، تحلیل یا تبلیغات"),
            icon = Icons.Rounded.Block,
            body = tr(
                "DriveB contains no advertising SDK, no analytics library and no crash reporting service. " +
                    "The app does not create a device identifier, does not read the clipboard on its own, " +
                    "and does not connect to any address other than the servers and links you enter yourself.",
                "DriveB هیچ کیت تبلیغاتی، کتابخانه تحلیلی و سرویس گزارش خطا ندارد. " +
                    "برنامه شناسه دستگاه نمی‌سازد، به‌طور خودکار کلیپ‌بورد را نمی‌خواند " +
                    "و به هیچ آدرسی جز سرورها و لینک‌هایی که خودتان وارد می‌کنید متصل نمی‌شود."
            )
        )

        LegalSection(
            title = tr("Data security", "امنیت داده‌ها"),
            icon = Icons.Rounded.Security,
            body = tr(
                "The app's backup is disabled at the operating-system level (allowBackup=false), so Android cloud backup does not copy your servers, PIN or vault. " +
                    "Sharing a file with another app is done only for the files you explicitly choose. " +
                    "A JSON backup exported by you contains server connection details including passwords; keep that file safe. " +
                    "When a server does not support FTPS, prefer SFTP or FTPS so your credentials are not sent unencrypted.",
                "پشتیبان‌گیری خودکار سیستم‌عامل برای این برنامه غیرفعال است (allowBackup=false) تا سرورها، رمز و گاوصندوق شما در پشتیبان ابری اندروید کپی نشود. " +
                    "اشتراک‌گذاری فایل با برنامه‌های دیگر فقط برای فایل‌هایی انجام می‌شود که خودتان انتخاب کنید. " +
                    "فایل پشتیبان JSON که خروجی می‌گیرید شامل اطلاعات اتصال سرورها از جمله رمزهاست؛ از آن فایل محافظت کنید. " +
                    "اگر سرور شما FTPS را پشتیبانی نمی‌کند، برای ارسال امن نام کاربری و رمز از SFTP یا FTPS استفاده کنید."
            )
        )

        LegalSection(
            title = tr("Control and deleting data", "کنترل و حذف داده‌ها"),
            icon = Icons.Rounded.DeleteSweep,
            body = tr(
                "You can delete servers at any time, run the temporary-file cleanup from Settings, " +
                    "or uninstall the app to remove all stored data from the phone. " +
                    "There is no data to delete on our side because nothing is collected.",
                "شما در هر زمان می‌توانید سرورها را حذف کنید، پاک‌سازی حافظه موقت را از تنظیمات اجرا کنید " +
                    "یا با حذف برنامه از دستگاه، تمام داده‌های ذخیره‌شده روی گوشی پاک می‌شود. " +
                    "هیچ داده‌ای برای حذف از سمت ما وجود ندارد چون چیزی جمع‌آوری نمی‌شود."
            )
        )

        LegalSection(
            title = tr("Changes to this policy", "تغییرات سیاست"),
            icon = Icons.Rounded.Update,
            body = tr(
                "If a new feature requires a change to this policy, the updated text is published on this same page " +
                    "together with the app update.",
                "در صورت اضافه شدن قابلیتی که نیاز به تغییر این سیاست داشته باشد، متن به‌روز سیاست " +
                    "همراه با به‌روزرسانی برنامه داخل همین صفحه منتشر می‌شود."
            )
        )
    }
}

@Composable
private fun EmailBox() {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
        modifier = Modifier.fillMaxWidth()
    ) {
        SelectionContainer {
            Text(
                text = SUPPORT_EMAIL,
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            )
        }
    }
}

@Composable
private fun EmailButton() {
    val context = androidx.compose.ui.platform.LocalContext.current
    SoftButton(
        text = tr("Email support", "ارسال ایمیل به پشتیبانی"),
        onClick = { openSupportEmail(context) },
        icon = Icons.Rounded.Email,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun SupportScreen(
    onBack: () -> Unit,
    onEmail: () -> Unit
) {
    LegalPage(
        title = tr("Support", "پشتیبانی"),
        subtitle = tr("Direct contact with the signalmajazi team", "ارتباط مستقیم با تیم signalmajazi"),
        icon = Icons.Rounded.Email,
        onBack = onBack
    ) {
        SectionCard {
            SectionHeader(tr("Support email", "ایمیل پشتیبانی"), Icons.Rounded.SupportAgent)
            Spacer(Modifier.height(10.dp))
            EmailBox()
            Spacer(Modifier.height(12.dp))
            SoftButton(
                text = tr("Email support", "ارسال ایمیل به پشتیبانی"),
                onClick = onEmail,
                icon = Icons.Rounded.Email,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Paragraph(
                tr(
                    "For bug reports, feature requests or questions about how the app works, tap the button above to open your " +
                        "email app with the support address and a ready-made subject. If no email app is installed, copy the address above and use it in a browser.",
                    "برای گزارش خطا، پیشنهاد قابلیت جدید یا سؤال درباره کارکرد برنامه، روی دکمه بالا بزنید تا برنامه ایمیل، " +
                        "ایمیل پشتیبانی را با موضوع آماده باز کند. اگر برنامه ایمیل روی گوشی نصب نباشد، آدرس بالا را کپی و در مرورگر باز کنید."
                )
            )
        }
        BulletSection(
            title = tr("Before you write", "پیش از ارسال پیام"),
            icon = Icons.Rounded.TipsAndUpdates,
            items = listOf(
                tr(
                    "Mention the app version (current version: ${BuildConfig.VERSION_NAME}).",
                    "نسخه برنامه را ذکر کنید (نسخه فعلی: ${BuildConfig.VERSION_NAME})."
                ),
                tr(
                    "Write the server protocol (FTP, FTPS, SFTP or WebDAV) and the exact error message.",
                    "نوع پروتکل سرور (FTP، FTPS، SFTP یا WebDAV) و متن دقیق خطا را بنویسید."
                ),
                tr(
                    "Never include server passwords or private keys in the email.",
                    "از فرستادن رمز عبور یا کلید خصوصی سرور در متن ایمیل خودداری کنید."
                )
            )
        )
        LegalSection(
            title = tr("Common questions", "سوال‌های پرتکرار"),
            icon = Icons.Rounded.QuestionAnswer,
            body = tr(
                "• Server does not connect: check the host, port (FTP 21, SFTP 22), protocol and whether the server allows the connection from this network.\n" +
                    "• Private key is rejected: paste the full key including the BEGIN/END lines, and set the passphrase if the key is encrypted.\n" +
                    "• Where are files saved? In the app's download folder; you can see its size in Settings → App storage.\n" +
                    "• How do I switch the language? Settings → Language: Persian, English or System.",
                "• سرور وصل نمی‌شود: آدرس، پورت (FTP ۲۱، SFTP ۲۲)، پروتکل و اجازه‌دادن سرور برای اتصال از این شبکه را بررسی کنید.\n" +
                    "• کلید خصوصی رد می‌شود: کلید را کامل همراه خطوط BEGIN/END بچسبانید و اگر رمز دارد عبارت عبور را وارد کنید.\n" +
                    "• فایل‌ها کجا ذخیره می‌شوند؟ در پوشه دانلود برنامه؛ حجم آن در «تنظیمات ← حافظه داخلی برنامه» دیده می‌شود.\n" +
                    "• زبان را چطور عوض کنم؟ «تنظیمات ← زبان برنامه»: فارسی، English یا سیستم."
            )
        )
        LegalSection(
            title = tr("Response time", "زمان پاسخ‌گویی"),
            icon = Icons.Rounded.Schedule,
            body = tr(
                "Messages are usually reviewed at the first opportunity. For faster follow-up, choose a short, specific subject " +
                    "(for example \"SFTP connection error\" or \"New feature suggestion\").",
                "پیام‌ها معمولاً در اولین فرصت کاری بررسی می‌شوند. برای پیگیری سریع‌تر، موضوع ایمیل را کوتاه و مشخص بنویسید " +
                    "(مثلاً «خطای اتصال SFTP» یا «پیشنهاد قابلیت جدید»)."
            )
        )
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    LegalPage(
        title = tr("About DriveB", "درباره DriveB"),
        subtitle = tr("Version ${BuildConfig.VERSION_NAME}", "نسخه ${BuildConfig.VERSION_NAME}"),
        icon = Icons.Rounded.Info,
        onBack = onBack
    ) {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconBox(icon = Icons.Rounded.Info, size = 46, iconSize = 24)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("DriveB", style = MaterialTheme.typography.titleMedium)
                    Text(
                        tr(
                            "Professional FTP, FTPS, SFTP and WebDAV server manager",
                            "مدیریت حرفه‌ای سرورهای FTP، FTPS، SFTP و WebDAV"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Paragraph(
                tr(
                    "DriveB is a complete file manager for Android that puts server and file management in your pocket " +
                        "without needing a computer.",
                    "DriveB یک مدیر فایل کامل برای گوشی اندروید است که به‌جای نیاز به کامپیوتر، " +
                        "مدیریت سرور و فایل‌های آن‌ها را همه‌جا در دسترس شما قرار می‌دهد."
                )
            )
        }
        BulletSection(
            title = tr("Key features", "قابلیت‌های کلیدی"),
            icon = Icons.Rounded.AutoAwesome,
            items = listOf(
                tr(
                    "FTP, FTPS, SFTP and WebDAV with multiple servers and live connection stats",
                    "پشتیبانی از FTP، FTPS، SFTP و WebDAV با چند سرور هم‌زمان و نظارت زنده"
                ),
                tr(
                    "Two-pane phone/server browser with multi-select, deep search and folder bookmarks",
                    "مرورگر دوطرفه گوشی و سرور با انتخاب گروهی، جستجوی عمیق و نشانک‌ها"
                ),
                tr(
                    "Direct upload from a URL without saving to the phone first",
                    "آپلود مستقیم از لینک (URL) بدون ذخیره روی گوشی"
                ),
                tr(
                    "Background transfers with queue, resumable downloads, speed limits and Wi-Fi only mode",
                    "انتقال‌های پس‌زمینه با صف، سرعت، ادامه دانلود، محدودیت سرعت و فقط Wi-Fi"
                ),
                tr(
                    "Fast parallel uploads and large-file support",
                    "آپلود موازی سریع و پشتیبانی از فایل‌های حجیم"
                ),
                tr(
                    "Text editor, media player, ZIP management and file permission changes (chmod)",
                    "ویرایشگر متن، پخش‌کننده رسانه، مدیریت ZIP و تغییر مجوز فایل (chmod)"
                ),
                tr(
                    "Secure vault with AES-256-GCM encryption, 4-digit PIN and fingerprint lock",
                    "گاوصندوق امن با رمزنگاری AES-256-GCM، قفل رمز ۴ رقمی و اثر انگشت"
                ),
                tr(
                    "Light/dark/system theme, selectable accent colors and Persian/English interface",
                    "تم روشن/تیره/سیستم، رنگ‌های اصلی قابل انتخاب و رابط فارسی/انگلیسی"
                ),
                tr(
                    "Server backup and restore, file hash calculation and public link copying",
                    "پشتیبان‌گیری و بازیابی سرورها، محاسبه هش فایل و کپی لینک عمومی"
                )
            )
        )
        SectionCard {
            SectionHeader(tr("App information", "اطلاعات برنامه"), Icons.Rounded.Info)
            Spacer(Modifier.height(8.dp))
            Paragraph(
                tr(
                    "App name: DriveB\n" +
                        "Version: ${BuildConfig.VERSION_NAME}\n" +
                        "Developer: signalmajazi team",
                    "نام برنامه: DriveB\n" +
                        "نسخه: ${BuildConfig.VERSION_NAME}\n" +
                        "سازنده: تیم signalmajazi"
                )
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconBox(icon = Icons.Rounded.Bolt, size = 28, iconSize = 16)
                Spacer(Modifier.width(8.dp))
                Text(
                    tr(
                        "No ads • No tracking • No account",
                        "بدون تبلیغات • بدون ردیابی • بدون حساب کاربری"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
