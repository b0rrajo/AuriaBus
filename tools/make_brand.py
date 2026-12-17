"""Genera los iconos y logos de AuriaBus a partir de brand/logo-original.png.
Uso: python3 tools/make_brand.py   (necesita Pillow y numpy)"""
import os
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")
TEAL = (3, 95, 114)  # #035F72

src = Image.open(os.path.join(ROOT, "brand/logo-original.png")).convert("RGB")
a = np.asarray(src).astype(np.float32)
dist = np.sqrt(((a - np.array(TEAL, np.float32)) ** 2).sum(axis=2))
# Opacidad: 0 sobre el fondo, 1 en el dibujo, rampa suave en los bordes.
alpha = np.clip((dist - 14.0) / 46.0, 0.0, 1.0)

# El símbolo (bus + puente + agua) está encima del rótulo: buscar la franja vacía entre ambos.
rows = (alpha > 0.5).sum(axis=1)
ys = np.where(rows > 0)[0]
top = ys[0]
gaps = [y for y in range(top, ys[-1]) if rows[y] == 0]
# primera franja vacía de más de 12 px por debajo del símbolo
split = next(y for i, y in enumerate(gaps) if i + 12 < len(gaps) and gaps[i + 12] == y + 12)
cols = np.where((alpha[top:split] > 0.5).sum(axis=0) > 0)[0]
box = (int(cols[0]), int(top), int(cols[-1]) + 1, int(split))
print("símbolo:", box, "rótulo desde y =", split)

rgba = np.dstack([a, alpha * 255.0]).astype(np.uint8)
symbol = Image.fromarray(rgba, "RGBA").crop(box)

def save(img, *path):
    p = os.path.join(*path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)

def fit(img, size, frac):
    """Devuelve un lienzo transparente size×size con img centrada ocupando frac del lado."""
    s = frac * size / max(img.size)
    r = img.resize((max(1, round(img.width * s)), max(1, round(img.height * s))), Image.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(r, ((size - r.width) // 2, (size - r.height) // 2))
    return canvas

DENS = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
for name, k in DENS.items():
    # Primer plano del icono adaptativo: 108 dp, el dibujo dentro de la zona segura de 66 dp.
    fg = fit(symbol, round(108 * k), 60 / 108)
    save(fg, RES, f"mipmap-{name}", "ic_launcher_foreground.png")
    # Iconos clásicos (Android 7 y anteriores): 48 dp.
    n = round(48 * k)
    big = n * 4
    sym = fit(symbol, big, 0.78)
    for shape, fname in (("square", "ic_launcher.png"), ("round", "ic_launcher_round.png")):
        mask = Image.new("L", (big, big), 0)
        d = ImageDraw.Draw(mask)
        if shape == "round":
            d.ellipse((0, 0, big - 1, big - 1), fill=255)
        else:
            d.rounded_rectangle((0, 0, big - 1, big - 1), radius=big * 0.2, fill=255)
        icon = Image.new("RGBA", (big, big), TEAL + (255,))
        icon.alpha_composite(sym)
        icon.putalpha(mask)
        save(icon.resize((n, n), Image.LANCZOS), RES, f"mipmap-{name}", fname)

# Dentro de la app: logo completo y símbolo suelto.
save(src.resize((512, 512), Image.LANCZOS), RES, "drawable-nodpi", "logo_auriabus.png")
save(fit(symbol, 512, 1.0), RES, "drawable-nodpi", "logo_symbol.png")
# Para la ficha de la tienda y la hoja de marca.
store = Image.new("RGBA", (512, 512), TEAL + (255,))
store.alpha_composite(fit(symbol, 512, 0.74))
save(store.convert("RGB"), ROOT, "brand", "icono-512.png")
save(fit(symbol, 1024, 1.0), ROOT, "brand", "simbolo-transparente.png")
