package com.blackblast.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** About screen: version, architecture summary and usage note. */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("دربارهٔ برنامه", "Black Blast AI Game Agent", onBack)

        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("نسخه ۱.۰.۰", style = MaterialTheme.typography.titleMedium)
                Text(
                    "این برنامه یک عامل بازی هوشمند برای بازی پازل تک‌نفرهٔ Block Blast است. " +
                        "موتور آن وضعیت صفحه را با Bitboard نمایش می‌دهد، حرکت‌های قانونی را تولید می‌کند، " +
                        "با جست‌وجوی دقیق و پیش‌بینی احتمالاتی چند حرکت آینده را ارزیابی می‌کند و " +
                        "پس از هر اجرا نتیجه را با پیش‌بینی مقایسه می‌کند.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("معماری", style = MaterialTheme.typography.titleMedium)
                Text(
                    "• موتور مستقل Kotlin (JVM) با جست‌وجوی دقیق، Beam، Expectimax سبک و جدول حافظه\n" +
                        "• رابط کاربری Jetpack Compose با تم روشن/تاریک و راست‌چین فارسی\n" +
                        "• ذخیره‌سازی محلی Room + DataStore بدون هیچ سرور خارجی\n" +
                        "• مسیر ورودی: Accessibility (با رضایت کاربر) یا شبیه‌ساز داخلی",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("حریم خصوصی", style = MaterialTheme.typography.titleMedium)
                Text(
                    "همهٔ پردازش‌ها روی دستگاه انجام می‌شود. هیچ تصویری بدون رضایت کاربر دریافت نمی‌شود، " +
                        "هیچ اطلاعاتی به سرور خارجی ارسال نمی‌شود و هیچ تزریق کد یا دست‌کاری حافظه‌ای انجام نمی‌شود.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "این پروژه یک آزمایش فنی در حوزهٔ هوش مصنوعی بازی است.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
