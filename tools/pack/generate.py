#!/usr/bin/env python3
"""
Génère le resource pack du Repas de la Mafia dans src/main/pack/.

  python3 tools/pack/generate.py      (il faut Pillow, numpy et ffmpeg)

Tout est dessiné par ce script (pixel art et modèles 3D en cubes) : modifier ici,
relancer, puis recompiler le plugin (Gradle zippe src/main/pack dans le jar).
Pas besoin de Python pour compiler : le résultat est commité.
"""
import json
import math
import shutil
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src" / "main" / "pack"
NS = "mafia"
PACK_FORMAT = 46  # Minecraft 1.21.4

# ----------------------------------------------------------------------
# Palette partagée par les modèles 3D : une couleur = un pixel de 16x16
# ----------------------------------------------------------------------
COLORS = {
    "black": (24, 22, 24), "suit": (34, 34, 40), "suit_dark": (22, 22, 28),
    "white": (236, 234, 226), "shirt": (244, 242, 236), "cream": (226, 212, 170),
    "red": (170, 24, 30), "wine": (110, 10, 30), "blood": (96, 6, 10), "blood_dark": (64, 2, 6),
    "tie": (150, 18, 28), "skin": (214, 166, 128), "shoe": (36, 22, 16),
    "glass": (210, 230, 235, 110), "bottle": (26, 60, 34), "bottle_dark": (16, 40, 22),
    "foil": (130, 14, 24), "label": (232, 220, 188), "label_ink": (120, 30, 30),
    "gold": (212, 172, 64), "gold_dark": (150, 112, 36), "silver": (190, 192, 196),
    "plate": (244, 244, 240), "plate_rim": (200, 190, 150), "pasta": (236, 200, 110),
    "tomato": (190, 40, 26), "basil": (60, 140, 50), "cigar": (110, 70, 40),
    "cigar_band": (190, 40, 40), "ember": (255, 140, 40), "ash": (150, 150, 150),
    "ashtray": (60, 80, 90, 200), "money": (110, 150, 100), "money_dark": (70, 110, 66),
    "band": (240, 236, 220), "chip_red": (180, 30, 30), "chip_black": (30, 30, 34),
    "chip_white": (236, 236, 236), "chip_blue": (40, 70, 160), "card": (250, 248, 242),
    "card_back": (140, 24, 30), "phone": (20, 20, 22), "dial": (220, 220, 214),
    "wood": (110, 64, 36), "wood_dark": (72, 40, 22), "candle": (245, 238, 214),
    "flame": (255, 210, 90), "grape": (70, 30, 80), "grape_light": (110, 50, 120),
    "leaf": (70, 120, 50), "steel": (70, 72, 78), "steel_dark": (40, 42, 46),
    "grip": (90, 50, 30), "chalk": (240, 240, 240), "felt": (30, 90, 50),
}
PAL_POS = {}


def build_palette():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for i, (name, c) in enumerate(COLORS.items()):
        x, y = i % 16, i // 16
        img.putpixel((x, y), c if len(c) == 4 else c + (255,))
        PAL_POS[name] = (x, y)
    save_png(img, f"assets/{NS}/textures/block/palette.png")


def save_png(img, rel):
    path = OUT / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)


def save_json(obj, rel):
    path = OUT / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")


# ----------------------------------------------------------------------
# Modèles 3D en cubes
# ----------------------------------------------------------------------
def box(x1, y1, z1, x2, y2, z2, color, rot=None, faces=None):
    u, v = PAL_POS[color]
    uv = [u + 0.25, v + 0.25, u + 0.75, v + 0.75]
    names = faces or ["north", "south", "east", "west", "up", "down"]
    el = {"from": [x1, y1, z1], "to": [x2, y2, z2],
          "faces": {f: {"uv": uv, "texture": "#p"} for f in names}}
    if rot:
        el["rotation"] = rot
    return el


def rot(axis, angle, origin):
    return {"axis": axis, "angle": angle, "origin": origin}


def model(name, elements, display=None):
    m = {"textures": {"p": f"{NS}:block/palette", "particle": f"{NS}:block/palette"},
         "elements": elements}
    m["display"] = display or {
        "gui": {"rotation": [30, 225, 0], "scale": [0.8, 0.8, 0.8]},
        "ground": {"scale": [0.5, 0.5, 0.5], "translation": [0, 2, 0]},
        "fixed": {"scale": [1, 1, 1]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]},
    }
    save_json(m, f"assets/{NS}/models/item/{name}.json")
    item_def(name)


def item_def(name):
    save_json({"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}}, f"assets/{NS}/items/{name}.json")


def decor_models():
    # Bouteille de vin (Malbec)
    model("wine_bottle", [
        box(6, 0, 6, 10, 8, 10, "bottle"),
        box(5.9, 2, 5.9, 10.1, 5.5, 10.1, "label"),
        box(5.85, 3.2, 7.2, 10.15, 4, 8.8, "label_ink"),
        box(6.5, 8, 6.5, 9.5, 9, 9.5, "bottle_dark"),
        box(7, 9, 7, 9, 12.5, 9, "bottle"),
        box(6.9, 11, 6.9, 9.1, 13, 9.1, "foil"),
    ])
    # Verre de vin rouge
    model("wine_glass", [
        box(6.5, 0, 6.5, 9.5, 0.4, 9.5, "glass"),
        box(7.7, 0.4, 7.7, 8.3, 3.5, 8.3, "glass"),
        box(6.5, 3.5, 6.5, 9.5, 4, 9.5, "glass"),
        box(6.6, 4, 6.6, 9.4, 5.5, 9.4, "wine"),
        box(6.3, 3.5, 6.3, 9.7, 7.5, 9.7, "glass", faces=["north", "south", "east", "west"]),
    ])
    # Assiette de pâtes
    model("plate_pasta", [
        box(4, 0, 4, 12, 0.5, 12, "plate"),
        box(3.5, 0.5, 3.5, 12.5, 1, 4.5, "plate_rim"), box(3.5, 0.5, 11.5, 12.5, 1, 12.5, "plate_rim"),
        box(3.5, 0.5, 4.5, 4.5, 1, 11.5, "plate_rim"), box(11.5, 0.5, 4.5, 12.5, 1, 11.5, "plate_rim"),
        box(5.5, 0.5, 5.5, 10.5, 1.8, 10.5, "pasta"),
        box(6.5, 1.8, 6.5, 9.5, 2.4, 9.5, "pasta"),
        box(7, 2.4, 7, 9, 2.8, 9, "tomato"),
        box(8.4, 2.8, 7.4, 9.2, 3.0, 8.2, "basil"),
    ])
    # Cendrier et cigare
    model("ashtray", [
        box(5, 0, 5, 11, 1, 11, "ashtray"),
        box(5, 1, 5, 11, 1.8, 6, "ashtray"), box(5, 1, 10, 11, 1.8, 11, "ashtray"),
        box(5, 1, 6, 6, 1.8, 10, "ashtray"), box(10, 1, 6, 11, 1.8, 10, "ashtray"),
        box(6.2, 1, 6.2, 9.8, 1.2, 9.8, "ash"),
        box(2, 1.6, 7.4, 9, 2.8, 8.6, "cigar", rot("y", 22.5, [8, 2, 8])),
        box(3.2, 1.55, 7.35, 4.2, 2.85, 8.65, "cigar_band", rot("y", 22.5, [8, 2, 8])),
        box(1.6, 1.7, 7.5, 2, 2.7, 8.5, "ember", rot("y", 22.5, [8, 2, 8])),
    ])
    # Liasses de billets
    els = []
    for i, (x, z, h) in enumerate([(3, 4, 3), (8.5, 4, 2), (3, 9.5, 2), (8.5, 9.5, 1)]):
        for k in range(h):
            y = k * 1.2
            els.append(box(x, y, z, x + 5, y + 1.2, z + 3, "money" if k % 2 == 0 else "money_dark"))
            els.append(box(x + 2, y - 0.01, z - 0.05, x + 3, y + 1.21, z + 3.05, "band"))
    model("cash", els)
    # Jetons et cartes de poker
    els = []
    for x, z, n, c in [(3, 3, 5, "chip_red"), (6, 3, 3, "chip_black"), (3, 6, 4, "chip_white"), (6.2, 6.2, 2, "chip_blue")]:
        for k in range(n):
            els.append(box(x, k * 0.6, z, x + 2.5, k * 0.6 + 0.6, z + 2.5, c if k % 2 == 0 else "white" if c != "chip_white" else "chip_blue"))
    els.append(box(9, 0, 8, 12, 0.2, 12.5, "card", rot("y", 22.5, [10, 0, 10])))
    els.append(box(9.5, 0.2, 7.5, 12.5, 0.4, 12, "card", rot("y", -22.5, [10, 0, 10])))
    els.append(box(10, 0.4, 3, 13, 0.6, 7.5, "card_back"))
    model("poker", els)
    # Téléphone à cadran
    model("phone", [
        box(4.5, 0, 5, 11.5, 2, 11, "phone"),
        box(5.5, 2, 5.5, 10.5, 3.5, 10.5, "phone"),
        box(6.5, 3.5, 4.5, 9.5, 4.2, 11.5, "phone"),
        box(6, 3.2, 3.5, 10, 4.8, 5, "phone"), box(6, 3.2, 11, 10, 4.8, 12.5, "phone"),
        box(6.5, 2.2, 3.4, 9.5, 3.4, 4.2, "dial", rot("x", -22.5, [8, 2.5, 4])),
        box(7.5, 2.4, 3.3, 8.5, 3.0, 3.5, "phone", rot("x", -22.5, [8, 2.5, 4])),
    ])
    # Chandelier doré à trois bougies
    model("candelabra", [
        box(6, 0, 6, 10, 0.8, 10, "gold_dark"),
        box(7.4, 0.8, 7.4, 8.6, 7, 8.6, "gold"),
        box(3, 7, 7.4, 13, 7.8, 8.6, "gold"),
        box(2.6, 7.8, 7, 4.6, 8.4, 9, "gold_dark"), box(11.4, 7.8, 7, 13.4, 8.4, 9, "gold_dark"),
        box(7, 7.8, 7, 9, 8.4, 9, "gold_dark"),
        box(3.1, 8.4, 7.5, 4.1, 12, 8.5, "candle"), box(11.9, 8.4, 7.5, 12.9, 12, 8.5, "candle"),
        box(7.5, 8.4, 7.5, 8.5, 13.5, 8.5, "candle"),
        box(3.35, 12, 7.75, 3.85, 13, 8.25, "flame"), box(12.15, 12, 7.75, 12.65, 13, 8.25, "flame"),
        box(7.75, 13.5, 7.75, 8.25, 14.5, 8.25, "flame"),
    ])
    # Coupe de raisin
    els = [box(5, 0, 5, 11, 0.5, 11, "silver"), box(7.5, 0.5, 7.5, 8.5, 2, 8.5, "silver"),
           box(4.5, 2, 4.5, 11.5, 2.8, 11.5, "silver")]
    for x, y, z in [(6, 2.8, 6), (8, 2.8, 6.5), (6.5, 2.8, 8.5), (8.5, 2.8, 8.5), (7, 4.3, 7), (8.5, 4.3, 7.5), (7.5, 5.8, 7.5)]:
        els.append(box(x, y, z, x + 1.6, y + 1.6, z + 1.6, "grape" if (x + z) % 2 else "grape_light"))
    els.append(box(7.8, 7.4, 7.8, 8.4, 8.6, 8.4, "wood_dark"))
    els.append(box(8.2, 7.6, 7.6, 10.2, 7.9, 9, "leaf"))
    model("grapes", els)
    # Revolver posé à plat
    model("revolver", [
        box(3, 0, 7.2, 9.5, 1, 8.8, "steel"),
        box(8.5, 0, 6.8, 11, 1.4, 9.2, "steel_dark"),
        box(10.5, 0, 7, 12.5, 1.2, 9, "steel"),
        box(11.5, 0, 9, 14.5, 1.1, 11.5, "grip", rot("y", 22.5, [12, 0, 9])),
        box(10.5, 0, 9, 11.5, 0.8, 10.5, "steel_dark"),
    ])
    # Boîte à cigares ouverte
    els = [box(3, 0, 4, 13, 2, 12, "wood"), box(3.5, 2, 4.5, 12.5, 2.1, 11.5, "wood_dark")]
    for k in range(5):
        z = 4.8 + k * 1.35
        els.append(box(4, 2.1, z, 12, 3.2, z + 1.2, "cigar"))
        els.append(box(5, 2.05, z - 0.05, 6, 3.25, z + 1.25, "cigar_band"))
    els.append(box(3, 2, 12, 13, 9, 12.6, "wood", rot("x", -22.5, [8, 2, 12])))
    els.append(box(4, 3, 11.9, 12, 8, 12, "gold", rot("x", -22.5, [8, 2, 12])))
    model("cigar_box", els)


def corpse_models():
    # Corps allongé sur le dos, costume sombre, tête non comprise (affichée à part avec le skin du joueur).
    # Longueur 24 px le long de X (épaules à x=-4, pieds à x=20) ; la tête irait de x=-12 à -4.
    model("corpse_body", [
        box(-4, 0, 4, 8, 4, 12, "suit"),
        box(-4, 4, 6.5, 3, 4.15, 9.5, "shirt"),
        box(-4, 4.15, 7.5, 2, 4.3, 8.5, "tie"),
        box(-4, 4, 5.5, 2, 4.2, 6.5, "suit_dark"), box(-4, 4, 9.5, 2, 4.2, 10.5, "suit_dark"),
        box(-4, 0, 0, 8, 4, 4, "suit", rot("y", -22.5, [-4, 2, 4])),
        box(-4, 0, 12, 8, 4, 16, "suit", rot("y", 22.5, [-4, 2, 12])),
        box(8, 0.5, 0.5, 9.5, 3.5, 3.5, "skin", rot("y", -22.5, [-4, 2, 4])),
        box(8, 0.5, 12.5, 9.5, 3.5, 15.5, "skin", rot("y", 22.5, [-4, 2, 12])),
        box(8, 0, 3.8, 19, 4, 7.9, "suit_dark"),
        box(8, 0, 8.1, 19, 4, 12.2, "suit_dark", rot("y", 22.5, [8, 2, 8])),
        box(19, 0, 3.6, 21, 5, 8, "shoe"),
        box(19, 0, 8.1, 21, 5, 12.4, "shoe", rot("y", 22.5, [8, 2, 8])),
    ])
    # Flaques de sang (deux formes)
    model("blood_pool", [
        box(-2, 0, 2, 14, 0.05, 14, "blood"),
        box(-6, 0, 4, 18, 0.04, 12, "blood"),
        box(2, 0, -2, 12, 0.03, 18, "blood"),
        box(0, 0.06, 5, 9, 0.08, 11, "blood_dark"),
    ])
    model("blood_splat", [
        box(5, 0, 5, 11, 0.05, 11, "blood"),
        box(3, 0, 7, 13, 0.04, 9, "blood"),
        box(11.5, 0, 3, 13, 0.03, 4.5, "blood"),
        box(2, 0, 12, 3.5, 0.03, 13.5, "blood"),
        box(6.5, 0.06, 6.5, 9.5, 0.08, 9.5, "blood_dark"),
    ])


# ----------------------------------------------------------------------
# Pixel art (objets de rôle, icônes, cartes, menus)
# ----------------------------------------------------------------------
def sprite(rows, colors, size=16):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != "." and ch != " ":
                c = colors[ch]
                img.putpixel((x, y), c if len(c) == 4 else c + (255,))
    return img


K = (20, 18, 20)
ITEM_SPRITES = {
    "poison_vial": ({"k": K, "g": (200, 225, 230), "p": (90, 200, 70), "d": (50, 140, 40), "c": (140, 90, 50), "s": (40, 40, 40), "w": (240, 240, 240)}, [
        "................",
        "......kkkk......",
        "......kcck......",
        "......kcck......",
        ".......kk.......",
        ".......gk.......",
        "......kggk......",
        ".....kggggk.....",
        "....kgppppgk....",
        "...kpppwwpppk...",
        "...kppwsswppk...",
        "...kpppwwpppk...",
        "...kddpsspddk...",
        "....kdddddk.....",
        ".....kkkkkk.....",
        "................"]),
    "chef_poison": ({"k": K, "w": (240, 238, 230), "g": (120, 120, 120), "p": (140, 60, 170), "d": (90, 30, 120), "s": (40, 40, 40)}, [
        "................",
        "......kkkk......",
        ".....kggggk.....",
        "......kwwk......",
        ".....kwwwwk.....",
        "....kwwwwwwk....",
        "....kwssssw k...",
        "....kwswwsw k...",
        "....kwssssw k...",
        "....kwwswwwk....",
        "....kpppppppk...",
        "....kpdpdpdpk...",
        "....kpppppppk...",
        "....kwwwwwwwk...",
        ".....kkkkkkk....",
        "................"]),
    "pistol": ({"k": K, "s": (110, 112, 120), "l": (160, 162, 170), "d": (60, 62, 68), "b": (110, 64, 36), "B": (70, 40, 22)}, [
        "................",
        "................",
        "................",
        ".kkkkkkkkkkkk...",
        ".klllllllllsk...",
        ".kssssssssssdk..",
        ".kkkkkksdddddk..",
        "......kdkkdbbk..",
        "......kdk.kbBbk.",
        ".......kk.kbBbk.",
        "..........kbBbk.",
        "..........kbBbk.",
        "...........kbBk.",
        "...........kkkk.",
        "................",
        "................"]),
    "explosive": ({"k": K, "r": (190, 40, 30), "d": (130, 20, 20), "w": (230, 220, 200), "s": (90, 90, 90), "f": (255, 200, 60)}, [
        "..........f.....",
        ".........fsf....",
        "..........s.....",
        ".........s......",
        "...kkkk.s.......",
        "..krrrrks.......",
        "..krwwrkkkk.....",
        "..krrrrkrrrk....",
        "..kdrrdkrwwrk...",
        "..kkkkkkrrrrk...",
        "..krrrrkdrrdk...",
        "..krwwrkkkkkk...",
        "..krrrrk........",
        "..kdrrdk........",
        "..kkkkkk........",
        "................"]),
    "rope": ({"k": K, "r": (196, 160, 100), "d": (140, 104, 56)}, [
        "................",
        ".....kkkkkk.....",
        "...kkrdrdrdkk...",
        "..krdkk..kkrdk..",
        ".krdk......kdrk.",
        ".kdk........krk.",
        ".krk........kdk.",
        ".kdk........krk.",
        ".krk........kdk.",
        ".kdrk......krdk.",
        "..krdkk..kkdrk..",
        "...kkdrdrdrkk...",
        ".....kkrdkkk....",
        ".......kdrk.....",
        "........krdk....",
        ".........kk....."]),
    "passkey": ({"k": K, "g": (230, 190, 70), "d": (160, 120, 40), "w": (255, 240, 160)}, [
        "................",
        "....kkkk........",
        "...kgwggk.......",
        "..kgk..kgk......",
        "..kgk..kdk......",
        "...kgddgk.......",
        "....kggk........",
        ".....kgk........",
        ".....kgk........",
        ".....kgkk.......",
        ".....kggdk......",
        ".....kgkk.......",
        ".....kgdk.......",
        ".....kgkk.......",
        ".....kgdk.......",
        "......kk........"]),
    "cellar_key": ({"k": K, "s": (150, 150, 158), "l": (200, 200, 208), "d": (90, 90, 96), "r": (150, 30, 30)}, [
        "................",
        "................",
        ".....kkkk.......",
        "....klssdk......",
        "...kls..sdk.....",
        "...ks....sk.....",
        "...kds..sdk.....",
        "....kdssdk......",
        ".....kssk.......",
        "......ksk.......",
        "......ksk.......",
        "......kskkk.....",
        "......ksssk.....",
        "......kskk......",
        "......ksskk.....",
        ".......kkk......"]),
    "badge": ({"k": K, "g": (230, 190, 70), "d": (160, 120, 40), "b": (40, 70, 160), "w": (250, 240, 180)}, [
        "................",
        ".......kk.......",
        "......kgwk......",
        ".kkk..kgdk..kkk.",
        ".kggkkgggdkkgdk.",
        "..kggggbbgggdk..",
        "...kgbbwwbbgk...",
        "..kkgbwbbwbgkk..",
        ".kggdbbwwbbgddk.",
        ".kkkgdgbbgdgkkk.",
        "....kggggggk....",
        "...kgdk..kgdk...",
        "...kdk....kdk...",
        "...kk......kk...",
        "................",
        "................"]),
    "notebook": ({"k": K, "b": (110, 60, 30), "d": (70, 36, 18), "w": (240, 232, 210), "r": (180, 30, 30), "g": (200, 170, 70)}, [
        "................",
        "..kkkkkkkkkkk...",
        "..kdbbbbbbbbwk..",
        "..kdbbbbbbbbwk..",
        "..kdbgggggbbwk..",
        "..kdbbbbbbbbwk..",
        "..kdbgggbbbbwk..",
        "..kdbbbbbbbbwk..",
        "..kdbbbbbbbbwk..",
        "..kdbbbbbrbbwk..",
        "..kdbbbbbrbbwk..",
        "..kdbbbbbrbbwk..",
        "..kdbbbbbrbbwk..",
        "..kdbbbbrkrbwk..",
        "..kkkkkkkkkkkk..",
        "................"]),
    "antique_key": ({"k": K, "b": (176, 120, 60), "d": (110, 70, 30), "l": (220, 170, 100), "e": (60, 200, 200)}, [
        "................",
        ".........kkkk...",
        "........kbllbk..",
        ".......kbkeekbk.",
        ".......kbkeekbk.",
        "........kbddbk..",
        ".......kbkkkk...",
        "......kbk.......",
        ".....kbk........",
        "....kbk.........",
        "...kbdk.........",
        "..kbkbdk........",
        ".kbk.kbk........",
        ".kdbk.k.........",
        "..kk............",
        "................"]),
}


def item_sprites():
    for name, (colors, rows) in ITEM_SPRITES.items():
        save_png(sprite(rows, colors), f"assets/{NS}/textures/item/{name}.png")
        save_json({"parent": "minecraft:item/handheld" if name in ("pistol", "passkey", "antique_key") else "minecraft:item/generated",
                   "textures": {"layer0": f"{NS}:item/{name}"}}, f"assets/{NS}/models/item/{name}.json")
        item_def(name)


# Icônes 9x9 du chat, du tableau et des titres
GOLD = (230, 180, 60)
ICONS = {
    # caractère : (nom, couleurs, lignes)
    "\uE000": ("mafia", {"k": K, "h": (40, 36, 40), "b": (170, 30, 30), "g": GOLD}, [
        "..kkkkk..",
        ".khhhhhk.",
        ".khhhhhk.",
        ".khhhhhk.",
        ".kbbbbbk.",
        "kkhhhhhkk",
        "khhhhhhhk",
        ".kkkkkkk.",
        "........."]),
    "\uE001": ("traitres", {"k": K, "s": (210, 214, 220), "d": (140, 144, 150), "r": (170, 30, 30), "b": (110, 64, 36)}, [
        "......kk.",
        ".....ksdk",
        "....ksdk.",
        "...ksdk..",
        "k.ksdk...",
        "krrdk....",
        ".krk.....",
        "kbkrk....",
        "kk.kk...."]),
    "\uE002": ("police", {"k": K, "g": GOLD, "d": (160, 120, 40), "b": (50, 90, 200)}, [
        "....k....",
        "...kgk...",
        "kkkgggkkk",
        "kgggbgggk",
        ".kgbbbgk.",
        "..kgbgk..",
        ".kgdkdgk.",
        ".kdk.kdk.",
        ".kk...kk."]),
    "\uE003": ("neutre", {"k": K, "m": (120, 120, 132), "l": (170, 170, 182)}, [
        ".........",
        ".........",
        "kkkkkkkkk",
        "kllmmmllk",
        "kmkkmkkmk",
        "kmmmkmmmk",
        ".kmk.kmk.",
        ".kk...kk.",
        "........."]),
    "\uE004": ("skull", {"k": K, "w": (236, 232, 220), "g": (170, 166, 156)}, [
        "..kkkkk..",
        ".kwwwwwk.",
        "kwwwwwwwk",
        "kwkkwkkwk",
        "kwkkwkkwk",
        "kwwwkwwwk",
        ".kwwwwwk.",
        ".kwkwkwk.",
        "..kkkkk.."]),
    "\uE005": ("clock", {"k": K, "w": (240, 236, 220), "r": (180, 30, 30), "g": GOLD}, [
        "..kkkkk..",
        ".kwwkwwk.",
        "kwwwkwwwk",
        "kwwwkwwwk",
        "kkwwkkkwk",
        "kwwwwwwwk",
        "kwwwwwwwk",
        ".kwwkwwk.",
        "..kkkkk.."]),
    "\uE006": ("glass", {"k": K, "g": (200, 225, 230), "r": (150, 20, 40)}, [
        "kkkkkkkkk",
        "kg.....gk",
        "kgrrrrrgk",
        ".kgrrrgk.",
        "..kgggk..",
        "....k....",
        "....k....",
        "..kkkkk..",
        "........."]),
    "\uE007": ("key", {"k": K, "g": GOLD, "d": (160, 120, 40)}, [
        ".kkk.....",
        "kgggk....",
        "kg.gk....",
        "kgggkkkkk",
        ".kkgggggk",
        "....kdkdk",
        "....k.k.k",
        ".........",
        "........."]),
}
CAMPS = {"mafia": ((230, 180, 60), "\uE000"), "traitres": ((200, 40, 40), "\uE001"),
         "police": ((60, 100, 220), "\uE002"), "neutre": ((160, 160, 160), "\uE003")}
CARD_CHARS = {"mafia": "\uE010", "traitres": "\uE011", "police": "\uE012", "neutre": "\uE013"}
SKULL_BIG = "\uE014"
MENU_FIRST = 0xE100  # \uE101 .. \uE106 = menu de 1 à 6 rangées


def icon_img(ch):
    name, colors, rows = ICONS[ch]
    return sprite(rows, colors, 9)


def role_card(camp):
    """Carte 32x48 affichée en titre (x4 en jeu)."""
    color, ch = CAMPS[camp]
    dark = tuple(int(c * 0.35) for c in color)
    img = Image.new("RGBA", (32, 48), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, 31, 47], fill=(18, 14, 14, 255))
    d.rectangle([1, 1, 30, 46], fill=(40, 26, 20, 255))
    d.rectangle([2, 2, 29, 45], outline=color + (255,))
    d.rectangle([4, 4, 27, 43], fill=dark + (255,))
    for x, y in [(3, 3), (28, 3), (3, 44), (28, 44)]:
        img.putpixel((x, y), (250, 230, 160, 255))
    # Emblème agrandi x2
    icon = icon_img(ch).resize((18, 18), Image.NEAREST)
    img.alpha_composite(icon, (7, 13))
    # Filets décoratifs
    d.line([8, 8, 23, 8], fill=color + (255,))
    d.line([8, 39, 23, 39], fill=color + (255,))
    d.point([(15, 7), (16, 7), (15, 40), (16, 40)], fill=color + (255,))
    return img


def skull_big():
    return icon_img("\uE004").resize((18, 18), Image.NEAREST)


def menu_background(rows):
    """Fond d'un menu coffre de {rows} rangées : table de poker, bois sombre."""
    w, h = 176, 114 + 18 * rows
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    wood, wood_dark, wood_light = (66, 38, 24), (40, 22, 14), (96, 58, 34)
    felt, felt_dark = (28, 84, 48), (16, 56, 30)
    gold = (196, 156, 60)
    d.rounded_rectangle([0, 0, w - 1, h - 1], radius=4, fill=wood_dark)
    d.rounded_rectangle([1, 1, w - 2, h - 2], radius=4, fill=wood)
    for y in range(3, h - 3, 4):  # veinage du bois
        d.line([3, y, w - 4, y], fill=(wood[0] + 6, wood[1] + 4, wood[2] + 2))
    # Tapis vert du haut (zone des cibles)
    top, bottom = 15, 17 + 18 * rows + 2
    d.rectangle([5, top, w - 6, bottom], fill=felt, outline=gold)
    for r in range(rows):
        for c in range(9):
            x, y = 7 + 18 * c, 17 + 18 * r
            d.rectangle([x, y, x + 17, y + 17], fill=felt_dark)
            d.line([x, y, x + 17, y], fill=(10, 36, 20))
            d.line([x, y, x, y + 17], fill=(10, 36, 20))
            d.line([x + 1, y + 17, x + 17, y + 17], fill=(52, 110, 70))
            d.line([x + 17, y + 1, x + 17, y + 17], fill=(52, 110, 70))
    # Bande parchemin derrière le mot « Inventaire »
    inv_label = 18 * rows + 18
    d.rectangle([5, inv_label, 80, inv_label + 11], fill=(214, 198, 160), outline=gold)
    # Inventaire du joueur
    for r in range(4):
        for c in range(9):
            x = 7 + 18 * c
            y = 31 + 18 * rows + 18 * r if r < 3 else 89 + 18 * rows
            d.rectangle([x, y, x + 17, y + 17], fill=wood_dark)
            d.line([x + 1, y + 17, x + 17, y + 17], fill=wood_light)
            d.line([x + 17, y + 1, x + 17, y + 17], fill=wood_light)
    return img


def fonts():
    providers = [{"type": "space", "advances": {
        "\uF801": -1, "\uF802": -2, "\uF804": -4, "\uF808": -8, "\uF810": -16, "\uF820": -32,
        "\uF840": -64, "\uF880": -128, "\uF821": 1, "\uF822": 2, "\uF824": 4, "\uF828": 8,
        "\uF830": 16, "\uF831": 32, "\uF832": 64}}]
    for ch, (name, _, _) in ICONS.items():
        save_png(icon_img(ch), f"assets/{NS}/textures/font/{name}.png")
        providers.append({"type": "bitmap", "file": f"{NS}:font/{name}.png", "ascent": 8, "height": 9, "chars": [ch]})
    for camp, ch in CARD_CHARS.items():
        save_png(role_card(camp), f"assets/{NS}/textures/font/card_{camp}.png")
        providers.append({"type": "bitmap", "file": f"{NS}:font/card_{camp}.png", "ascent": 14, "height": 24, "chars": [ch]})
    save_png(skull_big(), f"assets/{NS}/textures/font/skull_big.png")
    providers.append({"type": "bitmap", "file": f"{NS}:font/skull_big.png", "ascent": 7, "height": 9, "chars": [SKULL_BIG]})
    for rows in range(1, 7):
        ch = chr(MENU_FIRST + rows)
        save_png(menu_background(rows), f"assets/{NS}/textures/font/menu_{rows}.png")
        providers.append({"type": "bitmap", "file": f"{NS}:font/menu_{rows}.png", "ascent": 13,
                          "height": 114 + 18 * rows, "chars": [ch]})
    save_json({"providers": providers}, "assets/minecraft/font/default.json")


def pack_meta():
    save_json({"pack": {"pack_format": PACK_FORMAT, "supported_formats": {"min_inclusive": PACK_FORMAT, "max_inclusive": 99},
                        "description": "Le Repas de la Mafia : décor, cadavres et interface"}}, "pack.mcmeta")
    # Icône du pack : la carte de la Mafia
    icon = Image.new("RGBA", (64, 64), (18, 14, 14, 255))
    icon.alpha_composite(role_card("mafia").resize((32, 48), Image.NEAREST), (16, 8))
    save_png(icon, "pack.png")


def main():
    if OUT.exists():
        shutil.rmtree(OUT)
    build_palette()
    decor_models()
    corpse_models()
    item_sprites()
    fonts()
    pack_meta()
    import sounds  # musiques et ambiances (numpy + ffmpeg)
    for key, seconds in sounds.build(OUT, NS).items():
        print(f"  son {key} : {seconds} s")
    files = sorted(p.relative_to(OUT).as_posix() for p in OUT.rglob("*") if p.is_file())
    print(f"{len(files)} fichiers dans {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
