# Google Maps Data Extractor — Android

تطبيق أندرويد (Kotlin + Jetpack Compose + Material 3) لاستخراج بيانات الأنشطة التجارية
من **Google Places API (New) — Text Search**: ابحث بكلمة + منطقة، واحصل على الاسم
والتصنيف والهاتف والعنوان والموقع والتقييم ورابط الخرائط، ثم صدّر النتائج CSV أو Excel.

An Android app (Kotlin + Jetpack Compose + Material 3) that extracts business data
from the **Google Places API (New) Text Search**: search by keyword + area and export
name, category, phone, address, website, rating and Maps link to CSV or Excel.

---

## المميزات / Features

- 🔍 بحث نصي: كلمة بحث + دولة/مدينة/منطقة، مع اختيار لغة النتائج (عربي/English)
- 📄 حتى **60 نتيجة** لكل بحث (20 في الصفحة × 3 صفحات) — وهو الحد الأقصى الرسمي
  لـ Google Places Text Search، مع إزالة التكرار تلقائيًا برقم المكان (Place ID)
- ⏸️ إيقاف مؤقت / استكمال / إيقاف أثناء الاستخراج، وشريط تقدم وحالة مباشرة
- 🎛️ فلاتر: أقل تقييم، به هاتف فقط، به موقع فقط، الأنشطة المفتوحة فقط
- 📞 أزرار سريعة في كل بطاقة: اتصال، فتح الموقع، فتح خرائط جوجل
- 📤 تصدير **CSV** (UTF-8 BOM عشان العربي يظهر صح في Excel) و**XLSX** حقيقي
  (تجميد صف العناوين + AutoFilter) — بدون أي مكتبات جداول خارجية
- 🕘 سجل آخر 20 عملية بحث محفوظ محليًا، واضغط أي عملية لإعادة استخدامها
- 🔑 مفتاح API خاص بك يُحفظ **على الهاتف فقط** — لا مفاتيح داخل الكود أبدًا
- 🌙 واجهة Material 3 بألوان ديناميكية (Android 12+) ودعم الوضع الليلي وRTL

## الإعداد / Setup

1. من [Google Cloud Console](https://console.cloud.google.com/):
   - أنشئ مشروعًا وفعّل **Places API (New)** والفوترة (Billing).
   - أنشئ API Key وقيّده (Application restriction: Android app + بصمة SHA-1،
     وAPI restriction: Places API فقط).
2. ثبّت التطبيق، وافتح ⚙ **الإعدادات** والصق المفتاح ثم «حفظ».
3. اكتب كلمة البحث والمكان واضغط «بدء الاستخراج».

> ⚠️ **ملحوظة مهمة عن الحد الأقصى:** Google Places Text Search يرجّع 60 نتيجة كحد
> أقصى لأي بحث واحد. لجمع بيانات أكبر، قسّم البحث جغرافيًا أو حسب التصنيف
> (مثال: «محلات خيوط في القاهرة»، «محلات خيوط في الجيزة»…) وادمج الملفات —
> التطبيق يزيل التكرار داخل كل عملية بحث برقم المكان.
>
> **Note on the 60-result cap:** Text Search returns at most 60 places per query.
> For larger datasets, split searches by area/category and merge the exports.

## البناء / Build

المتطلبات: JDK 17، Android SDK 35.

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # debug APK → app/build/outputs/apk/debug/
./gradlew assembleRelease     # minified release APK (unsigned)
```

أو افتح المشروع في Android Studio واضغط Run.
كل Push يشغّل الاختبارات ويبني APK تلقائيًا عبر GitHub Actions
(الملف الناتج موجود في تبويب Actions كـ Artifact).

## البنية / Architecture

```
app/src/main/java/com/bright/maps/extractor/
├── MainActivity.kt          # نقطة الدخول فقط
├── model/                   # PlaceResult, SearchHistory, PlaceFilters, RunState
├── data/
│   ├── PlacesApi.kt         # عميل Places API (New) + تحليل JSON + رسائل أخطاء عربية
│   └── SettingsStore.kt     # مفتاح API والسجل (محلي فقط)
├── domain/
│   └── PlaceLogic.kt        # إزالة التكرار + الفلاتر (منطق نقي قابل للاختبار)
├── export/
│   └── Exporter.kt          # CSV + XLSX بدون مكتبات خارجية
└── ui/
    ├── ExtractorScreen.kt   # واجهة Compose
    ├── ExtractorViewModel.kt# حالة UI (StateFlow) ومنطق الاستخراج
    └── theme/               # Material 3 theme
```

الاختبارات في `app/src/test/` وتغطي: إزالة التكرار، الفلاتر، تصدير CSV/XLSX
(بما فيه الهروب من حقن الصيغ Formula Injection)، وتحليل رد Google ورسائل الأخطاء.

## الخصوصية والأمان / Privacy & security

- لا يوجد أي مفتاح API في الكود أو في الـ repo.
- المفتاح يُحفظ في SharedPreferences على الجهاز، ومستثنى من النسخ الاحتياطي
  ونقل البيانات (`backup_rules.xml` / `data_extraction_rules.xml`).
- التطبيق لا يجمع أي بيانات ولا يتصل بأي خادم غير `places.googleapis.com`.
- ملفات APK ومخرجات البناء لا تُرفع إلى Git (`.gitignore`) — تُبنى عبر CI.

## حدود معروفة / Known limitations

- 60 نتيجة كحد أقصى لكل بحث (حد Google، وليس حد التطبيق).
- بعض الأنشطة لا تنشر هاتفًا/موقعًا على خرائط جوجل، فتظهر الحقول فارغة.
- تكلفة الاستخدام حسب أسعار Google Places API وحقول البيانات المطلوبة
  (FieldMask مقتصر على الحقول المعروضة/المصدّرة فقط لتقليل التكلفة).
