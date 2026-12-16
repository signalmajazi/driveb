package ir.driveb.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import ir.driveb.app.BuildConfig
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.TintedIconBox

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
                Icon(Icons.Rounded.ArrowBack, contentDescription = "بازگشت")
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

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    LegalPage(
        title = "حریم خصوصی",
        subtitle = "آخرین به‌روزرسانی: آذر ۱۴۰۵",
        icon = Icons.Rounded.PrivacyTip,
        onBack = onBack
    ) {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconBox(icon = Icons.Rounded.PrivacyTip, size = 34, iconSize = 18)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("تاریخ به‌روزرسانی", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("آذر ۱۴۰۵", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        SectionCard {
            SectionTitle("خلاصه")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "DriveB یک برنامه مدیریت فایل و سرور است که روی دستگاه شما کار می‌کند. " +
                    "این برنامه هیچ حساب کاربری ندارد، هیچ اطلاعاتی را به سرورهای ما یا شخص سوم ارسال نمی‌کند " +
                    "و هیچ ابزار تحلیلی، تبلیغات یا ردیاب رفتاری در آن وجود ندارد."
            )
        }
        SectionCard {
            SectionTitle("اطلاعاتی که ذخیره می‌شود")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "• اطلاعات سرورها (نام، آدرس، نام کاربری و رمز) فقط روی همین دستگاه و در فضای خصوصی برنامه ذخیره می‌شود.\n" +
                    "• رمز ورود برنامه به‌صورت هش و در گاوصندوق امن با رمزنگاری AES-256-GCM ذخیره می‌شود و کلید آن از دستگاه خارج نمی‌شود.\n" +
                    "• فایل‌های دانلودشده، موقت‌ها و گاوصندوق فقط روی حافظه همین دستگاه قرار دارند.\n" +
                    "• هیچ داده‌ای روی سرورهای ما جمع‌آوری یا نگهداری نمی‌شود."
            )
        }
        SectionCard {
            SectionTitle("اتصال به سرورها و لینک‌ها")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "وقتی سرور یا لینک مستقیمی را اضافه می‌کنید، برنامه فقط برای انجام همان درخواست (مرور فایل، آپلود، دانلود یا آپلود از لینک) " +
                    "به آن آدرس متصل می‌شود. اتصال‌های FTP/FTPS/SFTP/WebDAV مستقیماً بین دستگاه شما و سرور انتخابی‌تان برقرار می‌شود " +
                    "و از هیچ سرور واسطی عبور نمی‌کند."
            )
        }
        SectionCard {
            SectionTitle("مجوزهای برنامه")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "• اینترنت: برای اتصال به سرور و دریافت لینک‌های مستقیم.\n" +
                    "• وضعیت شبکه: برای تشخیص اتصال Wi-Fi در حالت «فقط Wi-Fi».\n" +
                    "• اعلان‌ها: برای نمایش پیشرفت انتقال و اعلان پایان آپلود/دانلود.\n" +
                    "• اثر انگشت (اختیاری): فقط برای باز کردن قفل برنامه؛ اطلاعات اثر انگشت در برنامه ذخیره نمی‌شود.\n" +
                    "• نگه داشتن صفحه روشن (اختیاری): فقط در صورت فعال بودن گزینه مربوطه."
            )
        }
        SectionCard {
            SectionTitle("کنترل و حذف داده‌ها")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "شما در هر زمان می‌توانید سرورها را حذف کنید، پاک‌سازی حافظه موقت را از تنظیمات اجرا کنید " +
                    "یا با حذف برنامه از دستگاه، تمام داده‌های ذخیره‌شده روی گوشی پاک می‌شود. " +
                    "هیچ داده‌ای برای حذف از سمت ما وجود ندارد چون چیزی جمع‌آوری نمی‌شود."
            )
        }
        SectionCard {
            SectionTitle("تغییرات سیاست")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "در صورت اضافه شدن قابلیتی که نیاز به تغییر این سیاست داشته باشد، متن به‌روز سیاست " +
                    "همراه با به‌روزرسانی برنامه داخل همین صفحه منتشر می‌شود."
            )
        }
    }
}

@Composable
fun SupportScreen(
    onBack: () -> Unit,
    onEmail: () -> Unit
) {
    LegalPage(
        title = "پشتیبانی",
        subtitle = "ارتباط مستقیم با تیم signalmajazi",
        icon = Icons.Rounded.Email,
        onBack = onBack
    ) {
        SectionCard {
            SectionTitle("ایمیل پشتیبانی")
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Text(
                        text = "mihanp20@gmail.com",
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            SoftButton(
                text = "ارسال ایمیل به پشتیبانی",
                onClick = onEmail,
                icon = Icons.Rounded.Email,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "برای گزارش خطا، پیشنهاد قابلیت جدید یا سؤال درباره کارکرد برنامه، روی دکمه بالا بزنید تا برنامه ایمیل، " +
                    "ایمیل پشتیبانی را با موضوع آماده باز کند. اگر برنامه ایمیل روی گوشی نصب نباشد، آدرس بالا را کپی و در مرورگر باز کنید."
            )
        }
        SectionCard {
            SectionTitle("پیش از ارسال پیام")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "• نسخه برنامه را ذکر کنید (نسخه فعلی: ${BuildConfig.VERSION_NAME}).\n" +
                    "• نوع پروتکل سرور (FTP، FTPS، SFTP یا WebDAV) و متن دقیق خطا را بنویسید.\n" +
                    "• از فرستادن رمز عبور یا کلید خصوصی سرور در متن ایمیل خودداری کنید."
            )
        }
        SectionCard {
            SectionTitle("زمان پاسخ‌گویی")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "پیام‌ها معمولاً در اولین فرصت کاری بررسی می‌شوند. برای پیگیری سریع‌تر، موضوع ایمیل را کوتاه و مشخص بنویسید " +
                    "(مثلاً «خطای اتصال SFTP» یا «پیشنهاد قابلیت جدید»)."
            )
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    LegalPage(
        title = "درباره DriveB",
        subtitle = "نسخه ${BuildConfig.VERSION_NAME}",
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
                        "مدیریت حرفه‌ای سرورهای FTP، FTPS، SFTP و WebDAV",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Paragraph(
                "DriveB یک مدیر فایل کامل برای گوشی اندروید است که به‌جای نیاز به کامیپوتر، " +
                    "مدیریت سرور و فایل‌های آن‌ها را همه‌جا در دسترس شما قرار می‌دهد."
            )
        }
        SectionCard {
            SectionTitle("قابلیت‌های کلیدی")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "• پشتیبانی از FTP، FTPS، SFTP و WebDAV با چند سرور هم‌زمان و نظارت زنده\n" +
                    "• مرورگر دوطرفه گوشی و سرور با انتخاب گروهی، جستجوی عمیق و نشانک‌ها\n" +
                    "• آپلود مستقیم از لینک (URL) بدون ذخیره روی گوشی\n" +
                    "• انتقال‌های پس‌زمینه با صف، سرعت، ادامه دانلود، محدودیت سرعت و فقط Wi-Fi\n" +
                    "• آپلود موازی سریع و پشتیبانی از فایل‌های حجیم\n" +
                    "• ویرایشگر متن، پخش‌کننده رسانه، مدیریت ZIP و تغییر مجوز فایل (chmod)\n" +
                    "• گاوصندوق امن با رمزنگاری AES-256-GCM، قفل رمز ۴ رقمی و اثر انگشت\n" +
                    "• تم روشن/تیره/سیستم و رنگ‌های اصلی قابل انتخاب\n" +
                    "• پشتیبان‌گیری و بازیابی سرورها، محاسبه هش فایل و کپی لینک عمومی"
            )
        }
        SectionCard {
            SectionTitle("اطلاعات برنامه")
            Spacer(Modifier.height(8.dp))
            Paragraph(
                "نام برنامه: DriveB\n" +
                    "نسخه: ${BuildConfig.VERSION_NAME}\n" +
                    "سازنده: تیم signalmajazi\n" +
                    "پشتیبانی: mihanp20@gmail.com\n" +
                    "مخزن پروژه: github.com/signalmajazi/driveb"
            )
        }
    }
}
