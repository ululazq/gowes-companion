# Gowes Companion

Teman ride untuk satu pesepeda endurance: checklist persiapan, pengingat makan dan minum yang sampai ke smartband, hitungan bekal karbo, putusan AQI dan hujan, batas waktu sholat, zona HR, dan log ride.

Semua data tersimpan di HP. App tidak punya izin internet, tidak butuh akun, dan tidak memakai API key.

**Android Studio tidak dibutuhkan.** Laptop juga tidak perlu JDK, Gradle, atau Android SDK. APK dibuat oleh GitHub Actions.

## Ambil APK dari GitHub Actions

Setiap push ke `main` otomatis menjalankan unit test lalu membuat APK debug.

1. Buka repo di GitHub, masuk ke tab **Actions**.
2. Pilih run **Build APK** paling atas yang bercentang hijau.
3. Gulir ke bagian **Artifacts**, unduh `gowes-companion-debug-apk`.
4. Ekstrak zip-nya. Isinya `app-debug.apk`.

Untuk build ulang tanpa mengubah kode: tab Actions, pilih **Build APK**, tekan **Run workflow**.

### Kirim perubahan

```bash
git add -A
git commit -m "Jelaskan perubahannya di sini"
git push
```

### Memindahkan ke repo baru

Buat repo kosong di GitHub (tanpa README, tanpa .gitignore), lalu jalankan dari folder ini:

```bash
git init -b main
git add -A
git commit -m "Gowes Companion MVP"
git remote add origin https://github.com/USERNAME/NAMA-REPO.git
git push -u origin main
```

Kalau folder ini masih terhubung ke repo lama, ganti baris `git remote add` dengan `git remote set-url origin https://github.com/USERNAME/NAMA-REPO.git`.

## Pasang di HP

1. Pindahkan `app-debug.apk` ke HP, misalnya lewat kabel USB atau Google Drive.
2. Ketuk file itu dari aplikasi File.
3. Kalau muncul peringatan sumber tidak dikenal, pilih **Setelan**, izinkan aplikasi File memasang aplikasi, lalu kembali.
4. Pilih **Instal**. Kalau Play Protect bertanya, pilih tetap instal.

### Memasang versi yang lebih baru

Runner GitHub membuat kunci debug baru di setiap build. Akibatnya HP menolak APK baru di atas versi lama dengan pesan seperti "Aplikasi tidak terinstal" atau "bentrok dengan paket yang ada".

Cara mengatasinya:

1. Buka **Riwayat > Ekspor/impor**, lalu simpan CSV-nya ke folder Download.
2. Hapus versi lama, lalu pasang yang baru.
3. Buka layar yang sama dan pilih file CSV tadi.

**CSV hanya berisi log ride.** Checklist, rute, jadwal perawatan, odometer, dan pengaturan tetap hilang. Versi 0.1.0 belum punya ekspor, jadi catat dulu log yang penting sebelum menghapusnya. Kalau nanti mau update tanpa kehilangan data, proyek ini perlu satu kunci tanda tangan tetap yang disimpan di GitHub Secrets.

## Supaya pengingat sampai ke Huawei Band

App ini tidak terhubung langsung ke band. Huawei Health yang meneruskan notifikasi HP ke band.

1. Di HP, buka **Huawei Health**.
2. Masuk ke **Perangkat**, pilih **Band 11 Pro**.
3. Buka **Notifikasi**, nyalakan sakelar utamanya.
4. Cari **Gowes Companion**, lalu aktifkan. Kalau belum ada di daftar, kirim tes sekali dulu.
5. Di Gowes Companion, buka **Pengaturan > Notifikasi ke Huawei Band**, tekan **Tes notifikasi ke band**, lalu kunci HP.

Tes makan muncul setelah 5 detik, lalu tes minum 5 detik kemudian. Lakukan ini sebelum ride pertama. Nama menu bisa sedikit berbeda tergantung versi Huawei Health.

## Matikan hemat baterai

HP bisa menghentikan app di tengah ride demi menghemat baterai.

1. Di Gowes Companion, buka **Pengaturan**, gulir ke **Izin HP**.
2. Tekan **Matikan hemat baterai**, lalu pilih **Izinkan**.
3. Kalau yang terbuka daftar aplikasi, cari Gowes Companion dan pilih **Jangan optimalkan** atau **Tidak dibatasi**.
4. Di Xiaomi, Oppo, Vivo, Realme, dan Huawei, nyalakan juga **Mulai otomatis** untuk app ini di pengaturan aplikasi.

## Tes manual 5 menit

1. Pasang APK, buka app, isi AQI, dan pastikan putusannya muncul di layar Hari Ini.
2. Di Pengaturan, izinkan notifikasi dan matikan hemat baterai.
3. Setel interval minum ke 5 menit, tekan **Tes notifikasi ke band**, kunci HP, dan rasakan getar di band.
4. Tekan **Mulai Ride**, geser app dari daftar aplikasi terakhir, lalu kunci HP. Tunggu sampai pengingat minum muncul di band.
5. Tekan **Sudah minum** di notifikasi, buka app, tekan **Selesai ride**, dan cek ringkasannya.

Kembalikan interval minum ke 15 menit setelah selesai.

## Fitur

### Sudah ada di MVP

- Checklist persiapan per kelompok, item wajib dan opsional, tambah dan hapus item, reset, dan tanda "belum punya".
- Sesi ride dengan pengingat makan, minum, dan COT, tetap jalan saat HP dikunci atau app ditutup.
- Kalkulator bekal karbo dengan daftar belanja yang bisa diubah dan dimasukkan ke checklist.
- Putusan AQI dan hujan dari angka yang diisi manual, disimpan per hari.
- COT sholat dengan buffer, status aman/mepet/tidak muat, dan saran durasi.
- Tabel zona HR Karvonen dan batas atas Zone 2 yang diatur sendiri.
- Log ride, total minggu ini, total bulan ini, dan ride terpanjang.

### Ditambahkan setelah MVP

- **Rute GPX.** Hari Ini > Rute. Menampilkan jarak, total tanjakan, titik tertinggi, dan bentuk rute. Jaraknya bisa langsung dipakai untuk hitungan bekal.
- **Perawatan sepeda.** Hari Ini > Perawatan sepeda. Jadwal lumasi rantai, cek rem, servis, ganti rantai, dan ganti ban, dihitung dari km di log ride. Yang sudah waktunya muncul merah di layar Hari Ini.
- **Ekspor dan impor.** Riwayat > Ekspor/impor. Log ride keluar sebagai CSV dan bisa dimasukkan lagi.
- **Impor riwayat Strava.** Lewat file arsip dari Strava, bukan lewat akun. Caranya tertulis di layar yang sama.
- **Widget layar utama.** Putusan AQI hari ini dan tombol Mulai Ride. Tekan lama layar utama HP, pilih Widget, cari Gowes Companion.

### Nanti, belum dibuat

Dua fitur ini butuh izin internet, jadi app tidak lagi 100% lokal kalau dibuat.

- AQI dan cuaca otomatis dari API publik tanpa key. Titik sambungnya sudah ada: interface `ConditionsSource`.
- Jam sholat otomatis dari API publik, misalnya Aladhan, untuk Jakarta.

## Keterbatasan

- Getar di band bergantung pada Huawei Health dan koneksi Bluetooth. App hanya bisa memastikan notifikasinya muncul di HP.
- Pola getar makan, minum, dan COT berbeda di HP. Band bisa memakai pola getarnya sendiri, jadi bedakan dari teksnya.
- App tidak membaca HR dari band. Huawei tidak membuka data HR live secara bebas ke app pihak ketiga.
- AQI, hujan, dan jam sholat diisi manual. Jam sholat bergeser sedikit tiap hari, jadi perbarui sebelum ride.
- Kalau app dihentikan lewat **Paksa berhenti** di pengaturan HP, semua pengingat ikut berhenti. Beberapa merek HP melakukan hal serupa kalau hemat baterai masih aktif.
- Peta rute hanya menggambar bentuk jalurnya, tanpa nama jalan. Gambar peta harus diunduh dari internet.
- Km perawatan hanya menghitung ride yang jaraknya sudah diisi.
- Interval perawatan bawaan adalah patokan umum, bukan angka dari pabrik sepeda atau komponenmu.
- Impor Strava hanya mengenali arsip berbahasa Inggris. Formatnya diambil dari contoh yang beredar, belum dicoba dengan arsip asli. App menampilkan ringkasan dan jam ride terbaru dulu sebelum menyimpan.
- Tabel zona memakai Karvonen dengan Zone 2 di 60-70 persen cadangan HR. Untuk HR 65 dan 183 hasilnya 136-147 bpm, bukan 100-133. Layar Zona HR menampilkan kedua angka itu.
- Perkiraan karbo per item adalah angka rata-rata. Cek label kemasan kalau butuh angka pasti.
- Target gram karbo dan batas AQI mengikuti protokol pribadi pemilik app, bukan saran medis.

## Kalau Actions merah

1. Buka tab **Actions**, klik run yang merah, lalu klik job **build**.
2. Buka langkah yang bertanda silang, biasanya **Test dan build APK debug**.
3. Cari baris yang diawali `e:` atau bagian `What went wrong`, lalu salin sekitar 30 baris di sekitarnya.
4. Tempel ke Claude Code di folder ini dengan kalimat: "Build Actions gagal, ini log-nya, tolong perbaiki."

Kalau yang gagal unit test, unduh juga artifact `laporan-test-gagal`. Dengan GitHub CLI, log bisa diambil langsung: `gh run view --log-failed`.

## Keputusan teknis

| Pilihan | Alasan |
|---|---|
| `setAlarmClock` untuk jadwal pengingat | Tidak dibatasi Doze. `setExactAndAllowWhileIdle` dijatah sekitar 9 menit sekali saat HP diam. Efek sampingnya ikon alarm muncul di status bar selama ride. |
| Foreground service tipe `specialUse` | Tidak ada batas waktu 6 jam seperti `dataSync`, dan tidak butuh izin sensor seperti `health`. |
| Status sesi ditulis ke Room sebelum notifikasi dikirim | Kalau proses app dimatikan sistem, sesi dilanjutkan dari database. |
| Makan dan minum yang jatuh bersamaan dipisah 1 menit | Supaya dua pola getar tidak bertumpuk. |
| Channel notifikasi versi bunyi dan versi senyap | Android mengunci bunyi channel setelah dibuat. Hanya satu versi yang aktif. |
| Durasi dan jarak sama-sama diisi: pakai yang lebih lama | Bekal lebih baik sisa daripada kurang. |
| Km perawatan dihitung dari tanggal, bukan dari angka odometer | Mengimpor ride lama tidak membuat perawatan yang baru dikerjakan terlihat lewat. |
| Ride impor dicocokkan dari waktunya | Ride yang sama sering direkam app ini dan Strava. Data yang cocok hanya mengisi kolom kosong, tidak menimpa. |
| Impor Strava lewat file arsip | API Strava butuh akun, client secret, dan internet. |
| Tanpa Hilt | Satu modul dan sedikit objek. `AppContainer` cukup. |
| AGP 9.5.3, Gradle 9.6.0, Kotlin 2.3.21, SDK 37 | Versi stabil yang kompatibel satu sama lain per Desember 2026. |

Struktur kode: `domain/` berisi logika murni dan diuji unit test, `data/` berisi Room dan DataStore, `ride/` berisi service, alarm, dan notifikasi, `ui/` berisi layar Compose. Arah desain ada di `DESIGN.md`.

Font Barlow memakai lisensi SIL OFL 1.1 (`licenses/Barlow-OFL.txt`). Ikon dari Material Icons, lisensi Apache 2.0.
