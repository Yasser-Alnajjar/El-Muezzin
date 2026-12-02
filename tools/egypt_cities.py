"""يولّد app/src/main/assets/egypt.json من مستودع egypt-cities (المحافظات والمراكز).

المصدر لا يحتوي إحداثيات، فكل مراكز المحافظة تأخذ إحداثيات عاصمتها.
التشغيل: python3 tools/egypt_cities.py egypt-cities
"""
import json, re, sys, os

# Extra English names for search (common spellings)
ALIASES = {
    "Kafr El-Shikh": "Kafr El-Sheikh|Kafr Elsheikh",
    "Menia": "Minya|Minia",
    "Suhag": "Sohag",
    "Behera": "Beheira|Damanhour",
    "Kalyoubia": "Qalyubia|Banha",
    "Sharkia": "Sharqia|Zagazig",
    "Dakahlia": "Daqahlia|Mansoura",
    "Gharbia": "Tanta",
    "Menoufia": "Monufia|Shebin El Kom",
    "Fayoum": "Faiyum",
    "Assiut": "Asyut",
    "Red Sea": "Hurghada",
    "New Valley": "Kharga|El Wadi El Gedid",
    "Matrouh": "Marsa Matruh",
    "North Sinai": "Arish",
    "South Sinai": "El Tor|Sharm El Sheikh",
}

CAPITALS = {  # المحافظة: (الاسم المعروض، خط العرض، خط الطول) لعاصمة المحافظة
    "Cairo": ("القاهرة", 30.0444, 31.2357),
    "Alexandria": ("الإسكندرية", 31.2001, 29.9187),
    "Port Said": ("بورسعيد", 31.2653, 32.3019),
    "Suez": ("السويس", 29.9668, 32.5498),
    "Damietta": ("دمياط", 31.4165, 31.8133),
    "Dakahlia": ("الدقهلية", 31.0409, 31.3785),
    "Sharkia": ("الشرقية", 30.5877, 31.5020),
    "Kalyoubia": ("القليوبية", 30.4660, 31.1848),
    "Kafr El-Shikh": ("كفر الشيخ", 31.1107, 30.9388),
    "Gharbia": ("الغربية", 30.7865, 31.0004),
    "Menoufia": ("المنوفية", 30.5594, 31.0112),
    "Behera": ("البحيرة", 31.0341, 30.4682),
    "Ismailia": ("الإسماعيلية", 30.5965, 32.2715),
    "Giza": ("الجيزة", 30.0131, 31.2089),
    "Beni Suef": ("بني سويف", 29.0661, 31.0994),
    "Fayoum": ("الفيوم", 29.3084, 30.8428),
    "Menia": ("المنيا", 28.1099, 30.7503),
    "Assiut": ("أسيوط", 27.1809, 31.1837),
    "Suhag": ("سوهاج", 26.5591, 31.6957),
    "Qena": ("قنا", 26.1551, 32.7160),
    "Aswan": ("أسوان", 24.0889, 32.8998),
    "Luxor": ("الأقصر", 25.6872, 32.6396),
    "Red Sea": ("البحر الأحمر", 27.2579, 33.8116),
    "New Valley": ("الوادي الجديد", 25.4514, 30.5464),
    "Matrouh": ("مطروح", 31.3543, 27.2373),
    "North Sinai": ("شمال سيناء", 31.1316, 33.7984),
    "South Sinai": ("جنوب سيناء", 28.2417, 33.6222),
}

def clean(s):
    return re.sub(r"\s+", " ", s.replace("\xa0", " ")).strip()

src = sys.argv[1]
govs = json.load(open(os.path.join(src, "governorates.json"), encoding="utf-8"))
centers = json.load(open(os.path.join(src, "center_govs.json"), encoding="utf-8"))
out = []
for g in govs:
    name, lat, lon = CAPITALS[g["name_en"]]
    cs = [[clean(c["name_ar"]), clean(c["name_en"])] for c in centers if c["governorate_id"] == g["id"]]
    en = "|".join(filter(None, [g["name_en"], ALIASES.get(g["name_en"])]))
    out.append({"n": name, "e": en, "lat": lat, "lon": lon, "c": cs})
dst = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "egypt.json")
with open(dst, "w", encoding="utf-8") as f:
    json.dump(out, f, ensure_ascii=False, separators=(",", ":"))
print(len(out), "governorates,", sum(len(x["c"]) for x in out), "centers ->", os.path.normpath(dst))
