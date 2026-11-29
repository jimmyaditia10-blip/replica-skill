# Replica Studio AI

Aplikasi mobile-first untuk menjalankan workflow 11 Replica Skill dalam satu workspace. Spesifikasi lengkap dari masing-masing `SKILL.md` dibundel ke backend server-side agar setiap modul memakai instruksi aslinya, bukan sekadar prompt ringkas.

## Status terverifikasi

- 11 modul tersedia: Recon, Architect, Design, Build, Backend, Test, Diff, Entrepreneur, Brand, Launch, Deploy.
- Backend AI memilih spesifikasi skill berdasarkan modul, menyertakan konteks output modul lain, dan meminta hasil sesuai bagian Output pada skill.
- Draft dapat diedit, tersimpan di localStorage, dan diekspor sebagai JSON.
- TypeScript check dan Vite production build berhasil pada GitHub Actions.
- Integrasi AI runtime belum bisa dinyatakan lulus sebelum aplikasi di-deploy dan API key provider dikonfigurasi.
- APK Android belum dinyatakan berhasil sampai workflow APK menghasilkan artifact dan APK diuji pada perangkat.

## Konfigurasi AI

Deploy dengan root directory `studio-app` pada Vercel, lalu isi Environment Variables:

- `AI_PROVIDER`: `openai` atau `openrouter`
- `AI_MODEL`: model yang tersedia pada provider (opsional; ada default)
- `OPENAI_API_KEY`: wajib jika provider `openai`
- `OPENROUTER_API_KEY`: wajib jika provider `openrouter`

Jangan masukkan API key ke browser, repository, atau localStorage. Endpoint `/api/ai` menolak modul yang tidak dikenal, membatasi ukuran input, memeriksa Origin, dan memiliki rate limit in-memory best-effort. Belum ada autentikasi pengguna atau rate limit persisten; jangan buka endpoint publik untuk penggunaan produksi tanpa pengamanan tambahan.

## Batas kemampuan yang harus diketahui

AI menghasilkan draft dan instruksi kerja berdasarkan skill. AI tidak otomatis menjalankan browser, mengakses akun pengguna, menjalankan command di repo, mengunggah file, menjalankan Playwright, membuat screenshot, mengubah DNS, atau menerbitkan aplikasi. Jika sebuah skill memerlukan bukti atau alat yang belum tersedia, hasil harus menandainya sebagai NEEDS INPUT / BLOCKED, bukan mengarang bahwa langkah tersebut sudah dilakukan.

Lampiran di UI saat ini baru mencatat nama dan ukuran file; konten file belum dikirim ke AI. Untuk Recon, Design, Test, Diff, dan skill lain yang membutuhkan screenshot/dokumen, masukkan temuan relevan sebagai teks sampai upload dan parsing file diimplementasikan.

## Jalankan lokal

Node.js 22+:

```sh
npm install
npm run dev
```

## Build web

```sh
npm run build
npm run preview
```

## Build APK Android

Perlu Android Studio, Android SDK, JDK 17+, dan Node.js:

```sh
npm install
npm run build
npx cap add android
npx cap sync android
npx cap open android
```

Di Android Studio pilih **Build > Build Bundle(s) / APK(s) > Build APK(s)**. GitHub Actions juga menyediakan workflow manual untuk APK debug.

## Clean-room rules

Pelajari fungsi, pola interaksi, dan alur yang dapat diakses secara sah. Jangan menyalin source code proprietary, logo, merek, aset, copy, konten, API privat, melewati paywall/login, atau melanggar ketentuan layanan. Gunakan nama, visual, dan aset orisinal untuk produk hasil rekonstruksi.

## Source

Workflow asli Replica Skill tetap berada di root repository. Aplikasi web/Android berada di `studio-app/`.
