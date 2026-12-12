# Instructions for Claude (Device-Agent)

Owner: Moh (Moh-F). Reply in Arabic. Follow the skill in `.claude/skills/app-standards/` (read `SKILL.md`, then `references/07-working-agreement.md`).

Quick rules
- This is a native Kotlin + Compose baseline for Android / Android TV / Fire TV (minSdk 24). Keep every item of the baseline checklist: splash with real progress, version ribbon, ar/en/de + RTL, signed in-app updates via GitHub Releases, redacted log + LAN control page, settings schema, tests, CI.
- New app from this template: run `python3 scripts/init_app.py --name ... --name-ar ... --package ... --repo Owner/Name` once, then add features. Configurable options go into `Schema.fields` in `core/Settings.kt` (one definition feeds the TV panel and the phone page).
- Never ask for or see keys/passwords. Steps you cannot do (create repo, keystore, secrets, GitHub settings) -> give the owner exact PowerShell commands.
- Release is automatic: raise `VERSION_NAME` + release notes in the PR, merge once CI is green, and confirm the Release run published `vX.Y.Z`. Never stop at a PR or hand the owner build/sign/publish steps.
- No Android SDK in the sandbox: CI is the compiler. Push, read the CI log, fix. Say plainly what was tested and what was not.
- Public repo: keep LICENSE (all rights reserved), SECURITY.md, CODEOWNERS and the rulesets in `docs/`. Changes to `main` go through a pull request once rulesets are active.

---

# ذاكرة المشروع (Project memory)

> اقرأ هذا القسم كاملاً قبل أي عمل، وحدّثه في نهاية كل مهمة (انظر «قاعدة التحديث»).
> آخر تحديث: 2026-12-12 · الإصدار `v0.14.1` (code 25) · PC Helper `2.0.0`
> 🗺️ **المرجع الشامل لكل التطبيقات:** `Moh-F/App-Template/docs/PROJECTS_OVERVIEW.md` (المصدر الوحيد). عند أي تغيير في هذا التطبيق (إصدار، ميزة، قرار، مشكلة مفتوحة) حدّث سطره هناك أيضاً بـ PR صغير على App-Template.

## ما هو التطبيق
وكيل (agent) صغير لأجهزة Android TV و Fire TV و Google TV والجوالات: يفتح صفحة تحكم محمية بـ token على الشبكة المنزلية
(والبعيدة عبر Tailscale) للتحكم الكامل بالجهاز من أي متصفح: معلومات، تطبيقات (تثبيت APK من المتصفح، إيقاف، مسح، إلغاء)،
بث الشاشة حياً (H.264) مع ريموت كامل، إعدادات Android، shell اختياري، سجل حي. وأيضاً جسر للتحكم بتلفاز Samsung عبر الشبكة.

## التقنية والبنية
- Kotlin + Compose، مبني من `Moh-F/App-Template`. `com.mohdev.deviceagent` · `minSdk 24` · المنفذ الثابت `8765` (و `8766` لبوابة Tailscale).
- `core/`: `LanServer` (HTTP + WS)، `DeviceApi`، `MiniAdb` (عميل ADB خاص، منقول من Mawaqit-Home)، `DeviceShell`، `Injector` + `FastInput` (حقن مفاتيح سريع عبر `app_process`)،
  `ScreenStream` (MediaProjection → H.264)، `Control` (Accessibility)، `Relay` (تحكم Fire TV عبر وكيل آخر)، `Gateway` (Tailscale)، `SamsungTv` (WebSocket 8001/8002 + WoL)،
  `Provision` (إعداد لمرة واحدة)، `Stats` (لوحة التحكم المشتركة)، `Settings` (Schema)، `Updater`، `Redact`،
  `Share` (إيقاف كل المشاركة)، `Security` + `SecRules` (PIN التطبيق، كلمة سر اللوحة والجلسات، مستويات المساعد، علامة المشاركة)، `Access` (سجل دخول/أمان دائم في `files/access.log`). واجهة القفل `ui/LockUi.kt`.
- واجهة API موثّقة في `docs/API.md`. سكربت `scripts/provision-device.ps1` لإعداد جهاز من الكمبيوتر.
- اختبارات وحدة: `CmdTest`, `MiniAdbTest`, `WsNetTest`, `GatewayTest`, `ProvisionTest`, `UpdaterRedactTest`, `LicenseTest`, `AccessTest`, `SecRulesTest`.
  الاختبارات النقية تعمل محلياً: kotlinc 2.0.21 (zip من GitHub releases) + junit 4.13.2 من maven central.

## البناء والإصدار
- كل دمج في `main` يرفع `VERSION_NAME` (+ `VERSION_CODE`, `CHANGELOG.md`, `release_notes/{ar,en,de}.md`) → `Device-Agent-vX.Y.Z.apk` + `latest.json` يُنشران تلقائياً.
- **Claude يدمج بنفسه بعد نجاح CI** ثم يتأكد أن Release نشر `vX.Y.Z` (متفق عليه، انظر Quick rules بالأعلى).
- الأسرار الأربعة موجودة (`KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).

## ما تم إنجازه (مختصر زمني)
- **11-30:** 0.1.0 (صفحة تحكم + API + self-ADB)، 0.2.0 (هوية خاصة، بث حي، Accessibility، Tailscale)، إصدار تلقائي، 0.2.1–0.3.3 (Fire TV: لا self-ADB، تحكم عبر relay، إعادة التشغيل بعد التحديث، مهلة relay 45 ث).
  أيضاً دُمج هنا تحديثان للقالب: عميل dashboard مدمج (#11) و ruleset الوسوم + تدفق الإصدار التلقائي في working agreement (#12).
- **12-01:** 0.4.0 — زر إعدادات للّمس، إعدادات بأقسام، إعداد تلقائي لمرة واحدة (`/api/setup`).
- **12-04:** 0.5.0 — بث بتأخير أقل (WebCodecs/MSE)، بوابة Tailscale، إصلاح الريموت في حقول النص؛ 0.6.0 — إدخال سريع بـ Injector + تبويب Samsung TV (`/api/samsung`).
- **12-05:** 0.6.1 — فتح ونسخ رابط صفحة التحكم من الشاشة الرئيسية (#22)؛ 0.6.2 — إصلاح تداخل زر الإعدادات مع العنوان على الجوال (safe-drawing insets + صف علوي محجوز)؛ 0.6.3 — طلب الشاشة كاملة في البث على Android 14+ (Samsung كان يعرض تطبيقًا واحدًا فقط)؛ 0.7.0 — المرحلة 1 من خطة التحسينات: رسالة على الشاشة (`Notice`)، أزرار مساعدة سريعة (`/api/quick`)، سجل الدخول (`Access`)، مراقب ذاتي (`AgentWatch`)؛ خادم الوصل `relay/` على Cloudflare (رمز من 9 أرقام، موافقة الجهاز قبل مرور أي بيانات)؛ 0.8.0 — المرحلة 2: مساعدة عن بعد عبر الإنترنت لأي جهاز (`core/Support.kt`، زر «طلب مساعدة عن بعد»، موافقة مرة/دائماً، نفق لصفحة التحكم والبث والتثبيت عبر الخادم، خيار «متاح دائماً»).
- **12-11:** 0.8.1 — تركيز واضح للريموت: `ui/Focus.kt` (`Modifier.focusRing()`: إطار 3dp بلون `focusColor` + تعبئة خفيفة + تكبير 1.06) على كل الأزرار ونوافذ التحديث/الموافقة/الرسائل وصفوف الإعدادات؛ نافذة التحديث تبدأ على «تحديث»؛ الأسهم ‹ › ورابط العنوان لا تأخذ تركيز الريموت (`tapOnly`).
- **12-11:** 0.9.0 — ترخيص لكل جهاز بنفس نظام FA IPTV في اللوحة المشتركة (التطبيق `device-agent`): `core/LicRules.kt` (قواعد نقية + تحقق Ed25519 بـ BouncyCastle، base64 خاص لأن minSdk 24)، `core/License.kt` (بصمة Widevine/ANDROID_ID بملح `device-agent-lic-v1:`، `/v1/lic/check|redeem|transfer|request`)، `core/LicText.kt`، `ui/LicenseUi.kt`. `LIC_PUB` في `gradle.properties` = نفس مفتاح FA IPTV. بدون ترخيص: الوكيل يعمل، لكن `LanServer` يرد 402 لكل شيء (الصفحة، API، البث، والمساعدة عن بعد لأنها تمر بالخادم المحلي) مع صفحة شرح؛ `GET /api/license` يرد دائماً. `LicenseTest`.

- **12-11:** 0.10.0 — الحماية (اختيار Moh «الخطة الكاملة»): PIN للتطبيق (4–8 أرقام، PBKDF2، انتظار متصاعد بعد 5 أخطاء) قبل الإعدادات والرابط/QR و«متاح دائماً» و«السماح دائماً»، بصمة/وجه على الجوال (`androidx.biometric`، `BIOMETRIC_WEAK`)، يُقفل عند الخروج للخلفية. كلمة سر لصفحة التحكم تُعيَّن من الصفحة (الوكيل ← الحماية): بعدها الـ token وحده لا يفتح إلا `/api/relay` و`/api/license`؛ دخول بكوكي `das` (جلسة 7 أيام خمول / 30 يوماً، سنة كحد)، الدخول يحتاج الرابط أو متصفحاً سبق دخوله، قائمة المتصفحات وخروجها. مستويات المساعد `view/control/apps` في نافذة الموافقة (`helperLevel`)، والمساعد لا يصل أبداً للـ token/الحماية/الإعدادات/shell/ADB؛ «السماح دائماً» ينتهي بعد `trustDays` (30). علامة حمراء «الشاشة مشاركة» (`shareBadge`)، سجل أمان دائم، رسالة عند كل دخول (`loginNotify`). `SecRulesTest` (متجهات RFC لـ PBKDF2).
- **12-12:** 0.11.0 — زر «⛔ إيقاف كل المشاركة» (طلب Moh) في الشاشة الرئيسية + زر «إيقاف المشاركة» في الإشعار: `core/Share.kt` يغلق اتصالات البث/السجل (`LanServer.dropClients`)، يحرر التقاط الشاشة، ينهي جلسة خادم الوصل ويطفئ «متاح دائماً»، يخرج كل المتصفحات، ويغلق بوابة Tailscale. أثناء الإيقاف `LanServer` يرد 423 لكل طلب (صفحة شرح لـ `/`)، والحالة تبقى بعد إعادة التشغيل. الاستئناف من الجهاز فقط بعد PIN؛ الإيقاف بدون PIN.

- **12-12:** مشاركة شاشة الكمبيوتر من المتصفح (اختيار Moh «عرض + برنامج Windows»): خادم الوصل v3 — صفحة `/pc` (getDisplayMedia، الصفحة نفسها تلعب دور الوكيل `kind=pc`: رمز 9 أرقام، موافقة لكل مساعد، إنهاء وصول، «⛔ إيقاف كل المشاركة»، شريط أحمر و🔴 في العنوان، رسائل المساعد كإشعار)، العارض يُقدَّم من الـ Worker على `/s/{code}/{sid}/` والإشارة عبر نفق WS `…/view`. WebRTC مباشر (STUN Cloudflare/Google، و TURN اختياري بسرّي `TURN_KEY_ID` + `TURN_KEY_API_TOKEN` عبر `POST /v1/ice`)، وإن فشل → JPEG عبر الخادم (4 إطارات/ث، 1280 px). `pc-helper/` برنامج Windows (C# .NET Framework 4.8، بلا تثبيت): خادم WS على `127.0.0.1:8767/ctl` يقبل Origin خادم الوصل فقط و Host loopback، SendInput (scan codes)، رمز في شريط المهام (أحمر أثناء التحكم، إيقاف/إيقاف مؤقت/التشغيل مع Windows). التحكم فقط بعد «السماح بالتحكم» في الصفحة ولمساعد واحد، وفقط عند مشاركة الشاشة كاملة. `pc-helper.yml` يبني ويختبر (`--selftest` + `test/live.ps1` بمؤشر حقيقي) وينشر `pc-helper-vX.Y.Z` (ليس latest)، و`/pc/helper` يحوّل لآخر exe. `relay/test/pc.e2e.mjs` (Playwright بمتصفحين + برنامج Windows وهمي) يعمل في `relay.yml` على الخادم الحي.
- **12-12:** مشاركة الكمبيوتر بجودة احترافية (طلب Moh) + PC Helper 1.1.0: التقاط بالدقة الأصلية حتى 4K و60 إطاراً (`cursor:'always'`، صوت النظام)، المرسل 25 Mbit/s و`maxFramerate 60` وأولوية عالية، VP9 أولاً، زر «جودة: حدة/سلاسة» في العارض (`contentHint detail/motion` + `maintain-resolution/framerate`)، المستقبل `playoutDelayHint=0` + `jitterBufferTarget=0`، والإدخال عبر DataChannel مباشر (`in`) بدل الخادم. إحصاء حي في العارض (الدقة، fps، Mbit/s، ms). اسم الكمبيوتر (`pc_name`) يظهر عند المساعد، واسم المساعد ومتصفحه (`who`) عند الكمبيوتر. نفس سهم المؤشر الملوّن باسم المتحكم من صفحة Android (`PCOL` + `hashJ`)، وزر «👆 تأشير» للمشاهد: البرنامج يرسم السهم والاسم على شاشة الكمبيوتر (`Overlay.cs`، click-through، `WDA_EXCLUDEFROMCAPTURE`)، وأثناء التحكم الاسم بجانب المؤشر. ملء الشاشة أثناء التحكم يلتقط Alt+Tab/Win (`navigator.keyboard.lock`).
- **12-12:** مشاركة الكمبيوتر — الإضافات (اختيار Moh «نفّذ كل الاقتراحات»، الدفعة 1) + PC Helper 1.2.0: ملفات بالاتجاهين (سحب وإفلات أو 📁، قطع 48 KB base64 عبر DataChannel أو الخادم، حد 500 MB، الطرف المستقبل يضغط «حفظ» بنفسه)، حافظة (`clip`/`clipget`؛ بدون تحكم تُعرض على صاحب الكمبيوتر ويرسل حافظته بضغطة، مع التحكم تذهب مباشرة عبر البرنامج `clipset`/`clipget`، وCtrl+V في العارض يلصق)، «🖥 تبديل الشاشة» من الصفحة أو طلب من المساعد (`switch`، `replaceTrack` بدون قطع)، تسجيل الجلسة في العارض (MediaRecorder → webm، والكمبيوتر يرى «⏺ يسجّل» في الشريط الأحمر)، و TURN تلقائي في `relay.yml` (يسأل الخادم الحي عن حالة TURN عبر حقل `turn` في `/v1/ice`، وإن لم تكن `ok` ينشئ مفتاح Cloudflare Realtime ويجرّبه ثم يحفظه كسرّي Worker؛ حقل السر في الرد اسمه `secret` لا `key`). TURN يعمل على الخادم الحي منذ 12-12؛ الحافظة في البرنامج عبر Win32 (`Clip.cs`) لأن Clipboard في WinForms كان يرجع فارغاً على Windows runner. `pc.e2e.mjs` 41 فحصاً.
- **12-12:** الوصول الدائم بلا حضور (الدفعة 2) + PC Helper 2.0.0: من رمز البرنامج «🔓 الوصول الدائم…» كلمة سر → `Unattended.cs` يحفظ رمزاً ثابتاً (`POST /v1/session`، المفتاح محمي بـ DPAPI في `%APPDATA%\DeviceAgentPcHelper`) و PBKDF2-SHA256 (salt + hash فقط)، ويفتح Edge/Chrome مخفياً على `/pc#u=<code>.<key>` بمفاتيح `--use-fake-ui-for-media-stream` (يختار الشاشة كاملة بلا سؤال، النافذة خارج الشاشة) مع كل تشغيل لـ Windows، ومراقب كل 10 ث يعيد فتحه. الصفحة تأخذ `{salt,hash,iter}` من البرنامج (`ready.unattended`)، والمساعد يكتب كلمة السر في صفحة الرمز (`&pw=`، تمر للصفحة فقط ولا تُخزّن في الخادم)، تُقارن بـ WebCrypto، 5 أخطاء = قفل 5 د، ثم تحكم تلقائي. الملفات أثناء التحكم تُكتب في `Downloads\Device Agent` عبر البرنامج (`filestart/filechunk/filedone`، حد 500 MB). `relay/test/pc-unattended.e2e.mjs` (6 فحوص) في `relay.yml`.
- **12-12:** 0.10.1 — «الصورة مشوّهة في البث»: لم يكن عطلاً في البث؛ خلفية قائمة الإعدادات كانت شفافة 95% (`PanelBg = 0xF2…`) فكانت الشاشة الرئيسية تظهر خلفها كظلّ على الجهاز نفسه وفي البث. صارت معتمة.
- **12-12:** 0.12.0 — توضيح Moh: المقصود زر لإنهاء **الجلسة الحالية** فقط. «⏹ إنهاء الجلسة الحالية» (`Share.endSession`) يظهر فقط حين يكون أحد متصلاً (`Security.watchCount` أو `Support.helpers`)، وفي الإشعار: `LanServer.endLive()` يرسل `{"type":"ended"}` لكل مشاهد ثم يقطعه (الصفحة لا تعيد الاتصال)، والمساعدون يُلغى رابطهم (مساعدة لمرة ← تنتهي؛ «متاح دائماً» ← يبقى الرمز). لا تغيير على الرابط/كلمة السر. «إيقاف كل المشاركة» بقي خياراً إضافياً.
- **12-12:** 0.13.0 — مؤشر مميز (طلب Moh): في الصفحة سهم ملوّن باسم المتصفح (`myName` في localStorage، الافتراضي «Chrome · Windows») بدل `crosshair`، ونفس السهم والاسم فوق شاشة الجهاز (`core/Pointer.kt`، نافذة overlay لا تأخذ اللمس، نافذة لكل مشاهد، لون من `hashCode` الاسم = `PCOL` في الصفحة، يختفي بعد 4 ث). رسائل WS `hello`/`ptr`، إعداد `showPointer`، العلامة الحمراء تعرض الاسم (`Security.watchRename`).
- **12-12:** 0.14.0 — أدوات تحكم متقدمة (اختيار Moh «الحزمة الكاملة»): إيماءات في `panel.html` (عجلة → `swipeN`، يمين = BACK، أوسط = HOME، سحب منحنٍ → `pathN`، Ctrl+عجلة/Shift+سحب → `pinchN` عبر `ControlService.path/pinch`)، كتابة مباشرة (⌨/K، العربي عبر الخدمة أو حافظة + KEYCODE_PASTE عبر ADB)، الحافظة (`core/Tools.kt` + `/api/clipboard`، Ctrl+V على البث)، أدوات سريعة `/api/tools` (إشعارات، إعدادات سريعة، تقسيم، قفل، إيقاظ، لقطة، صوت، سطوع، تدوير؛ `WRITE_SETTINGS` أُضيف للإعداد لمرة واحدة)، رسم على شاشة الجهاز (`core/Annotate.kt`، WS `draw`/`drawClear`)، تسجيل البث (MediaRecorder من canvas)، تكبير العرض، قائمة اختصارات.
- **12-12:** 0.14.1 — سهم واحد (طلب Moh): سهم الجهاز يُلتقط في البث (لا API لإخفاء نافذة واحدة من MediaProjection؛ FLAG_SECURE يعطي مربعاً أسود)، فالصفحة تُخفي سهمها (`.ptr.dev`) حين `status.ptrDevice` (`Pointer.available()`) والبث حي (`lastFps>0`)، وتُظهره عند العجز.
- **12-12:** 0.11.1 — المشكلة الحقيقية التي قصدها Moh: البث يعرض جزءاً صغيراً من الشاشة. في `panel.html` كان `canvas`/`video` داخل `.stage` (grid بنسبة 16:9) فـ `height:100%` لا يُحسب ويأخذ العنصر حجمه الحقيقي (880×1920) فيُقص. صار `position:absolute; inset:0` + `object-fit:contain`، والإطار يأخذ نسبة الجهاز `--ar` من البث (`shape()`) بحد 80vh. جُرِّب في Chromium (Playwright).

## قرارات متفق عليها
- الوصول فقط من عناوين خاصة (LAN) أو Tailscale (100.64.0.0/10, fd7a::/48) ومع token من 24 حرفاً. HTTP عادي: لا يُفتح المنفذ للإنترنت أبداً.
- shell الحر معطّل افتراضياً.
- Fire TV (Fire OS 6): لا محاولة self-ADB أبداً (تُعطّل adbd)؛ التحكم عبر relay على جهاز آخر في البيت (Google TV).
- الوكيل يفعّل خدمة التحكم بنفسه مرة واحدة لكل تشغيل (لا تكرار كل 5 ث).
- هوية بصرية خاصة (midnight/cyan)، ليست شكل Mawaqit.
- 12-05 خطة Moh (كلها موافق عليها): لوحة موحّدة، HTTPS/PIN، مساعدة عن بعد (رسائل، تنبيهات، أزرار)، ملفات، تثبيت جماعي، لقطات دورية، صوت، مراقب، سجل أمان. **كل ميزة يجب أن تشمل أي جهاز خارجي يحتاج مساعدة (مرة أو دائمًا)، لا أجهزة البيت فقط** → يلزم خادم وصل على الإنترنت + رمز دعم + موافقة على الجهاز.
- 12-05 خادم الوصل على Cloudflare Workers المجاني (حساب Moh نفسه، مفتاح API منفصل «Device-Agent relay»). أسرار المستودع: `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID`.
- الترخيص (12-11، طلب Moh «كما في FA IPTV»): نفس قواعد FA IPTV وقراراته (1.99 €/سنة لكل جهاز، تجربة 7 أيام، النظام مطفأ حتى يُشغَّل من بطاقة «التراخيص» في تبويب Device Agent باللوحة). المنع يكون على التحكم من الخارج فقط (`LanServer`)، والتطبيق نفسه وإعداداته تبقى تعمل. أجهزة Moh: «ترخيص مالك» من اللوحة.

- 12-11 الحماية (0.10.0): الأسرار (PIN/كلمة السر) ليست في Settings schema ولا تظهر في `/api/settings`؛ تُخزَّن hash فقط. نسيان PIN ← يُزال من صفحة التحكم بكلمة السر؛ نسيان كلمة السر ← تُزال من إعدادات الجهاز بعد PIN؛ نسيان الاثنين ← مسح بيانات التطبيق. البصمة من المتصفح (Passkeys) تحتاج HTTPS فهي مؤجلة (ممكنة عبر خادم الوصل فقط).
- 12-11: كل عنصر قابل للتركيز يجب أن يُظهر إطار `focusRing` (أو `FocusRingWidth` + `focusColor()` للصفوف)؛ لا عنصر يأخذ تركيز الريموت بدون علامة واضحة.
- 12-12 (Moh): الزر الأساسي = إنهاء الجلسة الحالية فقط (بلا PIN)؛ «إيقاف كل المشاركة» خيار إضافي.
- 12-12: «إيقاف كل المشاركة» لا يحتاج PIN (أي شخص أمام الجهاز يستطيع الإيقاف)، والاستئناف يحتاجه. الإيقاف يشمل كل الطلبات حتى `/api/relay` و`/api/license`. المساعدة عن بعد لا تعود تلقائياً بعد الاستئناف («متاح دائماً» يبقى مطفأً).

- 12-12 (Moh): سهم واحد فقط في البث؛ الأولوية لسهم الجهاز (يراه الشخص أمام الجهاز أيضاً)، وسهم الصفحة بديل فقط.
- 12-12 مشاركة شاشة الكمبيوتر: من المتصفح بلا تثبيت للعرض، والتحكم يحتاج «PC Helper» على Windows (المتصفح لا يستطيع تحريك الماوس). البرنامج غير موقّع تجارياً (تحذير SmartScreen مقبول). لا يقبل إلا Origin خادم الوصل (`Core.DefaultOrigin`)؛ إن تغيّر عنوان الخادم يجب تغييره هناك.
- 12-12 الوصول الدائم: كلمة السر لا تغادر الكمبيوتر ولا تُخزّن نصاً (PBKDF2 فقط)، والإيقاف من قائمة البرنامج. نافذة المتصفح خارج الشاشة، فالعلامة الظاهرة هي رمز البرنامج في شريط المهام (أحمر أثناء التحكم) مع إشعار.

## مفتوح / معروف
- الأدوات المتقدمة 0.14.0: الصفحة جُرِّبت في Chromium (Playwright: الإيماءات والكتابة والرسم ترسل الرسائل الصحيحة)؛ Android بُني على CI فقط. لم يُجرَّب على جهاز: pinch و pathN عبر الخدمة، العربي عبر الحافظة+ADB، قراءة الحافظة على Android 10+ (المتوقع: نص الحقل فقط)، السطوع/التدوير على TV، الرسم فوق الشاشة، التسجيل على Firefox/Safari. أجهزة سبق إعدادها تحتاج `appops set com.mohdev.deviceagent WRITE_SETTINGS allow` مرة (أو ADB) للسطوع والتدوير.
- المؤشر 0.13.0: الصفحة جُرِّبت في Chromium (Playwright)؛ Android بُني على CI فقط. لم يُجرَّب: موضع السهم فوق شاشة الجهاز (شريط الحالة/الشق، التدوير)، منذ 0.14.1 سهم واحد: سهم الجهاز في البث (يتأخر بقدر تأخير البث، النقرة دقيقة)؛ لم يُجرَّب على جهاز.
- مشاركة شاشة الكمبيوتر: الصفحة والعارض والتحكم (ببرنامج وهمي) مختبرة بـ Playwright محلياً؛ البرنامج نفسه بُني واختُبر على Windows runner فقط. لم يُجرَّب على كمبيوتر Moh: طلب Chrome «الوصول للشبكة المحلية» (Local Network Access، Chrome يمنع 127.0.0.1 من صفحة عامة بدون إذن؛ مُختبر بمنح الإذن في Playwright)، تحذير SmartScreen، شاشات متعددة ومقياس DPI، البديل JPEG خلف شبكات تمنع WebRTC، صوت النظام. Ctrl+Alt+Del ونوافذ UAC لا يمكن التحكم بها (قيد Windows).
- الوصول الدائم (PC Helper 2.0.0): الصفحة مختبرة بـ Playwright (برنامج وهمي)، والبرنامج بُني واختُبر ذاتياً على Windows runner فقط. لم يُجرَّب على كمبيوتر Moh: هل Edge/Chrome المخفي يلتقط الشاشة فعلاً بلا سؤال، الإقلاع مع Windows، ضغط الشاشة بعد قفل Windows (شاشة القفل لا تُلتقط)، الملفات في التنزيلات.
- إنهاء الجلسة 0.12.0 وإيقاف المشاركة 0.11.0: Android بُني على CI فقط، لم يُجرَّب على جهاز (زر الإشعار على Fire OS/Google TV، قطع البث الحي فوراً، صفحة 423 في المتصفح، قطع مساعد عبر خادم الوصل).
- الحماية 0.10.0: `SecRulesTest` مرّ محلياً (9 اختبارات)، JS الصفحة فُحص بـ `node --check`؛ Android بُني على CI فقط. لم يُجرَّب على جهاز: لوحة PIN بالريموت، البصمة على S24+، الدخول بالكوكي عبر Tailscale/البوابة، العلامة الحمراء، مستويات المساعد عبر خادم الوصل.
- الترخيص 0.9.0: الاختبارات النقية (`LicenseTest`) مرّت محلياً بـ kotlinc؛ Android بُني على CI فقط، لم يُجرَّب على جهاز ولا مع الخادم الحي. تنبيه (كما في FA IPTV): جهاز لم يصل لخادم التراخيص أبداً يُمنع التحكم به بعد 3 أيام حتى لو كان النظام مطفأً. الرقم في اللوحة يبدأ بـ `FA-` (الخادم يبنيه هكذا لكل التطبيقات) ويختلف عن رقم نفس الجهاز في FA IPTV (ملح مختلف).
- خادم الوصل: `relay/` (Worker `device-agent-relay` + Durable Objects، نفق HTTP/WS)، يُنشر بـ `.github/workflows/relay.yml` (على PR وعلى main، مع اختبار شامل `relay/test/e2e.mjs` على الخادم الحي). لم يُجرَّب 0.8.0 على جهاز حقيقي بعد (شهادة TLS على Fire OS 6 / Android 7 غير مؤكدة). التالي: المرحلة 3 لوحة موحّدة.
- 9 PRs من Dependabot مفتوحة (بعضها major مثل AGP 9 و Kotlin 2.4 — لا تُدمج، القاعدة minor/patch فقط).
- لم يُجرَّب على الأجهزة: Injector عبر relay على Fire TV، اقتران Samsung TV.
- الفيديو المحمي (Netflix…) يظهر أسود في البث (قيد من Android).

## العلاقة بالتطبيقات الأخرى
- `MiniAdb` من Mawaqit-Home. يرسل إحصاءات/أخطاء للوحة المشتركة في `Moh-F/FA-IPTV/dashboard`.
- يحتوي نسخة أحدث من القالب ومهارة app-standards مقارنة بـ `Moh-F/App-Template` (انظر ملاحظات App-Template).

## قاعدة التحديث (إلزامية)
في نهاية كل مهمة/PR: حدّث «آخر تحديث» والإصدار، أضف سطراً في «ما تم إنجازه»، انقل أي قرار جديد إلى «قرارات متفق عليها»، وحدّث «مفتوح / معروف». التعديل ضمن نفس الـ PR.
