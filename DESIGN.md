# Arah desain Gowes Companion

Design Read: aplikasi alat bantu untuk satu pesepeda endurance, dibaca sekilas saat subuh dan sambil jalan, bergaya marka jalan di atas aspal.

Dial: ENERGY 2 / RHYTHM 2 / MOTION 1

Arah ini diturunkan dari brief pemilik app: tema gelap yang enak dibaca subuh, teks besar, tombol besar, kontras tinggi.

## Keputusan dan alasannya

| Keputusan | Alasan |
|---|---|
| Selalu gelap | Start 05.30 sebelum matahari terbit. Layar terang menyilaukan dan bikin mata harus adaptasi lagi ke jalan. |
| Latar aspal `#14181A`, aksen kuning marka `#FFC629` | Diambil dari cat marka jalan. Kontrasnya 11,4:1, jadi tetap terbaca di bawah matahari. |
| Kuning hanya untuk aksi utama dan sisa waktu makan | Di layar ride, hal yang paling penting cuma dua: kapan makan dan tombol "Sudah makan". |
| Hijau dan merah hanya untuk status | Hijau berarti boleh jalan atau siap. Merah berarti jangan, kurang, atau ada masalah. Selalu ditemani teks. |
| Motif garis putus-putus (MarkaBar) | Garis marka yang habis dimakan waktu. Dipakai untuk hitung mundur makan, kemajuan checklist, jatah makan, dan umur komponen sepeda. |
| Garis rute putih, start bulat, finis kotak | Kuning disimpan untuk aksi, hijau dan merah untuk status. Bedanya start dan finis terbaca dari bentuk. |
| Widget memakai warna putusan yang sama | Hijau, kuning, dan merah berarti hal yang sama di app dan di layar utama HP. |
| Font Barlow | Bentuk hurufnya terinspirasi rambu dan pelat jalan. Versi semi condensed membuat angka hitung mundur bisa sangat besar. |
| Daftar pakai garis tipis, bukan kartu | Kotak berwarna disimpan untuk putusan dan peringatan, supaya langsung terlihat. |
| Radius 6 sampai 14 dp | Tombol tetap terlihat seperti tombol. Bentuk pil bawaan Material tidak dipakai. |
| Pilihan yang aktif warnanya dibalik jadi putih | Terbaca tanpa membedakan rona, dan kuning tetap khusus untuk aksi utama. |
| Tanpa animasi hias | Layar dibaca sekilas sambil jalan. Yang bergerak hanya angka dan sisa garis marka. |

## Ikon

Ikon navigasi dari Material Icons (Apache 2.0), dipilih karena maknanya: sepeda untuk hari ini, daftar centang untuk checklist, makanan untuk bekal, jam mundur untuk riwayat.

Ikon app berisi inisial GC dan hanya **placeholder**, bukan logo final.
