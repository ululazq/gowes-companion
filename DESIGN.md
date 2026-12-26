# Arah desain Gowes Companion

Design Read: aplikasi alat bantu untuk satu pesepeda endurance, dibaca sekilas saat subuh, di bawah matahari, dan sambil jalan. Tenang, satu keluarga warna, tombol besar.

Dial: ENERGY 1 / RHYTHM 2 / MOTION 1

Arah ini dari brief pemilik app: kalem dan menyatu, tapi tetap terbaca sekilas. Bukan jadi kecil-kecil seperti aplikasi kantoran. Sesederhana Strava, Huawei Health, atau Komoot dalam cara menyajikan isi, bukan dalam rupa.

## Isi layar

- Satu layar menjawab satu pertanyaan. Hari Ini: boleh gowes atau tidak. Ride: kapan makan lagi. Saat mengikuti rute: belok ke mana.
- Yang tampil lebih dulu angka besar dengan label kecil, bukan kalimat.
- Penjelasan ada di layar berikutnya, atau di baris yang terbuka saat diketuk (`MoreInfo`).
- Empat tab: Hari Ini, Rute, Riwayat, Lainnya. Tiap layar lain punya tombol kembali.

## Warna

Semua ada di `ui/theme/Color.kt`. Untuk widget dan layar pembuka, salinannya di `res/values/colors.xml`.

| Token | Nilai | Dipakai untuk |
|---|---|---|
| `background` | `#0F1419` | Latar layar |
| `surface` | `#171E26` | Kartu dan navigasi bawah |
| `surfaceVariant` | `#1F2933` | Kartu peringatan, chip data, tanda tab aktif |
| `outline` | `#2E3A45` | Garis pemisah saja |
| `onSurface` | `#E8EEF2` | Teks utama |
| `onSurfaceVariant` | `#9FB0BC` | Teks kedua, tepi tombol dan kotak isian |
| `primary` | `#7DD87D` | Tombol utama, tab aktif, status aman |
| `onPrimary` | `#0B1F0B` | Teks di tombol utama |
| `tertiary` | `#E8B34B` | Ikon, garis kiri, dan judul peringatan |
| `error` | `#E5736B` | Ikon, garis kiri, dan judul bahaya |

Rasio kontras di `background` / `surface` / `surfaceVariant`:

| Warna teks | Rasio |
|---|---|
| Teks utama | 15,8 / 14,4 / 12,6 |
| Teks kedua | 8,3 / 7,5 / 6,6 |
| Hijau | 10,6 / 9,6 / 8,4 |
| Kuning tua | 9,7 / 8,8 / 7,7 |
| Merah | 6,2 / 5,6 / 4,9 |

Teks di tombol utama 9,9.

## Keputusan dan alasannya

| Keputusan | Alasan |
|---|---|
| Selalu gelap | Start 05.30 sebelum matahari terbit. Layar terang menyilaukan. |
| Paling banyak satu bidang warna penuh per layar | Bidang itu tombol utama, jadi mata langsung tahu harus menekan apa. |
| Status memakai garis kiri 4 dp, ikon, dan teks | Garis kiri selalu menandai status nyata, bukan hiasan. Arti status tetap terbaca tanpa membedakan warna. |
| `outline` hanya untuk garis pemisah | Kontrasnya di bawah 1,6:1. Tepi tombol dan kotak isian memakai `onSurfaceVariant` supaya kelihatan di luar ruangan. |
| Sakelar, centang, dan pilihan berwarna netral | Hijau disimpan untuk aksi utama, tab aktif, dan status aman. |
| Baris dikelompokkan dalam kartu | Baris yang berhubungan terbaca sebagai satu kelompok, dan seluruh lebar kartu bisa ditekan. |
| Garis putus-putus (MarkaBar) | Garis marka jalan. Dipakai untuk kemajuan checklist, jatah makan, dan umur komponen. |
| Cincin di layar ride | Sisa waktu makan terbaca dari ujung mata tanpa membaca angkanya. Saat waktunya makan, cincin penuh, warnanya kuning tua, dan tulisannya berganti. |
| Tombol "Sudah makan" dan "Sudah minum" menempel di bawah | Selalu di tempat yang sama, jadi bisa ditekan tanpa mencari. "Selesai" dipindah ke atas supaya tidak tertekan. |
| Bentuk jalur di kartu rute dan ride | Rute lebih cepat dikenali dari bentuknya daripada dari namanya. |
| Panah belok paling atas saat dipandu, cincin makan diganti angkanya saja | Salah belok terjadi dalam hitungan detik, sedangkan waktu makan bisa dibaca belakangan. |
| Panah digambar dari sudut belok, bukan ikon | Belok, serong, dan tajam terbaca beda dari jauh. Bundaran memuat nomor pintu keluarnya. |
| Peta di layar ride tertutup sejak awal | Sambil jalan, panah dan jarak lebih cepat dibaca daripada peta, dan peta menghabiskan baterai. Titik, panah, dan garis rute di peta putih supaya hijau tetap untuk tombol. |
| Batang km per hari berwarna netral | Datanya cukup dibaca dari tinggi batang. Hijau disimpan untuk aksi. |
| Garis rute putih, start bulat, finis kotak | Bedanya start dan finis terbaca dari bentuk, bukan warna. |
| Font Barlow, angka selebar sama | Bentuk hurufnya terinspirasi rambu jalan. Angka tidak bergeser saat berubah. |
| Tanpa animasi hias | Layar dibaca sekilas sambil jalan. |

## Huruf

Skala Material 3 di `ui/theme/Type.kt`.

| Peran | Gaya |
|---|---|
| Putusan status | `headlineMedium` 28 sp, Bold |
| Judul layar | `headlineSmall` 24 sp, SemiBold |
| Judul kartu dan baris | `titleMedium` 16 sp, SemiBold |
| Penjelasan | `bodyMedium` 14 sp, tinggi baris 1,4 |
| Angka utama | `headlineMedium` 28 sp, Bold, satuannya 0,58 kali lebih kecil |
| Angka di kartu daftar | `titleLarge` 22 sp, Bold |
| Total minggu ini | `displayMedium` 45 sp, Bold |
| Tombol utama | `titleMedium` 16 sp, Bold |
| Navigasi bawah | `labelMedium` 12 sp |

Pengecualian: hitung mundur makan di layar ride sampai 96 sp, mengecil sendiri mengikuti cincinnya, dan tombol "Sudah makan" setinggi 112 dp (72 dp di layar pendek). Keduanya dibaca dan ditekan sambil bersepeda.

## Ukuran

Tepi layar 16 dp, jarak antarkartu 12 dp, isi kartu 16 dp, sudut kartu dan tombol utama 16 dp. Area sentuh minimal 48 dp. Tombol utama dan item checklist minimal 56 dp.

## Ikon

Sebagian ikon dari Material Icons (Apache 2.0), sisanya digambar sendiri, semuanya 24 dp. Dipilih karena maknanya: sepeda untuk hari ini, jalur untuk rute, jam mundur untuk riwayat, daftar centang untuk checklist, makanan untuk bekal.

Ikon app berisi inisial GC dan hanya **placeholder**, bukan logo final.
