# قائمة رفع «المؤذن» على Google Play

> خطوات أول إصدار بالترتيب (التوقيع، PEPK، البناء، App content، الاختبار): **[PLAY_RELEASE.md](PLAY_RELEASE.md)**.

## البيانات المؤكدة
| | |
|---|---|
| أول إصدار على Play | `1.2.0` (versionCode `10200`) |
| applicationId | `io.github.yasseralnajjar.muezzin` |
| بريد الدعم (يظهر للعامة) | `yasseralnajjardev@gmail.com` |
| سياسة الخصوصية | https://elmuezzin.vercel.app/privacy |
| شهادة التوقيع SHA-256 | `35:F7:D5:83:9F:C8:C3:2E:15:73:C7:01:5B:E8:2A:E2:4A:FD:1A:E2:3A:CC:E4:E5:B1:75:9C:1B:EC:16:CF:1A` |
| فيديو ترويجي | لا يوجد؛ لقطات شاشة فقط |

شهادة الـkeystore المحلي مطابقة لشهادة إصدارات GitHub. أما أن Play App Signing يستخدم نفس الشهادة فلا يُعتبر مؤكداً
إلا بعد ظهور نفس البصمة في Play Console ← App integrity ← App signing (الخطوة 5.9 في PLAY_RELEASE.md).

## الملف المطلوب
- ارفع `app-play-release.aab` (نسخة **play**) المبني بـ `tools/play/build-play-release.sh 1.2.0`، أو `El-Muezzin-1.2.0.aab` من الـRelease بعد التحقق منه بـ `tools/play/verify-signing.sh`.
- الرفع على Internal testing أولاً، ثم الإنتاج.

## Play Console ← App content
الإجابات التفصيلية لكل نموذج (Data safety، الإعلانات، Advertising ID، Foreground service، `USE_EXACT_ALARM`، الجمهور المستهدف،
تصنيف المحتوى) مع درجة التأكد من كل إجابة: **[PLAY_RELEASE.md §7](PLAY_RELEASE.md)**. باختصار:
- **Ads:** لا. **Advertising ID:** لا (لا يوجد إذن `AD_ID`). **App access:** بدون تسجيل دخول.
- **Data safety:** المقترح «لا بيانات مجموعة ولا مشارَكة»؛ الموقع يُعالَج على الجهاز فقط. يُراجَع بندان في Play Console قبل الإجابة: مكتبة In-App Updates والنسخ الاحتياطي (`allowBackup`). نسخة Play فيها إذن `INTERNET` (معلن في `src/main`) رغم أن كودها لا يتصل بالإنترنت، فلا تكتب «بدون صلاحية إنترنت».
- **Foreground service (mediaPlayback):** لتشغيل صوت الأذان. **يحتاج فيديو** يوضح الأذان شغال وإشعاره وزر الإيقاف، ولقطات المتجر لا تغني عنه.
- **`USE_EXACT_ALARM`:** إقرار بأن الوظيفة الأساسية منبّه لمواقيت الصلاة. فيه خطر رفض؛ الإذن لن يتغير بدون موافقتك.
- **Target audience:** المقترح 13+ (قرارك). **Content rating:** استبيان IARC، والتصنيف يحدده IARC.
- **Category:** Lifestyle (أو Books & Reference). لا تستخدم كلمات مضلِّلة أو أسماء تطبيقات أخرى في العنوان.

## الأصول المطلوبة للمتجر
- أيقونة 512×512 PNG، Feature graphic 1024×500، 2–8 لقطات شاشة للهاتف (التابلت اختياري). لا فيديو ترويجي.
- وصف قصير (80 حرف) وطويل بدون حشو كلمات مفتاحية أو ادعاءات مثل «الأفضل/رقم 1».
- النصوص الجاهزة وقائمة اللقطات المطلوبة ومواصفاتها: **[store_listing.md](store_listing.md)**.

## نسختان من نفس التطبيق (Product flavors)
| | `github` (APK على GitHub Releases) | `play` (AAB على Google Play) |
|---|---|---|
| البناء | `assembleGithubRelease` | `bundlePlayRelease` |
| التحديث | المحدِّث الحالي من GitHub بدون أي تغيير: فحص دوري، إشعار، تحميل وتثبيت الـAPK | Google Play In-App Updates (تحديث فوري immediate)، ولو ماينفعش يفتح صفحة التطبيق على المتجر |
| `REQUEST_INSTALL_PACKAGES` | موجودة | **غير موجودة** |
| `Updater` / `RemoteNotes` / `UpdateJobService` / `InstallResultReceiver` | موجودة (`app/src/github`) | **غير موجودة**؛ بدلها `app/src/play` |

- الكود المشترك كله في `app/src/main`؛ كروت ملاحظات الإصدار المشتركة في `ui/ReleaseNotesUi.kt`.
- نفس `applicationId` (`io.github.yasseralnajjar.muezzin`) للنسختين.
- نسخة Play: صفحة «التحديثات» تسأل Google Play عن إصدار أحدث (وده اللي بيظهر النقطة على تبويب الإعدادات)، وزر «حدّث من Google Play» يفتح شاشة التحديث بتاعة Play. لو التطبيق مش متثبّت من Play (مثلاً نسخة اختبار محلية) أو Play مش متاح، يظهر زر يفتح صفحة التطبيق على المتجر.
- اختبار In-App Updates لازم يكون من نسخة متثبّتة من Play (Internal testing / Internal app sharing)؛ من نسخة مثبّتة يدوياً هيظهر «تعذّر التحقق من Google Play».

## ما تم تعديله في الكود لتفادي الرفض
- إزالة المحدِّث الذاتي من GitHub و`REQUEST_INSTALL_PACKAGES` من نسخة Play (سياسة Device and Network Abuse تمنع التطبيق من تحديث نفسه من خارج Play).
- المنبّهات الدقيقة: `USE_EXACT_ALARM` موجودة (و`SCHEDULE_EXACT_ALARM` حتى Android 12L فقط) لأن `setAlarmClock` يحتاجها على Android 12+. لازم تملا نموذج **Exact alarm** في App content؛ لو جوجل رفضت بسبب الإذن ده، هنتعامل معاه وقتها.
- إزالة `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (مقيّدة) واستبدالها بفتح شاشة إعدادات البطارية.
- `targetSdk/compileSdk = 36` (مطلوب للتطبيقات الجديدة بعد 31 أغسطس 2026).
- بناء AAB بجانب APK في الـworkflow.

## تنبيهات غير برمجية (مهم)
- **حقوق تسجيلات الأذان:** ملفات MP3 لمؤذنين (المنشاوي، عبد الباسط، رفعت، مكة، القطامي) قد تكون محمية بحقوق نشر. جوجل ترفض/تحذف عند الشكوى. تأكد من الترخيص أو استخدم تسجيلات مرخّصة/خاصة بك أو بترخيص مفتوح، وأضف المصدر في شاشة «عن المؤذن».
- **المحتوى الديني:** راجع نصوص الأذكار والقرآن من مصدر موثوق، وتجنّب أي ادعاء بالفتوى.
- مفتاح التوقيع: احتفظ بنسخة احتياطية من keystore وكلمات السر، ومعك Play App Signing.

## ملفات المتجر الجاهزة (`docs/store/`)
- `icon_512.png` — أيقونة 512×512 (نفس شكل أيقونة التطبيق).
- `feature_graphic_1024x500.png` — الصورة الرئيسية.
- `screenshots/01..08_*.png` — لقطات 1080×1920 قديمة: **لا تُرفع**. فيها قناة شفافية (Play يرفضها)، وشريط التنقل فيها «الأذكار» بدل «القراءة»، وشريط الحالة مرسوم. أعد التقاطها من التطبيق حسب القائمة في store_listing.md.
- مفيش لقطات تابلت 7/10 بوصة؛ اختيارية.
