# MO VPN

کلاینت VPN برای اندروید، ساخته‌شده روی [v2rayNG](https://github.com/2dust/v2rayNG).
هستهٔ اتصال [Xray core](https://github.com/XTLS/Xray-core) یا [v2fly core](https://github.com/v2fly/v2ray-core) است.

This is a fork of v2rayNG with a new minimal design and a built-in account service.

| مورد | مقدار |
| --- | --- |
| نام بسته | `com.movpn.app` |
| نسخه | `0.01-beta` |
| حداقل اندروید | ۷ (API 24) |
| زبان‌ها | فارسی و انگلیسی |
| مجوز | GPL-3.0 (فایل `LICENSE`) |

---

## چه چیزی در این نسخه تغییر کرده است

- **طراحی تازه:** صفحه‌های مینیمال با رنگ تیره و فونت Vazirmatn. طرح خام در `mo-design.html` است.
- **تم‌ها:** پنج پالت رنگ در تنظیمات: فیروزه‌ای، صورتی، آبی، سبز و سیاه‌وسفید.
- **انیمیشن:** پیش‌فرض خاموش است. در تنظیمات تم روشن می‌شود.
- **کنترل اتصال:** دو حالت، «دکمهٔ گرد» و «نوار کشیدنی». در تنظیمات انتخاب می‌شود.
- **کارت خانه:** ترافیک و زمان نشست، دکمهٔ بروزرسانی اشتراک و دکمهٔ خرید در سربرگ.
- **حساب کاربری:** ثبت‌نام با ایمیل یا شماره، ورود، بازیابی رمز، پلن‌ها و سفارش‌ها.
- **پرداخت:** کارت به کارت. کاربر رسید را در اپ می‌فرستد و نتیجه را می‌بیند.

هیچ عدد ساختگی در اپ نیست. ترافیک از `android.net.TrafficStats` خوانده می‌شود. اگر دستگاه این عدد را ندهد، بخش ترافیک پنهان می‌شود.

---

## ساخت اپ

پیش‌نیازها:

- JDK 17 یا بالاتر (CI از 21 استفاده می‌کند)
- Android SDK با `platforms;android-37.0` و `build-tools;37.0.0`
- Android NDK (نسخه در `.github/workflows/build.yml` آمده است)

گام‌ها:

```bash
# 1) کدهای هسته و کتابخانه‌های native
git submodule update --init --recursive

# 2) کتابخانهٔ hev (پوشهٔ libs در ریشه ساخته می‌شود)
export NDK_HOME=/path/to/android-ndk
bash compile-hevtun.sh
cp -r libs V2rayNG/app

# 3) کتابخانهٔ v2ray
# فایل libv2ray.aar را از مخزن 2dust/AndroidLibXrayLite بردار
# (تگ = خروجی `git ls-tree HEAD AndroidLibXrayLite`) و اینجا بگذار:
#   V2rayNG/app/libs/libv2ray.aar

# 4) بیلد
cd V2rayNG
./gradlew :app:assemblePlaystoreDebug
```

فایل APK در این مسیر است: `V2rayNG/app/build/outputs/apk/playstore/debug/`.
در ویندوز از `gradlew.bat` استفاده کن.

برای نسخهٔ امضاشده، فایل `V2rayNG/keystore.properties` را از روی
`keystore.properties.example` بساز. این فایل و پوشهٔ `keystore/` در گیت نیستند.

> بدون `libv2ray.aar` و فایل‌های `libs/`، بیلد خطا می‌دهد. آن فایل‌ها binary هستند و در مخزن نیستند.

---

## سرور حساب کاربری

سرویس حساب روی Cloudflare Workers با D1 و R2 اجرا می‌شود و در پوشهٔ `server/` است.
راهنمای کامل نصب، متغیرها و API در `server/README.md` آمده است.

خلاصه:

```bash
cd server
npm install
npx wrangler d1 create mo_vpn_account
npx wrangler d1 execute mo_vpn_account --file=./schema.sql --remote
npx wrangler r2 bucket create mo-vpn-receipts
npx wrangler deploy
```

کلیدها و شمارهٔ کارت را با `wrangler secret put` بگذار. آن‌ها را در گیت نگذار.

---

## تست

```bash
cd V2rayNG
./gradlew :app:testPlaystoreDebugUnitTest
```

تست سرور:

```bash
cd server
npm test
```

---

## منابع و اعتبار

- [v2rayNG](https://github.com/2dust/v2rayNG) و [v2rayN](https://github.com/2dust/v2rayN) از 2dust
- [Xray-core](https://github.com/XTLS/Xray-core)، [v2fly](https://github.com/v2fly/v2ray-core)
- [AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite)
- [hev-socks5-tunnel](https://github.com/heiher/hev-socks5-tunnel)
- فونت [Vazirmatn](https://github.com/rastikerdar/vazirmatn)

این پروژه تحت مجوز GPL-3.0 منتشر می‌شود. متن مجوز در فایل `LICENSE` است.
