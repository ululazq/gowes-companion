# Gowes Companion

Teman ride untuk satu pesepeda endurance: checklist persiapan, pengingat makan dan minum yang sampai ke smartband, hitungan bekal karbo, putusan AQI dan hujan, batas waktu sholat, zona HR, petunjuk arah, log ride dengan rekaman GPS, dan pelatih yang menghitung COT serta saran latihan dari log itu.

Semua data tersimpan di HP. Internet hanya dipakai untuk prakiraan AQI dan cuaca, dan untuk memilih tujuan atau melihat rute di peta. Tanpa akun dan tanpa API key. Tanpa internet pun app tetap jalan.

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

Buat repo kosong di GitHub (tanpa README, tanpa .gitignore), isi secret-nya seperti di bagian [Kunci tanda tangan](#kunci-tanda-tangan), lalu jalankan dari folder ini:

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

Mulai versi 0.4.1, cukup unduh APK baru lalu pasang di atas versi lama. Semua data tetap ada.

**Dari versi 0.4.0 atau lebih lama, app harus dihapus sekali lagi.** Versi itu ditandatangani kunci acak, jadi HP menolak APK baru dengan pesan seperti "Aplikasi tidak terinstal" atau "bentrok dengan paket yang ada".

1. Buka **Riwayat > Ekspor/impor**, lalu simpan CSV-nya ke folder Download.
2. Hapus versi lama, lalu pasang yang baru.
3. Buka layar yang sama dan pilih file CSV tadi.

**CSV hanya berisi log ride.** Checklist, rute, jadwal perawatan, odometer, dan pengaturan hilang pada perpindahan ini. Versi 0.1.0 belum punya ekspor, jadi catat dulu log yang penting sebelum menghapusnya.

### Ganti HP atau memasang ulang

Mulai versi 0.5.0 ada cadangan lengkap dalam satu file.

1. Buka **Lainnya > Cadangan**, tekan **Simpan cadangan**, lalu pindahkan file JSON-nya ke luar HP, misalnya ke laptop.
2. Pasang app di HP baru, buka layar yang sama, lalu tekan **Pulihkan dari cadangan**.

Memulihkan berarti **mengganti semua data** yang ada di app, bukan menambahkan. Kalau hanya mau menambah ride, pakai CSV. File cadangan berisi jalur ride, termasuk titik start di dekat rumah, jadi jangan dibagikan. App tidak membuat cadangan sendiri.

## Kunci tanda tangan

GitHub Actions menandatangani setiap APK dengan satu kunci khusus app ini. Kuncinya ada di GitHub Secrets repo:

| Secret | Isi |
|---|---|
| `SIGNING_KEY_BASE64` | File kunci `gowes-companion.p12` dalam bentuk base64 |
| `SIGNING_KEY_PASSWORD` | Kata sandi file itu |

GitHub tidak bisa menampilkan isi secret lagi, jadi **simpan salinan file kunci dan kata sandinya di luar repo**. Tanpa salinan itu, app harus dihapus dan dipasang ulang kalau secret-nya terhapus.

Kalau repo dipindah atau dibuat baru, isi lagi kedua secret itu dari folder tempat salinan kunci disimpan:

```bash
base64 -w0 gowes-companion.p12 | gh secret set SIGNING_KEY_BASE64 -R USERNAME/NAMA-REPO
gh secret set SIGNING_KEY_PASSWORD -R USERNAME/NAMA-REPO < kata-sandi.txt
```

Build sengaja gagal kalau secret-nya kosong atau kuncinya berbeda, supaya tidak ada APK yang ditolak HP.

## Supaya pengingat sampai ke Huawei Band

App ini tidak terhubung langsung ke band. Huawei Health yang meneruskan notifikasi HP ke band.

1. Di HP, buka **Huawei Health**.
2. Masuk ke **Perangkat**, pilih **Band 11 Pro**.
3. Buka **Notifikasi**, nyalakan sakelar utamanya.
4. Cari **Gowes Companion**, lalu aktifkan. Kalau belum ada di daftar, kirim tes sekali dulu.
5. Di Gowes Companion, buka **Lainnya > Huawei Band**, tekan **Tes notifikasi ke band**, lalu kunci HP.

Tes makan muncul setelah 5 detik, lalu tes minum 5 detik kemudian. Lakukan ini sebelum ride pertama. Nama menu bisa sedikit berbeda tergantung versi Huawei Health.

### Tes jawab dari band

Halaman ini mencari tahu apakah "Sudah makan" dan "Sudah minum" bisa dijawab dari band. Hasilnya belum diketahui, karena belum dicoba di Band 11 Pro asli. Tes ini tidak mengubah data ride.

1. Buka **Lainnya > Huawei Band > Tes jawab dari band**.
2. Tekan **Mulai**, buka layar musik di band, lalu tekan lagu berikutnya dan sebelumnya. Halaman di HP dibiarkan terbuka.
3. Tekan **Kirim**, kunci HP, lalu buka dua notifikasinya di band. Tekan tombol atau balasan cepat kalau ada.
4. Lihat daftar **Yang diterima app**. Kalau tekanan dari band muncul di sana, cara itu bisa dipakai saat ride.

### Detak jantung saat ride

App bisa membaca detak jantung langsung dari band lewat Bluetooth, tanpa Huawei Health dan tanpa server.

1. Di band, buka **Pengaturan > Siaran data detak jantung** (di bahasa Inggris **HR Data Broadcasts**), lalu tekan centang.
2. Di app, buka **Lainnya > Huawei Band > Detak jantung**, tekan **Cari band**, lalu pilih band-mu.
3. Selama ride, layar Ride menampilkan bpm dan apakah masih di Zona 2. Kalau tiga menit terus di atas batas Zona 2, HP mengingatkan.

**Belum dicoba dengan Band 11 Pro asli.** Di sebagian perangkat Huawei, sambungan ke Huawei Health terputus selama siaran menyala. Kalau itu terjadi, pengingat makan dan minum tidak sampai ke band. Cek dulu dengan **Tes getar di band** di layar itu, sebelum dipakai ride jauh.

## Navigasi

App bisa memandu ride tanpa Google Maps dan tanpa cyclocomp. Ada tiga cara mendapat rutenya.

**Dari file GPX.** Tab **Rute**, tekan **+**, lalu pilih file dari Strava, Komoot, atau Garmin Connect.

**Dari Google Maps.** Buka rute atau tempat di Google Maps, tekan **Bagikan**, lalu pilih **Gowes Companion**. Linknya juga bisa ditempel di kolom cari layar **Ke mana?**.
Link itu hanya berisi titik berangkat, titik lewat, dan tujuan. Garis rutenya tidak ikut, jadi app menghitung sendiri rute untuk sepeda dan jalannya bisa berbeda dari Google Maps.

**Dari nol.** Tab **Rute**, tekan **Buat rute baru**.

1. Pilih **Ke tujuan**, lalu ketuk tujuan di peta atau cari namanya. Di pilihannya bisa ditambah titik yang harus dilewati, dan pulang lewat jalan lain.
   Atau pilih **Memutar**, lalu atur jarak dan arahnya. App membuat rute yang kembali ke titik berangkat.
2. Tekan **Buat rute**. Berangkatnya dari posisi HP, atau dari titik lain di peta.
3. Untuk daerah yang belum pernah dipakai, app meminta mengunduh data jalannya sekali. Jakarta sampai Pekalongan ada di satu file. Ukurannya disebut di tombolnya.

Setelah rutenya ada, tekan **Ikuti rute ini**, lalu **Mulai Ride**. Selama dipandu, internet tidak dibutuhkan.

- Layar ride menampilkan arah belok berikutnya dan jaraknya dengan huruf besar.
- Tiap belokan diberi tahu dua kali lewat notifikasi, sebelum dan saat belok, supaya bisa diteruskan Huawei Health ke band. HP boleh disimpan di saku.
- Suara bisa dinyalakan di **Lainnya > Pengaturan > Suara petunjuk arah**. HP perlu punya suara Bahasa Indonesia yang terpasang.
- Kalau keluar rute, HP bergetar empat kali dan app menunjukkan arah kembali. Untuk rute buatan app sendiri, rute barunya langsung dihitung. Kalau rutenya memutar atau lewat beberapa titik, yang dicari jalan kembali ke rute itu, supaya titik berikutnya tetap dilewati.
- **Di depan** menampilkan minimarket, masjid, SPBU, dan bengkel terdekat di sisa rute beserta sisi jalannya, dan angin untuk 10 km berikutnya.

Detail rute juga menampilkan angin saat berangkat dan pulang untuk jam start rencanamu, serta jarak terjauh tanpa minimarket.

Band 11 Pro tidak bisa menerima rute, jadi yang muncul di band hanya teks notifikasinya.

### Peta rute

Di detail rute, tekan **Buka peta**. Petanya bisa dicubit dan digeser. Angka di peta adalah tempat berhenti menurut rencana ride: istirahat, sholat, makan, dan menginap. Ketuk angkanya, atau pakai panah di bawah peta, untuk melihat jam dan nama tempatnya.

### Rencana lengkap

Di detail rute, tekan **Rencana lengkap**. Isinya:

- Jam sampai dan lama di atas sepeda, sudah termasuk tanjakan, istirahat, sholat, dan makan.
- Grafik ketinggian dan tanjakan terberat.
- Jadwal tiap berhenti: jam berapa, di km berapa, dan di minimarket, masjid, atau tempat makan mana.
- Karbo dan air per hari, ruas tanpa minimarket, dan barang yang perlu dibawa.

Rute yang terlalu jauh untuk sehari dibagi otomatis, dan tiap harinya berakhir di dekat penginapan. Tanggal, jam start, kecepatan, jarak sehari, dan jam berhenti bisa diatur di layar itu.

Tempat istirahat dicari sampai 500 m dari rute dan penginapan sampai 5 km. Jarak tiap hari digeser sampai 25 km supaya berakhir di dekat penginapan. Yang tidak persis di pinggir jalan ditulis jaraknya, dihitung garis lurus.

### Peta offline

Buka **Lainnya > Peta offline**. Unduh satu pulau, atau tekan **Unduh semua** untuk seluruh Indonesia, sekitar 1 GB. Tiap daerah berisi peta jalan dan data untuk membuat rute. Data tempat singgah se-Indonesia ikut terunduh, dan bisa juga diunduh sendiri. Kalau terputus, unduhannya dilanjutkan dari bagian terakhir.

- Layar **Ke mana?** dan **Peta rute** memakai peta dari HP untuk daerah yang sudah diunduh. Mencari nama tempat tetap butuh internet.
- Di layar ride, tekan **Lihat peta** untuk membuka peta yang mengikuti posisimu, dengan garis rute kalau kamu mengikuti rute. GPS harus menyala. Peta tertutup sejak awal supaya baterai hemat.
- Isinya jalan, nama tempat, air, hutan, dan taman, tanpa gambar bangunan.

File peta dan tempat singgah dibuat oleh workflow `Peta offline` di repo ini dari data OpenStreetMap, lalu disimpan di Releases dengan tag `peta`. Untuk memperbaruinya, jalankan workflow itu dari tab **Actions**, lalu tekan **Perbarui** di app. Pilihan `singgah` hanya memperbarui tempat singgah.

## Matikan hemat baterai

HP bisa menghentikan app di tengah ride demi menghemat baterai.

1. Di Gowes Companion, buka **Lainnya > Pengaturan**, cari bagian **Izin HP**. Selama masih ada yang kurang, bagian ini paling atas.
2. Tekan **Matikan hemat baterai**, lalu pilih **Izinkan**.
3. Kalau yang terbuka daftar aplikasi, cari Gowes Companion dan pilih **Jangan optimalkan** atau **Tidak dibatasi**.
4. Di Xiaomi, Oppo, Vivo, Realme, dan Huawei, nyalakan juga **Mulai otomatis** untuk app ini di pengaturan aplikasi.

## Tes manual 5 menit

1. Pasang APK, buka app dengan internet menyala, dan pastikan putusan AQI muncul di layar Hari Ini. Ganti lokasinya kalau bukan Jakarta.
2. Di Lainnya > Pengaturan, izinkan notifikasi dan matikan hemat baterai.
3. Setel interval minum ke 5 menit, buka **Lainnya > Huawei Band**, tekan **Tes notifikasi ke band**, kunci HP, dan rasakan getar di band.
4. Tekan **Mulai Ride**, geser app dari daftar aplikasi terakhir, lalu kunci HP. Tunggu sampai pengingat minum muncul di band.
5. Tekan **Sudah minum** di notifikasi, buka app, tekan **Selesai** di kanan atas, dan cek ringkasannya.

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

- **Rute GPX.** Tab Rute. Menampilkan jarak, total tanjakan, titik tertinggi, dan peta rute dengan tempat berhentinya. Jaraknya bisa langsung dipakai untuk hitungan bekal.
- **Perawatan sepeda.** Lainnya > Perawatan sepeda. Jadwal lumasi rantai, cek rem, servis, ganti rantai, dan ganti ban, dihitung dari km di log ride. Kalau ada yang sudah waktunya, tab Lainnya diberi tanda.
- **Ekspor dan impor.** Riwayat > Ekspor/impor. Log ride keluar sebagai CSV dan bisa dimasukkan lagi.
- **Impor riwayat Strava.** Lewat file arsip dari Strava, bukan lewat akun. Caranya tertulis di layar yang sama.
- **Widget layar utama.** Putusan AQI hari ini dan tombol Mulai Ride. Tekan lama layar utama HP, pilih Widget, cari Gowes Companion.
- **AQI dan cuaca otomatis.** Diambil dari Open-Meteo saat app dibuka dan tiap sekitar 3 jam. Putusannya memakai kondisi terburuk selama jam ride, dari jam start sampai perkiraan finis. Angka yang diisi manual selalu menang.
- **Jam sholat otomatis.** Dihitung di HP dengan kriteria Kemenag, jadi tidak pernah butuh internet. COT memakai sholat pertama setelah jam start.
- **Pelatih.** Lainnya > Pelatih. Isi jarak, lalu app menghitung COT yang disarankan dari kecepatan ride-mu sendiri, membandingkannya dengan COT panitia atau batas audax, memberi saran latihan dari log ride, dan menyusun target ride mingguan menuju event. Semuanya aturan tetap di HP, tanpa AI dan tanpa internet. Aturan dan sumbernya ada di [docs/PELATIH.md](docs/PELATIH.md).
- **Jam start terbaik.** Hari Ini, ketuk Start. Membandingkan start 04.30 sampai 08.00 dan 15.00 sampai 16.00 untuk hari ini dan besok, lalu menyebut jam yang paling pas dan jam yang sebaiknya dihindari beserta alasannya.
- **Target waktu per titik.** Di Pelatih atau di detail rute. Jaraknya dipotong tiap 5 sampai 50 km, dengan jam perkiraan, jam paling lambat, dan istirahat. Kalau rutenya dari GPX, ruas menanjak mendapat waktu lebih banyak. Tidak butuh GPS.
- **GPS saat ride.** Bawaannya mati. Nyalakan dari layar ride atau Pengaturan. App mencatat jarak dan kecepatan, memperkirakan jam sampai di titik berikutnya dan di finis, lalu memberi notifikasi sekali kalau kamu bakal telat. Jaraknya masuk sendiri ke log kalau rekamannya utuh.
- **Nilai capek.** Setelah ride, isi angka 1 sampai 10 dan keluhan seperti kram atau pusing. Pelatih memakainya untuk mencari pola.
- **Cadangan lengkap.** Lainnya > Cadangan. Ride, jalur GPS, checklist, rute, perawatan, dan pengaturan dalam satu file.
- **Ikuti rute.** Petunjuk belok, peringatan keluar rute, sisa jarak, dan tanjakan berikutnya selama ride. Lihat [Navigasi](#navigasi).
- **Buat rute sendiri.** Tab Rute. Ke tujuan, lewat beberapa titik, pulang lewat jalan lain, atau memutar sejauh jarak yang dipilih. Ada pilihan jalan yang lebih sepi.
- **Rencana lengkap.** Jam sampai, elevasi, jadwal istirahat, sholat, makan, menginap, dan bekal untuk satu rute. Lihat [Rencana lengkap](#rencana-lengkap).
- **Buka link Google Maps.** Lewat tombol Bagikan, atau ditempel di kolom cari.
- **Tempat singgah.** Minimarket, masjid, SPBU, bengkel, tempat makan, dan penginapan di pinggir rute, tanpa internet setelah datanya diunduh.
- **Angin di rute.** Bagian mana yang lawan angin, dihitung dari prakiraan kota pilihan dan jam lewatnya.
- **Detak jantung saat ride.** Dari siaran detak jantung band lewat Bluetooth. Lihat [Detak jantung saat ride](#detak-jantung-saat-ride).
- **Ekspor ride ke GPX.** Detail ride > Ekspor ke GPX, untuk ride yang direkam GPS. File-nya bisa diunggah ke Strava atau Komoot, lengkap dengan detak jantung kalau ada.
- **Peta offline.** Lainnya > Peta offline. Per pulau atau semua sekaligus, juga untuk peta di layar ride. Lihat [Peta offline](#peta-offline).
- **Lokasi.** Lainnya > Pengaturan > Lokasi. Bawaannya Jakarta, bisa diganti ke kota atau kecamatan lain di Indonesia.

## Internet dan privasi

App hanya menghubungi enam server. Seperti situs lain, masing-masing melihat alamat IP.

| Server | Kapan | Yang diketahui server |
|---|---|---|
| Open-Meteo | Saat app dibuka dan tiap sekitar 3 jam | Koordinat kota yang dipilih, dan nama yang diketik di pencarian lokasi |
| OpenFreeMap | Saat layar **Ke mana?** atau **Peta rute** terbuka di daerah yang petanya belum diunduh | Daerah peta yang sedang dibuka, jadi di **Peta rute** kira-kira daerah rutemu. Garisnya sendiri tidak dikirim |
| Photon (Komoot) | Saat menekan **Cari** di layar itu | Nama tempat yang diketik, dan koordinat kota yang dipilih |
| brouter.de | Saat mengunduh data jalan | Daerah mana yang diunduh, per kotak 5 derajat |
| Google | Saat membuka link pendek Google Maps yang kamu bagikan atau tempel | Link mana yang dibuka. Halaman petanya tidak diunduh |
| GitHub | Saat mengunduh peta offline atau tempat singgah | Pulau mana yang diunduh |

Rute dihitung di HP, jadi titik berangkat dan jalurnya tidak dikirim. Peta dibuka di kota pilihan dan tidak pernah bergeser sendiri ke posisi GPS. Peta di layar ride hanya memakai file yang sudah diunduh. Rekaman GPS, log ride, rute, dan pengaturan juga tidak pernah dikirim.

Izin lokasi baru diminta saat GPS dinyalakan, saat mengikuti rute, atau saat berangkat dari posisi HP. Izin **Perangkat di sekitar** baru diminta saat mencari band untuk detak jantung. Tanpa izin-izin itu fitur lain tetap jalan.

File GPX hasil ekspor berisi jalur lengkap, termasuk titik start di dekat rumah. Atur privasinya di Strava atau Komoot sebelum mengunggahnya.

Kalau layar **Ke mana?**, **Peta rute**, dan **Peta offline** tidak dipakai, lima server terakhir tidak pernah dihubungi. Untuk mematikan Open-Meteo: **Lainnya > Pengaturan > AQI dan cuaca otomatis**. Setelah itu AQI diisi manual seperti dulu.

Data cuaca dari [Open-Meteo.com](https://open-meteo.com/), lisensi [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). AQI dari model CAMS (Copernicus Atmosphere Monitoring Service). Paket gratisnya untuk pemakaian nonkomersial.

Peta online dari [OpenFreeMap](https://openfreemap.org), © [OpenMapTiles](https://www.openmaptiles.org/). Peta offline memakai skema OpenMapTiles dan dibuat dengan [Planetiler](https://github.com/onthegomap/planetiler) dari ekstrak [Geofabrik](https://download.geofabrik.de/). Data peta dan jalan © kontributor [OpenStreetMap](https://www.openstreetmap.org/copyright), lisensi ODbL.

## Keterbatasan

- Getar di band bergantung pada Huawei Health dan koneksi Bluetooth. App hanya bisa memastikan notifikasinya muncul di HP.
- Pola getar makan, minum, dan COT berbeda di HP. Band bisa memakai pola getarnya sendiri, jadi bedakan dari teksnya.
- Detak jantung hanya terbaca selama siarannya menyala di band. Pembacaannya belum dicoba dengan band asli, karena emulator tidak punya Bluetooth.
- AQI otomatis berasal dari model global dengan petak sekitar 45 km, bukan sensor di dekatmu. Udara di jalan bisa lebih buruk, jadi cek IQAir kalau angkanya mendekati batas 100 atau 150.
- Prakiraan yang umurnya lebih dari sehari tidak dipakai lagi.
- Jam sholat dicocokkan dengan jadwal Kemenag 2026 di enam daerah. Selisihnya paling banyak 1 menit, kecuali Maghrib di Kota Bandung yang jadwal resminya sekitar 4 menit lebih lambat.
- Kalau app dihentikan lewat **Paksa berhenti** di pengaturan HP, semua pengingat ikut berhenti. Beberapa merek HP melakukan hal serupa kalau hemat baterai masih aktif.
- Petunjuk arah baru diuji dengan posisi buatan di emulator, belum di jalan sungguhan dan belum dengan band asli. Coba dulu di rute yang sudah kamu hafal.
- Belokan rute GPX ditebak dari bentuk jalurnya, karena file GPX tidak menyebutkan belokan. Di jalan berkelok atau simpang yang rapat, tebakannya bisa salah atau terlewat.
- Petunjuknya tidak menyebut nama jalan.
- Peta di layar ride hanya muncul untuk daerah yang sudah diunduh. Peta itu memakai baterai lebih banyak, dan seberapa banyak belum diukur di HP asli.
- Isi peta offline tidak berubah sendiri. Jalan baru terbaca setelah workflow petanya dijalankan lagi dan daerahnya diperbarui.
- Rute dihitung dari data OpenStreetMap. Jalan yang ditutup, rusak, atau baru diubah arahnya bisa belum tercatat. Rambu di jalan selalu menang.
- Rute buatan app dibatasi 1.000 km garis lurus, dan rute memutar 200 km. Rute ratusan km bisa butuh beberapa menit untuk dihitung. Persentase dan sisa waktunya perkiraan, jadi bisa melompat atau meleset.
- Untuk rute lebih dari 100 km, keluar rute berarti dicarikan jalan kembali ke garisnya, bukan rute baru ke tujuan.
- Rencana lengkap memakai satu kecepatan dari pengaturan. Lampu merah, macet, angin, dan cuaca belum dihitung, dan kamar penginapan perlu dipastikan sendiri.
- Jarak rute memutar bisa meleset, karena menyesuaikan jalan yang ada.
- Tempat singgah hanya yang sudah dicatat di OpenStreetMap, dan jam bukanya tidak diketahui.
- Angin di rute memakai prakiraan satu kota untuk ketinggian 10 m. Untuk rute yang mulai lebih dari 50 km dari kota itu, anginnya tidak ditampilkan.
- Ride yang direkam sebelum versi 0.9.0 tidak bisa diekspor ke GPX, karena jam tiap titiknya belum disimpan.
- Rute yang disimpan sebelum versi 0.7.0 harus diimpor ulang supaya bisa diikuti.
- Di **Detail rute**, peta jalan langsung tampil kalau peta daerahnya sudah diunduh. Kalau belum, yang tampil garisnya saja sampai **Buka peta** ditekan. Di detail ride selalu garis saja.
- Km perawatan hanya menghitung ride yang jaraknya sudah diisi.
- Interval perawatan bawaan adalah patokan umum, bukan angka dari pabrik sepeda atau komponenmu.
- Impor Strava hanya mengenali arsip berbahasa Inggris. Formatnya diambil dari contoh yang beredar, belum dicoba dengan arsip asli. App menampilkan ringkasan dan jam ride terbaru dulu sebelum menyimpan.
- Tabel zona memakai Karvonen dengan Zone 2 di 60-70 persen cadangan HR. Untuk HR 65 dan 183 hasilnya 136-147 bpm, bukan 100-133. Layar Zona HR menampilkan kedua angka itu.
- Perkiraan karbo per item adalah angka rata-rata. Cek label kemasan kalau butuh angka pasti.
- GPS membuat baterai lebih cepat habis. Seberapa cepat, belum diukur di HP asli. Ketepatan jaraknya juga baru diuji dengan posisi buatan di emulator.
- Kalau sistem mematikan app di tengah ride, pengingat hidup lagi sendiri tapi GPS tidak. Android hanya mengizinkan GPS dinyalakan saat app terlihat, jadi buka app sebentar. Notifikasi ride akan menuliskannya.
- Kalau sinyal hilang lebih dari 2 menit, jarak yang hilang ditarik garis lurus dan ringkasannya menyebutkan itu. Jarak seperti ini tidak dimasukkan ke log sebelum kamu menekan tombolnya.
- Rute GPX yang diimpor sebelum versi 0.5.0 tidak punya letak tanjakan. Hapus lalu impor ulang kalau mau target per titik yang mengikuti tanjakan.
- Jam start dibandingkan memakai PM2.5 per jam dari model yang sama, dengan petak sekitar 45 km. Yang berguna adalah urutannya, bukan angkanya.
- Pelatih hanya sebaik data di log. Ride tanpa jarak tidak ikut dihitung, dan saran baru keluar setelah ada 3 ride berjarak dalam 90 hari.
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
| Jam sholat dihitung, bukan diunduh | Rumusnya tetap, hasilnya cocok dengan jadwal resmi, dan tetap ada saat sinyal hilang. |
| Open-Meteo untuk AQI dan cuaca | Tidak butuh key. IQAir dan WAQI butuh key, dan weather.com tidak punya API publik. |
| `JobScheduler`, bukan WorkManager | Hanya satu tugas berkala, dan sudah ada di Android tanpa library tambahan. |
| Pelatih memakai aturan tetap, bukan AI | Jalan tanpa internet, hasilnya selalu sama untuk data yang sama, dan tiap saran bisa ditelusuri ke angkanya. |
| Jam start dibandingkan dengan PM2.5, bukan AQI | AQI resmi dirata-rata 24 jam, jadi hampir sama di semua jam. Putusan GAS atau SKIP tetap memakai AQI. |
| `LocationManager` bawaan, bukan layanan Google | Tetap jalan di HP tanpa Google Play, dan tidak menambah library. |
| Cadangan JSON menyalin tabel apa adanya | Kolom baru ikut sendiri. Saat dipulihkan, semua isinya dibaca dulu, dan kalau ada yang rusak tidak ada data yang berubah. |
| Kunci tanda tangan tetap di GitHub Secrets | Android hanya menerima pembaruan yang ditandatangani kunci yang sama. |
| Tes tombol musik memutar suara hening | Android memberikan tombol musik ke app yang terakhir memutar suara. Hanya menyala selama halaman tesnya dipakai. |
| Tangga hanya dipakai kalau tidak ada jalan lain | Di data peta, sebagian taman dan stasiun hanya tersambung lewat tangga. Kalau tangga dilarang sama sekali, rute dari sana tidak bisa dibuat. |
| Titik di gang buntu atau kompleks tertutup digeser sampai 200 m | Dari 1.000 lebih titik acak di Jakarta, sekitar 1 dari 50 tidak tersambung ke jalan umum. Di luar kompleks tertutup, jalan umumnya biasanya cuma 50 sampai 100 m di sebelahnya. |
| BRouter untuk menghitung rute | Dibuat untuk sepeda, menghitung di HP tanpa internet, dan lisensinya MIT. Tidak ada di Maven, jadi JAR rilis 1.7.11 disimpan di `app/libs`. |
| MapLibre dan OpenFreeMap untuk peta | Gratis tanpa akun dan tanpa API key. |
| Peta offline dibuat sendiri, lalu disimpan di Releases | OpenFreeMap hanya mengizinkan unduhan kecil. Releases gratis, dan unduhannya bisa disambung. |
| Peta selama ride hanya dari HP | Peta online meminta potongan di sekitar posisi, jadi servernya tahu di mana kamu. |
| Unduhan peta memakai service `dataSync` | Unduhan besar tetap jalan saat layar mati. Batasnya 6 jam per hari. |
| Rute dari link Google Maps dihitung ulang dengan BRouter | Linknya tidak memuat garis rute, dan rute mobil atau motor belum tentu cocok untuk sepeda. |
| Photon untuk cari tempat | Tanpa key. Server Nominatim resmi membatasi pemakaian dari app. |
| Kode mesin peta dipadatkan di dalam APK | Tanpa itu APK jauh lebih besar, karena berisi kode untuk tiga jenis prosesor. |
| Rute memutar dari titik di lingkaran, bukan mode bawaan BRouter | Jaraknya bisa disesuaikan sampai pas, dan gang buntu yang ikut terpilih bisa dibuang. |
| Detak jantung lewat siaran Bluetooth standar | Tidak butuh SDK, akun, atau persetujuan Huawei, dan jalan juga dengan sabuk dada. |
| Tempat singgah satu file untuk se-Indonesia | Ukurannya hanya beberapa MB, jadi tidak perlu dibagi per pulau. |
| Belokan dicocokkan dari jarak tempuh dan arah, bukan titik terdekat | Rute bolak-balik lewat jalan yang sama tidak tertukar. |
| Tanpa Hilt | Satu modul dan sedikit objek. `AppContainer` cukup. |
| AGP 9.5.3, Gradle 9.6.0, Kotlin 2.3.21, SDK 37 | Versi stabil yang kompatibel satu sama lain per Desember 2026. |

Struktur kode: `domain/` berisi logika murni dan diuji unit test, `data/` berisi Room dan DataStore, `ride/` berisi service, alarm, dan notifikasi, `ui/` berisi layar Compose. Arah desain ada di `DESIGN.md`.

Font Barlow memakai lisensi SIL OFL 1.1 (`licenses/Barlow-OFL.txt`). Sebagian ikon dari Material Icons, lisensi Apache 2.0. BRouter memakai lisensi MIT (`licenses/BRouter-MIT.txt`), dan MapLibre Native BSD 2-Clause (`licenses/MapLibre-BSD-2-Clause.txt`). Tulisan di peta offline memakai Noto Sans, lisensi SIL OFL 1.1 (`licenses/NotoSans-OFL.txt`), dan gayanya diturunkan dari Dark Matter milik MapTiler.com, kontributor OpenMapTiles, dan CartoDB, lisensi BSD 3-Clause dan CC BY 4.0 (`licenses/DarkMatter-BSD-3-Clause-CC-BY-4.0.md`).
