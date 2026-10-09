#!/usr/bin/env python3
"""
Genera la landing (docs/, servida por GitHub Pages en noneapp.org) desde site/template.html y site/strings.json:
una página estática por idioma, con hreflang, URL canónica, datos estructurados y sitemap.
Mismo sistema que Shusher (github.com/gmoqa/shusher), para que las dos apps se vean de la misma familia.

    python3 tools/build_site.py          # páginas y sitemap
    python3 tools/build_site.py --og     # además, las imágenes para compartir (requiere google-chrome e ImageMagick)
    python3 tools/build_site.py --play   # además, la imagen destacada de Google Play en fastlane/metadata
"""
import html
import json
import pathlib
import re
import subprocess
import sys
import tempfile

BASE = "https://noneapp.org/"
LANGS = ["en", "es", "pt", "fr"]  # el primero es la portada (x-default)
FLAGS = {"en": "gb", "es": "es", "pt": "br", "fr": "fr"}
ICONS = ["block", "check", "code", "expand_more", "favorite", "folder_zip", "language", "mic", "photo_camera",
         "touch_app", "volume_up"]
CARDS = ["juice", "fruits", "park", "cookie", "school", "diaper"]  # los botones de ejemplo de la app, en su orden

ROOT = pathlib.Path(__file__).resolve().parent.parent
SITE, DOCS = ROOT / "site", ROOT / "docs"
STRINGS = json.loads((SITE / "strings.json").read_text(encoding="utf-8"))
# La del último release publicado (el APK que se descarga), no la del código en desarrollo.
VERSION = subprocess.run(["git", "describe", "--tags", "--abbrev=0"], cwd=ROOT, capture_output=True, text=True, check=True).stdout.strip().lstrip("v")


def path(lang):
    return "" if lang == LANGS[0] else f"{lang}/"


def icon_sprite():
    # Íconos Material Symbols Rounded (Apache 2.0) en línea: sin fuente de íconos externa que bloquee el render.
    out = []
    for name in ICONS:
        svg = (SITE / "icons" / f"{name}.svg").read_text()
        d = re.search(r'<path d="([^"]+)"', svg)[1]
        out.append(f'<symbol id="i-{name}" viewBox="0 -960 960 960"><path d="{d}"/></symbol>')
    return '<svg width="0" height="0" style="position:absolute" aria-hidden="true">' + "".join(out) + "</svg>"


def tiles(lang, root, extra=""):
    t = STRINGS[lang]
    return "\n".join(
        f'<div class="tile c-{c}"{extra}><img src="{root}img/cards/{c}.webp" width="256" height="256" alt="" loading="lazy">'
        f"<b>{html.escape(t['tile.' + c])}</b></div>"
        for c in CARDS
    )


def render(lang, template, sprite):
    t = STRINGS[lang]
    root = "" if lang == LANGS[0] else "../"
    url = BASE + path(lang)
    alternates = "\n".join(
        [f'<link rel="alternate" hreflang="{l}" href="{BASE + path(l)}">' for l in LANGS]
        + [f'<link rel="alternate" hreflang="x-default" href="{BASE}">']
    )
    menu = "\n".join(
        f'          <li><a href="{root}{path(l)}" hreflang="{l}" lang="{l}"'
        + (' aria-current="page"' if l == lang else "")
        + f'><img class="flag" src="{root}img/flags/{FLAGS[l]}.webp" width="24" height="18" alt="" loading="lazy">'
        + f"{html.escape(STRINGS[l]['name'])}</a></li>"
        for l in LANGS
    )
    jsonld = {
        "@context": "https://schema.org",
        "@type": "SoftwareApplication",
        "name": "None",
        "description": t["desc"],
        "url": url,
        "inLanguage": lang,
        "image": BASE + "img/icon.png",
        "operatingSystem": "Android 8.0+",
        "softwareVersion": VERSION,
        "applicationCategory": "EducationalApplication",
        "isAccessibleForFree": True,
        "offers": {"@type": "Offer", "price": "0", "priceCurrency": "USD"},
        "downloadUrl": "https://github.com/gmoqa/none/releases/latest",
        "codeRepository": "https://github.com/gmoqa/none",
    }
    values = {
        "lang": lang, "root": root, "path": path(lang), "url": url, "alternates": alternates,
        "og_image": BASE + f"img/og-{lang}.jpg", "jsonld": json.dumps(jsonld, ensure_ascii=False),
        "icons": sprite, "lang_menu": menu, "flag": FLAGS[lang], "code": lang.upper(),
        "others": json.dumps(LANGS[1:]),
        "version": VERSION,
        "og_alternates": "\n".join(f'<meta property="og:locale:alternate" content="{STRINGS[l]["og.locale"]}">'
                                   for l in LANGS if l != lang),
        "screen_tiles": tiles(lang, root), "edit_tiles": tiles(lang, root),
    }

    def sub(m):
        kind, key = m[1], m[2]
        if kind == "t":
            return html.escape(t[key])  # texto: escapado (sirve en contenido y en atributos)
        if kind == "h":
            return t[key]  # HTML propio y confiable de strings.json
        return values[key]

    page = re.sub(r"\{\{(?:(t|h):)?([\w.]+)\}\}", sub, template)
    missing = re.findall(r"\{\{[^}]*\}\}", page)
    assert not missing, f"{lang}: marcadores sin reemplazar {missing}"
    return page


def render_privacy(lang, template):
    p = json.loads((SITE / "privacy.json").read_text(encoding="utf-8"))[lang]
    root = "../" if lang == LANGS[0] else "../../"  # privacy/ está un nivel más abajo que la portada
    url = BASE + path(lang) + "privacy/"
    alternates = "\n".join(
        [f'<link rel="alternate" hreflang="{l}" href="{BASE + path(l)}privacy/">' for l in LANGS]
        + [f'<link rel="alternate" hreflang="x-default" href="{BASE}privacy/">']
    )
    sections = "\n".join(f"  <h2>{html.escape(h)}</h2>\n  <p>{body}</p>" for h, body in p["sections"])  # body: HTML propio
    values = {"lang": lang, "root": root, "url": url, "alternates": alternates, "sections": sections,
              "home": "../", "title": html.escape(p["title"]),
              "h1": html.escape(p["h1"]), "updated": html.escape(p["updated"]), "back": html.escape(p["back"])}
    page = re.sub(r"\{\{(\w+)\}\}", lambda m: values[m[1]], template)
    assert "{{" not in page, f"{lang}: marcadores sin reemplazar en privacy"
    return page


def sitemap():
    urls = []
    for page in ["", "privacy/"]:
        for lang in LANGS:
            alts = "".join(f'<xhtml:link rel="alternate" hreflang="{l}" href="{BASE + path(l) + page}"/>' for l in LANGS)
            urls.append(f"  <url><loc>{BASE + path(lang) + page}</loc>{alts}</url>")
    return ('<?xml version="1.0" encoding="UTF-8"?>\n'
            '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml">\n'
            + "\n".join(urls) + "\n</urlset>\n")


def screenshot(og, lang, size, out, quality):
    # Dibuja site/og.html con Chrome sin interfaz y lo guarda como JPEG (la mitad de peso que PNG).
    with tempfile.TemporaryDirectory() as tmp:
        page = pathlib.Path(tmp) / f"{lang}.html"
        page.write_text(og.replace("{{h1}}", html.escape(STRINGS[lang]["hero.h1"]))
                          .replace("{{bubble}}", html.escape(STRINGS[lang]["bubble"]))
                          .replace("{{tiles}}", tiles(lang, DOCS.as_uri() + "/"))
                          .replace("{{docs}}", DOCS.as_uri() + "/"), encoding="utf-8")
        shot = pathlib.Path(tmp) / f"{lang}.png"
        subprocess.run(["google-chrome", "--headless=new", "--disable-gpu", "--hide-scrollbars",
                        f"--user-data-dir={tmp}/chrome", f"--window-size={size}", "--virtual-time-budget=3000",
                        f"--screenshot={shot}", page.as_uri()], check=True, capture_output=True)
        out.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["magick", shot, "-strip", "-quality", str(quality), "-sampling-factor", "4:2:0", out], check=True)
        print(out.relative_to(ROOT))


def og_images():
    # Imagen para compartir (1200x630) por idioma.
    og = (SITE / "og.html").read_text(encoding="utf-8")
    for lang in LANGS:
        screenshot(og, lang, "1200,630", DOCS / "img" / f"og-{lang}.jpg", 85)


def play_graphics():
    # Imagen destacada de Google Play (1024x500) por idioma, con el mismo diseño que las de compartir.
    og = (SITE / "og.html").read_text(encoding="utf-8")
    for old, new in [("width: 1200px; height: 630px", "width: 1024px; height: 500px"),
                     ("grid-template-columns: 1fr 500px; gap: 40px", "grid-template-columns: 1fr 430px; gap: 36px"),
                     ("font-size: 64px", "font-size: 52px"),
                     ("font-size: 40px; font-weight: 900; margin-bottom: 28px", "font-size: 34px; font-weight: 900; margin-bottom: 20px"),
                     (".brand img { width: 72px; height: 72px;", ".brand img { width: 60px; height: 60px;")]:
        assert old in og, old
        og = og.replace(old, new)
    locales = {"en": "en-US", "es": "es-419", "pt": "pt-BR", "fr": "fr-FR"}
    for lang, loc in locales.items():
        screenshot(og, lang, "1024,500", ROOT / "fastlane" / "metadata" / "android" / loc / "images" / "featureGraphic.jpg", 92)


def main():
    template = (SITE / "template.html").read_text(encoding="utf-8")
    sprite = icon_sprite()
    for lang in LANGS:
        out = DOCS / path(lang) / "index.html"
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(render(lang, template, sprite), encoding="utf-8")
        print(out.relative_to(ROOT))
    privacy = (SITE / "privacy.html").read_text(encoding="utf-8")
    for lang in LANGS:
        out = DOCS / path(lang) / "privacy" / "index.html"
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(render_privacy(lang, privacy), encoding="utf-8")
        print(out.relative_to(ROOT))
    (DOCS / "sitemap.xml").write_text(sitemap(), encoding="utf-8")
    (DOCS / "robots.txt").write_text(f"User-agent: *\nAllow: /\nSitemap: {BASE}sitemap.xml\n")
    (DOCS / ".nojekyll").write_text("")  # GitHub Pages sirve los archivos tal cual, sin procesarlos con Jekyll
    print("docs/sitemap.xml")
    if "--og" in sys.argv:
        og_images()
    if "--play" in sys.argv:
        play_graphics()


if __name__ == "__main__":
    main()
