# Arah desain Gowes Companion

Design Read: aplikasi alat bantu untuk satu pesepeda endurance, dibaca sekilas saat subuh, di bawah matahari, dan sambil jalan. Tenang, satu keluarga warna, tombol besar.

Dial: ENERGY 1 / RHYTHM 2 / MOTION 1

Arah ini dari brief pemilik app: kalem dan menyatu, tapi tetap terbaca sekilas. Bukan jadi kecil-kecil seperti aplikasi kantoran.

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
| Garis putus-putus (MarkaBar) | Garis marka jalan yang habis dimakan waktu. Dipakai untuk hitung mundur makan, kemajuan checklist, jatah makan, dan umur komponen. |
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
| Angka penting | `headlineSmall` atau `titleMedium` |
| Tombol utama | `titleMedium` 16 sp, Bold |
| Navigasi bawah | `labelMedium` 12 sp |

Pengecualian: hitung mundur makan di layar ride 96 sp dan tombol "Sudah makan" setinggi 128 dp dengan `headlineMedium`. Keduanya dibaca dan ditekan sambil bersepeda.

## Ukuran

Tepi layar 16 dp, jarak antarkartu 12 dp, isi kartu 16 dp, sudut kartu dan tombol utama 16 dp. Area sentuh minimal 48 dp. Tombol utama dan item checklist minimal 56 dp.

## Ikon

Ikon dari Material Icons (Apache 2.0), 24 dp, dipilih karena maknanya: sepeda untuk hari ini, daftar centang untuk checklist, makanan untuk bekal, jam mundur untuk riwayat.

Ikon app berisi inisial GC dan hanya **placeholder**, bukan logo final.
