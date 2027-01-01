# Black Blast AI — بازی‌یار هوشمند / AI Game Agent

[![Build](https://github.com/TN19008/Black-blast/actions/workflows/build.yml/badge.svg)](https://github.com/TN19008/Black-blast/actions/workflows/build.yml)
[![Download APK](https://img.shields.io/badge/Download-APK-E8862E?logo=android&logoColor=white)](https://github.com/TN19008/Black-blast/releases/download/latest/BlackBlast-AI-v1.2.0.apk)

یک اپلیکیشن اندروید Native و کاملاً آفلاین که به‌عنوان **عامل بازی هوشمند** برای بازی پازل تک‌نفرهٔ Block Blast عمل می‌کند: صفحه را تحلیل می‌کند، چند حرکت آینده را پیش‌بینی می‌کند، بهترین حرکت را انتخاب و اجرا می‌کند و نتیجه را ارزیابی می‌کند.

A native, fully offline Android app that acts as an **AI game agent** for the single-player puzzle game Block Blast: it observes the board, predicts several moves ahead, executes the best move, and verifies the outcome.

## قابلیت‌ها / Features

- **موتور پیش‌بینی تطبیقی (Adaptive Predictive Engine):** نمایش Bitboard صفحهٔ ۸×۸، تولید حرکت‌های قانونی، شبیه‌ساز دقیق قوانین، جست‌وجوی کامل سه قطعهٔ فعلی، پیش‌بینی احتمالاتی قطعات آینده (Expectimax سبک + Beam + جدول حافظه)، تعمیق تدریجی با بودجهٔ زمانی و برنامه‌ریزی با افق متحرک.
- **پنل شناور کنترل سریع:** شروع/توقف، توقف اضطراری، وضعیت زندهٔ موتور و مدیریت سه نقطهٔ کنترلی.
- **آزمایشگاه داخلی:** شبیه‌ساز واقعی Block Blast داخل خود برنامه؛ موتور را در حال اجرا ببینید (حالت‌های خودکار، تطبیقی و «فقط پیشنهاد»).
- **پروفایل‌های مستقل بازی** با قدرت، سرعت و مسیر ورودی جداگانه (Room + DataStore).
- **مانیتورینگ زنده با دادهٔ واقعی:** تأخیر تصمیم، گره بر ثانیه، نرخ Cache، حافظه، تصمیم در دقیقه — بدون هیچ عدد ساختگی.
- **آزمایش موتور (۹ بررسی واقعی):** مجوزها، سرویس، نقاط، منابع، موتور تحلیل، موتور تصمیم، رابط ورودی، ذخیره‌سازی، سازگاری دستگاه.
- **حریم خصوصی:** کاملاً آفلاین؛ بدون سرور؛ بدون تزریق کد یا دست‌کاری حافظه؛ دریافت تصویر فقط با رضایت کاربر.

## معماری / Architecture

```
app/      → اپ اندروید: Kotlin + Jetpack Compose + Room + DataStore
engine/   → موتور هوشمند مستقل: Kotlin JVM خالص (قابل‌آزمایش بدون اندروید)
docs/     → مستندات دوزبانه: مشخصات، طرح پروژه، تجربه‌نامه، گزارش ساخت
```

- **موتور (engine/):** `Bitboard`، `Pieces` (۲۹ شکل)، `Rules` (شبیه‌ساز مرجع)، `Evaluator` (تحرک/فضا/بن‌بست)، `Search` (جست‌وجوی دقیق + TT + rollout)، `PredictiveAgent`، `SelfPlay` (بنچمارک seeded).
- **اپ (app/):** داشبورد، آزمایشگاه، پروفایل‌ها، تنظیمات پیشرفته، مانیتورینگ، آزمایش موتور، گزارش‌ها، پنجرهٔ شناور و سرویس Accessibility برای مسیر ورودی واقعی.

## بیلد / Build

```bash
# تست موتور
cd engine && ./gradlew test

# بنچمارک موتور
cd engine && ./gradlew run --args "4 200"

# ساخت APK
cd app && ./gradlew :app:assembleRelease
```

APK در `app/app/build/outputs/apk/release/` ساخته می‌شود. بیلد رسمی در **GitHub Actions** انجام می‌شود و در [Releases](https://github.com/TN19008/Black-blast/releases/latest) منتشر می‌شود.

The official APK is built by **GitHub Actions** and published under [Releases](https://github.com/TN19008/Black-blast/releases/latest).

## دانلود / Download

**[⬇ دانلود مستقیم APK](https://github.com/TN19008/Black-blast/releases/download/latest/BlackBlast-AI-v1.2.0.apk)**

- نسخه: 1.2.0 | حداقل اندروید: 8.0 (API 26) | امضا: تست (debug-signed) — برای نصب، «منابع ناشناخته» را فعال کنید.

## مستندات / Documentation

| فایل | توضیح / Description |
|---|---|
| [توضیحات بازی (Game Description)](docs/توضیحات%20بازی%20(Game%20Description).md) | قوانین کامل بازی Block Blast |
| [توضیحات برنامه (App Specification)](docs/توضیحات%20برنامه%20(App%20Specification).md) | مشخصات محصول، UI/UX و معماری فنی |
| [ویژگی و روش حل (Features and Solution)](docs/ویژگی%20و%20روش%20حل%20(Features%20and%20Solution).md) | معماری موتور پیش‌بینی و روش حل |
| [طرح پروژه (Project Brief)](docs/طرح%20پروژه%20(Project%20Brief).md) | الزامات، تصمیم‌ها و معیارهای تکمیل |
| [تجربه (Experience Log)](docs/تجربه%20(Experience%20Log).md) | تجربه‌های ثبت‌شده در طول مسیر ساخت |
| [گزارش ساخت (Build Report)](docs/گزارش%20ساخت%20(Build%20Report).md) | گزارش نهایی بیلد و آزمون‌ها |

## نکتهٔ مهم / Note

این پروژه یک آزمایش فنی در حوزهٔ هوش مصنوعی بازی‌هاست و فقط برای بازی تک‌نفرهٔ Block Blast در محیط آزمایشی طراحی شده است. مسیر ورودی آن از مجاری رسمی اندروید (Accessibility با رضایت کاربر) یا شبیه‌ساز داخلی استفاده می‌کند و هیچ تزریق کد یا دست‌کاری حافظه‌ای انجام نمی‌دهد.

This project is a technical AI-game experiment for the single-player puzzle Block Blast. It only uses official Android input paths (user-consented Accessibility) or the built-in simulator — no code injection or memory manipulation.
