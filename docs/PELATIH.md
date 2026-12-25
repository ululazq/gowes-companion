# Cara kerja Pelatih

Pelatih tidak memakai AI. Isinya aturan tetap di `domain/TimeTarget.kt`, `domain/LongRide.kt`, dan `domain/Coach.kt`, semuanya diuji unit test. Data yang dipakai hanya log ride di HP.

Kolom "Kekuatan" menandai seberapa jauh angkanya bisa dipercaya:

- **Kuat**: aturan resmi, atau pernyataan sikap organisasi ilmiah.
- **Sedang**: ada studinya, tapi bukan pada pesepeda rekreasi, atau hasilnya observasional.
- **Patokan**: kebiasaan pelatih atau pilihan di app ini, tanpa studi yang mengujinya langsung.

## COT untuk satu jarak

1. Ambil ride 90 hari terakhir yang jaraknya minimal 10 km dan lamanya minimal 30 menit. Kalau kurang dari 3, pakai data setahun. Kalau masih kurang, pakai kecepatan dari rencana ride, dan app mengatakannya.
2. Ubah tanjakan jadi km datar: 100 m tanjakan = 3 km.
3. Pilih 8 ride yang jaraknya paling mirip, lalu perkirakan waktu tiap ride untuk jarak target: `waktu x (jarak target / jarak ride) ^ 1,06`. Kalau targetnya lebih pendek, pangkatnya 1.
4. **Perkiraan** adalah nilai tengahnya. **COT yang disarankan** adalah yang lebih lama antara ride kuartil lambat dan perkiraan + 10 persen, dibulatkan ke atas ke 15 menit. Cadangannya jadi 20 persen kalau jaraknya lebih dari 10 persen di atas ride terpanjang, atau kalau datanya kurang.

Waktu di log sudah termasuk berhenti, sama seperti COT event yang jamnya tidak pernah berhenti.

| Angka | Asal | Kekuatan |
|---|---|---|
| Batas 100 km 7,5 jam, 200 km 13,5 jam, 400 km 27 jam, 600 km 40 jam | [Aturan Audax Randonneurs Indonesia](https://randonesia.org/wp-content/uploads/2022/07/Audax%20Randonesia%20General%20Rules.pdf) | Kuat |
| Batas 300 km 20 jam | [Aturan RUSA untuk BRM](https://rusa.org/pages/rulesForRiders) | Kuat |
| 100 m tanjakan = 3 km datar | Hitungan fisika sendiri (85 kg, rute pulang ke ketinggian awal). Untuk pesepeda 20-26 km/jam di tanjakan 4-6 persen hasilnya 2,4 sampai 5 km | Patokan |
| Pangkat 1,06 | Rumus Riegel, awalnya untuk lari. Versi sepeda sekitar [1,048](https://atrical.app/methodology), hanya diuji sampai sekitar 4 jam | Sedang |
| Cadangan 10 dan 20 persen, kuartil lambat | Pilihan app ini | Patokan |

COT event di Indonesia sangat beragam. Contohnya [Sutera All-Terrain Challenge](https://www.detik.com/sulsel/berita/d-8803855/event-sepeda-sutera-all-terrain-challenge-gowes-100-km-lintasi-lanskap-wajo) memberi 9 jam untuk 100 km gravel, sedangkan [Bintan Gran Fondo 2023](https://www.trifactor.asia/Bintan_Triathlon?r_done=1) memberi 5,5 jam untuk 120 km. Karena itu COT panitia diisi sendiri, tidak ditebak.

## Saran latihan

Saran hanya keluar kalau ada minimal 3 ride berjarak dalam 90 hari.

| Saran | Syarat | Dasar | Kekuatan |
|---|---|---|---|
| Kasih waktu pulih | Ride 7 hari terakhir, minimal 20 km, lebih dari 10 persen di atas ride terpanjang 30 hari sebelumnya | [Studi 5.205 pelari, BJSM 2025](https://pmc.ncbi.nlm.nih.gov/articles/PMC12421110): risiko cedera naik 1,5 sampai 2,3 kali. Kenaikan per minggu tidak terbukti berhubungan | Sedang, pada pelari |
| Mulai lagi dari yang pendek | Tidak ada ride 14 hari. Batasnya 80 persen ride terpanjang, atau 60 persen setelah 28 hari | [Meta-analisis 2022](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC9398774/): VO2max mulai turun setelah sekitar 2 minggu berhenti. Angka 80 dan 60 persen pilihan app ini | Sedang untuk waktunya, patokan untuk persennya |
| Makan lebih sering | Rata-rata di bawah 1,5 item per jam di ride 90 menit ke atas, minimal 2 ride, dihitung 27 g per item | [Pernyataan bersama AND, DC, dan ACSM 2016](https://www.dietitians.ca/DietitiansOfCanada/media/Documents/Resources/noap-position-paper.pdf?ext=.pdf): 30 sampai 60 g per jam untuk 1 sampai 2,5 jam | Kuat untuk targetnya |
| Rutinkan dulu | 2 minggu atau lebih kosong dari 4 minggu terakhir | Kebiasaan pelatih | Patokan |
| Lebih sering santai | Lebih dari sepertiga ride rata-rata HR-nya di atas batas Zone 2, minimal 3 ride ber-HR | [Meta-analisis sebaran intensitas 2024](https://link.springer.com/article/10.1007/s40279-024-02034-z): latihan endurance didominasi intensitas rendah. Batas sepertiga pilihan app ini, karena yang ada hanya HR rata-rata | Sedang |
| Boleh tambah satu ride kencang | 8 ride ber-HR dalam 28 hari dan semuanya santai | Sama seperti di atas | Patokan |
| Makin efisien, atau lebih pelan di detak yang sama | Kecepatan dibagi HR berubah 5 persen atau lebih, minimal 4 ride di tiap periode | Dipakai luas oleh pelatih. Panas, angin, dan macet ikut mengubahnya | Patokan |

## Menuju event

- Ride terpanjang naik paling banyak 10 persen per minggu, sampai 80 persen jarak event.
- Tiap minggu keempat turun jadi 70 persen.
- Minggu terakhir sebelum event 50 persen. [Meta-analisis taper 2023](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC10171681/) menemukan hasil terbaik saat volume dipotong 41 sampai 60 persen.
- Ride terpanjang 70 sampai 80 persen jarak event adalah [patokan pelatih](https://roadmancycling.com/blog/cycling-sportive-preparation), dan [ada pelatih yang tidak setuju](https://trainright.com/how-long-should-longest-training-ride-be/). Tidak ditemukan studi pada pesepeda yang mengujinya.

## Yang sengaja tidak dipakai

- **ACWR** (rasio beban akut dan kronis) sebagai peramal cedera. [Metodenya dikritik](https://pubmed.ncbi.nlm.nih.gov/32502973/), dan studi pelari di atas tidak menemukan hubungan yang diharapkan.
- **FTP, TSS, dan CTL/ATL.** Butuh power meter.
- **HR drift dalam satu ride.** App hanya menyimpan rata-rata, bukan rekaman tiap detik.

## Rujukan aturan

Susunan aturannya dibandingkan dengan proyek terbuka [Section 11](https://github.com/CrankAddict/section-11), [cycling-fitness-coach](https://github.com/chuazj/cycling-fitness-coach), dan [skill-cycling-plan-coach](https://github.com/estruyf/skill-cycling-plan-coach). Ketiganya dibuat untuk dijalankan AI dengan data power. Tidak ada kode yang disalin.
