import os, re, subprocess, sys, time, xml.etree.ElementTree as ET
from datetime import datetime, timedelta

PKG = "com.ululazq.gowescompanion"
os.makedirs("hasil", exist_ok=True)
results = []

def adb(*a, check=False):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace", timeout=60)
    return r.stdout + r.stderr

def sh(c): return adb("shell", c)
def shot(n):
    with open(f"hasil/{n}.png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    if sys.argv[1].startswith("widget"):
        from PIL import Image
        Image.open(f"hasil/{n}.png").convert("RGB").resize((540, 1170)).save(f"hasil/{n}.jpg", quality=80); os.remove(f"hasil/{n}.png")

def nodes():
    for _ in range(4):
        sh("rm -f /sdcard/u.xml"); sh("uiautomator dump /sdcard/u.xml")
        x = subprocess.run(["adb", "exec-out", "cat", "/sdcard/u.xml"], capture_output=True).stdout.decode("utf8", "replace")
        try: return list(ET.fromstring(x[x.index("<?xml"):]).iter("node"))
        except Exception: time.sleep(1)
    return []

def center(n):
    a = list(map(int, re.findall(r"\d+", n.get("bounds")))); return (a[0]+a[2])//2, (a[1]+a[3])//2

def find(t, exact=True, tries=6, scroll=False):
    for i in range(tries):
        for n in nodes():
            for v in (n.get("text", ""), n.get("content-desc", "")):
                if (v.lower() == t.lower() if exact else t.lower() in v.lower()): return n
        if scroll: hide_keyboard(); sh(f"input swipe {W//2} {H*62//100} {W//2} {H*36//100} 300")
        time.sleep(0.7)
    return None

W, H = 1080, 2340
def hide_keyboard():
    if "mInputShown=true" in sh("dumpsys input_method"): sh("input keyevent 4"); time.sleep(1)

def isi(iq=None, wc=None, hujan=None):
    """Mengisi AQI manual dari layar AQI dan cuaca yang sudah terbuka."""
    find("AQI dari weather.com", scroll=True); time.sleep(.5)
    for _ in range(3):
        if len([n for n in nodes() if n.get("class") == "android.widget.EditText"]) >= 2: break
        sh(f"input swipe {W//2} {H*50//100} {W//2} {H*38//100} 300"); time.sleep(.7)
    if iq is not None: fill(0, iq)
    hide_keyboard()
    if wc is not None: fill(1, wc)
    hide_keyboard()
    if hujan: tap(hujan, scroll=True)
    shot("isi-aqi"); tap("Simpan untuk hari ini", scroll=True); time.sleep(1)

def internet(on): sh(f"cmd connectivity airplane-mode {'disable' if on else 'enable'}"); time.sleep(8 if on else 2)

def save_prayer():
    tap("Jam sholat otomatis"); time.sleep(1)
    tap("Jam sholat berikutnya"); time.sleep(1); shot("03-jam"); see("enit", "pemilih jam berbahasa Indonesia")
    for _ in range(3):
        tap("Simpan jam"); time.sleep(1)
        if not find("Simpan jam", tries=1): break

def tap(t, exact=True, scroll=False, tries=6):
    n = find(t, exact, tries, scroll)
    if n is None:
        shot("gagal-" + re.sub(r"\W+", "-", t)[:30]); check(f"tombol '{t}' ditemukan", False); return False
    x, y = center(n); sh(f"input tap {x} {y}"); time.sleep(1); return True

def check(name, ok, info=""):
    results.append((ok, name)); print(("LULUS " if ok else "GAGAL ") + name + (f"  [{info}]" if info else ""), flush=True)

def see(t, name=None, exact=False, scroll=False): check(name or f"terlihat: {t}", find(t, exact, scroll=scroll) is not None)

def fill(index, text):
    e = [n for n in nodes() if n.get("class") == "android.widget.EditText"][index]
    x, y = center(e); sh(f"input tap {x} {y}"); time.sleep(.6); sh("input keyevent KEYCODE_MOVE_END " + "KEYCODE_DEL " * 8); sh(f"input text '{text}'"); time.sleep(.5)

def notifs():
    out = sh("dumpsys notification --noredact")
    out = out.split("Snoozed notifications")[0]
    found = []
    for block in re.split(r"NotificationRecord\(", out)[1:]:
        if f"pkg={PKG}" not in block[:200]: continue
        t = re.search(r"android\.title=String \((.*)\)", block); c = re.search(r"channel=(\w+)", block)
        found.append((c.group(1) if c else "?", t.group(1) if t else "?"))
    return found

def forward(minutes):
    set_clock(int(sh("date +%s")) + minutes * 60); time.sleep(5)

def set_clock(epoch):
    for _ in range(6):
        out = sh(f"cmd alarm set-time {epoch}000")
        if abs(int(sh("date +%s")) - epoch) < 30: return
        time.sleep(2)
    print("jam gagal diatur:", out)

def wait_notif(ch, text, sec=12):
    for _ in range(sec):
        if any(c == ch and text in t for c, t in notifs()): return True
        time.sleep(1)
    return False

def fatal(): return [l for l in adb("logcat", "-d", "-b", "crash").splitlines() if "FATAL" in l or PKG in l]

PART = sys.argv[1]
import io, math, zipfile

def back(): sh("input keyevent 4"); time.sleep(1)
# Sistem membuang task lama sekitar 1 detik setelah pm clear dan ikut mematikan app yang baru dibuka.
def clear(): sh(f"pm clear {PKG}"); time.sleep(4)
def launch(): sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(2)
def restart(): sh(f"am force-stop {PKG}"); launch()
def grant(): sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")

def push(name, data):
    os.makedirs("berkas", exist_ok=True); open(f"berkas/{name}", "wb").write(data)
    adb("push", f"berkas/{name}", f"/sdcard/Download/{name}")
    sh(f"content call --uri content://media --method scan_file --arg /sdcard/Download/{name}")

def pick(name):
    time.sleep(2)
    if find(name, exact=False, tries=2) is None:
        tap("Show roots")
        for root in ("Downloads", "Android SDK built for x86_64", "sdk_phone64_x86_64"):
            if find(root, tries=1): tap(root); break
        time.sleep(1)
    shot("pemilih-" + name)
    # Di tampilan kotak, ikon pratinjau memuat nama file juga, jadi pilih berdasarkan teksnya
    hit = [n for n in nodes() if name in n.get("text", "")]
    if not hit: check(f"file {name} terlihat di pemilih", False); return
    x, y = center(hit[0]); sh(f"input tap {x} {y}"); time.sleep(3)

HEAD = "Activity ID,Activity Date,Activity Name,Activity Type,Activity Description,Elapsed Time,Distance,Max Heart Rate,Filename,Elapsed Time,Moving Time,Distance,Elevation Gain,Max Heart Rate,Average Heart Rate"
def strava():
    rows = [HEAD,
        '1,"Jan 3, 2026, 10:30:00 PM","Sentul, pagi",Ride,,14400,95.50,171,activities/1.gpx,14400.0,13000.0,95500.0,812.4,171.0,141.2',
        '2,"Jan 5, 2026, 10:41:00 PM",Pulang kerja,Ride,,7200,60.25,,activities/2.gpx,7200.0,7000.0,60250.0,,,',
        '3,"Jan 6, 2026, 10:00:00 PM",Lari,Run,,1800,5.00,,activities/3.gpx,1800.0,1700.0,5000.0,,,',
        '4,"Jan 7, 2026, 10:15:00 PM",Gravel tipis,Gravel Ride,,9000,74.25,160,activities/4.gpx,9000.0,8800.0,74250.0,120.0,160.0,139.0']
    b = io.BytesIO()
    with zipfile.ZipFile(b, "w") as z:
        z.writestr("activities/1.gpx", "x"); z.writestr("activities.csv", "\n".join(rows) + "\n")
    return b.getvalue()

def gpx():
    pts = []
    for i in range(3000):
        t = i / 2999 * 2 * math.pi; rad = 0.055 + 0.018 * math.sin(3 * t) + 0.006 * math.sin(11 * t)
        pts.append(f'<trkpt lat="{-6.55 + rad * math.sin(t):.6f}" lon="{106.85 + 1.4 * rad * math.cos(t):.6f}"><ele>{180 + 160 * math.sin(t) + 25 * math.sin(6 * t):.1f}</ele></trkpt>')
    return ('<?xml version="1.0" encoding="UTF-8"?><gpx version="1.1" creator="uji" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>Sentul KM 0 lewat Bojong Koneng</name><trkseg>' + "".join(pts) + "</trkseg></trk></gpx>").encode()

def coach_csv():
    head = "mulai,selesai,durasi_menit,jarak_km,hr_rata,hr_maks,elevasi_m,makan,minum,makan_diabaikan,minum_diabaikan,putusan,sumber,catatan"
    rows = [("2026-01-07", "09:30", 240, 80, 152, 2, 5), ("2025-12-31", "08:00", 150, 50, 149, 2, 3), ("2025-12-24", "07:54", 144, 48, 138, 0, 0), ("2025-12-17", "08:00", 150, 50, "", 0, 0)]
    return "\n".join([head] + [f"{d}T05:30:00+07:00,{d}T{e}:00+07:00,{m},{km},{hr},,,{eat},0,{ign},0,,APP," for d, e, m, km, hr, eat, ign in rows]).encode()

def import_coach():
    push("latihan.csv", coach_csv()); tap("Riwayat"); tap("Ekspor/impor"); tap("Pilih file", scroll=True); pick("latihan.csv"); see("Impor 4 ride?"); tap("Impor"); time.sleep(1); back(); tap("Hari Ini"); time.sleep(1)

def top(): 
    for _ in range(6): sh(f"input swipe {W//2} {H*35//100} {W//2} {H*80//100} 200")
    time.sleep(1)

def last_button(text):
    n = [n for n in nodes() if n.get("text") == text]
    x, y = center(n[-1]); sh(f"input tap {x} {y}"); time.sleep(2)

def import_strava():
    push("arsip-strava.zip", strava()); tap("Riwayat"); tap("Ekspor/impor"); tap("Pilih file", scroll=True); pick("arsip-strava.zip")
def pasang_widget():
    grant(); restart(); sh("input keyevent 3"); time.sleep(2); shot("60-home")
    sh(f"input swipe {W//2} {H*45//100} {W//2} {H*45//100} 1500"); time.sleep(2); shot("61-menu"); tap("Widgets"); time.sleep(3); shot("62-daftar-widget")
    tap("Gowes Companion", scroll=True); time.sleep(2); shot("63-pilih-widget")
    sh(f"input swipe {W//2} {H*75//100} {W//2} {H*40//100} 600"); time.sleep(2); shot("63b-pilih-widget")
    n = find("Boleh gowes?", tries=3); x, y = center(n); print("widget di", n.get("bounds"))
    sh(f"input draganddrop {x} {y} {W//2} {H*42//100} 3000"); time.sleep(3); shot("64-widget")
    back()

def json_get(url):
    import json
    return json.loads(subprocess.run(["curl", "-4sf", "--retry", "6", "--retry-all-errors", "--connect-timeout", "8", "-m", "15", url], capture_output=True, text=True, check=True).stdout)

def expected(lat, lon):
    """Hitungan terpisah dari app: kondisi terburuk dari jam start 05.30 (atau sekarang) selama 3 jam."""
    now = int(sh("date +%s")); day = (now + 25200) // 86400 * 86400 - 25200; a = max(now, day + 19800); b = a + 10800
    q = f"latitude={lat}&longitude={lon}&forecast_days=3&timeformat=unixtime&timezone=GMT"
    air = json_get(f"https://air-quality-api.open-meteo.com/v1/air-quality?{q}&hourly=us_aqi")["hourly"]
    w = json_get(f"https://api.open-meteo.com/v1/forecast?{q}&hourly=weather_code,precipitation_probability")["hourly"]
    inside = lambda t: t < b and t + 3600 > a
    aqi = max(v for t, v in zip(air["time"], air["us_aqi"]) if inside(t) and v is not None)
    codes = [c for t, c in zip(w["time"], w["weather_code"]) if inside(t)]
    level = max(3 if c >= 95 else 2 if c in (63, 65, 66, 67, 81, 82) else 1 if c in (51, 53, 55, 56, 57, 61, 80) else 0 for c in codes)
    rain = ["kering", "gerimis", "hujan deras", "petir"][level]
    print("acuan:", aqi, rain, codes, "peluang", max(c for t, c in zip(w["time"], w["precipitation_probability"]) if inside(t)))
    return f"AQI sekitar {aqi}, {rain}"
adb("root"); time.sleep(3); adb("wait-for-device")
sh("settings put global hide_error_dialogs 1"); sh("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
for _ in range(40):
    if float(sh("cat /proc/loadavg").split()[0]) < 4: break
    time.sleep(3)
print("beban:", sh("cat /proc/loadavg").strip())
sh("settings put global auto_time 0"); sh("settings put global auto_time_zone 0"); time.sleep(2)
ONLINE = PART in ("otomatis", "widget2", "tampilan3", "mulai2")
print(sh("cmd alarm set-timezone Asia/Jakarta"))
if not ONLINE: internet(False); set_clock(1767911400)
time.sleep(3); print("jam:", sh("date"))
print(adb("install", "lama/app-debug.apk" if PART in ("migrasi", "pembaruan") else "apk/app-debug.apk"))
adb("logcat", "-c")
sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(3)
if PART == "rencana":
    shot("01-hari-ini-kosong"); see("Boleh gowes hari ini?")

    see("AQI dan cuaca belum bisa diambil", "tanpa internet: pesannya jelas"); tap("Boleh gowes hari ini?"); see("Belum bisa mengambil data. Cek internet"); shot("02-aqi"); isi("88", "142"); see("Easy spin saja", "AQI 88 dan 142 menjadi easy spin")
    see("AQI 142", "memakai AQI tertinggi")
    tap("Easy spin saja"); isi(hujan="Petir"); see("TUNDA dulu", "petir menunda")
    tap("TUNDA dulu"); isi(wc="60", hujan="Kering"); see("GAS", "AQI 88 menjadi GAS", exact=True)

    see("Aman. Dzuhur 12.03, finis paling lambat 11.18", "jam sholat otomatis tanpa internet", scroll=True); tap("COT sholat"); shot("03-jadwal"); see("Dzuhur, batas ride ini"); see("Finis paling lambat 11.18")
    save_prayer(); see("Aman", "COT aman", exact=True); see("Finis paling lambat 11.15"); shot("04-cot"); sh("input keyevent 4"); time.sleep(1)
    shot("05-hari-ini")

    tap("Bekal"); see("120-180 g karbo"); shot("06-bekal"); tap("Tambah Pisang", scroll=True); shot("07-belanja"); tap("Masukkan ke checklist", scroll=True); see("Sudah masuk ke checklist")
    tap("Checklist"); shot("08-checklist"); see("Kurang 21 item wajib", "14 item bawaan + 6 item bekal wajib"); tap("Sarapan ringan"); see("Kurang", "header checklist berubah"); print([n.get("text") for n in nodes() if "Kurang" in n.get("text", "")])
    see("Pisang, 3 buah", "item bekal masuk checklist", scroll=True); shot("09-checklist-bekal")
    sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(2); tap("Checklist"); 
    c = [n for n in nodes() if n.get("checked") == "true"]; check("centang tersimpan setelah app ditutup", len(c) >= 1)
    tap("Hari Ini")
elif PART == "ride":
    tap("Mulai Ride"); shot("10-peringatan"); tap("Tetap mulai"); shot("11-alasan-izin"); tap("Lanjut"); time.sleep(1); shot("12-izin"); tap("Allow"); time.sleep(3)
    shot("13-ride"); see("Makan berikutnya"); see("Arah pulang jam 10.48", "batas COT ikut di sesi")
    print("notif:", notifs()); check("notifikasi sesi muncul", wait_notif("sesi", "Ride berjalan, makan berikutnya dalam", 4)); time.sleep(3); check("notifikasi sesi tidak tertimpa", wait_notif("sesi", "makan berikutnya dalam", 1))
    print(sh("dumpsys alarm | grep -A3 gowescompanion | head -20"))

    sh("input keyevent 3"); time.sleep(1); sh("input keyevent 26"); time.sleep(1)
    forward(15); check("menit 15, layar mati: pengingat minum", wait_notif("minum", "Minum 3-4 teguk")); print(notifs())
    pid = sh(f"pidof {PKG}").strip(); sh(f"kill -9 {pid}"); time.sleep(1); print("proses dimatikan paksa:", pid)
    forward(15); check("menit 30 setelah proses dimatikan: pengingat makan", wait_notif("makan", "Makan sekarang: roti/pisang")); time.sleep(2); check("notifikasi sesi tetap berisi hitungan setelah alarm", wait_notif("sesi", "makan berikutnya dalam", 1)); print(notifs())
    forward(1); check("minum dipisah 1 menit dari makan", wait_notif("minum", "isotonik")); 
    check("service hidup lagi", "RideService" in sh(f"dumpsys activity services {PKG}"))
    sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(1); sh("cmd statusbar expand-notifications"); time.sleep(2); shot("14-notifikasi")
    check("notifikasi berdiri sendiri-sendiri", not any(t == "?" for _, t in notifs()))
    if not find("Sudah makan", tries=2):
        eat = find("Makan sekarang", exact=False, tries=2); ys = center(eat)[1] if eat is not None else 0
        ex = sorted((n for n in nodes() if "Expand" in n.get("content-desc", "")), key=lambda n: abs(center(n)[1] - ys))
        if ex: x, y = center(ex[0]); sh(f"input tap {x} {y}"); time.sleep(1); shot("14b-notifikasi-dibuka")
    tap("Sudah makan"); time.sleep(2); check("notifikasi makan hilang setelah Sudah makan", not any(c == "makan" for c, _ in notifs())); sh("cmd statusbar collapse")
    sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(3); see("Makan 1 kali", "makan dari notifikasi tercatat"); shot("15-ride-jalan")
    forward(30); time.sleep(2); see("kurma/coklat bar", "isi pengingat bergiliran di layar ride"); shot("16-waktunya-makan")
    tap("Sudah makan"); see("Makan 2 kali")
    sh("settings put system font_scale 1.5"); time.sleep(3); shot("17-ride-huruf-besar"); sh("settings put system font_scale 1.0"); time.sleep(2)
    forward(258); check("peringatan COT 30 menit sebelum batas", wait_notif("cot", "Mendekati COT sholat")); print(sh("date"), notifs())
    sh(f"am start -n {PKG}/.MainActivity"); time.sleep(2)
    tap("Selesai ride", scroll=True); shot("18-konfirmasi"); 
    n = [n for n in nodes() if n.get("text") == "Selesai ride"]
    x, y = center(n[-1]); sh(f"input tap {x} {y}"); time.sleep(3)
    shot("19-ringkasan"); see("Makan 2 kali, minum 0 kali"); see("Pengingat diabaikan")
    check("notifikasi pengingat dibersihkan", not any(c in ("makan", "minum", "cot", "sesi") for c, _ in notifs())); print(notifs())
    tap("Belum selesai, lanjutkan ride"); time.sleep(2); see("Makan berikutnya", "lanjutkan ride kembali ke layar ride"); check("sesi hidup lagi", wait_notif("sesi", "Ride berjalan"))
    tap("Selesai ride", scroll=True); n = [n for n in nodes() if n.get("text") == "Selesai ride"]; x, y = center(n[-1]); sh(f"input tap {x} {y}"); time.sleep(3)
    tap("Jarak"); sh("input text '58,29'"); hide_keyboard(); time.sleep(1); shot("20-isi-log"); tap("Simpan log", scroll=True); tap("Riwayat"); see("58,29 km"); shot("21-riwayat")
elif PART == "pengaturan":
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS"); sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(2)
    tap("Hari Ini"); tap("Pengaturan"); shot("22-pengaturan"); tap("Zona HR", scroll=True); see("136-147 bpm"); shot("23-zona"); sh("input keyevent 4"); time.sleep(1)
    tap("Notifikasi ke Huawei Band", scroll=True); shot("24-band"); tap("Tes notifikasi ke band"); sh("input keyevent 26"); time.sleep(12)
    got = notifs(); print(got); check("tes band: makan dan minum terkirim saat HP dikunci", any("Tes makan" in t for _, t in got) and any("Tes minum" in t for _, t in got))
    sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(1); sh("input keyevent 4"); time.sleep(1); sh("input swipe 540 1700 540 500 250"); time.sleep(1); shot("25-izin")
    sh("input swipe 540 700 540 1900 200"); sh("input swipe 540 700 540 1900 200"); time.sleep(1); tap("Bunyi"); time.sleep(1)
    ch = sh(f"cmd notification list_channels {PKG} 0 2>/dev/null; dumpsys notification | grep -A40 'AppSettings: {PKG}' | grep -oE \"mId='[a-z_]+'.*mDeleted=[a-z]+\" | head"); print(ch[:1500])
elif PART == "data":
    grant(); restart(); see("Lumasi rantai 200 km lagi", "ringkasan perawatan di Hari Ini", scroll=True)
    tap("Riwayat"); see("Belum ada ride"); shot("30-riwayat-kosong"); tap("Ekspor/impor"); see("Belum ada ride untuk diekspor"); shot("31-data-kosong"); back()
    import_strava(); shot("32-ringkasan-impor"); see("Impor 3 ride?"); see("total 230 km", "total km impor benar"); see("1 aktivitas selain gowes"); see("Kam, 8 Jan 2026 mulai 05.15", "jam Strava diubah ke WIB")
    tap("Impor"); time.sleep(1); see("3 ride ditambahkan"); shot("33-selesai-impor")
    tap("Pilih file", scroll=True); pick("arsip-strava.zip"); see("Tidak ada yang baru", "impor kedua tidak dobel")
    push("bukan-ride.csv", b"nama,alamat\na,b\n"); tap("Pilih file", scroll=True); pick("bukan-ride.csv"); see("tidak dikenali", "file asing ditolak"); shot("34-file-asing")
    tap("Ekspor 3 ride"); time.sleep(3); shot("35-simpan-csv"); tap("Save"); time.sleep(3); see("3 ride tersimpan ke file CSV"); shot("36-selesai-ekspor")
    csv = sh("cat /sdcard/Download/gowes-companion-2026-01-09.csv"); print(csv)
    check("isi CSV benar", "2026-01-04T05:30:00+07:00" in csv and "95.5" in csv and '"Sentul, pagi"' in csv and len(csv.strip().splitlines()) == 4)
    back(); see("dari Strava"); shot("37-riwayat-strava"); last_button("95,5 km"); see("Diimpor dari Strava"); see("812", "tanjakan Strava masuk ke kolom log"); shot("38-detail-strava"); back()

    tap("Hari Ini"); see("Lumasi rantai: sudah waktunya", "perawatan yang lewat muncul di Hari Ini", scroll=True); shot("40-hari-ini-perawatan")
    tap("Perawatan sepeda", scroll=True); see("230 km"); see("Lewat 30 km"); shot("41-perawatan"); tap("Sudah dikerjakan"); shot("42-tanya-kerjakan"); tap("Catat hari ini"); time.sleep(1); see("Sisa 200 km", "hitungan mulai lagi dari nol"); see("Terakhir Jum, 9 Jan 2026")
    tap("Isi odometer sepeda"); fill(0, "1250"); shot("43-odometer"); tap("Simpan"); see("1250 km", "odometer tersimpan")
    tap("Atur Lumasi rantai", scroll=True); tap("Ubah"); shot("44-ubah"); tap("Pilih tanggal"); time.sleep(1); shot("45-tanggal"); see("Januari 2026", "pemilih tanggal berbahasa Indonesia")
    d = [n for n in nodes() if re.search(r"\b5 Januari 2026", n.get("content-desc", "") + n.get("text", ""))]; print("tanggal 5:", [(n.get("text"), n.get("content-desc")) for n in d])
    if d: x, y = center(d[0]); sh(f"input tap {x} {y}"); time.sleep(1)
    tap("Pakai tanggal ini"); see("Sen, 5 Jan 2026", "tanggal pilihan tidak bergeser"); tap("Simpan"); time.sleep(1); see("135 dari 200 km", "km dihitung dari tanggal pilihan"); see("Sisa 65 km", "terpakai dan sisa pas 200"); shot("46-setelah-ubah")
    tap("Tambah perawatan", scroll=True); fill(0, "Bearing"); fill(1, "1500"); hide_keyboard(); tap("Simpan"); see("Bearing", scroll=True); shot("47-tambah")
    tap("Atur Bearing", scroll=True); tap("Hapus"); see("Hapus Bearing?"); tap("Hapus"); time.sleep(1); check("perawatan terhapus", find("Bearing", tries=1) is None)

    clear(); grant(); launch(); tap("Riwayat"); tap("Ekspor/impor"); tap("Pilih file", scroll=True); pick("gowes-companion-2026-01-09.csv"); see("Impor 3 ride?", "CSV sendiri bisa diimpor setelah pasang ulang"); tap("Impor"); see("3 ride ditambahkan"); back(); see("95,5 km"); see("dari Strava", "asal ride ikut kembali")
elif PART.startswith("mulai"):
    slow = []
    for i in range(25):
        t = time.time(); clear(); grant()
        try: out = subprocess.run(["adb", "shell", f"am start -W -n {PKG}/.MainActivity"], capture_output=True, text=True, timeout=40).stdout
        except subprocess.TimeoutExpired: out = "MACET"
        total = re.search(r"TotalTime: (\d+)", out); print("buka", i, total.group(1) if total else out.strip()[-200:], "ms, beban", sh("cat /proc/loadavg").split()[0], flush=True)
        if not total:
            slow.append(i); open(f"hasil/macet-{i}.txt", "w").write(sh(f"dumpsys activity processes {PKG}") + sh(f"kill -3 $(pidof {PKG}); sleep 2; ls /data/anr") + adb("logcat", "-d"))
    check("25 kali buka pertama tanpa macet", not slow, str(slow)); time.sleep(3); see("AQI sekitar" if ONLINE else "Boleh gowes hari ini?")
elif PART == "rute":
    grant(); restart(); tap("Rute", scroll=True); see("Belum ada rute tersimpan"); shot("50-rute-kosong")
    push("rusak.gpx", b"<gpx><trk>"); push("sentul.gpx", gpx()); tap("Impor file GPX"); pick("rusak.gpx"); see("bukan GPX", "GPX rusak ditolak"); shot("51-rusak")
    tap("Impor file GPX"); pick("sentul.gpx"); see("Sentul KM 0 lewat Bojong Koneng"); see("Total tanjakan"); see("Titik bulat: start", scroll=True); shot("52-detail-rute")
    km = next((n.get("text") for n in nodes() if re.fullmatch(r"[\d,]+ km", n.get("text", ""))), "?"); print("jarak", km)
    tap("Pakai jarak ini untuk bekal", scroll=True); time.sleep(1); see("40-60 g per jam"); see(km.split(" ")[0], "jarak rute masuk ke rencana bekal"); shot("53-bekal-dari-rute")
    tap("Hari Ini"); time.sleep(1); see("Perawatan sepeda", "tab Hari Ini kembali ke Hari Ini", scroll=True); tap("Rute", scroll=True); see("tanjakan"); shot("54-daftar-rute"); tap("Sentul KM 0", exact=False); tap("Hapus rute"); shot("55-hapus"); last_button("Hapus rute"); see("Belum ada rute tersimpan", "rute terhapus")
elif PART == "pelatih":
    grant(); restart(); tap("Pelatih", scroll=True); shot("a0-kosong"); see("Isi jarak untuk melihat COT"); see("Datanya belum cukup", scroll=True); see("COT untuk jarak lain", scroll=True); top()
    fill(0, "57"); hide_keyboard(); see("3 jam 45 menit", "tanpa data: 57 km di 19 km/jam plus 20 persen", exact=True); see("Belum dari datamu", scroll=True); shot("a1-tanpa-data"); back()
    import_coach(); tap("Pelatih", scroll=True); time.sleep(1); fill(0, "100"); hide_keyboard(); shot("a2-hasil")
    see("6 jam 30 menit", "COT 100 km sesuai hitungan tangan", exact=True, scroll=True); see("Perkiraan finis dalam 5 jam 13 menit"); see("Start 05.30, sampai sekitar 10.43, paling lambat 12.00"); see("Dari 4 ride 90 hari terakhir"); see("belum pernah sejauh ini")
    see("Batas audax 100 km: 7 jam 30 menit. Butuh rata-rata 13,3 km/jam", scroll=True); shot("a3-audax")
    see("Kasih waktu pulih", scroll=True); see("80 km, padahal 30 hari sebelumnya paling jauh 50 km"); see("0,6 item per jam, sekitar 17 g", scroll=True); see("2 dari 3 ride", scroll=True); shot("a4-saran"); check("batas jarak tidak bertabrakan dengan saran pulih", find("Ride berikutnya paling jauh", exact=False, tries=1) is None)
    tap("Tanggal event", scroll=True); time.sleep(1); shot("a5-tanggal")
    d = [n for n in nodes() if re.search(r"31 Januari 2026", n.get("content-desc", "") + n.get("text", ""))]; check("tanggal 31 Januari ada di pemilih", bool(d))
    if d: x, y = center(d[0]); sh(f"input tap {x} {y}"); time.sleep(1)
    tap("Simpan tanggal"); see("Sab, 31 Jan 2026"); see("bisa sampai ride 80 km, sekitar 80 persen", scroll=True); see("Ride terpanjang 80 km", scroll=True); see("Seminggu sebelum event, paling jauh 40 km", scroll=True); see("Mulai Sen, 19 Jan 2026", scroll=True); shot("a6-rencana")
    see("Cara hitungnya", scroll=True); see("bukan saran medis", scroll=True); shot("a7-bawah"); top()
    fill(1, "1000"); hide_keyboard(); see("6 jam 53 menit", "tanjakan 1000 m menambah waktu", scroll=True); top(); fill(1, ""); hide_keyboard(); fill(2, "5"); hide_keyboard()
    see("COT panitia 5 jam. Butuh rata-rata 20 km/jam", scroll=True); see("Tidak muat", exact=True); see("lewat 13 menit dari batas"); shot("a8-panitia")
    restart(); tap("Pelatih", scroll=True); time.sleep(1); e = [n.get("text") for n in nodes() if n.get("class") == "android.widget.EditText"]; print(e); check("target tersimpan setelah app ditutup", e[:1] == ["100"] and "5" in e)
    tap("Pakai untuk rencana ride", scroll=True); time.sleep(1); see("Dzuhur, batas ride ini"); see("Tidak muat", "COT dari pelatih dicek ke jam sholat", exact=True, scroll=True); see("Perkiraan finis 12.00"); see("Yang muat: 5 jam 45 menit, sekitar 88 km", "jarak yang muat memakai kecepatan pelatih", scroll=True); shot("a9-cot-sholat"); back(); back()
    push("sentul.gpx", gpx()); tap("Rute", scroll=True); tap("Impor file GPX"); pick("sentul.gpx"); km = next((n.get("text") for n in nodes() if re.fullmatch(r"[\d,]+ km", n.get("text", ""))), "?"); tap("Hitung COT rute ini", scroll=True); time.sleep(1); shot("a10-dari-rute")
    e = [n.get("text") for n in nodes() if n.get("class") == "android.widget.EditText"]; print(km, e); check("jarak dan tanjakan rute terisi", e[:1] == [km.split(" ")[0]] and len(e) > 1 and e[1].isdigit())
    back(); back(); back(); tap("Riwayat"); last_button("80 km"); tap("Total tanjakan", scroll=True); sh("input text 650"); hide_keyboard(); shot("a11-log"); tap("Simpan log", scroll=True); time.sleep(1); last_button("80 km"); time.sleep(1); see("650", "tanjakan tersimpan di log", scroll=True); back()
elif PART == "tampilan4":
    grant(); restart(); import_coach(); sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4)
    def down(): sh("input swipe 360 1050 360 400 300"); time.sleep(1)
    for tag, scale in (("a", "1.0"), ("b", "2.0")):
        sh(f"settings put system font_scale {scale}"); time.sleep(4); tap("Hari Ini"); tap("Pelatih", scroll=True); time.sleep(1)
        if tag == "a": fill(0, "100"); hide_keyboard(); top()
        for i in range(7 if tag == "a" else 12): shot(f"{tag}-{i:02d}"); down()
        top(); n = find("Tanggal event", tries=16, scroll=True); check(f"{tag} tanggal event terjangkau", n is not None)
        if n is None: restart(); continue
        x, y = center(n); sh(f"input tap {x} {y}"); time.sleep(1); shot(f"{tag}-tanggal"); sh("input swipe 360 900 360 500 300"); time.sleep(1); shot(f"{tag}-tanggal-bawah"); back(); back(); top()
elif PART == "widget":
    pasang_widget()
    print(sh("dumpsys appwidget | grep -A4 'Widgets:' | head; dumpsys appwidget | grep -c RideWidget"))
    see("Boleh gowes?", "widget terpasang"); see("AQI belum ada. Jum, 9 Jan 2026", "widget menampilkan tanggal")
    launch(); tap("Boleh gowes hari ini?"); isi("88", hujan="Kering"); sh("input keyevent 3"); time.sleep(2); see("AQI 88, kering", "widget ikut berubah setelah AQI diisi"); shot("65-widget-gas")
    tap("Mulai Ride"); time.sleep(3); see("Cek dulu sebelum jalan", "tombol widget lewat pengecekan yang sama"); shot("66-dari-widget"); tap("Tetap mulai"); time.sleep(3); see("Makan berikutnya", "ride mulai dari widget")
    sh("input keyevent 3"); time.sleep(2); shot("67-widget-ride"); tap("Buka ride"); time.sleep(2); see("Makan berikutnya", "tombol widget membuka ride yang berjalan")
    tap("Selesai ride", scroll=True); last_button("Selesai ride"); time.sleep(2); see("Ringkasan ride"); back(); time.sleep(2); check("ride baru tidak mulai sendiri", find("Cek dulu sebelum jalan", tries=2) is None and find("Makan berikutnya", exact=False, tries=1) is None); shot("68-setelah-ride")
    sh("input keyevent 3"); time.sleep(1); set_clock(1767911400 + 18 * 3600 + 29 * 60 + 25); time.sleep(3); see("AQI 88, kering. Jum, 9 Jan 2026", "sebelum tengah malam putusan masih tampil")
    print(sh(f"dumpsys alarm | grep -B1 -A6 'RTC.*{PKG}' | head -24")); time.sleep(75); print("jam:", sh("date")); shot("69-besok"); see("AQI belum ada. Sab, 10 Jan 2026", "putusan kemarin hilang setelah tengah malam")
    set_clock(1767911400 + 2 * 86400); time.sleep(6); see("AQI belum ada. Min, 11 Jan 2026", "widget ikut saat jam HP diubah")
    sh(f"am force-stop {PKG}")
elif PART == "otomatis":
    grant(); restart(); time.sleep(4); print("jam:", sh("date")); shot("80-hari-ini"); see(expected(-6.21462, 106.84513), "AQI dan hujan sama dengan acuan Jakarta"); see("Prakiraan jam")
    tap("AQI sekitar", exact=False); time.sleep(1); shot("81-prakiraan"); see("Terasa sampai"); see("Data jam"); see("petak sekitar 45 km", scroll=True); shot("82-prakiraan-bawah"); see("CC BY 4.0", scroll=True)
    back(); internet(False); tap("AQI sekitar", exact=False); tap("Ambil ulang", scroll=True); time.sleep(3); see("Belum bisa mengambil data baru", "gagal ambil ulang: data lama tetap dipakai"); shot("83-offline"); back(); see("AQI sekitar", "putusan tetap ada saat offline")
    tap("Pengaturan"); tap("Lokasi", scroll=True); fill(0, "Sentul"); hide_keyboard(); tap("Cari lokasi"); time.sleep(3); see("Tidak bisa mencari"); shot("84-cari-offline"); internet(True)
    tap("Cari lokasi"); time.sleep(4); see("Kabupaten Bogor, Jawa Barat", scroll=True); shot("85-hasil-cari"); tap("Kabupaten Bogor, Jawa Barat", scroll=True); time.sleep(4); see("Sentul. Untuk AQI", "lokasi tersimpan"); shot("86-pengaturan"); back()
    see(expected(-6.51889, 106.84833), "AQI ikut lokasi baru"); tap("COT sholat"); see("Sentul", exact=True, scroll=True); shot("87-cot"); back()
    tap("Pengaturan"); tap("Lokasi", scroll=True); fill(0, "zzqqx"); hide_keyboard(); tap("Cari lokasi"); time.sleep(4); see("tidak ketemu"); shot("88-tidak-ketemu"); back(); back()
    tap("AQI sekitar", exact=False); isi("142", hujan="Kering"); see("Easy spin saja", "angka manual menang"); see("AQI 142, kering"); restart(); time.sleep(3); see("AQI 142, kering", "angka manual tidak ditimpa prakiraan")
    tap("AQI 142", exact=False); see("memakai angka yang kamu isi"); shot("89-manual"); tap("Pakai prakiraan otomatis", scroll=True); time.sleep(4); back(); see("AQI sekitar", "kembali ke otomatis")
    jobs = lambda: "ForecastJob" in sh(f"cmd jobscheduler get-job-state {PKG} 1; dumpsys jobscheduler | grep 'JOB .*{PKG}'")
    check("pengambilan berkala terjadwal", jobs())
    tap("Pengaturan"); tap("AQI dan cuaca otomatis", scroll=True); time.sleep(2); check("jadwal berkala berhenti saat dimatikan", not jobs()); back(); see("Ketuk untuk isi AQI dan hujan", "dimatikan: kembali manual"); tap("Boleh gowes hari ini?"); time.sleep(1); check("bagian otomatis hilang", find("Prakiraan otomatis", tries=1) is None); shot("90-manual-saja"); back()
    tap("Pengaturan"); tap("AQI dan cuaca otomatis", scroll=True); time.sleep(5); back(); see("AQI sekitar", "dinyalakan lagi: data langsung ada")
    clear(); internet(False); grant(); launch(); time.sleep(2); see("belum bisa diambil", "buka pertama tanpa internet"); shot("91-pertama-offline"); sh("input keyevent 3"); internet(True); launch(); time.sleep(4); see("AQI sekitar", "terisi sendiri begitu internet ada")
elif PART == "widget2":
    pasang_widget(); time.sleep(2); want = expected(-6.21462, 106.84513); see(want + ".", "widget memakai prakiraan"); shot("92-widget-otomatis")
    F = f"/data/data/{PKG}/files/datastore/forecast.preferences_pb"; print(sh(f"ls -l {F}")); sh(f"am kill {PKG}"); time.sleep(2)
    if sh(f"pidof {PKG}").strip(): sh(f"kill -9 $(pidof {PKG})"); time.sleep(2)
    sh(f"rm {F}"); check("app mati dan prakiraan dihapus", not sh(f"pidof {PKG}").strip() and "No such file" in sh(f"ls {F}"))
    print(sh(f"cmd jobscheduler run -f {PKG} 1")); time.sleep(12); print(sh(f"ls -l {F}")); check("tugas berkala mengambil data tanpa app dibuka", "No such file" not in sh(f"ls {F}")); see(want + ".", "widget tetap benar setelahnya")
elif PART == "tampilan3":
    grant(); restart(); time.sleep(3); sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4)
    def down(): sh("input swipe 360 1050 360 400 300"); time.sleep(1)
    for tag, scale in (("a", "1.0"), ("b", "2.0")):
        sh(f"settings put system font_scale {scale}"); time.sleep(4); shot(f"{tag}-0-hari-ini"); tap("AQI sekitar", exact=False, scroll=True)
        for i in range(4 if tag == "a" else 7): shot(f"{tag}-1-aqi-{i}"); down()
        back(); tap("COT sholat", scroll=True); shot(f"{tag}-2-cot-0"); down(); shot(f"{tag}-2-cot-1"); back()
        tap("Pengaturan"); tap("Lokasi", scroll=True) if find("Lokasi", scroll=True) is not None else None; shot(f"{tag}-3-lokasi"); fill(0, "Bogor"); hide_keyboard(); tap("Cari lokasi", scroll=True); time.sleep(4); shot(f"{tag}-4-hasil"); down(); shot(f"{tag}-5-hasil-bawah"); back(); shot(f"{tag}-6-pengaturan"); back(); sh("input swipe 360 400 360 1200 300"); time.sleep(1)
elif PART == "pembaruan":
    versi = lambda: sh(f"dumpsys package {PKG} | grep versionName").strip()
    grant(); restart(); check("mulai dari 0.4.0", "0.4.0" in versi(), versi())
    import_coach(); tap("Checklist"); tap("Sarapan ringan"); time.sleep(1); shot("80-sebelum")
    out = adb("install", "-r", "resmi/app-debug.apk"); check("APK resmi terpasang di atas 0.4.0 tanpa hapus app", "Success" in out, out.strip()[-160:])
    check("versi sekarang 0.4.1", "0.4.1" in versi(), versi()); launch(); shot("81-sesudah")
    tap("Riwayat"); see("80 km", "ride lama masih ada"); see("48 km", "semua ride lama masih ada", scroll=True)
    tap("Checklist"); check("centang checklist masih ada", len([n for n in nodes() if n.get("checked") == "true"]) >= 1); shot("82-checklist")
    adb("uninstall", PKG); print(adb("install", "acak/app-debug.apk")); out = adb("install", "-r", "resmi/app-debug.apk")
    check("0.4.0 berkunci acak memang harus dihapus dulu", "UPDATE_INCOMPATIBLE" in out, out.strip()[-160:])
elif PART == "migrasi":
    grant(); restart(); print(sh(f"dumpsys package {PKG} | grep versionName"))
    tap("Ketuk untuk isi AQI", exact=False); fill(0, "88"); hide_keyboard(); tap("Simpan untuk hari ini", scroll=True)
    tap("Checklist"); tap("Sarapan ringan"); tap("Hari Ini"); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(3); tap("Sudah makan", scroll=True)
    forward(20); tap("Selesai ride", scroll=True); last_button("Selesai ride"); time.sleep(2); tap("Jarak"); sh("input text '58,29'"); hide_keyboard(); tap("Simpan log", scroll=True); tap("Riwayat"); see("58,29 km"); time.sleep(1)
    out = adb("install", "-r", "apk/app-debug.apk"); check("APK baru terpasang di atas yang lama", "Success" in out, out.strip()[-120:]); print(sh(f"dumpsys package {PKG} | grep versionName")); launch()
    see("GAS", "putusan lama masih ada", exact=True); see("Lumasi rantai 142 km lagi", "ride lama ikut dihitung", scroll=True); shot("70-setelah-pembaruan")
    tap("Riwayat"); see("58,29 km", "ride lama masih ada"); see("makan 1 kali"); last_button("58,29 km"); see("Ringkasan ride"); see("Makan 1 kali, minum"); shot("71-detail-lama"); back()
    tap("Checklist"); check("centang lama masih ada", len([n for n in nodes() if n.get("checked") == "true"]) >= 1)
    tap("Hari Ini"); tap("Perawatan sepeda", scroll=True); see("Ganti ban", scroll=True)
elif PART == "tampilan2":
    grant(); restart(); sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(3)
    import_strava(); see("Impor 3 ride?"); tap("Impor"); time.sleep(1); back()
    push("sentul.gpx", gpx()); tap("Hari Ini"); tap("Rute", scroll=True); tap("Impor file GPX"); pick("sentul.gpx"); back(); back()
    def down(): sh("input swipe 360 1050 360 350 300"); time.sleep(1)
    for tag, scale in (("a", "1.0"), ("b", "2.0")):
        sh(f"settings put system font_scale {scale}"); time.sleep(3); tap("Hari Ini"); shot(f"{tag}-0-hari-ini"); down(); down(); shot(f"{tag}-1-hari-ini-bawah")
        tap("Perawatan sepeda", scroll=True); shot(f"{tag}-2-perawatan"); down(); shot(f"{tag}-3-perawatan-bawah"); tap("Atur Lumasi rantai", scroll=True) if find("Atur Lumasi rantai", tries=1) else (sh("input swipe 360 400 360 1000 300"), tap("Atur Lumasi rantai")); tap("Ubah"); shot(f"{tag}-4-ubah"); tap("Pilih tanggal", scroll=True); shot(f"{tag}-5-tanggal"); back(); back(); back()
        tap("Rute", scroll=True); shot(f"{tag}-6-rute"); tap("Sentul KM 0", exact=False, scroll=True); shot(f"{tag}-7-detail"); down(); shot(f"{tag}-8-detail-bawah"); back(); back()
        tap("Riwayat"); shot(f"{tag}-9-riwayat"); tap("Ekspor/impor"); shot(f"{tag}-10-data"); down(); shot(f"{tag}-11-data-bawah"); back()
else:
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS"); sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(2)
    def bounds(n): return list(map(int, re.findall(r"\d+", n.get("bounds"))))
    def audit(label, w, density):
        small = []
        for n in nodes():
            if n.get("package") != PKG or n.get("clickable") != "true": continue
            a = bounds(n); bw, bh = (a[2]-a[0])*160/density, (a[3]-a[1])*160/density
            if 0 < bw and 0 < bh and (bw < 47 or bh < 47): small.append(f"{n.get('text') or n.get('content-desc') or n.get('class')} {bw:.0f}x{bh:.0f}")
        print("target kecil", label, small)
    def tour(tag, w, density):
        for i, (t, name) in enumerate([("Hari Ini", "hari-ini"), ("Checklist", "checklist"), ("Bekal", "bekal"), ("Riwayat", "riwayat")]):
            tap(t); shot(f"{tag}-{i}-{name}"); audit(f"{tag} {name}", w, density)
        tap("Hari Ini"); tap("AQI", exact=False); shot(f"{tag}-4-aqi"); audit(f"{tag} aqi", w, density)
        sh("input swipe 360 1000 360 300 250"); time.sleep(1); shot(f"{tag}-5-aqi-bawah"); sh("input keyevent 4"); time.sleep(1)
        tap("COT sholat", scroll=True); shot(f"{tag}-6-cot"); sh("input swipe 360 1000 360 200 250"); time.sleep(1)
        e = [n for n in nodes() if n.get("class") == "android.widget.EditText"]
        if e:
            x, y = center(e[-1]); sh(f"input tap {x} {y}"); time.sleep(2); shot(f"{tag}-7-keyboard")
            f = [n for n in nodes() if n.get("focused") == "true" and n.get("class") == "android.widget.EditText"]
            ime = re.search(r"mFrame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", sh("dumpsys window InputMethod"))
            print("ime", ime.groups() if ime else None, "kolom", f and f[0].get("bounds"))
            sh("input keyevent 4"); time.sleep(1)
        sh("input keyevent 4"); time.sleep(1)
    sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(3)
    tap("Boleh gowes hari ini?"); isi("88", hujan="Kering")
    tour("a-360dp", 720, 320)
    sh("settings put system font_scale 2.0"); time.sleep(3); tour("b-360dp-huruf2x", 720, 320)
    tap("Mulai Ride"); shot("c-0-dialog"); tap("Tetap mulai"); time.sleep(3); shot("c-1-ride-huruf2x"); audit("ride 2x", 720, 320)
    forward(31); shot("c-2-ride-waktunya-huruf2x"); sh("input swipe 360 1100 360 300 250"); time.sleep(1); shot("c-3-ride-bawah")
    sh("settings put system font_scale 1.0"); time.sleep(3); shot("c-4-ride-360dp")
crash = fatal(); check("tanpa crash", not crash, " ".join(crash)[:400])
anr = [l for l in adb("logcat", "-d").splitlines() if f"ANR in {PKG}" in l]; check("app tidak macet (ANR)", not anr, " ".join(anr)[:300])
open("hasil/logcat.txt", "w").write(adb("logcat", "-d"))
bad = [n for ok, n in results if not ok]
print(f"\n{len(results)-len(bad)} lulus, {len(bad)} gagal"); [print(" -", b) for b in bad]
sys.exit(1 if bad else 0)
