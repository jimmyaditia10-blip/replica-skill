# Replica Studio AI

Aplikasi mobile-first untuk merencanakan dan membangun ulang fungsi serta alur UX aplikasi secara clean-room. Proyek ini mengadaptasi alur dari [Replica Skill](https://github.com/Jakeschincariol/replica-skill) (MIT); bukan salinan source proprietary dari aplikasi target.

## Status

- MVP UI: dashboard proyek, 11 modul, penyimpanan lokal, lampiran, ekspor JSON.
- Mode saat ini: **Demo**. Output demo diberi label dan bukan hasil AI.
- Integrasi provider AI server-side dan penyimpanan cloud belum diaktifkan.
- PWA dan konfigurasi Capacitor disiapkan; APK belum dibangun atau diuji.

## Jalankan lokal

Node.js 22+ disarankan.

```sh
npm install
npm run dev
```

## Build web

```sh
npm run build
npm run preview
```

## Pasang sebagai PWA

Deploy folder `dist/` ke hosting HTTPS. Buka URL di Chrome Android, lalu pilih **Install app / Add to Home screen**. Manifest tersedia di `public/manifest.webmanifest`.

## Build APK Android

Perlu Android Studio, Android SDK, JDK 17+, dan Node.js.

```sh
npm install
npm run build
npx cap add android
npx cap sync android
npx cap open android
```

Di Android Studio pilih **Build > Build Bundle(s) / APK(s) > Build APK(s)**. File APK debug biasanya berada di `android/app/build/outputs/apk/debug/`.

## GitHub Actions

Workflow `.github/workflows/build.yml` menjalankan TypeScript check dan Vite build. APK Android belum dihasilkan oleh workflow awal ini.

## Keamanan AI

Jangan menaruh API key provider di frontend, repository, atau localStorage. Integrasi AI harus melewati backend/serverless function yang membaca secret dari environment (mis. `OPENAI_API_KEY`). Sampai backend tersebut disiapkan, aplikasi menampilkan mode demo secara eksplisit.

## Clean-room rules

Pelajari fungsi, pola interaksi, dan alur yang dapat diakses secara sah. Jangan menyalin source code proprietary, logo, merek, aset, copy, konten, API privat, melewati paywall/login, atau melanggar ketentuan layanan. Gunakan nama, visual, dan aset orisinal untuk produk hasil rekonstruksi.

## Source

Workflow dan utilitas dari Replica Skill tetap berada di root repository. Aplikasi Android/web ini berada di `studio-app/`.


The GitHub Actions web build runs on pushes to `replica-studio-app` and pull requests targeting `main`.
