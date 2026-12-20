# Maps Data Extractor — Android

تطبيق أندرويد (Kotlin + Jetpack Compose + Material 3) لاستخراج بيانات الأنشطة التجارية:
ابحث بكلمة + منطقة، واحصل على الاسم والتصنيف والهاتف والعنوان والموقع وساعات العمل
ورابط الخرائط، ثم صدّر النتائج CSV أو Excel.

**يشتغل مباشرة بدون أي مفتاح API أو تسجيل** — مصدر البيانات الافتراضي هو
**OpenStreetMap** المجاني (Nominatim + Overpass). البيانات © OpenStreetMap contributors.
ويمكن اختياريًا استخدام Google Places بمفتاحك الخاص من الإعدادات.

An Android app (Kotlin + Jetpack Compose + Material 3) that extracts business data
by keyword + area and exports name, category, phone, address, website, opening
hours and Maps link to CSV or Excel. **Works out of the box with no API key** —
the default source is free **OpenStreetMap** data (Nominatim + Overpass),
© OpenStreetMap contributors. Google Places is an optional source with your own key.

---

## المميزات / Features

- 🔍 بحث نصي: كلمة بحث + دولة/مدينة/منطقة، مع اختيار لغة النتائج (عربي/English)،
  وفهم للكلمات العربية (مثال: «محلات خيوط» تُترجم تلقائيًا لتصنيفات OSM)
- 🆓 **بدون مفتاح**: OpenStreetMap افتراضيًا، حتى **500 نتيجة** لكل بحث،
  مع إزالة التكرار تلقائيًا (بما فيه تكرار node/way لنفس النشاط)
- ⏸️ إيقاف مؤقت / استكمال / إيقاف أثناء الاستخراج، وشريط تقدم وحالة مباشرة
- 🎛️ فلاتر: به هاتف فقط، به موقع فقط، الأنشطة المفتوحة فقط
- 📞 أزرار سريعة في كل بطاقة: اتصال، فتح الموقع، فتح الخرائط
- 📤 تصدير **CSV** (UTF-8 BOM عشان العربي يظهر صح في Excel) و**XLSX** حقيقي
  (تجميد صف العناوين + AutoFilter) — بدون أي مكتبات جداول خارجية
- 🕘 سجل آخر 20 عملية بحث محفوظ محليًا، واضغط أي عملية لإعادة استخدامها
- 🔑 Google Places اختياري تمامًا بمفتاحك الخاص (يُحفظ على الهاتف فقط) — لا مفاتيح داخل الكود أبدًا
- 🌙 واجهة Material 3 بألوان ديناميكية (Android 12+) ودعم الوضع الليلي وRTL

## الإعداد / Setup

**لا يوجد إعداد.** ثبّت التطبيق، اكتب كلمة البحث والمكان، واضغط «بدء الاستخراج».

> 💡 نصيحة: البحث في مدينة/منطقة أصغر أسرع وأدق من دولة كاملة.
> بيانات OpenStreetMap يعتمد اكتمالها على مساهمات المجتمع، فبعض الأنشطة
> قد لا يكون لها هاتف/موقع مسجل.
>
> **اختياري — Google Places:** من ⚙ الإعدادات اختر «Google Places (اختياري)»
> والصق مفتاحك (يحتاج تفعيل Places API (New) والفوترة في Google Cloud،
> وحدّه 60 نتيجة لكل بحث). بدون مفتاح، المصدر المجاني هو الافتراضي دائمًا.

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
│   ├── OsmApi.kt            # OpenStreetMap (Nominatim + Overpass) — المصدر الافتراضي المجاني
│   ├── PlacesApi.kt         # Google Places (اختياري) + تحليل JSON + رسائل أخطاء عربية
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
(بما فيه الهروب من حقن الصيغ Formula Injection)، وبناء استعلامات Overpass
وتحليل ردود OpenStreetMap وGoogle ورسائل الأخطاء.

## الخصوصية والأمان / Privacy & security

- لا يوجد أي مفتاح API في الكود أو في الـ repo.
- المفتاح يُحفظ في SharedPreferences على الجهاز، ومستثنى من النسخ الاحتياطي
  ونقل البيانات (`backup_rules.xml` / `data_extraction_rules.xml`).
- التطبيق لا يجمع أي بيانات؛ يتصل فقط بخوادم OpenStreetMap
  (`nominatim.openstreetmap.org` و`overpass-api.de`)، وبـ `places.googleapis.com`
  فقط إذا اخترت Google Places اختياريًا. بيانات OSM © OpenStreetMap contributors (ODbL).
- ملفات APK ومخرجات البناء لا تُرفع إلى Git (`.gitignore`) — تُبنى عبر CI.

## حدود معروفة / Known limitations

- اكتمال بيانات OpenStreetMap يختلف من منطقة لأخرى؛ بعض الأنشطة بلا هاتف/موقع مسجل.
- لا توجد تقييمات في بيانات OpenStreetMap (لا نعرض قيمًا وهمية).
- البحث في دولة كاملة قد يكون بطيئًا — المدينة/المنطقة أسرع.
- Google Places (الاختياري): 60 نتيجة كحد أقصى وتكلفة حسب أسعار Google.
