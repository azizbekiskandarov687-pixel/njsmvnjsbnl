# Agent Lumen — Android APK

Bu loyiha `setup.sh` orqali yaratilgan Android ilovasidir. GitHub Actions yordamida APK avtomatik yig‘iladi.

## APK yig‘ish

1. Ushbu papkadagi barcha fayllarni GitHub’dagi yangi repository’ga yuklang.
2. Repository ichida **Actions** bo‘limini oching.
3. **Build Agent Lumen APK** workflow ishga tushishini kuting. Uni `Run workflow` orqali qo‘lda ham ishga tushirish mumkin.
4. Tugagan workflow sahifasining pastidagi **Artifacts** bo‘limidan `Agent-Lumen-APKs` faylini yuklab oling.
5. ZIP ichidan `app-debug.apk` faylini Android telefonga o‘rnating.

## Loyiha talablari

- JDK 17
- Gradle 8.7
- Android SDK Platform 34
- Android Gradle Plugin 8.5.2

## Gemini API kaliti

Ilova Gemini API’dan foydalanadi. API kalitini ilovaning birinchi sozlash bosqichida kiriting yoki ilova sozlamalarida saqlang. **API kalitini GitHub repository’ga, kodga yoki `config.js` fayliga yozib yubormang.** Mobil ilovaga kiritilgan kalit qurilmadagi ilova ma’lumotlarida saqlanadi; uni boshqa odamlarga tarqatiladigan ommaviy APK ichida himoyalangan sir deb hisoblamang.

## Build turi

Workflow `debug` APK (o‘rnatishga tayyor, debug kaliti bilan imzolangan) va `release` APK (unsigned) yaratadi. Hozirgi holatda tarqatish uchun `app-debug.apk` dan foydalaning. Ommaviy/production tarqatish uchun alohida, doimiy signing key bilan release imzolash sozlanishi kerak.
