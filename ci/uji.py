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
        x = subprocess.run(["adb", "exec-out", "cat", "/sdcard/u.xml"], capture_output=True).stdout.decode("utf8", "replace").replace("\u00a0", " ").replace("&#160;", " ")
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

def ketuk_hasil(kata):
    """Hasil pencarian bisa sama persis dengan teks di kolom carinya, jadi kolomnya dilewati."""
    for n in nodes():
        if n.get("class") == "android.widget.TextView" and kata in n.get("text", ""):
            x, y = center(n); sh(f"input tap {x} {y}"); time.sleep(1); return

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

import atexit; atexit.register(lambda: open("hasil/logcat.txt", "w").write(adb("logcat", "-d")))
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
    for _ in range(4):
        if find(name, exact=False, tries=1) is not None: break
        sh(f"input swipe {W//2} {H*75//100} {W//2} {H*45//100} 300"); time.sleep(1)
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

def effort_csv():
    head = "mulai,selesai,durasi_menit,jarak_km,hr_rata,hr_maks,elevasi_m,makan,minum,makan_diabaikan,minum_diabaikan,putusan,sumber,catatan,capek,keluhan"
    rows = [("2026-01-08", "09:30", 240, 80, 2, 5, 8, "KRAM LEMAS"), ("2026-01-05", "08:00", 150, 78, 4, 0, 7, ""), ("2026-01-02", "09:30", 240, 79, 2, 5, 8, "KRAM LEMAS"), ("2025-12-20", "07:30", 120, 76, 3, 0, 3, "")]
    return "\n".join([head] + [f"{d}T05:30:00+07:00,{d}T{e}:00+07:00,{m},{km},,,,{eat},0,{ign},0,,APP,,{c},{k}" for d, e, m, km, eat, ign, c, k in rows]).encode()

def import_coach():
    push("latihan.csv", coach_csv()); ke("Riwayat"); tap("Ekspor/impor"); tap("Pilih file", scroll=True); pick("latihan.csv"); see("Impor 4 ride?"); tap("Impor"); time.sleep(1); back(); ke("Hari Ini"); time.sleep(1)

def top(): 
    for _ in range(6): sh(f"input swipe {W//2} {H*35//100} {W//2} {H*80//100} 200")
    time.sleep(1)

LAMA = PART in ("migrasi", "pembaruan")
def ke(tab):
    """Kembali sampai navigasi bawah terlihat, lalu pilih tab. Judul layar bisa sama dengan nama tab, jadi pilih yang terbawah."""
    if LAMA: tap(tab); return
    for _ in range(6):
        hit = [n for n in nodes() if n.get("text") == tab]
        if hit and find("Lainnya", tries=1) is not None and find("Riwayat", tries=1) is not None: break
        back()
    if not hit: check(f"tab {tab} ditemukan", False); return
    x, y = center(max(hit, key=lambda n: center(n)[1])); sh(f"input tap {x} {y}"); time.sleep(1)
def pilih(tab, t):
    ke(tab)
    if find(t, tries=1) is None: top()
    tap(t, scroll=True, tries=10)
def buka(t): pilih("Lainnya", t)
def hari_ini(t): pilih("Hari Ini", t)

def belok_gpx():
    """1.500 m ke utara, belok kanan 1.000 m, belok kiri 800 m, menanjak di km kedua."""
    pts = [(0, y) for y in range(0, 1500, 50)] + [(x, 1500) for x in range(0, 1000, 50)] + [(1000, y) for y in range(1500, 2301, 50)]
    out = "".join('<trkpt lat="%.6f" lon="%.6f"><ele>%.1f</ele></trkpt>' % (*titik(*q), 100 + max(0, i - 24) * 3) for i, q in enumerate(pts))
    return ('<?xml version="1.0"?><gpx version="1.1" creator="uji" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>Rute uji belok</name><trkseg>' + out + "</trkseg></trk></gpx>").encode()
def titik(x, y): return -6.2 + y / 111195, 106.8 + x / 110545
def ke_posisi(lat, lon, detik=10, tunggu=3.6):
    adb("emu", "geo", "fix", f"{lon:.6f}", f"{lat:.6f}"); set_clock(int(sh("date +%s")) + detik); time.sleep(tunggu)
def jalan_ke(*pts):
    for q in pts: ke_posisi(*titik(*q))
def izin_lokasi():
    for x in ("FINE", "COARSE"): sh(f"pm grant {PKG} android.permission.ACCESS_{x}_LOCATION")
def teks(): return " | ".join(v for n in nodes() for v in (n.get("text"), n.get("content-desc")) if v)
def rute_tersimpan():
    """Membaca database langsung, supaya posisi buatan bisa berjalan di rute yang dihitung app."""
    import sqlite3
    for x in ("gowes.db", "gowes.db-wal"): adb("pull", f"/data/data/{PKG}/databases/{x}", "berkas/" + x)
    row = sqlite3.connect("berkas/gowes.db").execute("SELECT name, distanceKm, line, turns FROM routes ORDER BY id DESC LIMIT 1").fetchone()
    return row[0], row[1], [tuple(int(v) / 1e5 for v in q.split(",")) for q in row[2].split(";")], row[3]

def last_button(text):
    n = [n for n in nodes() if n.get("text") == text]
    x, y = center(n[-1]); sh(f"input tap {x} {y}"); time.sleep(2)

def import_strava():
    push("arsip-strava.zip", strava()); ke("Riwayat"); tap("Ekspor/impor"); tap("Pilih file", scroll=True); pick("arsip-strava.zip")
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
ONLINE = PART in ("otomatis", "widget2", "tampilan3", "mulai2", "start", "tampilan5", "tujuan", "peta", "tampilan6", "luring", "luring2", "luring3", "memutar", "tampilan7", "maps", "jauh", "progres", "lihat", "lihat2", "lihat3")
print(sh("cmd alarm set-timezone Asia/Jakarta"))
if not ONLINE: internet(False); set_clock(1767911400)
time.sleep(3); print("jam:", sh("date"))
print(adb("install", "lama/app-debug.apk" if PART in ("migrasi", "pembaruan", "naik") else "apk/app-debug.apk"))
adb("logcat", "-c")
sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(3)
if PART in ("luring", "luring2", "luring3", "lihat", "lihat2", "lihat3"):
    os.makedirs("berkas", exist_ok=True); grant(); izin_lokasi(); push("belok.gpx", belok_gpx()); internet(True); restart()
    UKURAN = {"jawa": 250362352, "sumatera": 186519168, "kalimantan": 112447795, "sulawesi": 82639692, "nusa-tenggara": 71685121, "maluku": 34188185, "papua": 52278247}
    def isi_peta(): return {l.split()[-1]: int(l.split()[4]) for l in sh(f"ls -l /data/data/{PKG}/files/peta").splitlines() if l.startswith("-")}
    def lengkap(): return {k.split(".")[0]: v for k, v in isi_peta().items() if k.endswith(".pmtiles")}
    def tombol(daerah, teksnya):
        for _ in range(12):
            ns = nodes(); judul = [n for n in ns if n.get("text") == daerah]
            hit = [n for n in ns if judul and n.get("text") == teksnya and center(n)[1] > center(judul[0])[1]]
            if hit and center(min(hit, key=lambda n: center(n)[1]))[1] < H * 92 // 100:
                x, y = center(min(hit, key=lambda n: center(n)[1])); sh(f"input tap {x} {y}"); time.sleep(1); return
            sh(f"input swipe {W//2} {H*62//100} {W//2} {H*45//100} 300"); time.sleep(.7)
        shot("gagal-tombol"); check(f"tombol {teksnya} di {daerah}", False)
    def catatan(): print("log peta:", "\n".join([l for l in adb("logcat", "-d").splitlines() if re.search(r"Mbgl|maplibre", l, re.I) and re.search(r" [EW] ", l)][-25:]))
    def tunggu(t, detik):
        akhir = time.time() + detik
        while time.time() < akhir:
            if find(t, exact=False, tries=1) is not None: return True
            time.sleep(2)
        return False
    def down(): sh(f"input swipe {W//2} {H*60//100} {W//2} {H*25//100} 300"); time.sleep(1)
if PART == "rencana":
    shot("01-hari-ini-kosong"); see("Boleh gowes hari ini?")

    see("belum bisa diambil", "tanpa internet: pesannya jelas"); tap("Boleh gowes hari ini?"); see("Belum bisa mengambil data. Cek internet"); shot("02-aqi"); isi("88", "142"); see("Easy spin saja", "AQI 88 dan 142 menjadi easy spin")
    see("AQI 142", "memakai AQI tertinggi")
    tap("Easy spin saja"); isi(hujan="Petir"); see("TUNDA dulu", "petir menunda")
    tap("TUNDA dulu"); isi(wc="60", hujan="Kering"); see("GAS", "AQI 88 menjadi GAS", exact=True)

    see("11.18", "jam sholat otomatis tanpa internet", exact=True); hari_ini("Batas sholat"); shot("03-jadwal"); see("Dzuhur, batas ride ini"); see("Finis paling lambat 11.18")
    save_prayer(); see("Aman", "COT aman", exact=True); see("Finis paling lambat 11.15"); shot("04-cot"); sh("input keyevent 4"); time.sleep(1)
    shot("05-hari-ini")

    hari_ini("Bekal"); see("120-180 g karbo"); shot("06-bekal"); tap("Tambah Pisang", scroll=True); shot("07-belanja"); tap("Masukkan ke checklist", scroll=True); see("Sudah masuk ke checklist")
    hari_ini("Checklist"); shot("08-checklist"); see("Kurang 21 item wajib", "14 item bawaan + 6 item bekal wajib"); tap("Sarapan ringan"); see("Kurang", "header checklist berubah"); print([n.get("text") for n in nodes() if "Kurang" in n.get("text", "")])
    see("Pisang, 3 buah", "item bekal masuk checklist", scroll=True); shot("09-checklist-bekal")
    sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(2); hari_ini("Checklist"); 
    c = [n for n in nodes() if n.get("checked") == "true"]; check("centang tersimpan setelah app ditutup", len(c) >= 1)
    ke("Hari Ini")
elif PART == "ride":
    tap("Mulai Ride"); shot("10-peringatan"); tap("Tetap mulai"); shot("11-alasan-izin"); tap("Lanjut"); time.sleep(1); shot("12-izin"); tap("Allow"); time.sleep(3)
    shot("13-ride"); see("Makan lagi"); see("Arah pulang jam 10.48", "batas COT ikut di sesi", scroll=True); top()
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
    sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(3); see("Sudah makan 1 kali", "makan dari notifikasi tercatat"); shot("15-ride-jalan")
    forward(30); time.sleep(2); see("kurma/coklat bar", "isi pengingat bergiliran di layar ride"); shot("16-waktunya-makan")
    tap("Sudah makan"); see("Sudah makan 2 kali")
    sh("settings put system font_scale 1.5"); time.sleep(3); shot("17-ride-huruf-besar"); sh("settings put system font_scale 1.0"); time.sleep(2)
    forward(258); check("peringatan COT 30 menit sebelum batas", wait_notif("cot", "Mendekati COT sholat")); print(sh("date"), notifs())
    sh(f"am start -n {PKG}/.MainActivity"); time.sleep(2)
    time.sleep(9); tap("Selesai"); time.sleep(1); shot("18-konfirmasi"); 
    n = [n for n in nodes() if n.get("text") == "Selesai ride"]
    x, y = center(n[-1]); sh(f"input tap {x} {y}"); time.sleep(3)
    shot("19-ringkasan"); see("Makan 2 kali, minum 0 kali"); see("Pengingat diabaikan")
    check("notifikasi pengingat dibersihkan", not any(c in ("makan", "minum", "cot", "sesi") for c, _ in notifs())); print(notifs())
    tap("Belum selesai, lanjutkan ride"); time.sleep(2); see("Durasi", "lanjutkan ride kembali ke layar ride", exact=True); check("sesi hidup lagi", wait_notif("sesi", "Ride berjalan"))
    tap("Selesai"); n = [n for n in nodes() if n.get("text") == "Selesai ride"]; x, y = center(n[-1]); sh(f"input tap {x} {y}"); time.sleep(3)
    tap("Jarak", scroll=True); sh("input text '58,29'"); hide_keyboard(); time.sleep(1); shot("20-isi-log"); tap("Simpan log", scroll=True); ke("Riwayat"); see("58,29 km"); shot("21-riwayat")
elif PART == "pengaturan":
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS"); sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(2)
    ke("Hari Ini"); buka("Pengaturan"); shot("22-pengaturan"); ke("Lainnya"); shot("22b-lainnya"); buka("Zona HR"); see("136-147 bpm"); shot("23-zona"); sh("input keyevent 4"); time.sleep(1)
    buka("Huawei Band"); shot("24-band"); tap("Tes notifikasi ke band"); sh("input keyevent 26"); time.sleep(12)
    got = notifs(); print(got); check("tes band: makan dan minum terkirim saat HP dikunci", any("Tes makan" in t for _, t in got) and any("Tes minum" in t for _, t in got))
    sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(1); buka("Pengaturan"); shot("25-izin"); tap("Izin lain", scroll=True); see("Server itu melihat alamat internetmu", "penjelasan izin terbuka saat diketuk", scroll=True); shot("25b-izin-lain")
    for _ in range(6): sh("input swipe 540 700 540 1900 200")
    time.sleep(1); tap("Bunyi", scroll=True); time.sleep(1)
    ch = sh(f"cmd notification list_channels {PKG} 0 2>/dev/null; dumpsys notification | grep -A40 'AppSettings: {PKG}' | grep -oE \"mId='[a-z_]+'.*mDeleted=[a-z]+\" | head"); print(ch[:1500])
elif PART == "data":
    grant(); restart(); ke("Lainnya"); see("Lumasi rantai 200 km lagi", "ringkasan perawatan di Lainnya")
    ke("Riwayat"); see("Belum ada ride"); shot("30-riwayat-kosong"); tap("Ekspor/impor"); see("Belum ada ride untuk diekspor", scroll=True); shot("31-data-kosong"); back()
    import_strava(); shot("32-ringkasan-impor"); see("Impor 3 ride?"); see("total 230 km", "total km impor benar"); see("1 aktivitas selain gowes"); see("Kam, 8 Jan 2026 mulai 05.15", "jam Strava diubah ke WIB")
    tap("Impor"); time.sleep(1); see("3 ride ditambahkan"); shot("33-selesai-impor")
    tap("Pilih file", scroll=True); pick("arsip-strava.zip"); see("Tidak ada yang baru", "impor kedua tidak dobel")
    push("bukan-ride.csv", b"nama,alamat\na,b\n"); tap("Pilih file", scroll=True); pick("bukan-ride.csv"); see("tidak dikenali", "file asing ditolak"); shot("34-file-asing")
    top(); tap("Ekspor 3 ride", scroll=True); time.sleep(3); shot("35-simpan-csv"); tap("Save"); time.sleep(3); see("3 ride tersimpan ke file CSV"); shot("36-selesai-ekspor")
    csv = sh("cat /sdcard/Download/gowes-companion-2026-01-09.csv"); print(csv)
    check("isi CSV benar", "2026-01-04T05:30:00+07:00" in csv and "95.5" in csv and '"Sentul, pagi"' in csv and len(csv.strip().splitlines()) == 4)
    back(); see("dari Strava"); see("Sentul, pagi", "nama ride dari Strava", exact=True); see("Selasa 60,25 km, Kamis 74,25 km", "batang mingguan sesuai harinya"); see("134,5 km", "total minggu ini", exact=True); shot("37-riwayat-strava"); tap("Sentul, pagi", scroll=True); see("Diimpor dari Strava"); see("812", "tanjakan Strava masuk ke kolom log", scroll=True); shot("38-detail-strava"); back()

    ke("Hari Ini"); see("Ada perawatan yang sudah waktunya", "tanda di tab Lainnya"); shot("39-tanda-perawatan"); ke("Lainnya"); see("Lumasi rantai: sudah waktunya", "perawatan yang lewat muncul di Lainnya"); shot("40-hari-ini-perawatan")
    buka("Perawatan sepeda"); see("230 km"); see("Lewat 30 km"); shot("41-perawatan"); tap("Sudah dikerjakan"); shot("42-tanya-kerjakan"); tap("Catat hari ini"); time.sleep(1); see("Sisa 200 km", "hitungan mulai lagi dari nol"); see("Terakhir Jum, 9 Jan 2026")
    tap("Isi odometer sepeda"); fill(0, "1250"); shot("43-odometer"); tap("Simpan"); see("1250 km", "odometer tersimpan")
    tap("Atur Lumasi rantai", scroll=True); tap("Ubah"); shot("44-ubah"); tap("Pilih tanggal"); time.sleep(1); shot("45-tanggal"); see("Januari 2026", "pemilih tanggal berbahasa Indonesia")
    d = [n for n in nodes() if re.search(r"\b5 Januari 2026", n.get("content-desc", "") + n.get("text", ""))]; print("tanggal 5:", [(n.get("text"), n.get("content-desc")) for n in d])
    if d: x, y = center(d[0]); sh(f"input tap {x} {y}"); time.sleep(1)
    tap("Pakai tanggal ini"); see("Sen, 5 Jan 2026", "tanggal pilihan tidak bergeser"); tap("Simpan"); time.sleep(1); see("135 dari 200 km", "km dihitung dari tanggal pilihan"); see("Sisa 65 km", "terpakai dan sisa pas 200"); shot("46-setelah-ubah")
    tap("Tambah perawatan", scroll=True); fill(0, "Bearing"); fill(1, "1500"); hide_keyboard(); tap("Simpan"); see("Bearing", scroll=True); shot("47-tambah")
    tap("Atur Bearing", scroll=True); tap("Hapus"); see("Hapus Bearing?"); tap("Hapus"); time.sleep(1); check("perawatan terhapus", find("Bearing", tries=1) is None)

    clear(); grant(); launch(); ke("Riwayat"); tap("Ekspor/impor"); tap("Pilih file", scroll=True); pick("gowes-companion-2026-01-09.csv"); see("Impor 3 ride?", "CSV sendiri bisa diimpor setelah pasang ulang"); tap("Impor"); see("3 ride ditambahkan"); back(); see("95,5 km"); see("dari Strava", "asal ride ikut kembali")
elif PART.startswith("mulai"):
    slow = []
    for i in range(25):
        t = time.time(); clear(); grant()
        try: out = subprocess.run(["adb", "shell", f"am start -W -n {PKG}/.MainActivity"], capture_output=True, text=True, timeout=40).stdout
        except subprocess.TimeoutExpired: out = "MACET"
        total = re.search(r"TotalTime: (\d+)", out); print("buka", i, total.group(1) if total else out.strip()[-200:], "ms, beban", sh("cat /proc/loadavg").split()[0], flush=True)
        if not total:
            slow.append(i); open(f"hasil/macet-{i}.txt", "w").write(sh(f"dumpsys activity processes {PKG}") + sh(f"kill -3 $(pidof {PKG}); sleep 2; ls /data/anr") + adb("logcat", "-d"))
    check("25 kali buka pertama tanpa macet", not slow, str(slow)); time.sleep(3)
    if ONLINE: find("AQI sekitar", exact=False, tries=20)  # sambungan pertama bisa kena batas waktu 10 detik
    see("AQI sekitar" if ONLINE else "Boleh gowes hari ini?")
elif PART == "rute":
    grant(); restart(); ke("Rute"); see("Belum ada rute."); shot("50-rute-kosong")
    push("rusak.gpx", b"<gpx><trk>"); push("sentul.gpx", gpx()); tap("Impor file GPX"); pick("rusak.gpx"); see("bukan GPX", "GPX rusak ditolak"); shot("51-rusak")
    tap("Impor file GPX"); pick("sentul.gpx"); see("Sentul KM 0 lewat Bojong Koneng"); see("Total tanjakan"); see("Titik bulat: start", scroll=True); shot("52-detail-rute")
    km = next((n.get("text") for n in nodes() if re.fullmatch(r"[\d,]+ km", n.get("text", ""))), "?"); print("jarak", km)
    tap("Pakai jarak ini untuk bekal", scroll=True); time.sleep(1); see("40-60 g per jam"); see(km.split(" ")[0], "jarak rute masuk ke rencana bekal"); shot("53-bekal-dari-rute")
    ke("Hari Ini"); time.sleep(1); see("Batas sholat", "tab Hari Ini kembali ke Hari Ini", scroll=True); ke("Rute"); see("tanjakan"); shot("54-daftar-rute"); tap("Sentul KM 0", exact=False); tap("Hapus rute"); shot("55-hapus"); last_button("Hapus rute"); see("Belum ada rute.", "rute terhapus")
elif PART == "pelatih":
    grant(); restart(); buka("Pelatih"); shot("a0-kosong"); see("Isi jarak untuk melihat COT"); see("Datanya belum cukup", scroll=True); see("COT untuk jarak lain", scroll=True); top()
    fill(0, "57"); hide_keyboard(); see("3 jam 45 menit", "tanpa data: 57 km di 19 km/jam plus 20 persen", exact=True); see("Belum dari datamu", scroll=True); shot("a1-tanpa-data"); back()
    import_coach(); buka("Pelatih"); time.sleep(1); fill(0, "100"); hide_keyboard(); shot("a2-hasil")
    see("6 jam 30 menit", "COT 100 km sesuai hitungan tangan", exact=True, scroll=True); see("Perkiraan finis dalam 5 jam 13 menit"); see("Start 05.30, sampai sekitar 10.43, paling lambat 12.00"); see("Dari 4 ride 90 hari terakhir"); see("belum pernah sejauh ini")
    see("Batas audax 100 km: 7 jam 30 menit. Butuh rata-rata 13,3 km/jam", scroll=True); shot("a3-audax")
    see("Kasih waktu pulih", scroll=True); see("80 km, padahal 30 hari sebelumnya paling jauh 50 km"); see("0,6 item per jam, sekitar 17 g", scroll=True); see("2 dari 3 ride", scroll=True); shot("a4-saran"); check("batas jarak tidak bertabrakan dengan saran pulih", find("Ride berikutnya paling jauh", exact=False, tries=1) is None)
    tap("Tanggal event", scroll=True); time.sleep(1); shot("a5-tanggal")
    d = [n for n in nodes() if re.search(r"31 Januari 2026", n.get("content-desc", "") + n.get("text", ""))]; check("tanggal 31 Januari ada di pemilih", bool(d))
    if d: x, y = center(d[0]); sh(f"input tap {x} {y}"); time.sleep(1)
    tap("Simpan tanggal"); see("Sab, 31 Jan 2026", scroll=True); see("bisa sampai ride 80 km, sekitar 80 persen", scroll=True); see("Ride terpanjang 80 km", scroll=True); see("Seminggu sebelum event, paling jauh 40 km", scroll=True); see("Mulai Sen, 19 Jan 2026", scroll=True); shot("a6-rencana")
    see("bukan saran medis", scroll=True); tap("Cara hitungnya", scroll=True); see("Tiap 100 m tanjakan", scroll=True); shot("a7-bawah"); top()
    fill(1, "1000"); hide_keyboard(); see("6 jam 53 menit", "tanjakan 1000 m menambah waktu", scroll=True); top(); fill(1, ""); hide_keyboard(); fill(2, "5"); hide_keyboard()
    see("COT panitia 5 jam. Butuh rata-rata 20 km/jam", scroll=True); see("Tidak muat", exact=True); see("lewat 13 menit dari batas"); shot("a8-panitia")
    restart(); buka("Pelatih"); time.sleep(1); e = [n.get("text") for n in nodes() if n.get("class") == "android.widget.EditText"]; print(e); check("target tersimpan setelah app ditutup", e[:1] == ["100"] and "5" in e)
    tap("Pakai untuk rencana ride", scroll=True); time.sleep(1); see("Dzuhur, batas ride ini"); see("Tidak muat", "COT dari pelatih dicek ke jam sholat", exact=True, scroll=True); see("Perkiraan finis 12.00"); see("Yang muat: 5 jam 45 menit, sekitar 88 km", "jarak yang muat memakai kecepatan pelatih", scroll=True); shot("a9-cot-sholat"); back(); back()
    push("sentul.gpx", gpx()); ke("Rute"); tap("Impor file GPX"); pick("sentul.gpx"); km = next((n.get("text") for n in nodes() if re.fullmatch(r"[\d,]+ km", n.get("text", ""))), "?"); tap("Hitung COT rute ini", scroll=True); time.sleep(1); shot("a10-dari-rute")
    e = [n.get("text") for n in nodes() if n.get("class") == "android.widget.EditText"]; print(km, e); check("jarak dan tanjakan rute terisi", e[:1] == [km.split(" ")[0]] and len(e) > 1 and e[1].isdigit())
    back(); back(); back(); ke("Riwayat"); last_button("80 km"); tap("Total tanjakan", scroll=True); sh("input text 650"); hide_keyboard(); shot("a11-log"); tap("Simpan log", scroll=True); time.sleep(1); last_button("80 km"); time.sleep(1); see("650", "tanjakan tersimpan di log", scroll=True); back()
elif PART == "tampilan4":
    grant(); restart(); import_coach(); sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4)
    def down(): sh("input swipe 360 850 360 250 300"); time.sleep(1)
    for tag, scale in (("a", "1.0"), ("b", "2.0")):
        sh(f"settings put system font_scale {scale}"); time.sleep(4); ke("Hari Ini"); buka("Pelatih"); time.sleep(1)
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
    tap("Mulai Ride"); time.sleep(3); see("Cek dulu sebelum jalan", "tombol widget lewat pengecekan yang sama"); shot("66-dari-widget"); tap("Tetap mulai"); time.sleep(3); see("Makan lagi", "ride mulai dari widget")
    sh("input keyevent 3"); time.sleep(2); shot("67-widget-ride"); tap("Buka ride"); time.sleep(2); see("Makan lagi", "tombol widget membuka ride yang berjalan")
    tap("Selesai"); last_button("Selesai ride"); time.sleep(2); see("Ringkasan ride"); back(); time.sleep(2); check("ride baru tidak mulai sendiri", find("Cek dulu sebelum jalan", tries=2) is None and find("Makan lagi", exact=False, tries=1) is None); shot("68-setelah-ride")
    sh("input keyevent 3"); time.sleep(1); set_clock(1767911400 + 18 * 3600 + 29 * 60 + 25); time.sleep(3); see("AQI 88, kering. Jum, 9 Jan 2026", "sebelum tengah malam putusan masih tampil")
    print(sh(f"dumpsys alarm | grep -B1 -A6 'RTC.*{PKG}' | head -24")); time.sleep(75); print("jam:", sh("date")); shot("69-besok"); see("AQI belum ada. Sab, 10 Jan 2026", "putusan kemarin hilang setelah tengah malam")
    set_clock(1767911400 + 2 * 86400); time.sleep(6); see("AQI belum ada. Min, 11 Jan 2026", "widget ikut saat jam HP diubah")
    sh(f"am force-stop {PKG}")
elif PART == "otomatis":
    grant(); restart(); time.sleep(4); print("jam:", sh("date")); shot("80-hari-ini"); see(expected(-6.21462, 106.84513), "AQI dan hujan sama dengan acuan Jakarta"); see("Prakiraan jam")
    tap("AQI sekitar", exact=False); time.sleep(1); shot("81-prakiraan"); see("Terasa sampai"); see("Data jam"); tap("Seberapa akurat?", scroll=True); see("petak sekitar 45 km", scroll=True); shot("82-prakiraan-bawah"); see("CC BY 4.0", scroll=True)
    back(); internet(False); tap("AQI sekitar", exact=False); tap("Ambil ulang", scroll=True); time.sleep(3); see("Belum bisa mengambil data baru", "gagal ambil ulang: data lama tetap dipakai"); shot("83-offline"); back(); see("AQI sekitar", "putusan tetap ada saat offline")
    buka("Pengaturan"); tap("Lokasi", scroll=True); fill(0, "Sentul"); hide_keyboard(); tap("Cari lokasi"); time.sleep(3); see("Tidak bisa mencari"); shot("84-cari-offline"); internet(True)
    tap("Cari lokasi"); time.sleep(4); see("Kabupaten Bogor, Jawa Barat", scroll=True); shot("85-hasil-cari"); tap("Kabupaten Bogor, Jawa Barat", scroll=True); time.sleep(4); see("Sentul. Untuk AQI", "lokasi tersimpan"); shot("86-pengaturan"); ke("Hari Ini")
    see(expected(-6.51889, 106.84833), "AQI ikut lokasi baru"); hari_ini("Batas sholat"); see("Sentul", exact=True, scroll=True); shot("87-cot"); back()
    buka("Pengaturan"); tap("Lokasi", scroll=True); fill(0, "zzqqx"); hide_keyboard(); tap("Cari lokasi"); time.sleep(4); see("tidak ketemu"); shot("88-tidak-ketemu"); ke("Hari Ini")
    tap("AQI sekitar", exact=False); isi("142", hujan="Kering"); see("Easy spin saja", "angka manual menang"); see("AQI 142, kering"); restart(); time.sleep(3); see("AQI 142, kering", "angka manual tidak ditimpa prakiraan")
    tap("AQI 142", exact=False); see("memakai angka yang kamu isi"); shot("89-manual"); tap("Pakai prakiraan otomatis", scroll=True); time.sleep(4); back(); see("AQI sekitar", "kembali ke otomatis")
    jobs = lambda: "ForecastJob" in sh(f"cmd jobscheduler get-job-state {PKG} 1; dumpsys jobscheduler | grep 'JOB .*{PKG}'")
    check("pengambilan berkala terjadwal", jobs())
    buka("Pengaturan"); tap("AQI dan cuaca otomatis", scroll=True); time.sleep(2); check("jadwal berkala berhenti saat dimatikan", not jobs()); ke("Hari Ini"); see("Ketuk untuk isi AQI dan hujan", "dimatikan: kembali manual"); tap("Boleh gowes hari ini?"); time.sleep(1); check("bagian otomatis hilang", find("Prakiraan otomatis", tries=1) is None); shot("90-manual-saja"); back()
    buka("Pengaturan"); tap("AQI dan cuaca otomatis", scroll=True); time.sleep(5); ke("Hari Ini"); see("AQI sekitar", "dinyalakan lagi: data langsung ada")
    clear(); internet(False); grant(); launch(); time.sleep(2); see("belum bisa diambil", "buka pertama tanpa internet"); shot("91-pertama-offline"); sh("input keyevent 3"); internet(True); launch(); time.sleep(4); see("AQI sekitar", "terisi sendiri begitu internet ada")
elif PART == "widget2":
    pasang_widget(); time.sleep(2); want = expected(-6.21462, 106.84513); see(want + ".", "widget memakai prakiraan"); shot("92-widget-otomatis")
    F = f"/data/data/{PKG}/files/datastore/forecast.preferences_pb"; print(sh(f"ls -l {F}")); sh(f"am kill {PKG}"); time.sleep(2)
    if sh(f"pidof {PKG}").strip(): sh(f"kill -9 $(pidof {PKG})"); time.sleep(2)
    sh(f"rm {F}"); check("app mati dan prakiraan dihapus", not sh(f"pidof {PKG}").strip() and "No such file" in sh(f"ls {F}"))
    print(sh(f"cmd jobscheduler run -f {PKG} 1")); [time.sleep(4) for _ in range(12) if "No such file" in sh(f"ls {F}")]; print(sh(f"ls -l {F}")); check("tugas berkala mengambil data tanpa app dibuka", "No such file" not in sh(f"ls {F}")); see(want + ".", "widget tetap benar setelahnya")
elif PART == "tampilan3":
    grant(); restart(); time.sleep(3); sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4)
    def down(): sh("input swipe 360 850 360 250 300"); time.sleep(1)
    for tag, scale in (("a", "1.0"), ("b", "2.0")):
        sh(f"settings put system font_scale {scale}"); time.sleep(4); shot(f"{tag}-0-hari-ini"); tap("AQI sekitar", exact=False, scroll=True)
        for i in range(4 if tag == "a" else 7): shot(f"{tag}-1-aqi-{i}"); down()
        back(); hari_ini("Batas sholat"); shot(f"{tag}-2-cot-0"); down(); shot(f"{tag}-2-cot-1"); back()
        buka("Pengaturan"); tap("Lokasi", scroll=True) if find("Lokasi", scroll=True) is not None else None; shot(f"{tag}-3-lokasi"); fill(0, "Bogor"); hide_keyboard(); tap("Cari lokasi", scroll=True); time.sleep(4); shot(f"{tag}-4-hasil"); down(); shot(f"{tag}-5-hasil-bawah"); back(); shot(f"{tag}-6-pengaturan"); ke("Hari Ini"); sh("input swipe 360 400 360 1200 300"); time.sleep(1)
elif PART == "pembaruan":
    versi = lambda: sh(f"dumpsys package {PKG} | grep versionName").strip()
    grant(); restart(); check("mulai dari 0.4.1", "0.4.1" in versi(), versi())
    import_coach(); tap("Checklist"); tap("Sarapan ringan"); push("sentul.gpx", gpx()); tap("Hari Ini"); tap("Rute", scroll=True); tap("Impor file GPX"); pick("sentul.gpx"); back(); back(); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(3); tap("Sudah makan", scroll=True); shot("80-sebelum")
    out = adb("install", "-r", "resmi/app-debug.apk"); check("APK resmi terpasang di atas 0.4.1 tanpa hapus app", "Success" in out, out.strip()[-160:])
    check("versi sekarang 0.5.0", "0.5.0" in versi(), versi()); launch(); time.sleep(2); shot("81-sesudah"); see("Makan 1 kali", "ride yang sedang jalan ikut selamat"); see("Catat jarak dengan GPS", "fitur baru muncul di ride lama", scroll=True)
    tap("Selesai ride", scroll=True); last_button("Selesai ride"); time.sleep(2); see("Seberapa capek?"); back(); tap("Riwayat"); see("80 km", "ride lama masih ada"); see("48 km", "semua ride lama masih ada", scroll=True)
    top(); last_button("80 km"); tap("6 dari 10, sedang"); tap("Simpan log", scroll=True); time.sleep(1); see("capek 6 dari 10", "ride lama bisa dinilai")
    tap("Checklist"); check("centang checklist masih ada", len([n for n in nodes() if n.get("checked") == "true"]) >= 1); shot("82-checklist")
    tap("Hari Ini"); tap("Rute", scroll=True); tap("Sentul KM 0", exact=False); tap("Target waktu per titik", scroll=True); see("Rute ini belum punya letak tanjakan", "rute lama: tanjakan dibagi rata dan dijelaskan", scroll=True); shot("83-rute-lama")
    adb("uninstall", PKG); print(adb("install", "acak/app-debug.apk")); out = adb("install", "-r", "resmi/app-debug.apk")
    check("0.4.0 berkunci acak memang harus dihapus dulu", "UPDATE_INCOMPATIBLE" in out, out.strip()[-160:])
elif PART == "migrasi":
    grant(); restart(); print(sh(f"dumpsys package {PKG} | grep versionName"))
    tap("Ketuk untuk isi AQI", exact=False); fill(0, "88"); hide_keyboard(); tap("Simpan untuk hari ini", scroll=True)
    tap("Checklist"); tap("Sarapan ringan"); tap("Hari Ini"); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(3); tap("Sudah makan", scroll=True)
    forward(20); tap("Selesai ride", scroll=True); last_button("Selesai ride"); time.sleep(2); tap("Jarak"); sh("input text '58,29'"); hide_keyboard(); tap("Simpan log", scroll=True); tap("Riwayat"); see("58,29 km"); time.sleep(1)
    out = adb("install", "-r", "apk/app-debug.apk"); check("APK baru terpasang di atas yang lama", "Success" in out, out.strip()[-120:]); print(sh(f"dumpsys package {PKG} | grep versionName")); LAMA = False; launch()
    see("GAS", "putusan lama masih ada", exact=True); ke("Lainnya"); see("Lumasi rantai 142 km lagi", "ride lama ikut dihitung"); shot("70-setelah-pembaruan")
    ke("Riwayat"); see("58,29 km", "ride lama masih ada"); last_button("58,29 km"); see("Ringkasan ride"); see("Makan 1 kali, minum"); shot("71-detail-lama"); back()
    hari_ini("Checklist"); check("centang lama masih ada", len([n for n in nodes() if n.get("checked") == "true"]) >= 1)
    ke("Hari Ini"); buka("Perawatan sepeda"); see("Ganti ban", scroll=True)
elif PART == "capek":
    grant(); restart(); push("latihan.csv", effort_csv()); ke("Riwayat"); tap("Ekspor/impor"); tap("Pilih file", scroll=True); pick("latihan.csv"); see("Impor 4 ride?"); tap("Impor"); time.sleep(1); see("4 ride ditambahkan", "hasil impor terlihat walau layar tergulir ke bawah"); shot("b0-hasil-impor"); back()
    shot("b1-riwayat"); last_button("80 km"); see("8 dari 10, berat", "nilai capek dari CSV tampil di ringkasan"); buka("Pelatih"); time.sleep(1)
    see("Ambil beberapa hari santai", "3 ride terakhir bernilai 7 ke atas", scroll=True); see("Kram berulang", scroll=True); see("Muncul di 2 dari 4 ride yang kamu nilai"); see("Semuanya di ride 4 jam ke atas"); shot("b2-saran")
    see("Lemas mendadak berulang", scroll=True); see("kurang dari 1,5 item per jam", "lemas dihubungkan dengan makan yang kurang", scroll=True); see("3 dari 4 ride dalam 4 minggu terakhir tergolong berat", "tanpa HR, nilai capek dipakai", scroll=True); shot("b3-saran"); back()
    ke("Hari Ini"); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(3); forward(12); tap("Selesai"); last_button("Selesai ride"); time.sleep(2)
    see("Seberapa capek?"); see("1 sangat ringan"); shot("b4-kosong"); tap("8 dari 10, berat"); see("8 dari 10, berat", "keterangan nilai muncul"); tap("Kram", scroll=True); tap("Pusing", scroll=True); shot("b5-terisi")
    tap("Simpan log", scroll=True); ke("Riwayat"); time.sleep(1); shot("b6-riwayat"); see("Gowes pagi", "ride tanpa nama dinamai dari jamnya")
    tap("Isi"); time.sleep(1); see("Ringkasan ride")
    on = lambda: [n.get("text") or n.get("content-desc") or "".join(k.get("text", "") for k in n.iter("node")) for n in nodes() if n.get("checked") == "true"]
    find("Pusing", scroll=True); print(on()); marked = " ".join(on()); check("pilihan masih tertanda saat dibuka lagi", "Kram" in marked and "Pusing" in marked and "8" in marked, marked)
    back(); tap("Ekspor/impor"); tap("Ekspor 5 ride", scroll=True); time.sleep(3); tap("Save"); time.sleep(3); csv = sh("cat /sdcard/Download/gowes-companion-2026-01-09.csv"); print(csv)
    check("capek dan keluhan ikut CSV", csv.splitlines()[0].strip().endswith("capek,keluhan") and "8,KRAM PUSING" in csv and "8,KRAM LEMAS" in csv)
elif PART == "titik":
    menit = lambda t: int(t[:2]) * 60 + int(t[3:5])
    def rows():
        """Isi daftar titik: nama titik, jam perkiraan, jam paling lambat."""
        found = {}
        for _ in range(5):
            for n in nodes():
                t = [k.get("text", "") for k in n.iter("node") if k.get("text")] if n.get("text", "") == "" else []
                if len(t) in (2, 3) and re.match(r"(Km|Finis km) [\d,]+", t[0]) and re.match(r"\d\d\.\d\d$", t[1]): found[t[0]] = t[1:]
            sh(f"input swipe {W//2} {H*70//100} {W//2} {H*40//100} 300"); time.sleep(1)
        return found
    grant(); restart(); buka("Pelatih"); fill(0, "100"); hide_keyboard(); tap("Target waktu per titik", scroll=True); time.sleep(1); shot("c0-rencana")
    see("100 km", exact=True); see("Batas audax 7 jam 30 menit"); r = rows(); print(r); shot("c1-rencana-bawah")
    # Tangan: istirahat 3 x 10 menit, sisanya 420 menit dibagi rata 4 ruas
    late = {k: next((re.search(r"\d\d\.\d\d", x).group() for x in v[1:] if "ambat" in x), "?") for k, v in r.items()}
    check("batas tiap titik sama dengan hitungan tangan", late == {"Km 25": "07.15", "Km 50": "09.10", "Km 75": "11.05", "Finis km 100": "13.00"}, str(late))
    top(); tap("Kurangi jarak antar titik"); see("20 km", exact=True); r = rows(); check("jarak antar titik 20 km", {"Km 20", "Km 40", "Km 60", "Km 80", "Finis km 100"} == set(r), str(list(r))); top(); tap("Tambah jarak antar titik"); tap("Tambah istirahat"); see("15", exact=True); tap("Kurangi istirahat")
    tap("Pakai di ride berikutnya", scroll=True); see("Target ini dipakai di ride berikutnya"); shot("c2-dipakai"); ke("Hari Ini")
    see("100 km, 4 titik", "Hari Ini menampilkan target", scroll=True); shot("c3-hari-ini"); top()
    tap("Mulai Ride"); tap("Tetap mulai"); mulai = sh("date +%H.%M").strip(); time.sleep(3); n = find("Km 25 paling lambat", exact=False, scroll=True); check("titik berikutnya tampil tanpa GPS", n is not None)
    if n is not None: t = re.search(r"\d\d\.\d\d", n.get("text")).group(); check("jamnya dihitung dari start sebenarnya", abs(menit(t) - menit(mulai) - 105) <= 1, f"{mulai} {t}")
    shot("c4-ride"); see("Finis km 100", scroll=True); shot("c5-ride-bawah"); forward(108); top(); see("Km 50 paling lambat", "setelah batas km 25 lewat, pindah ke km 50", scroll=True)
    tap("Selesai"); last_button("Selesai ride"); time.sleep(2); back(); time.sleep(1); check("target hanya berlaku untuk satu ride", find("Target per titik", tries=2) is None and find("Mulai Ride", tries=1) is not None)
    top(); push("sentul.gpx", gpx()); ke("Rute"); tap("Impor file GPX"); pick("sentul.gpx"); see("Sentul KM 0 lewat Bojong Koneng"); tap("Target waktu per titik", scroll=True); time.sleep(1); shot("c6-dari-rute"); see("Sentul KM 0 lewat Bojong Koneng", "nama rute ikut"); r = rows(); print(r)
    t = [menit(v[0]) for v in r.values()]; kms = [float(k.split("m ")[-1].replace(",", ".")) for k in r]; print(kms, t); check("jam naik terus sampai finis", len(t) >= 2 and t == sorted(t))
    see("Ruas yang menanjak di file GPX mendapat waktu lebih banyak", scroll=True); shot("c7-dari-rute-bawah")
    speed = [(b - a) / (d - c) for a, b, c, d in zip([330] + t, t, [0] + kms, kms)]; print("menit per km:", speed); check("ruas menanjak dan menurun beda kecepatan", max(speed) - min(speed) > .2)
elif PART == "gps":
    lat = [-6.2]; LON = 106.8; STEP = 0.667
    def fix(): adb("emu", "geo", "fix", str(LON), f"{lat[0]:.6f}")
    def jalan(n, km=STEP, detik=100):
        """Posisi dipindah dulu, baru jam dimajukan, supaya kecepatannya wajar menurut app."""
        for _ in range(n):
            lat[0] += km / 111.195; fix(); set_clock(int(sh("date +%s")) + detik); time.sleep(4.2)
    isi_notif = lambda: re.findall(r"android\.(?:text|bigText)=String \((.*)\)", sh("dumpsys notification --noredact").split("Snoozed notifications")[0])
    def layar_km():
        t = [n.get("text", "") for n in nodes()]; m = [x for x in t if re.fullmatch(r"[\d,]+ km", x)]; return float(m[0].split(" ")[0].replace(",", ".")) if m else -1
    grant(); restart(); fix(); buka("Pelatih"); fill(0, "20"); hide_keyboard(); tap("Target waktu per titik", scroll=True)
    for _ in range(4): tap("Kurangi jarak antar titik")
    tap("Pakai di ride berikutnya", scroll=True); shot("d0-target"); ke("Hari Ini"); top()
    tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(2); tap("Catat jarak dengan GPS", scroll=True); time.sleep(1); shot("d1-izin")
    tap("t allow", exact=False); time.sleep(1); see("GPS butuh izin lokasi yang akurat", "izin ditolak: ada penjelasannya", scroll=True); shot("d2-ditolak"); see("Buka pengaturan app", scroll=True)
    tap("Catat jarak dengan GPS", scroll=True); time.sleep(1); tap("While using the app"); time.sleep(6); fix(); time.sleep(4); shot("d3-menyala"); see("Rata-rata", "GPS menyala setelah diizinkan", scroll=True)
    types = sh(f"dumpsys activity services {PKG} | grep -i foregroundServiceType"); print(types); jalan(3); check("jarak bertambah saat app terbuka", 1.5 < layar_km() < 2.3, str(layar_km()))
    sh("input keyevent 3"); time.sleep(1); sh("input keyevent 26"); time.sleep(1); jalan(13); time.sleep(63); print(isi_notif(), notifs())
    check("layar mati: jarak tetap naik dan tampil di notifikasi", any(re.search(r"\b10,\d km", x) for x in isi_notif()), str(isi_notif()))
    sh("input keyevent 224"); sh("wm dismiss-keyguard"); launch(); find("Rata-rata", scroll=True); km = layar_km(); check("jarak sama dengan jalur asli 10,67 km", abs(km - 16 * STEP) < .25, str(km)); shot("d4-10km")
    see("Km 15, kurang", "titik berikutnya dihitung dari posisi"); see("Finis km 20 sekitar"); see("masih sebelum"); check("belum ada peringatan telat", not any("Telat" in t for _, t in notifs()))
    tap("Lihat peta", scroll=True); time.sleep(2); shot("d4b-peta"); see("Peta Jawa belum ada di HP"); see("Unduh peta offline", "pesan dan tombol unduh langsung terlihat"); tap("Tutup peta"); time.sleep(1); top()
    # Berhenti 45 menit, lalu jalan lagi
    forward(45); jalan(2); check("telat ke titik berikutnya: ada peringatan", wait_notif("cot", "Telat ke km 15")); shot("d5-telat"); see("Telat.", "layar ride menandai telat", scroll=True); shot("d6-telat")
    sh("cmd location set-location-enabled false"); time.sleep(3); see("Lokasi di HP sedang mati", scroll=True); shot("d7-lokasi-mati"); sh("cmd location set-location-enabled true"); time.sleep(4); fix(); jalan(1); find("Rata-rata", scroll=True); km = layar_km(); check("rekaman lanjut setelah lokasi dinyalakan", abs(km - 19 * STEP) < .35, str(km))
    tap("Selesai"); last_button("Selesai ride"); time.sleep(2); shot("d8-ringkasan"); see("Rekaman GPS", scroll=True); see("rata-rata jalan 2", "kecepatan jalan sekitar 24 km/jam tanpa waktu berhenti", scroll=True); print([n.get("text") for n in nodes() if "rata-rata jalan" in n.get("text", "")]); shot("d9-jalur")
    find("HR rata-rata", scroll=True); e = [n.get("text") for n in nodes() if n.get("class") == "android.widget.EditText"]; print(e); check("jarak masuk ke log sendiri", bool(e) and abs(float(e[0].replace(",", ".") or 0) - 19 * STEP) < .35, str(e)); tap("Simpan log", scroll=True)
    # Proses dimatikan di tengah ride: GPS baru boleh menyala lagi setelah app dibuka
    ke("Hari Ini"); time.sleep(1); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(6); fix(); time.sleep(4); jalan(4); sh("input keyevent 3"); time.sleep(1); pid = sh(f"pidof {PKG}").strip(); sh(f"kill -9 {pid}"); time.sleep(3); jalan(5, detik=190); time.sleep(3)
    print("setelah dimatikan:", notifs(), isi_notif()); check("sesi hidup lagi dan bilang GPS berhenti", any("GPS berhenti, buka app" in x for x in isi_notif()), str(isi_notif()))
    launch(); time.sleep(6); fix(); jalan(3); find("Rata-rata", scroll=True); km = layar_km(); shot("e0-lanjut"); check("setelah app dibuka GPS jalan lagi", abs(km - 12 * STEP) < .5, str(km))
    tap("Selesai"); last_button("Selesai ride"); time.sleep(2); see("Sinyal sempat hilang", "ringkasan jujur soal bagian yang hilang", scroll=True); shot("e1-hilang"); find("HR rata-rata", scroll=True); e = [n.get("text") for n in nodes() if n.get("class") == "android.widget.EditText"]; print(e); check("jarak yang tidak lengkap tidak masuk log diam-diam", not re.search(r"\d", e[0] if e else "x"), str(e))
    top(); find("Rekaman GPS", scroll=True); n = find("untuk log", exact=False, scroll=True); check("bisa dipakai kalau user mau", n is not None)
    if n is not None: x, y = center(n); sh(f"input tap {x} {y}"); time.sleep(1)
    tap("Simpan log", scroll=True); ke("Riwayat"); time.sleep(1); shot("e2-riwayat"); check("dua ride berjarak di Riwayat", len([n for n in nodes() if n.get("text", "").startswith("Gowes ")]) >= 2 and find("Isi", tries=1) is None)
elif PART == "cadangan":
    import json
    F = "/sdcard/Download/gowes-companion-cadangan-2026-01-09.json"
    def simpan():
        sh(f"rm -f {F}"); top(); tap("Simpan cadangan", scroll=True); time.sleep(3); tap("Save"); time.sleep(3); see("Cadangan tersimpan", "pesan cadangan tersimpan"); return json.loads(subprocess.run(["adb", "exec-out", "cat", F], capture_output=True).stdout)
    def pulihkan(name): top(); tap("Pulihkan dari cadangan", scroll=True); pick(name)
    grant(); restart(); import_strava(); tap("Impor"); time.sleep(1); back(); push("sentul.gpx", gpx()); ke("Hari Ini"); ke("Rute"); tap("Impor file GPX"); pick("sentul.gpx"); back(); back(); top()
    buka("Pelatih"); fill(0, "57"); hide_keyboard(); back(); top(); hari_ini("Checklist"); tap("Sarapan ringan"); time.sleep(1); ke("Hari Ini"); tap("AQI", exact=False); isi("142", hujan="Kering"); top()
    buka("Pengaturan"); tap("Tambah interval minum", scroll=True); see("Tiap 20 menit", scroll=True); buka("Cadangan"); see("Data ride"); shot("f0-layar"); a = simpan(); shot("f1-tersimpan")
    n = {k: len(v["baris"]) for k, v in a["tabel"].items()}; print(n, a["pengaturan"]); check("isi cadangan lengkap", n["rides"] == 3 and n["routes"] == 1 and n["checklist_items"] >= 14 and n["service_parts"] >= 5 and n["conditions"] == 1 and a["skema"] == 6)
    sh(f"cp {F} /sdcard/Download/asli.json"); sh("content call --uri content://media --method scan_file --arg /sdcard/Download/asli.json"); clear(); grant(); launch(); see("Boleh gowes hari ini?", "app kosong setelah data dihapus"); ke("Riwayat"); see("Belum ada ride"); tap("Ekspor/impor")
    pulihkan("asli.json"); see("Ganti semua data?"); see("3 ride, 1 rute"); shot("f2-tanya"); tap("Cancel") if find("Cancel", tries=1) else tap("Batal"); check("batal: tidak ada yang berubah", find("Semua data sudah dipulihkan", exact=False, tries=1) is None)
    pulihkan("asli.json"); tap("Ganti semua data"); time.sleep(2); see("Semua data sudah dipulihkan, termasuk 3 ride"); shot("f3-pulih"); b = simpan()
    beda = [k for k in a["tabel"] if a["tabel"][k] != b["tabel"].get(k)] + [k for k in a["pengaturan"] if a["pengaturan"][k] != b["pengaturan"].get(k)]; check("cadangan kedua sama persis dengan yang pertama", not beda and a["pengaturan"].keys() == b["pengaturan"].keys(), str(beda))
    teks = json.dumps(a)
    rusak = json.loads(teks); rusak["tabel"]["rides"]["baris"][0][rusak["tabel"]["rides"]["kolom"].index("source")] = "ENTAH"
    baru = json.loads(teks); baru["skema"] = 99
    atur = json.loads(teks); key = next(k for k, v in atur["pengaturan"].items() if v["tipe"] == "int"); atur["pengaturan"][key]["isi"] = -5; print("pengaturan dirusak:", key)
    for name, isi_file, tanya, pesan in (("terpotong.json", teks[:len(teks) // 2], False, "bukan cadangan Gowes Companion"), ("lain.json", '{"nama":"x"}', False, "bukan cadangan Gowes Companion"), ("versibaru.json", json.dumps(baru), False, "dibuat versi app yang lebih baru"), ("selrusak.json", json.dumps(rusak), True, "Isi cadangan itu rusak"), ("aturrusak.json", json.dumps(atur), True, "Isi cadangan itu rusak")):
        push(name, isi_file.encode()); pulihkan(name)
        if tanya: tap("Ganti semua data"); time.sleep(2)
        see(pesan, f"{name}: ditolak dengan jelas"); shot("f4-" + name[:-5])
    c = simpan(); check("file rusak tidak mengubah apa pun", c["tabel"] == a["tabel"] and c["pengaturan"] == a["pengaturan"])
    back(); see("95,5 km", "ride kembali"); ke("Hari Ini"); see("AQI 142", "putusan hari ini kembali"); hari_ini("Checklist"); check("centang kembali", len([n for n in nodes() if n.get("checked") == "true"]) >= 1); ke("Hari Ini"); ke("Rute"); see("Sentul KM 0", "rute kembali"); shot("f5-rute"); ke("Hari Ini"); top()
    tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(3); back(); ke("Riwayat"); tap("Ekspor/impor"); push("aktif.json", teks.encode()); pulihkan("aktif.json"); tap("Ganti semua data"); time.sleep(2); see("Selesaikan ride yang sedang berjalan dulu"); shot("f6-ride-jalan"); back(); ke("Hari Ini"); check("ride yang berjalan tidak terganggu", wait_notif("sesi", "Ride berjalan"))
elif PART == "start":
    grant(); restart(); time.sleep(4); print("jam:", sh("date")); see("AQI sekitar"); hari_ini("Start"); time.sleep(3); shot("g0-besok"); see("Start ", "ada jam yang disarankan")
    q = "latitude=-6.21462&longitude=106.84513&forecast_days=3&timeformat=unixtime&timezone=GMT"
    air = json_get(f"https://air-quality-api.open-meteo.com/v1/air-quality?{q}&hourly=pm2_5")["hourly"]; w = json_get(f"https://api.open-meteo.com/v1/forecast?{q}&hourly=precipitation_probability,apparent_temperature")["hourly"]
    day = (int(sh("date +%s")) + 25200) // 86400 * 86400 - 25200 + 86400; found = {}
    for i in range(9):
        t = [n.get("text", "") for n in nodes()]
        for a, b in zip(t, t[1:]):
            if re.match(r"\d\d\.\d\d sampai", a) and "PM2.5" in b: found[a[:5]] = (a, b)
        shot(f"g1-{i}"); sh(f"input swipe {W//2} {H*75//100} {W//2} {H*35//100} 400"); time.sleep(1)
    print(found); salah = []
    for jam, (_, facts) in found.items():
        a = day + int(jam[:2]) * 3600 + int(jam[3:]) * 60; b = a + 10800; inside = lambda t: t < b and t + 3600 > a
        pm = [v for t, v in zip(air["time"], air["pm2_5"]) if inside(t) and v is not None]; want = (sum(pm) / len(pm), max(v for t, v in zip(w["time"], w["precipitation_probability"]) if inside(t)), max(v for t, v in zip(w["time"], w["apparent_temperature"]) if inside(t)))
        got = [int(x) for x in re.search(r"PM2\.5 (\d+), peluang hujan (\d+)%, terasa sampai (\d+)", facts).groups()]
        if any(abs(g - x) > .51 for g, x in zip(got, want)): salah.append((jam, got, want))
    check("semua 11 jam start tampil", len(found) == 11, str(len(found))); check("angka tiap jam sama dengan acuan", not salah, str(salah)); check("satu jam ditandai paling pas", sum("paling pas" in a for a, _ in found.values()) == 1)
    see("Angka AQI resmi dirata-rata 24 jam", scroll=True); lain = next(j for j, (a, _) in found.items() if "paling pas" not in a and j != "05.30"); top(); tap(found[lain][0], scroll=True); top(); tap(f"Pakai jam {lain}"); see(f"Jam start rencanamu sudah {lain}"); shot("g2-dipakai"); back(); see(lain, "jam start baru dipakai di Hari Ini", exact=True)
    hari_ini("Start"); tap("Hari ini"); time.sleep(1); shot("g3-hari-ini"); check("pilihan hari ini ada, atau dijelaskan kenapa kosong", any(find(t, exact=False, tries=1) is not None for t in ("Start ", "sudah lewat semua"))); back()
    buka("Pengaturan"); tap("AQI dan cuaca otomatis", scroll=True); time.sleep(1); back(); hari_ini("Start"); see("Fitur ini butuh prakiraan"); shot("g4-mati"); clear(); internet(False); grant(); launch(); hari_ini("Start"); time.sleep(3); see("Prakiraan belum ada"); shot("g5-offline"); internet(True); (find("Ambil prakiraan", tries=1) is not None) and tap("Ambil prakiraan"); time.sleep(5); see("Paling pas", "terisi setelah internet nyala", scroll=True)
elif PART == "band":
    kirim = lambda k: (sh(f"cmd media_session dispatch {k}"), time.sleep(1.5))
    grant(); restart(); buka("Huawei Band"); shot("h0-band"); tap("Tes jawab dari band", scroll=True); see("Belum ada."); shot("h1-kosong")
    tap("Mulai"); time.sleep(2); see("Berhenti", exact=True); print(sh("dumpsys media_session | grep -A3 'Media button session'")); shot("h2-mulai")
    for k, t in (("next", "Tombol lagu berikutnya"), ("previous", "Tombol lagu sebelumnya"), ("pause", "Tombol jeda")): kirim(k); see(t, f"tombol musik {k} sampai ke app", scroll=True)
    shot("h3-diterima"); check("notifikasi musik tampil", any("Berikutnya: sudah makan" in t for _, t in notifs()), str(notifs()))
    top(); tap("Berhenti"); time.sleep(1); check("berhenti: sesi musik dan notifikasinya hilang", "tes-band" not in sh("dumpsys media_session") and not any("Berikutnya" in t for _, t in notifs()))
    tap("Kirim", scroll=True); time.sleep(13); got = notifs(); print(got); check("dua notifikasi tes terkirim", any("Tes tombol" in t for _, t in got) and any(t == "Gowes Companion" for _, t in got))
    sh("cmd statusbar expand-notifications"); time.sleep(2); shot("h4-notifikasi")
    tap("Sudah minum"); time.sleep(2); shot("h5-setelah-balas"); check("balasan cepat menutup notifikasinya", not any(t == "Gowes Companion" for _, t in notifs()), str(notifs()))
    j = find("Tes tombol", tries=2); ys = center(j)[1] if j is not None else 0
    if find("Sudah makan", tries=1) is None:
        for e in sorted((n for n in nodes() if "Expand" in n.get("content-desc", "")), key=lambda n: abs(center(n)[1] - ys))[:1]: x, y = center(e); sh(f"input tap {x} {y}"); time.sleep(1.5)
    shot("h6-tombol"); tap("Sudah makan"); time.sleep(2); sh("cmd statusbar collapse"); time.sleep(1)
    see("Tombol Sudah makan", "tombol notifikasi sampai ke app", scroll=True); see("Balasan: Sudah minum", "balasan sampai ke app", scroll=True); shot("h7-hasil"); check("notifikasi yang dijawab hilang", not any("Tes " in t for _, t in notifs()), str(notifs()))
    ke("Hari Ini"); see("Mulai Ride", "tes tidak memulai atau mengubah ride")
elif PART == "tampilan5":
    grant(); restart(); time.sleep(3); sh(f"pm grant {PKG} android.permission.ACCESS_FINE_LOCATION"); sh(f"pm grant {PKG} android.permission.ACCESS_COARSE_LOCATION"); push("sentul.gpx", gpx()); ke("Rute"); tap("Impor file GPX"); pick("sentul.gpx"); tap("Hitung COT rute ini", scroll=True); time.sleep(1); back(); restart()
    sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4); lat = -6.2
    def down(): sh("input swipe 360 850 360 250 300"); time.sleep(1)
    def pages(name, n):
        for i in range(n): shot(f"{name}-{i}"); down()
    for tag, scale in (("a", "1.0"), ("b", "2.0")):
        k = 1 if tag == "a" else 2; sh(f"settings put system font_scale {scale}"); time.sleep(4); ke("Hari Ini"); top(); shot(f"{tag}-0-hari-ini"); hari_ini("Start"); time.sleep(2); pages(f"{tag}-1-start", 3 * k); back(); top()
        buka("Pelatih"); find("Target waktu per titik", tries=14, scroll=True); tap("Target waktu per titik"); time.sleep(1); pages(f"{tag}-2-titik", 3 * k); tap("Pakai di ride berikutnya", scroll=True, tries=10) if find("Pakai di ride berikutnya", tries=1) else (top(), tap("Pakai di ride berikutnya", scroll=True, tries=14)); ke("Hari Ini"); top(); shot(f"{tag}-2z-hari-ini-target"); ke("Riwayat"); tap("Ekspor/impor"); pages(f"{tag}-3-data", 2 * k); back(); ke("Hari Ini"); buka("Pengaturan"); shot(f"{tag}-4-pengaturan"); down(); shot(f"{tag}-4b-pengaturan"); ke("Lainnya"); shot(f"{tag}-4c-lainnya"); ke("Hari Ini"); top()
        adb("emu", "geo", "fix", "106.8", f"{lat:.6f}"); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(4)
        if tag == "a": tap("Catat jarak dengan GPS", scroll=True)
        time.sleep(5); top()
        for _ in range(5): lat += .006; adb("emu", "geo", "fix", "106.8", f"{lat:.6f}"); set_clock(int(sh("date +%s")) + 100); time.sleep(4.2)
        pages(f"{tag}-5-ride", 3 * k); top(); tap("Selesai"); last_button("Selesai ride"); time.sleep(2); tap("9 dari 10, habis-habisan", scroll=True, tries=14); tap("Punggung pegal", scroll=True, tries=14); top(); pages(f"{tag}-6-ringkasan", 3 * k); back(); top()
elif PART == "pandu":
    grant(); izin_lokasi(); restart(); os.makedirs("berkas", exist_ok=True)
    buka("Pengaturan"); tap("Suara petunjuk arah", scroll=True); time.sleep(6); n = find("Suara Bahasa Indonesia belum terpasang", exact=False, scroll=True, tries=3); print("suara:", teks()[:600]); check("tanpa suara Indonesia: ada penjelasan", n is not None); shot("f0-suara")
    push("belok.gpx", belok_gpx()); ke("Rute"); shot("f1-rute-kosong"); tap("Impor file GPX"); pick("belok.gpx"); see("Rute uji belok"); see("Ada 2 petunjuk belok", scroll=True); tap("Ada 2 petunjuk belok"); see("ditebak dari bentuk jalur GPX"); shot("f2-detail"); top()
    tap("Ikuti rute ini", scroll=True); time.sleep(1); see("Ikuti rute", "Hari Ini menampilkan rute yang dipilih", exact=True, scroll=True); shot("f3-hari-ini"); tap("Ikuti rute"); see("Dipandu begitu kamu tekan Mulai Ride", scroll=True); shot("f4-dipilih"); back(); top()
    ke_posisi(*titik(-300, 0)); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(5); shot("f5-mulai"); jalan_ke((-300, 0), (-200, 0)); see("Panduan mulai begitu kamu sampai di rute"); see("lurus di depan"); shot("f6-menuju")
    jalan_ke((-100, 0), (0, 0), (0, 60), (0, 240)); see("Belok kanan", "belokan berikutnya tampil", exact=False); see("Sisa rute"); shot("f7-di-rute"); print(teks()[:500])
    jalan_ke((0, 480), (0, 720), (0, 960), (0, 1200)); check("belum ada peringatan 300 m sebelum belok", not any(c == "arah" for c, _ in notifs()), str(notifs()))
    jalan_ke((0, 1320), (0, 1380)); check("bersiap: notifikasi belok kanan dengan jarak", any(c == "arah" and re.match(r"Belok kanan, \d+ m$", t) for c, t in notifs()), str(notifs())); shot("f8-siap")
    jalan_ke((0, 1440), (0, 1480)); check("saat belok: notifikasi belok kanan", ("arah", "Belok kanan") in notifs(), str(notifs())); shot("f9-belok")
    jalan_ke((60, 1500), (240, 1500), (420, 1500)); see("Belok kiri", "belokan berikutnya jadi kiri", exact=False); jalan_ke((480, 1550), (490, 1610), (500, 1670), (500, 1730)); check("keluar rute: ada notifikasi", wait_notif("keluar_rute", "Keluar dari rute", 5), str(notifs())); see("Kamu keluar dari rute"); see("di belakang", "arah kembali ke rute"); shot("fa-keluar"); print(teks()[:400])
    jalan_ke((500, 1650), (500, 1560), (500, 1500), (560, 1500)); check("kembali ke rute: peringatan hilang", not any(c == "keluar_rute" for c, _ in notifs()), str(notifs())); see("Belok kiri", "panduan lanjut setelah kembali")
    jalan_ke((500, 1500), (430, 1500), (380, 1500), (300, 1500)); see("Putar balik", "arah terbalik ketahuan"); shot("fb-terbalik"); jalan_ke((380, 1500), (450, 1500), (560, 1500), (640, 1500))
    pid = sh(f"pidof {PKG}").strip(); sh("input keyevent 3"); time.sleep(1); sh(f"kill -9 {pid}"); time.sleep(3); launch(); time.sleep(5); jalan_ke((700, 1500), (760, 1500)); see("Belok kiri", "panduan lanjut setelah app dimatikan sistem"); shot("fc-lanjut")
    sh("input keyevent 26"); time.sleep(1); jalan_ke((880, 1500), (960, 1500)); check("layar mati: notifikasi belok kiri", ("arah", "Belok kiri") in notifs(), str(notifs())); sh("input keyevent 224"); time.sleep(1); shot("fd-layar-kunci"); sh("wm dismiss-keyguard"); launch()
    jalan_ke((1000, 1560), (1000, 1800)); see("Ikuti jalan sampai tujuan"); shot("fe-terakhir"); jalan_ke((1000, 2040), (1000, 2200), (1000, 2280)); check("sampai: notifikasi", wait_notif("arah", "Sampai tujuan", 5), str(notifs())); see("Rutenya selesai"); shot("ff-sampai")
    tap("Berhenti ikuti rute", scroll=True, tries=10); see("Petunjuk arahnya berhenti"); last_button("Berhenti"); time.sleep(1); check("panduan hilang", find("Rutenya selesai", tries=1) is None); top(); shot("fg-berhenti")
    tap("Selesai"); last_button("Selesai ride"); time.sleep(2); back(); time.sleep(1); top(); check("rute hanya berlaku untuk satu ride", find("Ikuti rute", tries=2) is None)
elif PART == "naik":
    grant(); restart(); print(sh(f"dumpsys package {PKG} | grep versionName")); push("belok.gpx", belok_gpx()); ke("Rute"); tap("Impor file GPX"); pick("belok.gpx"); see("Rute uji belok"); back()
    out = adb("install", "-r", "apk/app-debug.apk"); check("APK baru terpasang di atas 0.6.0", "Success" in out, out.strip()[-120:]); print(sh(f"dumpsys package {PKG} | grep versionName")); launch(); ke("Rute"); tap("Rute uji belok", exact=False)
    see("disimpan sebelum app bisa memandu", "rute lama: ada penjelasannya", scroll=True); shot("g0-rute-lama"); top(); tap("Rencana lengkap", scroll=True, tries=12); see("Grafik ketinggian hanya ada", "rute lama: rencana tetap terbuka", scroll=True); see("Yang perlu dibawa", scroll=True); shot("g1-rencana-lama"); back(); back(); tap("Impor file GPX"); pick("belok.gpx"); see("Ikuti rute ini", "rute yang diimpor ulang bisa diikuti", scroll=True)
elif PART == "peta":
    grant(); restart(); ke("Rute"); tap("Buat rute baru"); time.sleep(20); shot("p0-kota"); fill(0, "Stasiun%sBogor"); sh("input keyevent 66"); time.sleep(5); ketuk_hasil("Bogor"); time.sleep(20); shot("p1-dekat"); see("Buat rute")
elif PART == "tujuan":
    os.makedirs("berkas", exist_ok=True); grant(); restart(); adb("emu", "geo", "fix", "106.8272", "-6.1754"); ke("Rute"); tap("Buat rute baru"); time.sleep(12); shot("h0-peta"); print("log peta:", "\n".join([l for l in adb("logcat", "-d").splitlines() if re.search(r"Mbgl|maplibre", l, re.I)][-40:])); see("Ketuk tujuanmu di peta"); check("peta termuat", find("Peta tidak bisa dimuat", exact=False, tries=1) is None)
    fill(0, "Stasiun%sBogor"); sh("input keyevent 66"); time.sleep(5); shot("h1-hasil"); hit = [n.get("text") for n in nodes() if "Bogor" in n.get("text", "") and n.get("class") == "android.widget.TextView"]; print(hit); check("tempat ketemu", bool(hit)); ketuk_hasil("Bogor"); time.sleep(6); shot("h2-dipilih")
    tap("Buat rute"); time.sleep(1); shot("h3-izin"); tap("While using the app"); n = find(" MB", exact=False, tries=30); print(n is not None and n.get("text")); check("ukuran unduhan disebut dulu", n is not None and re.fullmatch(r"Unduh \d+ MB", n.get("text")) is not None); shot("h4-unduh"); t0 = time.time(); tap(" MB", exact=False); shot("h5-mengunduh")
    n = find("Total tanjakan", tries=60); print("unduh dan hitung", round(time.time() - t0), "detik"); check("rute jadi dan detailnya terbuka", n is not None); shot("h6-rute"); name, km, line, turns = rute_tersimpan(); print(name, km, len(line), turns[:200]); check("jarak masuk akal", 45 < km < 75, str(km)); check("belokan dari data jalan", len(turns.split(";")) > 10)
    check("berangkat dari posisi HP", abs(line[0][0] + 6.1754) < .003 and abs(line[0][1] - 106.8272) < .003, str(line[0])); find("petunjuk belok", exact=False, scroll=True); tap("petunjuk belok", exact=False); see("app menghitung rute baru sendiri", scroll=True); shot("h7-detail"); top(); internet(False)
    tap("Ikuti rute ini", scroll=True); time.sleep(1); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(4)
    d = lambda a, b: math.hypot((a[0] - b[0]) * 111195, (a[1] - b[1]) * 110545)
    pos, along = [line[0]], 0
    for a, b in zip(line, line[1:]):
        if d(pos[-1], b) >= 60: pos.append(b)
        if len(pos) > 9: break
    for q in pos: ke_posisi(*q)
    shot("h8-ride"); print(teks()[:500]); see("Sisa rute", "dipandu di rute hasil hitungan"); a, b = pos[-2], pos[-1]; k = d(a, b); ux, uy = (b[1] - a[1]) / k, (b[0] - a[0]) / k
    for i in range(1, 12):
        q = (b[0] + (ux * 45 * i) , b[1] - (uy * 45 * i)); ke_posisi(*q)
        if any("Rute baru" in t for _, t in notifs()): break
    print(notifs()); check("keluar rute: rute baru dihitung sendiri tanpa internet", wait_notif("arah", "Rute baru", 40), str(notifs())); time.sleep(4); shot("h9-rute-baru"); print(teks()[:500])
    tap("Selesai"); last_button("Selesai ride"); time.sleep(2); buka("Peta offline"); time.sleep(1); see("Banten, Jakarta, Jawa Barat", scroll=True); shot("ha-data-jalan")
    ke("Rute"); shot("hb-daftar-rute"); tap("Buat rute baru"); time.sleep(5); fill(0, "Bandung"); sh("input keyevent 66"); time.sleep(3); see("Tidak bisa mencari. Cek internet"); shot("hc-offline"); tap("Tutup"); sh(f"input tap {W//2} {H*45//100}"); time.sleep(2); see("Titik di peta", "tujuan dari ketukan di peta"); shot("hd-ketuk")
    tap("Dari posisi HP", exact=False); time.sleep(1); shot("he-pilihan"); find("Pilih jalan", scroll=True); shot("he2-pilihan-bawah"); last_button("Titik di peta"); see("Ketuk titik berangkatnya di peta", scroll=True); shot("hf-berangkat"); sh(f"input tap {W//3} {H*30//100}"); time.sleep(1); tap("Buat rute", scroll=True); n = find("Total tanjakan", tries=40); check("rute kedua dihitung tanpa internet", n is not None); shot("hg-rute-2"); print(rute_tersimpan()[:2])
elif PART == "luring":
    ke("Rute"); internet(False); tap("Buat rute baru"); check("tanpa internet dan tanpa unduhan: diberi tahu", tunggu("Peta tidak bisa dimuat", 25)); shot("k0-tanpa-peta"); internet(True); ke("Rute")
    buka("Peta offline"); time.sleep(1); shot("l00-awal"); n = find("Unduh semua", exact=False); print(n is not None and n.get("text")); check("ada tombol unduh semua dan ukurannya", n is not None and "GB" in n.get("text"))
    tombol("Maluku", "Unduh"); shot("l01-maluku"); check("satu daerah selesai diunduh", tunggu("Ada di HP", 90)); shot("l02-maluku-selesai"); print(isi_peta()); check("ukuran file Maluku pas", lengkap().get("maluku") == UKURAN["maluku"], str(isi_peta()))
    if "maluku" not in lengkap(): sys.exit("unduhan pertama gagal")
    top(); tap("Unduh sisanya", exact=False); time.sleep(1); shot("l03-tanya"); tap("Unduh"); time.sleep(3); shot("l04-mengunduh"); print(teks()[:300], notifs()); check("ada notifikasi unduhan", any(c == "unduhan" for c, _ in notifs()), str(notifs()))
    a = sum(isi_peta().values()); sh("input keyevent 3"); time.sleep(1); sh("input keyevent 223"); time.sleep(5); b = sum(isi_peta().values()); print("byte sebelum dan sesudah layar mati", a, b); check("tetap mengunduh saat layar mati", b > a); sh("input keyevent 224"); time.sleep(1); sh("input keyevent 82"); time.sleep(1); launch(); shot("l05-kembali")
    if find("Batal", tries=2) is not None: tap("Batal"); time.sleep(2); shot("l06-batal"); a = sum(isi_peta().values()); time.sleep(3); check("Batal menghentikan unduhan", sum(isi_peta().values()) == a); print(isi_peta()); check("notifikasi unduhan hilang", not any(c == "unduhan" for c, _ in notifs()), str(notifs())); find("Belum lengkap", exact=False, scroll=True); shot("l07-belum-lengkap"); top()
    else: check("sempat dibatalkan", False, teks()[:200])
    tap("Unduh sisanya", exact=False); tap("Unduh"); time.sleep(2); sh("cmd connectivity airplane-mode enable"); check("internet putus: diberi tahu", tunggu("Unduhan terputus", 90)); shot("l08-putus"); print(isi_peta(), notifs()); c = sum(isi_peta().values()); internet(True)
    tap("Unduh sisanya", exact=False); tap("Unduh"); time.sleep(3); print("lanjut dari", c, "sekarang", sum(isi_peta().values())); check("dilanjutkan, bukan diulang", sum(isi_peta().values()) >= c)
    t0 = time.time(); check("semua daerah selesai", tunggu("Semua daerah sudah ada di HP", 600)); print("sisa unduhan", round(time.time() - t0), "detik"); time.sleep(1); shot("l09-semua"); print(isi_peta()); check("semua ukuran file pas", lengkap() == UKURAN, str(lengkap())); down(); shot("l10-semua-bawah")
    lama = [k for k in isi_peta() if k.startswith("maluku")]; tombol("Maluku", "Perbarui"); time.sleep(1); shot("l12-perbarui"); print(teks()[-200:])
    for _ in range(40):
        if find("Mengunduh", exact=False, tries=1) is None and find("Menghubungi", exact=False, tries=1) is None: break
        time.sleep(2)
    baru = [k for k in isi_peta() if k.startswith("maluku")]; print(lama, baru); check("Perbarui mengganti filenya", len(baru) == 1 and baru != lama and lengkap()["maluku"] == UKURAN["maluku"]); internet(False)
    tombol("Maluku", "Hapus"); time.sleep(1); shot("l11-hapus"); tap("Hapus"); time.sleep(2); check("Maluku terhapus", "maluku" not in lengkap(), str(lengkap()))
    adb("emu", "geo", "fix", "106.8272", "-6.1754"); ke("Rute"); tap("Buat rute baru"); time.sleep(12); shot("m0-peta-offline"); catatan(); check("peta termuat tanpa internet", find("Peta tidak bisa dimuat", exact=False, tries=1) is None)
    sh(f"input swipe {W//2} {H*40//100} {W//2} {H*55//100} 300"); time.sleep(4); shot("m1-geser"); sh(f"input tap {W//2} {H*45//100}"); time.sleep(2); tap("Buat rute"); check("rute dihitung tanpa internet", find("Total tanjakan", tries=60) is not None); shot("m2-rute"); print(rute_tersimpan()[:2])
    tap("Ikuti rute ini", scroll=True); time.sleep(1); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(4); line = rute_tersimpan()[2]
    d = lambda a, b: math.hypot((a[0] - b[0]) * 111195, (a[1] - b[1]) * 110545)
    pos = [line[0]]
    for a, b in zip(line, line[1:]):
        if d(pos[-1], b) >= 40: pos.append(b)
        if len(pos) > 14: break
    for q in pos[:6]: ke_posisi(*q)
    shot("n0-ride"); tap("Lihat peta"); time.sleep(8); shot("n1-peta-ride"); catatan()
    for i, q in enumerate(pos[6:]): ke_posisi(*q)
    time.sleep(1); shot("n2-jalan"); tap("Perkecil peta"); tap("Perkecil peta"); time.sleep(3); shot("n3-kecil"); tap("Perbesar peta"); tap("Perbesar peta"); tap("Perbesar peta"); time.sleep(3); shot("n4-besar")
    a = find("Tutup peta"); down(); shot("n5-gulir"); check("layar tetap bisa digulir dari peta", find("Tutup peta", tries=1) is None or center(find("Tutup peta"))[1] < center(a)[1]); top()
    ke_posisi(-3.695, 128.18); ke_posisi(-3.696, 128.181); time.sleep(2); see("Peta Maluku belum ada di HP"); shot("n6-belum-ada"); see("Unduh peta offline"); tap("Tutup peta"); time.sleep(1); shot("n7-tutup")
elif PART == "luring3":
    print(sh("dumpsys SurfaceFlinger | grep GLES")); buka("Peta offline"); tombol("Jawa", "Unduh"); t0 = time.time(); check("Jawa selesai", tunggu("Ada di HP", 480), teks()[:200]); print("unduh Jawa", round(time.time() - t0), "detik"); ke("Rute"); tap("Impor file GPX", scroll=True); pick("belok.gpx"); back(); ke("Rute"); tap("Buat rute baru"); time.sleep(12); shot("z0-peta"); back()
    ke("Rute"); tap("Rute uji belok", exact=False, scroll=True); tap("Ikuti rute ini", scroll=True, tries=12); time.sleep(1); top(); ke_posisi(*titik(0, -200)); tap("Mulai Ride", scroll=True); tap("Tetap mulai"); time.sleep(4); jalan_ke((0, 0), (0, 240)); tap("Lihat peta", scroll=True); time.sleep(5); shot("z1-ride"); jalan_ke((0, 480), (0, 900), (0, 1200), (0, 1480), (200, 1500), (400, 1500)); time.sleep(2); shot("z2-belok"); catatan()
    tap("Selesai"); last_button("Selesai ride"); time.sleep(2); back(); ke("Hari Ini"); top(); tap("Mulai Ride", scroll=True); tap("Tetap mulai"); time.sleep(3)
    if find("Catat jarak dengan GPS", tries=2, scroll=True): tap("Catat jarak dengan GPS")
    ke_posisi(*titik(0, 0)); ke_posisi(*titik(0, 100)); ke_posisi(*titik(0, 200)); top(); shot("z3-tanpa-rute"); tap("Lihat peta", scroll=True); time.sleep(5); shot("z4-peta-tanpa-rute"); see("Tutup peta", "peta tanpa rute langsung terlihat")
elif PART == "luring2":
    sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4)
    def miring(name): sh("wm size 1440x720"); time.sleep(6); shot(name); sh("wm size 720x1440"); time.sleep(4)
    buka("Peta offline"); tombol("Jawa", "Unduh"); t0 = time.time(); check("Jawa selesai", tunggu("Ada di HP", 480), teks()[:200]); print("unduh Jawa", round(time.time() - t0), "detik"); lengkap() or sys.exit("unduhan pertama gagal"); ke("Rute"); tap("Impor file GPX", scroll=True); pick("belok.gpx"); back()
    for tag, scale in (("a", "1.0"), ("b", "2.0")):
        sh(f"settings put system font_scale {scale}"); time.sleep(4); ke("Lainnya"); shot(f"{tag}-0-lainnya"); buka("Peta offline"); time.sleep(1); shot(f"{tag}-1-peta-offline"); down(); shot(f"{tag}-2-bawah"); down(); shot(f"{tag}-3-bawah"); top(); tap("Unduh sisanya", exact=False, scroll=True); time.sleep(1); shot(f"{tag}-4-tanya"); tap("Batal"); miring(f"{tag}-5-miring")
        tombol("Maluku", "Unduh"); top(); shot(f"{tag}-6-unduh"); tunggu("Unduh sisanya", 60); ke("Rute"); tap("Rute uji belok", exact=False, scroll=True); tap("Ikuti rute ini", scroll=True, tries=12); time.sleep(1); top()
        ke_posisi(*titik(0, -200)); tap("Mulai Ride", scroll=True); tap("Tetap mulai"); time.sleep(4); jalan_ke((0, 0), (0, 240), (0, 480)); tap("Lihat peta", scroll=True); jalan_ke((0, 720), (0, 900)); time.sleep(4); shot(f"{tag}-7-ride"); down(); shot(f"{tag}-8-ride-bawah"); miring(f"{tag}-9-ride-miring"); top()
        ke_posisi(-3.695, 128.18) if False else jalan_ke((0, 1200), (0, 1480), (200, 1500), (400, 1500)); find("Tutup peta", scroll=True); shot(f"{tag}-c-belok"); tap("Selesai"); last_button("Selesai ride"); time.sleep(2); back(); ke("Lainnya"); buka("Peta offline"); tombol("Maluku", "Hapus"); tap("Hapus"); time.sleep(1); ke("Hari Ini")
elif PART == "tampilan6":
    os.makedirs("berkas", exist_ok=True); grant(); izin_lokasi(); push("belok.gpx", belok_gpx()); restart(); sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4)
    def down(): sh("input swipe 360 850 360 250 300"); time.sleep(1)
    def miring(name):
        sh("wm size 1440x720"); time.sleep(5); shot(name); sh("wm size 720x1440"); time.sleep(4)
    ke("Rute"); tap("Impor file GPX", scroll=True); pick("belok.gpx"); back()
    for tag, scale in (("a", "1.0"), ("b", "2.0")):
        sh(f"settings put system font_scale {scale}"); time.sleep(4); ke("Rute"); shot(f"{tag}-0-rute"); tap("Buat rute baru"); time.sleep(8); shot(f"{tag}-1-peta"); sh(f"input tap 360 700"); time.sleep(2); shot(f"{tag}-2-tujuan"); tap("Dari posisi HP", exact=False); time.sleep(1); shot(f"{tag}-3-pilihan"); miring(f"{tag}-4-miring")
        fill(0, "Monas"); sh("input keyevent 66"); time.sleep(5); shot(f"{tag}-5-cari"); tap("Tutup"); hide_keyboard(); tap("Buat rute", scroll=True); find("Unduh", exact=False, tries=15); shot(f"{tag}-6-unduh"); back()
        ke("Rute"); tap("Rute uji belok", exact=False, scroll=True); shot(f"{tag}-7-detail"); down(); shot(f"{tag}-8-detail-bawah"); tap("Ikuti rute ini", scroll=True) if find("Ikuti rute ini", tries=2) else (top(), tap("Ikuti rute ini", scroll=True)); time.sleep(1); down(); shot(f"{tag}-9-hari-ini"); top()
        ke_posisi(*titik(0, -200)); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(4); jalan_ke((0, 0), (0, 240), (0, 480), (0, 720)); shot(f"{tag}-a-ride"); miring(f"{tag}-b-ride-miring"); jalan_ke((0, 780)); down(); shot(f"{tag}-c-ride-bawah"); top(); jalan_ke((60, 800), (120, 800), (180, 800), (240, 800)); shot(f"{tag}-d-keluar"); forward(31); jalan_ke((250, 800)); shot(f"{tag}-e-makan"); tap("Selesai"); last_button("Selesai ride"); time.sleep(2); back(); ke("Hari Ini"); buka("Pengaturan"); find("Suara petunjuk arah", scroll=True, tries=12); down(); shot(f"{tag}-f-pengaturan"); ke("Hari Ini")
elif PART == "ekspor":
    grant(); izin_lokasi(); restart(); os.makedirs("berkas", exist_ok=True); ke_posisi(*titik(0, 0)); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(3); tap("Catat jarak dengan GPS", scroll=True); time.sleep(4); ke_posisi(*titik(0, 0))
    for i in range(1, 21): ke_posisi(*titik(0, 150 * i), detik=25)
    shot("a0-ride"); tap("Selesai"); last_button("Selesai ride"); time.sleep(2); tap("Ekspor ke GPX", scroll=True, tries=12); time.sleep(3); shot("a1-simpan"); nama = next((n.get("text") for n in nodes() if n.get("text", "").endswith(".gpx")), "?"); print(nama); tap("Save"); time.sleep(3); see("GPX tersimpan", scroll=True); shot("a2-tersimpan")
    raw = subprocess.run(["adb", "exec-out", "cat", f"/sdcard/Download/{nama}"], capture_output=True).stdout; print(raw[:700].decode()); ns = {"g": "http://www.topografix.com/GPX/1/1"}; pts = ET.fromstring(raw).findall(".//g:trkpt", ns)
    q = [(float(p.get("lat")), float(p.get("lon"))) for p in pts]; t = [p.find("g:time", ns).text for p in pts]; km = sum(math.hypot((a[0] - b[0]) * 111.195, (a[1] - b[1]) * 110.545) for a, b in zip(q, q[1:])); print(len(q), km, t[:2], t[-1:])
    check("GPX berisi jalur 3 km", len(q) >= 18 and abs(km - 3) < .2, f"{len(q)} titik {km}"); check("tiap titik punya jam yang naik terus", all(t) and t == sorted(t) and t[0] < t[-1]); lama = (datetime.fromisoformat(t[-1].replace("Z", "+00:00")) - datetime.fromisoformat(t[0].replace("Z", "+00:00"))).total_seconds(); print("detik:", lama); check("lama rekaman wajar", 480 <= lama <= 800, str(lama))
    sh(f"content call --uri content://media --method scan_file --arg /sdcard/Download/{nama}"); ke("Rute"); tap("Impor file GPX"); pick(nama); see("Ikuti rute ini", "hasil ekspor bisa dibaca lagi sebagai rute", scroll=True); shot("a3-jadi-rute")
elif PART == "detak":
    os.makedirs("berkas", exist_ok=True); bpm = lambda n: open("berkas/bpm", "w").write(str(n)); bpm(128)
    grant(); restart(); print("bluetooth:", sh("settings get global bluetooth_on"), sh("pm list features | grep -i bluetooth")); print(subprocess.run("cat $XDG_RUNTIME_DIR/netsim.ini /tmp/netsim.ini $TMPDIR/netsim.ini; ls /tmp | head -40", shell=True, capture_output=True, text=True))
    buka("Huawei Band"); tap("Detak jantung", scroll=True); time.sleep(1); shot("b0-awal"); see("Cari band", scroll=True); tap("Cari band"); time.sleep(2); shot("b1-izin"); tap("t allow", exact=False); time.sleep(1); see("Buka pengaturan app", "izin ditolak: ada penjelasannya", scroll=True); shot("b2-ditolak")
    tap("Cari band", scroll=True); time.sleep(2); tap("Allow"); time.sleep(3); shot("b3-mencari")
    if find("Allow", tries=1) is not None: tap("Allow"); time.sleep(3)
    see("Yang ditemukan", scroll=True); log = open("hasil/band.txt", "w"); band = subprocess.Popen([sys.executable, "ci/band.py"], stdout=log, stderr=subprocess.STDOUT); n = find("HUAWEI Band Uji", tries=25); shot("b4-ketemu"); print(open("hasil/band.txt").read()[-1500:]); check("band tiruan ketemu", n is not None)
    if n is not None:
        see("Sedang menyiarkan detak jantung"); tap("HUAWEI Band Uji"); check("bpm terbaca di layar sambungan", find("128 bpm", tries=15) is not None, teks()[:300]); shot("b5-tersambung"); ke("Hari Ini"); top(); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(8); check("bpm tampil di layar ride", find("128", exact=False, scroll=True) is not None, teks()[:400]); shot("b6-ride")
        bpm(171); time.sleep(5); check("bpm berubah ikut band", find("171", exact=False, tries=4) is not None, teks()[:400]); shot("b7-tinggi"); time.sleep(200); print(notifs()); check("tiga menit di atas Zona 2: diingatkan", any(c == "detak" for c, _ in notifs()), str(notifs()))
        band.terminate(); time.sleep(25); shot("b8-putus"); print(teks()[:500]); check("band hilang: angka lama tidak ditampilkan terus", find("171 bpm", tries=1) is None)
        bpm(133); band = subprocess.Popen([sys.executable, "ci/band.py"], stdout=log, stderr=subprocess.STDOUT); check("tersambung lagi sendiri", find("133", exact=False, tries=60) is not None, teks()[:300]); shot("b9-lagi"); tap("Selesai"); last_button("Selesai ride"); time.sleep(2); see("Detak jantung dari band", scroll=True); shot("ba-ringkasan"); print(teks()[:900])
    band.terminate()
elif PART in ("memutar", "tampilan7"):
    import gzip
    os.makedirs("berkas", exist_ok=True); grant(); izin_lokasi(); internet(True); restart(); d = lambda a, b: math.hypot((a[0] - b[0]) * 111195, (a[1] - b[1]) * 110545)
    def rute(tabel="routes", urut="id"):
        import sqlite3
        for x in ("gowes.db", "gowes.db-wal"): adb("pull", f"/data/data/{PKG}/databases/{x}", "berkas/" + x)
        r = sqlite3.connect("berkas/gowes.db").execute(f"SELECT name, distanceKm, line, turns, rejoin, destLat FROM {tabel} ORDER BY {urut} DESC LIMIT 1").fetchone()
        return r[0], r[1], [tuple(int(v) / 1e5 for v in q.split(",")) for q in r[2].split(";")], r[3], r[4], r[5]
    def tunggu_rute(detik):
        t0 = time.time()
        while time.time() - t0 < detik:
            if find("Total tanjakan", tries=1) is not None: return round(time.time() - t0)
            time.sleep(1)
        shot("tidak-jadi"); print(teks()[:600]); return None
    def unduh():
        n = find(" MB", exact=False, tries=30); print(n is not None and n.get("text")); tap(" MB", exact=False, scroll=True)
    def lintasan(line, jarak, sampai):
        pos = [line[0]]
        for a, b in zip(line, line[1:]):
            if d(pos[-1], b) >= jarak: pos.append(b)
            if len(pos) >= sampai: break
        return pos
    adb("emu", "geo", "fix", "106.8272", "-6.1754")
    if PART == "memutar":
        ke("Rute"); tap("Buat rute baru"); time.sleep(4); tap("Memutar"); see("40 km"); tap("Kurangi jarak"); tap("Kurangi jarak"); see("30 km", exact=True); shot("c0-memutar"); tap("arah bebas", exact=False); time.sleep(1); tap("Selatan", scroll=True); see("ke selatan"); shot("c1-pilihan"); tap("Buat rute memutar", scroll=True); unduh(); lama = tunggu_rute(300); print("unduh dan hitung:", lama, "detik"); check("rute memutar jadi", lama is not None); shot("c2-hasil")
        name, km, line, turns, rejoin, dest = rute(); ruas = [tuple(sorted(x)) for x in zip(line, line[1:])]; ulang = sum(d(*x) for x in ruas if ruas.count(x) > 1) / 2000 / km if len(ruas) < 8000 else -1; print(name, km, len(line), rejoin, dest, "bagian diulang", ulang)
        check("jaraknya sekitar 30 km", 24 <= km <= 36, str(km)); check("kembali ke titik berangkat", d(line[0], line[-1]) < 60, str((line[0], line[-1]))); check("condong ke selatan", min(p[0] for p in line) < line[0][0] - .02 and line[0][0] + .03 > max(p[0] for p in line), str((min(p[0] for p in line), max(p[0] for p in line)))); check("nama rute menyebut jarak dan arah", re.match(r"Memutar \d+ km ke selatan$", name) is not None, name); check("tidak banyak jalan yang diulang", ulang < .3, str(ulang))
        # Angin dibandingkan dengan hitungan sendiri dari Open-Meteo
        n = next((n for n in nodes() if re.match(r"Berangkat .*pulang", n.get("text", ""))), None) or find("Berangkat", exact=False, scroll=True); teks_angin = n.get("text") if n is not None else ""; print(teks_angin); check("angin berangkat dan pulang tampil", "pulang" in teks_angin)
        if n is not None:
            sh(f"input swipe {W//2} {H*60//100} {W//2} {H*40//100} 500"); time.sleep(1); tap(teks_angin); time.sleep(1); shot("c3-angin"); isi_angin = teks(); m = re.search(r"jam (\d\d)\.(\d\d) di ([\d,]+) km/jam", isi_angin); print(m and m.group()); w = json_get("https://api.open-meteo.com/v1/forecast?latitude=-6.21462&longitude=106.84513&forecast_days=3&timeformat=unixtime&timezone=GMT&hourly=wind_speed_10m,wind_direction_10m")["hourly"]
            now = int(sh("date +%s")); wib = (now + 25200) // 86400 * 86400 - 25200 + int(m.group(1)) * 3600 + int(m.group(2)) * 60; mulai = wib if wib > now else wib + 86400; v = float(m.group(3).replace(",", ".")); total = sum(d(a, b) for a, b in zip(line, line[1:])); jumlah = [0, 0]; jalan = 0
            for a, b in zip(line, line[1:]):
                x = d(a, b); i = int((mulai + (jalan + x / 2) / 1000 / v * 3600 - w["time"][0]) // 3600); arah = math.degrees(math.atan2((b[1] - a[1]) * math.cos(math.radians(a[0])), b[0] - a[0])); jumlah[0 if jalan + x / 2 < total / 2 else 1] += x * w["wind_speed_10m"][i] * math.cos(math.radians(w["wind_direction_10m"][i] - arah)); jalan += x
            acuan = [round(j / (total / 2)) for j in jumlah]; got = [0 if "tidak terasa" in x else int(re.search(r"\d+", x).group()) * (-1 if "didorong" in x else 1) for x in teks_angin.split(", pulang")]; print("angin app", got, "acuan", acuan); check("angin sama dengan hitungan sendiri", all(abs(g - a) <= 1 or (g == 0 and abs(a) <= 5) for g, a in zip(got, acuan)), f"{got} {acuan}")
        # Tempat singgah dibandingkan dengan pencarian lurus tanpa kotak
        tap("Cari tempat singgah di rute ini", scroll=True); singgah = next((n.get("text") for _ in range(30) for n in nodes() if re.match(r"\d+ minimarket, ", n.get("text") or "")), ""); print(singgah); check("tempat singgah tampil setelah diunduh", bool(singgah)); shot("c4-singgah")
        adb("pull", f"/data/data/{PKG}/files/peta/singgah.csv.gz", "berkas/singgah.csv.gz"); rows = [r.split(",", 3) for r in gzip.open("berkas/singgah.csv.gz", "rt", encoding="utf8").read().splitlines()]; lat, lon = [p[0] for p in line], [p[1] for p in line]
        def jarak(p):
            best = 9e9
            for a, b in zip(line, line[1:]):
                ax, ay, bx, by = (a[1] - p[1]) * 110545, (a[0] - p[0]) * 111195, (b[1] - p[1]) * 110545, (b[0] - p[0]) * 111195; dx, dy = bx - ax, by - ay; l = dx * dx + dy * dy; t = max(0, min(1, -(ax * dx + ay * dy) / l)) if l else 0; best = min(best, math.hypot(ax + dx * t, ay + dy * t))
            return best
        dekat = [(k, (int(a) / 1e5, int(o) / 1e5), nm) for k, a, o, nm in rows if min(lat) - .002 < int(a) / 1e5 < max(lat) + .002 and min(lon) - .002 < int(o) / 1e5 < max(lon) + .002]; kena = [x for x in dekat if jarak(x[1]) <= 150]; acuan = {k: sum(x[0] == k for x in kena) for k in "mjsbwh"}; got = dict(zip("mjsbwh", map(int, re.findall(r"\d+", singgah)))); print("singgah app", got, "acuan", acuan); check("jumlah tempat singgah cocok", all(acuan[k] * .98 - 1 <= got.get(k, -1) <= acuan[k] * 1.4 + 1 for k in "mjsbwh"), f"{got} {acuan}")
        if singgah: tap(singgah); time.sleep(1); see("Terjauh", scroll=True); shot("c5-singgah-buka")
        internet(False); top(); tap("Ikuti rute ini", scroll=True, tries=10); time.sleep(1); tap("Mulai Ride"); tap("Tetap mulai"); time.sleep(4); pos = lintasan(line, 60, 9)
        for q in pos: ke_posisi(*q)
        see("Sisa rute", "dipandu di rute memutar, tidak langsung dianggap sampai"); shot("d0-ride"); see("Di depan", "tempat singgah di depan tampil", scroll=True); down = lambda: sh(f"input swipe {W//2} {H*60//100} {W//2} {H*35//100} 300"); down(); time.sleep(1); shot("d1-depan"); print(teks()[-700:]); top()
        a, b = pos[-2], pos[-1]; k = d(a, b); ux, uy = (b[1] - a[1]) / k, (b[0] - a[0]) / k
        for i in range(1, 12):
            ke_posisi(b[0] + ux * 45 * i, b[1] - uy * 45 * i)
            if any("Jalan kembali" in t for _, t in notifs()): break
        check("keluar rute: dicarikan jalan kembali tanpa internet", wait_notif("arah", "Jalan kembali ke rute", 40), str(notifs())); time.sleep(4); shot("d2-kembali"); g = rute("guides", "rideId"); print(g[1], len(g[2]), g[4]); check("sisa rute memutar tetap dijalani", g[1] > km * .85 and d(g[2][-1], line[-1]) < 60, f"{g[1]} dari {km}"); print(teks()[:400])
        tap("Selesai"); last_button("Selesai ride"); time.sleep(2); ke("Rute"); tap("Buat rute baru"); time.sleep(4); sh(f"input tap {W//2} {H*40//100}"); time.sleep(2); see("Titik di peta", "tujuan dari ketukan di peta"); tap("Dari posisi HP", exact=False); time.sleep(1); shot("e0-pilihan"); tap("Tambah titik", scroll=True); see("Ketuk titik yang mau dilewati"); shot("e1-tambah"); sh(f"input tap {W*3//4} {H*30//100}"); time.sleep(2); see("lewat 1 titik"); shot("e2-satu-titik"); tap("lewat 1 titik", exact=False); time.sleep(1); tap("Lewat jalan lain", scroll=True); time.sleep(1); see("pulang pergi"); shot("e3-pulang"); tap("Buat rute", scroll=True); lama = tunggu_rute(120); print("lewat titik dan pulang:", lama, "detik"); check("rute lewat titik dan pulang jadi tanpa internet", lama is not None); shot("e4-hasil")
        r = rute(); ruas = [tuple(sorted(x)) for x in zip(r[2], r[2][1:])]; hitung = {}
        for x in ruas: hitung[x] = hitung.get(x, 0) + 1
        ulang = sum(d(*x) * (c - 1) for x, c in hitung.items()) / 1000 / r[1]; print(r[0], r[1], r[4], r[5], "diulang", ulang); check("nama, awal, dan akhir benar", r[0] == "Ke Titik di peta lewat 1 titik, pulang pergi" and d(r[2][0], r[2][-1]) < 60 and r[4] == 1 and r[5] is None, str(r[:2])); check("pulangnya lewat jalan yang berbeda", ulang < .35, str(ulang)); back(); time.sleep(2); see("lewat 1 titik", "kembali dari hasil: pilihannya masih ada"); shot("e5-kembali"); ke("Hari Ini")
    else:
        push("belok.gpx", belok_gpx()); sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4)
        def down(): sh("input swipe 360 1150 360 750 300"); time.sleep(1)
        def miring(name): sh("wm size 1440x720"); time.sleep(5); shot(name); sh("wm size 720x1440"); time.sleep(4)
        for tag, scale in (("a", "1.0"), ("b", "2.0")):
            sh(f"settings put system font_scale {scale}"); time.sleep(4); ke("Rute"); tap("Buat rute baru", scroll=True); time.sleep(6); shot(f"{tag}-0-awal"); sh(f"input tap 360 {420 if tag == 'a' else 640}"); time.sleep(2); shot(f"{tag}-1-tujuan"); tap("Dari posisi HP", exact=False, scroll=True); time.sleep(1); shot(f"{tag}-2-pilihan"); tap("Tambah titik", scroll=True); time.sleep(1); shot(f"{tag}-3-tambah"); sh(f"input tap 500 {480 if tag == 'a' else 560}"); time.sleep(2); tap("lewat 1 titik", exact=False, scroll=True); time.sleep(1); shot(f"{tag}-4-satu"); down(); shot(f"{tag}-5-satu-bawah")
            top(); [sh("input swipe 360 900 360 1300 200") for _ in range(5)]; tap("Memutar"); time.sleep(1); shot(f"{tag}-6-memutar"); tap("arah bebas", exact=False, scroll=True); time.sleep(1); shot(f"{tag}-7-arah"); down(); shot(f"{tag}-8-arah-bawah"); miring(f"{tag}-9-miring"); tap("Buat rute memutar", scroll=True, tries=12)
            if tag == "a": unduh(); time.sleep(3); shot(f"{tag}-a-unduh")
            else: time.sleep(1); shot(f"{tag}-a-menghitung")
            print(tag, "jadi dalam", tunggu_rute(300)); shot(f"{tag}-b-detail"); down(); down(); shot(f"{tag}-c-detail")
            if tag == "a": tap("Cari tempat singgah di rute ini", scroll=True); find(" minimarket, ", exact=False, tries=30)
            tap("Berangkat", exact=False, scroll=True); shot(f"{tag}-d-angin"); tap(" minimarket, ", exact=False, scroll=True); shot(f"{tag}-e-singgah"); down(); shot(f"{tag}-f-bawah"); line = rute()[2]; top(); tap("Ikuti rute ini", scroll=True, tries=12); time.sleep(1); top(); tap("Mulai Ride", scroll=True); tap("Tetap mulai"); time.sleep(4)
            for q in lintasan(line, 60, 5): ke_posisi(*q)
            shot(f"{tag}-g-ride"); find("Di depan", scroll=True); down(); shot(f"{tag}-h-depan"); down(); shot(f"{tag}-i-depan"); miring(f"{tag}-j-ride-miring"); top(); tap("Selesai"); last_button("Selesai ride"); time.sleep(2); find("Ekspor ke GPX", scroll=True, tries=14); shot(f"{tag}-k-ekspor"); back(); buka("Huawei Band"); tap("Detak jantung", scroll=True); time.sleep(1); shot(f"{tag}-l-detak"); down(); shot(f"{tag}-m-detak"); ke("Lainnya"); buka("Peta offline"); find("Tempat singgah", scroll=True, tries=14); shot(f"{tag}-n-offline"); ke("Hari Ini")
elif PART == "progres":
    BLITAR = "https://www.google.com/maps/dir/-6.1935,106.8231/Alun-Alun+Blitar,+Kota+Blitar/@-7.39,108.55,8z/data=!4m9!4m8!1m1!4e1!1m5!1m1!1s0x1:0x2!2m2!1d112.1609!2d-8.0983!3e0?entry=tts"
    BANDUNG = "https://www.google.com/maps/dir/-6.1935,106.8231/Alun-Alun+Bandung,+Kota+Bandung/@-6.55,107.2,10z/data=!4m9!4m8!1m1!4e1!1m5!1m1!1s0x1:0x2!2m2!1d107.6070!2d-6.9217!3e0?entry=tts"
    os.makedirs("berkas", exist_ok=True); grant(); izin_lokasi(); internet(True); restart(); sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4)
    def bagikan(isi): sh(f"am start -W -a android.intent.action.SEND -t text/plain -n {PKG}/.MainActivity --es android.intent.extra.TEXT '{isi}'"); time.sleep(4)
    def jumlah():
        import sqlite3
        for x in ("gowes.db", "gowes.db-wal"): adb("pull", f"/data/data/{PKG}/databases/{x}", "berkas/" + x)
        return sqlite3.connect("berkas/gowes.db").execute("SELECT count(*) FROM routes").fetchone()[0]
    def rekam(tag, detik=400, jeda=1.0, awal=None):
        # uiautomator menunggu layar diam, padahal angkanya berubah terus, jadi yang disimpan gambarnya
        awal, t0, i = jumlah() if awal is None else awal, time.time(), 0
        while time.time() - t0 < detik:
            shot(f"{tag}-{i:03d}-{round(time.time() - t0):03d}d"); i += 1; time.sleep(jeda)
            if jumlah() > awal: break
        lama = round(time.time() - t0); check(f"{tag}: rute jadi", jumlah() > awal, f"{lama} detik"); print(tag, lama, "detik", i, "gambar"); time.sleep(3); see("Total tanjakan", f"{tag}: pindah ke detail rute", scroll=True); ke("Hari Ini")
    bagikan(BLITAR); see("Alun-Alun Blitar", exact=True); tap("Buat rute", scroll=True); n = find(" MB", exact=False, tries=30); tap(" MB", exact=False, scroll=True); t0 = time.time()
    while time.time() - t0 < 200 and len([x for x in sh(f"ls /data/data/{PKG}/files/jalan /data/data/{PKG}/files/brouter 2>/dev/null; find /data/data/{PKG}/files -name '*.rd5'").splitlines() if x.endswith(".rd5")]) < 2: time.sleep(1)
    rekam("a-blitar")
    bagikan(BANDUNG); see("Alun-Alun Bandung", exact=True); tap("Dari titik di link", exact=False, scroll=True); time.sleep(1); tap("Lewat jalan lain", scroll=True); time.sleep(1); tap("Buat rute", scroll=True); rekam("b-pulang", jeda=.5)
    bagikan(BLITAR); see("Alun-Alun Blitar", exact=True); tap("Buat rute", scroll=True); time.sleep(12); shot("c-0-sebelum-batal"); sh(f"input tap {W//2} {H*805//1000}"); time.sleep(3); shot("c-1-batal"); check("batal di tengah: kembali ke tombol Buat rute", find("Buat rute", tries=3) is not None, teks()[:300]); time.sleep(3); sebelum = jumlah(); tap("Buat rute", scroll=True); time.sleep(.5); shot("c-2-mulai-lagi"); time.sleep(1); shot("c-3-mulai-lagi"); time.sleep(3); sh("wm size 1440x720"); time.sleep(3); shot("c-4-miring"); sh("wm size 720x1440"); time.sleep(3); shot("c-5-tegak"); rekam("c-lagi", jeda=2, awal=sebelum)
    sh("settings put system font_scale 2.0"); time.sleep(4); bagikan(BLITAR); see("Alun-Alun Blitar", exact=True); tap("Buat rute", scroll=True); rekam("d-besar", jeda=3); sh("settings put system font_scale 1.0"); time.sleep(3)
    ke("Rute"); tap("Buat rute baru", scroll=True); time.sleep(5); tap("Memutar"); time.sleep(1); tap("Dari posisi HP", exact=False, scroll=True); time.sleep(1); tap("Titik di peta", scroll=True); time.sleep(1); sh("input tap 360 420"); time.sleep(2); tap("Buat rute memutar", scroll=True); rekam("e-memutar", 120, jeda=.3)
    print("galat:", [l for l in adb("logcat", "-d").splitlines() if "FATAL" in l or "RoadRouter" in l][-10:])
elif PART in ("maps", "jauh"):
    import gzip
    BANDUNG = "https://www.google.com/maps/dir/-6.1935,106.8231/Alun-Alun+Bandung,+Kota+Bandung/@-6.55,107.2,10z/data=!4m9!4m8!1m1!4e1!1m5!1m1!1s0x1:0x2!2m2!1d107.6070!2d-6.9217!3e0?entry=tts"
    BLITAR = "https://www.google.com/maps/dir/-6.1935,106.8231/Alun-Alun+Blitar,+Kota+Blitar/@-7.39,108.55,8z/data=!4m9!4m8!1m1!4e1!1m5!1m1!1s0x1:0x2!2m2!1d112.1609!2d-8.0983!3e0?entry=tts"
    KAMPUS = "https://maps.app.goo.gl/yvfh18v6SN63ZHzY9" # tempat umum
    os.makedirs("berkas", exist_ok=True); grant(); izin_lokasi(); internet(True); restart()
    def bagikan(isi): print(sh(f"am start -W -a android.intent.action.SEND -t text/plain -n {PKG}/.MainActivity --es android.intent.extra.TEXT '{isi}'")[-200:]); time.sleep(3)
    def rute():
        import sqlite3
        for x in ("gowes.db", "gowes.db-wal"): adb("pull", f"/data/data/{PKG}/databases/{x}", "berkas/" + x)
        r = sqlite3.connect("berkas/gowes.db").execute("SELECT name, distanceKm, line, heights, gainM, rejoin, length(line) + length(points) + length(turns) + length(heights) FROM routes ORDER BY id DESC LIMIT 1").fetchone()
        return r[0], r[1], [tuple(int(v) / 1e5 for v in q.split(",")) for q in r[2].split(";")], *r[3:]
    def tunggu_rute(detik):
        t0 = time.time()
        while time.time() - t0 < detik:
            if find("Total tanjakan", tries=1) is not None: return round(time.time() - t0)
            time.sleep(1)
        shot("tidak-jadi"); print(teks()[:600]); return None
    def unduh():
        n = find(" MB", exact=False, tries=30); print(n is not None and n.get("text")); tap(" MB", exact=False, scroll=True)
    def pelan(): sh(f"input swipe {W//2} {H*70//100} {W//2} {H*30//100} 1200"); time.sleep(.6)
    def baca(maks=70):
        """Menggulir sampai bawah sambil mengumpulkan baris jadwal: jam, judul, keterangan."""
        baris, semua, lama = [], [], None
        for _ in range(maks):
            t = [n.get("text") for n in nodes() if n.get("text")]
            if t == lama: break
            lama = t; semua += [x for x in t if x not in semua]
            baris += [x for x in zip(t, t[1:], t[2:]) if re.fullmatch(r"\d\d\.\d\d", x[0]) and re.search(r"[Kk]m \d", x[2]) and x not in baris]
            pelan()
        # Jam dari pengaturan di atas jadwal bukan baris jadwal
        awal = next((i for i, b in enumerate(baris) if b[1] == "Berangkat"), 0)
        return baris[awal:], semua
    KM = lambda x: int(re.search(r"[Kk]m (\d+)", x).group(1))
    def menit(x): return sum(int(a) * (60 if b == "jam" else 1) for a, b in re.findall(r"(\d+) (jam|menit)", x))
    def periksa(baris, semua, line, km, gain):
        for b in baris: print("  ", *b, sep=" | ")
        kms = [KM(b[2]) for b in baris]; check("km di jadwal tidak pernah mundur", kms == sorted(kms) and kms[0] == 0 and abs(kms[-1] - km) <= 2, str(kms)); hari = []
        for b in baris:
            if b[1] == "Berangkat": hari.append([])
            hari[-1].append(int(b[0][:2]) * 60 + int(b[0][3:]))
        check("jam tiap hari selalu maju", all(h == sorted(h) for h in hari), str(hari)); print("hari:", len(hari), "berhenti:", len(baris) - 2 * len(hari))
        laju = float(re.search(r"([\d,]+) km/jam di jalan datar", " ".join(semua)).group(1).replace(",", ".")); gowes = next(menit(x) for x in semua if x.endswith("di atas sepeda")); acuan = (km + gain * .03) / laju * 60; print("gowes", gowes, "acuan", acuan); check("lama gowes sama dengan hitungan sendiri", abs(gowes - acuan) <= 3, f"{gowes} {acuan}")
        berhenti = next((menit(x) for x in semua if x.startswith("Ditambah")), 0); jumlah = sum(menit(b[1]) for b in baris if menit(b[1])); check("lama berhenti sama dengan jumlah di jadwal", berhenti == jumlah, f"{berhenti} {jumlah}")
        adb("pull", f"/data/data/{PKG}/files/peta/singgah.csv.gz", "berkas/singgah.csv.gz"); nama = {}
        for r in gzip.open("berkas/singgah.csv.gz", "rt", encoding="utf8").read().splitlines():
            k, a, o, n = r.split(",", 3); nama.setdefault(n, []).append((k, int(a) / 1e5, int(o) / 1e5))
        naik = [0]
        for a, b in zip(line, line[1:]): naik.append(naik[-1] + math.hypot((a[0] - b[0]) * 111.195, (a[1] - b[1]) * 111.195 * math.cos(math.radians(a[0]))))
        def ada(n, di, dekat=1200):
            for k, a, o in nama.get(n, []):
                for q, s in zip(line, naik):
                    if abs(s - di) <= 3 and math.hypot((q[0] - a) * 111195, (q[1] - o) * 110000) < dekat: return k
            return None
        salah, kode = [], []
        for _, judul, isi in baris:
            m = re.match(r"(.*?), (kiri jalan|kanan jalan|\d+ m di (?:kiri|kanan) rute), km (\d+)", isi)
            if m: k = ada(m.group(1), int(m.group(3))); kode.append(k); (k is None or ("Dzuhur" in judul or "Ashar" in judul or "Maghrib" in judul or "Isya" in judul) and k not in ("j", "w", "s")) and salah.append((judul, isi, k))
            m = re.search(r"km (\d+).*Makan di (.*)$", isi)
            if m and ada(m.group(2), int(m.group(1))) not in ("w", "m"): salah.append((judul, isi, "makan"))
            m = re.match(r"(.*?), (?:[\d,]+ k?m dari rute, )?km (\d+).*Pastikan dulu ada kamar", isi)
            if m and ada(m.group(1), int(m.group(2)), 6500) != "h": salah.append((judul, isi, "inap"))
        inap = [b for b in baris if b[1] == "Menginap"]; print("jenis tempat berhenti:", kode, "tanpa tempat:", sum("Tidak ada tempat" in b[2] for b in baris), "menginap tanpa penginapan:", sum("Tidak ada penginapan" in b[2] for b in inap), "dari", len(inap)); check("sebagian besar malam ada penginapannya", not inap or sum("Tidak ada penginapan" in b[2] for b in inap) <= len(inap) / 3); check("semua nama tempat memang ada di data dan di km itu", len(kode) > 0 and not salah, str(salah)[:600])
        return hari
    if PART == "maps":
        bagikan("Rute ke Alun-Alun Bandung " + BANDUNG); see("Alun-Alun Bandung", "link rute terbuka dari tombol Bagikan", exact=True); see("Dari titik di link"); time.sleep(6); shot("a0-link"); tap("Buat rute"); unduh(); lama = tunggu_rute(300); print("unduh dan hitung:", lama); check("rute dari link jadi", lama is not None); shot("a1-rute")
        name, km, line, heights, gain, rejoin, besar = rute(); print(name, km, len(line), heights[:80], gain, rejoin, besar); check("rute sesuai link", 130 < km < 200 and abs(line[-1][0] + 6.9217) < .01 and abs(line[-1][1] - 107.6070) < .01, str((km, line[-1]))); check("ketinggian tersimpan", len(heights) > 200 and gain is not None)
        tap("Rencana lengkap", scroll=True, tries=12); time.sleep(3); shot("a2-rencana"); pelan(); shot("a3-elevasi"); see("nama tempatnya kosong", "tanpa data singgah: diberi tahu", scroll=True); shot("a4-tanpa-data"); tap("Cari tempat singgah di rute ini", scroll=True); time.sleep(12); top(); top()
        baris, semua = baca(); hari = periksa(baris, semua, line, km, gain); check("rute 160 km dibagi beberapa hari", len(hari) >= 2); check("tidak ada tempat menginap yang kosong tanpa penjelasan", all("Pastikan dulu ada kamar" in b[2] or "cari dulu sebelum berangkat" in b[2] for b in baris if b[1] == "Menginap")); [print("  info:", x) for x in semua if re.match(r"Bekal|Km \d|Ban|Lampu|Baju|Jas|Power|Tanjakan", x)]
        top(); top()
        for i in range(8): shot(f"b{i}-jadwal"); pelan()
        top(); top(); tap("km/jam di jalan datar", exact=False, scroll=True); time.sleep(1); shot("c0-atur")
        for _ in range(8): tap("Tambah jarak sehari", scroll=True)
        shot("c1-160"); top(); b2, s2 = baca(); hari2 = periksa(b2, s2, line, km, gain); check("jarak sehari dinaikkan: harinya berkurang", len(hari2) < len(hari), f"{len(hari)} {len(hari2)}")
        ke("Hari Ini"); bagikan("BINUS " + KAMPUS); n = find("BINUS", exact=False, tries=12); check("link pendek terbuka", n is not None and "Google" not in n.get("text", ""), teks()[:300]); see("Dari posisi HP"); time.sleep(4); shot("d0-link-pendek")
        bagikan("https://maps.app.goo.gl/tidakAdaLinkSepertiIni"); time.sleep(5); shot("d1-link-mati"); print(teks()[:300]); check("link mati: ada penjelasannya", any(find(x, exact=False, tries=1) is not None for x in ("tidak berisi tujuan", "tidak bisa dibuka")))
        bagikan("https://www.google.com/maps/@-6.2,106.8,12z"); see("tidak berisi tujuan", "link tanpa tujuan: ada penjelasannya"); internet(False); bagikan(KAMPUS); see("Cek internet", "tanpa internet: diberi tahu"); shot("d2-offline"); internet(True); tap("Buka link lagi"); check("dicoba lagi setelah internet nyala", find("BINUS UNIVERSITY", exact=False, tries=12) is not None); ke("Hari Ini")
        bagikan("Stasiun Bogor"); time.sleep(4); check("teks biasa dipakai untuk mencari", any("Bogor" in n.get("text", "") and n.get("class") == "android.widget.TextView" for n in nodes())); shot("d3-teks"); ke("Hari Ini"); ke("Rute"); tap("Buat rute baru"); time.sleep(4); fill(0, KAMPUS); sh("input keyevent 66"); check("link yang ditempel di kolom cari terbuka", find("BINUS UNIVERSITY", exact=False, tries=12) is not None); shot("d4-tempel")
    else:
        sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4); print("heap:", sh("getprop dalvik.vm.heapgrowthlimit").strip(), sh("getprop dalvik.vm.heapsize").strip())
        def miring(name): sh("wm size 1440x720"); time.sleep(5); shot(name); sh("wm size 720x1440"); time.sleep(4)
        bagikan(BLITAR); see("Alun-Alun Blitar", exact=True); time.sleep(5); shot("a0-link"); tap("Buat rute", scroll=True); unduh(); lama = tunggu_rute(700); print("unduh dan hitung:", lama, "detik"); print(sh(f"dumpsys meminfo {PKG} | grep -E 'TOTAL|Dalvik Heap'")); check("rute 800 km jadi", lama is not None); shot("a1-rute")
        name, km, line, heights, gain, rejoin, besar = rute(); print(name, km, len(line), len(heights), gain, "rejoin", rejoin, "byte", besar); check("rute sampai Blitar", 700 < km < 950 and abs(line[-1][0] + 8.0983) < .01, str(km)); check("rute jauh dicarikan jalan kembali, bukan dihitung ulang", rejoin == 1); check("muat di satu baris database", besar < 1_500_000, str(besar))
        tap("Cari tempat singgah di rute ini", scroll=True, tries=12); t0 = time.time(); find(" minimarket, ", exact=False, tries=40, scroll=True); print("singgah", round(time.time() - t0)); shot("a2-singgah"); top(); tap("Rencana lengkap", scroll=True, tries=12); t0 = time.time(); find("hari perjalanan", exact=False, tries=60); print("rencana terbuka", round(time.time() - t0, 1), "detik"); shot("a3-rencana"); baris, semua = baca(150); hari = periksa(baris, semua, line, km, gain); check("dibagi 8 sampai 14 hari", 8 <= len(hari) <= 14, str(len(hari)))
        for tag, scale in (("b", "1.0"), ("c", "2.0")):
            sh(f"settings put system font_scale {scale}"); time.sleep(4); ke("Rute"); shot(f"{tag}-0-daftar"); tap("Ke Alun-Alun Blitar", exact=False, scroll=True); time.sleep(2); shot(f"{tag}-1-detail"); tap("Rencana lengkap", scroll=True, tries=14); time.sleep(3)
            for i in range(9 if tag == "b" else 14): shot(f"{tag}-2-{i:02d}"); pelan()
            top(); top(); miring(f"{tag}-3-miring"); top(); tap("km/jam di jalan datar", exact=False, scroll=True, tries=10); pelan(); shot(f"{tag}-4-atur"); tap("Tanggal", scroll=False) if find("Tanggal", tries=1) else None; time.sleep(1); shot(f"{tag}-5-tanggal"); back(); ke("Hari Ini"); bagikan(BLITAR); shot(f"{tag}-6-link"); miring(f"{tag}-7-link-miring"); ke("Hari Ini")
        sh("settings put system font_scale 1.0"); time.sleep(4); ke("Rute"); tap("Ke Alun-Alun Blitar", exact=False, scroll=True); tap("Ikuti rute ini", scroll=True, tries=12); time.sleep(1); ke_posisi(*line[0]); top(); tap("Mulai Ride", scroll=True); tap("Tetap mulai"); time.sleep(4); pos = [line[0]]
        for a, b in zip(line, line[1:]):
            if math.hypot((pos[-1][0] - b[0]) * 111195, (pos[-1][1] - b[1]) * 110545) >= 60: pos.append(b)
            if len(pos) > 7: break
        for q in pos: ke_posisi(*q)
        see("Sisa rute", "ride di rute 800 km tetap dipandu"); shot("d0-ride"); print(teks()[:400]); tap("Selesai"); last_button("Selesai ride")
elif PART in ("lihat", "lihat2", "lihat3"):
    AWAL = "https://www.google.com/maps/dir/-6.1935,106.8231/"
    BANDUNG = AWAL + "Alun-Alun+Bandung,+Kota+Bandung/@-6.55,107.2,10z/data=!4m9!4m8!1m1!4e1!1m5!1m1!1s0x1:0x2!2m2!1d107.6070!2d-6.9217!3e0?entry=tts"
    BLITAR = AWAL + "Alun-Alun+Blitar,+Kota+Blitar/@-7.39,108.55,8z/data=!4m9!4m8!1m1!4e1!1m5!1m1!1s0x1:0x2!2m2!1d112.1609!2d-8.0983!3e0?entry=tts"
    def buat(link, detik):
        sh(f"am start -W -a android.intent.action.SEND -t text/plain -n {PKG}/.MainActivity --es android.intent.extra.TEXT '{link}'"); time.sleep(4); tap("Buat rute", scroll=True); find(" MB", exact=False, tries=30); tap(" MB", exact=False, scroll=True); check("rute jadi", tunggu("Total tanjakan", detik))
    def posisi():
        """Nomor dan jumlah tempat dari panel, misalnya Hari 1, 3 dari 40."""
        m = re.search(r"(\d+) dari (\d+)", teks()); return (int(m.group(1)), int(m.group(2))) if m else (0, 0)
    def km_panel(): m = re.search(r"[Kk]m (\d+)", teks()); return int(m.group(1)) if m else None
    def kotak():
        n = next(n for n in nodes() if n.get("content-desc", "").startswith("Peta rute.")); return list(map(int, re.findall(r"\d+", n.get("bounds"))))
    def di_layar(line, p):
        """Letak titik di layar saat seluruh rute terlihat, dihitung terpisah dari app."""
        a, b, c, d = kotak(); dpi = int(re.findall(r"density: (\d+)", sh("wm density"))[-1]) / 160
        Y = lambda la: (1 - math.asinh(math.tan(math.radians(la))) / math.pi) / 2; X = lambda lo: lo / 360 + .5
        xs, ys = [X(q[1]) for q in line], [Y(q[0]) for q in line]
        skala = min(((c - a) / dpi - 64) / (max(xs) - min(xs)), ((d - b) / dpi - 64) / (max(ys) - min(ys)))
        return round((a + c) / 2 + (X(p[1]) - (max(xs) + min(xs)) / 2) * skala * dpi), round((b + d) / 2 + (Y(p[0]) - (max(ys) + min(ys)) / 2) * skala * dpi)
    def titik_km(line, km):
        s = 0
        for a, b in zip(line, line[1:]):
            s += math.hypot((a[0] - b[0]) * 111.195, (a[1] - b[1]) * 111.195 * math.cos(math.radians(a[0])))
            if s >= km: return b
        return line[-1]
    def galat(): print("galat:", [l for l in adb("logcat", "-d").splitlines() if re.search(r"FATAL|OutOfMemory", l) or (re.search(r"Mbgl|maplibre", l, re.I) and " E " in l)][-12:])
    if PART == "lihat":
        buat(BANDUNG, 300); time.sleep(3); shot("a0-detail"); check("tanpa peta offline: tombol Buka peta ada", find("Buka peta") is not None); tap("Cari tempat singgah di rute ini", scroll=True, tries=12); time.sleep(8); top(); top()
        name, km, line, _ = rute_tersimpan(); tap("Buka peta"); time.sleep(12); shot("a1-peta"); see("tempat berhenti", "jumlah tempat berhenti tertulis"); n0 = teks(); print(n0[:600]); check("peta internet termuat", "tidak bisa dimuat" not in n0)
        jumlah = int(re.search(r"(\d+) tempat berhenti", n0).group(1)); tap("Tempat berikutnya"); time.sleep(4); shot("a2-pertama"); check("panah maju ke tempat pertama", posisi() == (1, jumlah), str(posisi())); kms = [km_panel()]
        for i in range(2, 5): tap("Tempat berikutnya"); time.sleep(2); kms.append(km_panel())
        time.sleep(2); shot("a3-keempat"); check("panah maju sampai keempat", posisi() == (4, jumlah), str(posisi())); check("km tempatnya makin jauh", None not in kms and kms == sorted(kms), str(kms)); tap("Tempat sebelumnya"); time.sleep(3); check("panah mundur", posisi() == (3, jumlah) and km_panel() == kms[2])
        tap("Lihat seluruh rute"); time.sleep(4); shot("a4-seluruh"); check("seluruh rute: pilihan dilepas", posisi() == (0, 0)); x, y = di_layar(line, titik_km(line, kms[2])); print("ketuk di", x, y, "km", kms[2]); sh(f"input tap {x} {y}"); time.sleep(4); shot("a5-diketuk"); k = km_panel(); check("ketuk tempat di peta memilih tempat di situ", k is not None and abs(k - kms[2]) <= 12, f"{k} {kms}")
        tap("Lihat seluruh rute"); time.sleep(3); a, b, c, d = kotak(); sh(f"input tap {a + 40} {d - 160}"); time.sleep(2); check("ketuk tempat kosong tidak memilih apa pun", posisi() == (0, 0))
        for _ in range(3): tap("Perbesar peta"); time.sleep(1)
        time.sleep(4); shot("a6-perbesar"); sh(f"input swipe {(a + c) // 2} {(b + d) // 2} {a + 100} {(b + d) // 2 - 200} 500"); time.sleep(4); shot("a7-geser"); sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(6); shot("a8-miring"); sh("settings put system user_rotation 0"); time.sleep(6); shot("a9-tegak-lagi"); tap("Perkecil peta"); time.sleep(3); shot("a10-perkecil"); tap("Lihat seluruh rute"); time.sleep(3)
        dev = next((l.split(":")[0].split()[-1] if "/dev" in l.split(":")[0] else None for l in sh("getevent -pl").split("add device") if "ABS_MT_POSITION_X" in l), None); info = next((l for l in sh("getevent -pl").split("add device") if "ABS_MT_POSITION_X" in l), ""); dev = re.search(r"/dev/input/event\d+", info).group(0); mx, my = (int(re.search(rf"ABS_MT_POSITION_{q}.*max (\d+)", info).group(1)) for q in "XY"); cx, cy = (a + c) // 2, (b + d) // 2
        def jari(dx, awal=False):
            ev = []
            for slot, sx in ((0, cx - dx), (1, cx + dx)):
                ev.append((3, 47, slot)); awal and ev.append((3, 57, 100 + slot)); ev += [(3, 53, sx * mx // W), (3, 54, cy * my // H)]
                if awal: ev.append((3, 58, 1024))
            if awal: ev.append((1, 330, 1))
            return ev + [(0, 0, 0)]
        semua = jari(90, True) + [e for i in range(1, 25) for e in jari(90 + i * 13)] + [(3, 47, 0), (3, 57, 4294967295), (3, 47, 1), (3, 57, 4294967295), (1, 330, 0), (0, 0, 0)]
        open("berkas/cubit.sh", "w", newline="\n").write("\n".join(f"sendevent {dev} {t} {k} {v}" for t, k, v in semua) + "\n"); adb("push", "berkas/cubit.sh", "/data/local/tmp/cubit.sh"); print("cubit", dev, mx, my, sh("sh /data/local/tmp/cubit.sh")); time.sleep(4); shot("a11-cubit")
        back(); see("Total tanjakan", "kembali ke detail rute", scroll=True); internet(False); restart(); ke("Rute"); tap("Alun-Alun Bandung", exact=False, scroll=True); tap("Buka peta", scroll=True); time.sleep(4); shot("b0-tanpa-internet"); see("Tempat berikutnya", "tanpa internet: tempat berhenti tetap bisa dibuka"); tap("Tempat berikutnya"); time.sleep(3); shot("b1-tanpa-internet-pilih"); print(teks()[:400])
        restart(); sh(f"rm -rf /data/data/{PKG}/files/mbgl-offline.db /data/data/{PKG}/cache/*"); restart(); ke("Rute"); tap("Alun-Alun Bandung", exact=False, scroll=True); tap("Buka peta", scroll=True); check("tanpa simpanan: diberi tahu", tunggu("tidak bisa dimuat", 25)); shot("b2-polos"); internet(True); tap("Muat lagi"); time.sleep(12); shot("b3-muat-lagi"); check("muat lagi berhasil", find("tidak bisa dimuat", exact=False, tries=1) is None); galat()
    elif PART == "lihat2":
        buka("Peta offline"); tombol("Jawa", "Unduh"); buat(BANDUNG, 400); ke("Lainnya"); buka("Peta offline"); check("peta Jawa selesai", tunggu("Ada di HP", 400)); ke("Rute"); tap("Alun-Alun Bandung", exact=False, scroll=True); time.sleep(6); shot("a0-detail-peta"); tap("Cari tempat singgah di rute ini", scroll=True, tries=12); time.sleep(8); top(); top(); time.sleep(4); shot("a1-detail-peta-tempat")
        internet(False); restart(); ke("Rute"); tap("Alun-Alun Bandung", exact=False, scroll=True); time.sleep(6); top(); shot("b0-detail-tanpa-internet"); a = find("Rute Ke Alun-Alun Bandung", exact=False); x, y = center(a) if a is not None else (W // 2, H // 2); sh(f"input swipe {W // 2} {y + 100} {W // 2} {y - 500} 400"); time.sleep(2); shot("b1-gulir-di-peta"); check("jari di peta tetap menggulir layar", find("Ikuti rute ini", tries=1) is not None or find("Rencana lengkap", tries=1) is not None); top(); a = find("Rute Ke Alun-Alun Bandung", exact=False); x, y = center(a); sh(f"input tap {x} {y}"); time.sleep(8); shot("b2-peta"); see("tempat berhenti", "ketuk peta di detail membuka peta penuh"); check("tanpa internet, peta dari HP", "tidak bisa dimuat" not in teks()); see("© OpenMapTiles, data OpenStreetMap", "sumber peta dari HP", exact=True)
        for i in range(3): tap("Tempat berikutnya"); time.sleep(4); shot(f"b3-tempat-{i + 1}"); print(teks()[:300])
        back(); tap("Rencana lengkap", scroll=True, tries=12); time.sleep(3); jam = teks(); tap("Lihat di peta", scroll=True, tries=12); time.sleep(6); shot("c0-dari-rencana"); see("tempat berhenti", "peta dari Rencana lengkap"); back(); see("Lihat di peta", "kembali ke rencana", scroll=True); galat()
    else:
        sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(4)
        def miring(name): sh("wm size 1440x720"); time.sleep(5); shot(name); sh("wm size 720x1440"); time.sleep(4)
        buka("Peta offline"); tombol("Jawa", "Unduh"); buat(BLITAR, 600); ke("Lainnya"); buka("Peta offline"); check("peta Jawa selesai", tunggu("Ada di HP", 400)); ke("Rute"); tap("Alun-Alun Blitar", exact=False, scroll=True); tap("Cari tempat singgah di rute ini", scroll=True, tries=12); time.sleep(10); print(sh(f"dumpsys meminfo {PKG} | grep -E 'TOTAL|Dalvik Heap'"))
        for tag, scale in (("a", "1.0"), ("b", "2.0")):
            sh(f"settings put system font_scale {scale}"); time.sleep(4); ke("Rute"); tap("Alun-Alun Blitar", exact=False, scroll=True); time.sleep(1); shot(f"{tag}-0-detail-awal"); find("Rute Ke Alun-Alun Blitar", exact=False, scroll=True); time.sleep(8); shot(f"{tag}-1-detail"); t0 = time.time(); tap("Buka peta", scroll=True); tunggu("tempat berhenti", 60); print("peta terbuka", round(time.time() - t0, 1), "detik"); time.sleep(4); shot(f"{tag}-2-peta"); miring(f"{tag}-3-miring")
            for i in range(7): tap("Tempat berikutnya", scroll=True); time.sleep(1.5)
            time.sleep(3); shot(f"{tag}-4-pilih"); check(f"{tag}: hari tertulis", "Hari " in teks(), teks()[:300]); miring(f"{tag}-5-pilih-miring"); tap("Tempat berikutnya", scroll=True); time.sleep(3); shot(f"{tag}-6-lanjut"); tap("Lihat seluruh rute"); time.sleep(3)
            for _ in range(2): tap("Perbesar peta"); time.sleep(1)
            time.sleep(3); shot(f"{tag}-7-perbesar"); back(); top(); ke("Hari Ini")
        galat()
elif PART == "tampilan2":
    grant(); restart(); sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(3)
    import_strava(); see("Impor 3 ride?"); tap("Impor"); time.sleep(1); back()
    push("sentul.gpx", gpx()); ke("Hari Ini"); ke("Rute"); tap("Impor file GPX"); pick("sentul.gpx"); back(); back()
    def down(): sh("input swipe 360 850 360 250 300"); time.sleep(1)
    for tag, scale in (("a", "1.0"), ("b", "2.0")):
        sh(f"settings put system font_scale {scale}"); time.sleep(3); ke("Hari Ini"); shot(f"{tag}-0-hari-ini"); down(); down(); shot(f"{tag}-1-hari-ini-bawah")
        top(); buka("Perawatan sepeda"); shot(f"{tag}-2-perawatan"); down(); shot(f"{tag}-3-perawatan-bawah"); tap("Atur Lumasi rantai", scroll=True) if find("Atur Lumasi rantai", tries=1) else (top(), tap("Atur Lumasi rantai", scroll=True)); tap("Ubah"); shot(f"{tag}-4-ubah"); tap("Pilih tanggal", scroll=True); shot(f"{tag}-5-tanggal"); back(); back(); back()
        top(); ke("Rute"); shot(f"{tag}-6-rute"); tap("Sentul KM 0", exact=False, scroll=True); shot(f"{tag}-7-detail"); down(); shot(f"{tag}-8-detail-bawah"); back(); back()
        ke("Riwayat"); shot(f"{tag}-9-riwayat"); tap("Ekspor/impor"); shot(f"{tag}-10-data"); down(); shot(f"{tag}-11-data-bawah"); back()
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
        for i, (t, name) in enumerate([("Hari Ini", "hari-ini"), ("Rute", "rute"), ("Riwayat", "riwayat"), ("Lainnya", "lainnya")]):
            ke(t); shot(f"{tag}-{i}-{name}"); audit(f"{tag} {name}", w, density)
        for t in ("Checklist", "Bekal"): hari_ini(t); shot(f"{tag}-4-{t.lower()}"); audit(f"{tag} {t}", w, density)
        ke("Hari Ini"); top(); sh("input swipe 360 850 360 250 300"); time.sleep(1); shot(f"{tag}-4-hari-ini-bawah"); top()
        tap("AQI", exact=False); shot(f"{tag}-4-aqi"); audit(f"{tag} aqi", w, density)
        sh("input swipe 360 1000 360 300 250"); time.sleep(1); shot(f"{tag}-5-aqi-bawah"); sh("input keyevent 4"); time.sleep(1)
        hari_ini("Batas sholat"); shot(f"{tag}-6-cot"); sh("input swipe 360 1000 360 200 250"); time.sleep(1)
        # Kolom yang baru muncul sedikit di bawah bisa tertutup tombol navigasi HP
        e = [n for n in nodes() if n.get("class") == "android.widget.EditText" and center(n)[1] < H * 85 // 100]
        if e:
            x, y = center(e[-1]); sh(f"input tap {x} {y}"); time.sleep(2); shot(f"{tag}-7-keyboard")
            f = [n for n in nodes() if n.get("focused") == "true" and n.get("class") == "android.widget.EditText"]
            ime = re.search(r"mFrame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", sh("dumpsys window InputMethod"))
            print("ime", ime.groups() if ime else None, "kolom", f and f[0].get("bounds"))
            hide_keyboard()
        sh("input keyevent 4"); time.sleep(1)
    sh("wm size 720x1440"); sh("wm density 320"); W, H = 720, 1440; time.sleep(3)
    tap("Boleh gowes hari ini?"); isi("88", hujan="Kering")
    for aqi in ("142", "180"): tap("AQI", exact=False); isi(aqi, hujan="Kering"); shot(f"d-aqi-{aqi}")
    tap("AQI", exact=False); isi("88", hujan="Kering")
    tour("a-360dp", 720, 320)
    sh("settings put system font_scale 2.0"); time.sleep(3); tour("b-360dp-huruf2x", 720, 320)
    tap("Mulai Ride"); shot("c-0-dialog"); tap("Tetap mulai"); time.sleep(3); shot("c-1-ride-huruf2x"); audit("ride 2x", 720, 320)
    forward(31); shot("c-2-ride-waktunya-huruf2x"); sh("input swipe 360 850 360 250 300"); time.sleep(1); shot("c-3-ride-bawah")
    sh("settings put system font_scale 1.0"); time.sleep(3); top(); shot("c-4-ride-360dp"); sh("wm size 1440x720"); time.sleep(4); shot("c-5-ride-mendatar"); audit("ride mendatar", 1440, 320); sh("wm size 720x1440")
crash = fatal(); check("tanpa crash", not crash, " ".join(crash)[:400])
anr = [l for l in adb("logcat", "-d").splitlines() if f"ANR in {PKG}" in l]; check("app tidak macet (ANR)", not anr, " ".join(anr)[:300])
open("hasil/logcat.txt", "w").write(adb("logcat", "-d"))
bad = [n for ok, n in results if not ok]
print(f"\n{len(results)-len(bad)} lulus, {len(bad)} gagal"); [print(" -", b) for b in bad]
sys.exit(1 if bad else 0)
