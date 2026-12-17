#!/usr/bin/env python3
"""
Extrae del diccionario abierto (Wiktionary, en formato de kaikki.org) solo las
palabras que aparecen en las lecturas de la app, y genera un JSON compacto
para app/src/main/assets/diccionario/ingles.json.

Uso:  python3 extraer_diccionario.py <kaikki-English.jsonl> <lectura.json>... <salida.json>

Por cada palabra se guarda una lista de entradas (una por categoría gramatical):
  p   categoría (noun, verb, adj...)
  ipa lista de [variante, IPA]   (variante: US, UK o "")
  sil silabeo (si Wiktionary lo trae)
  es  traducciones generales al español (sin contexto)
  def primeras definiciones en inglés
  au  grabaciones de voz humana: lista de [variante, url mp3] (US primero)
  of  lema, si la palabra es una forma de otra (p. ej. guests -> guest)
  et  etimología (texto de Wiktionary, recortado)
Fuente: Wiktionary (CC BY-SA), vía kaikki.org.
"""
import json
import re
import sys

try:
    import orjson  # mucho más rápido para 1,4 millones de líneas
    cargar = orjson.loads
except ImportError:
    cargar = json.loads

MAX_ES = 8
MAX_DEF = 3
MAX_ET = 700
MAX_EX = 2       # ejemplos de uso (modo inglés)
MAX_EX_LEN = 200

palabra_re = re.compile(r"[A-Za-z][A-Za-z'’\-]*")


def palabras_de_lecturas(rutas):
    formas = set()
    for ruta in rutas:
        with open(ruta, encoding="utf-8") as f:
            datos = json.load(f)
        for parrafo in datos["paragraphs"]:
            for w in palabra_re.findall(parrafo):
                w = w.replace("’", "'").strip("'-")
                if not w:
                    continue
                for v in {w, w.lower()}:
                    formas.add(v)
                    if v.endswith("'s"):
                        formas.add(v[:-2])
                    for parte in v.split("-"):
                        if parte:
                            formas.add(parte)
    return formas


def variante(tags):
    t = " ".join(tags or [])
    if "US" in t or "General-American" in t:
        return "US"
    if "UK" in t or "Received-Pronunciation" in t:
        return "UK"
    return ""


SUFIJOS_BENIGNOS = {"stressed", "noun", "verb", "adj", "adjective", "adverb",
                    "1", "2", "3", "improved", "us", "uk"}


def nombre_audio(x):
    """Nombre del archivo, sin ruta ni extensión, en minúsculas."""
    from urllib.parse import unquote
    n = unquote(x.split("/")[-1]).lower()
    n = re.sub(r"(\.(ogg|oga|wav|flac|mp3|opus))+$", "", n)
    return n


def calidad_audio(nombre, palabra):
    """0 = la palabra sola; 1 = la palabra con un sufijo benigno (noun, 2...);
    None = frase o forma débil grabada dentro de una frase (se descarta)."""
    p = palabra.lower().replace("-", " ").replace("_", " ").strip()
    n = re.sub(r"^en[-_ ](us|uk|gb|au|ca|nz|ie)[-_ ]", "", nombre)
    # Lingua Libre: "ll-q1860 (eng)-hablante-palabra"
    if n.startswith("ll-q1860"):
        n = n.rsplit("-", 1)[-1]
    n = n.replace("-", " ").replace("_", " ").strip()
    if n == p:
        return 0
    if "unstressed" in n or "weak" in n:
        return None
    if n.startswith(p + " "):
        resto = n[len(p) + 1:].split()
        if resto and all(r in SUFIJOS_BENIGNOS for r in resto):
            return 1
    return None


def compactar(e):
    out = {"p": e.get("pos", "")}
    ipas, vistos = [], set()
    for s in e.get("sounds", []) or []:
        ipa = s.get("ipa")
        if ipa and ipa not in vistos:
            vistos.add(ipa)
            ipas.append([variante(s.get("tags")), ipa])
    if ipas:
        # US primero, luego UK, luego el resto
        orden = {"US": 0, "UK": 1, "": 2}
        out["ipa"] = sorted(ipas, key=lambda x: orden.get(x[0], 3))[:4]

    # Grabaciones de voz humana (Wikimedia Commons). Solo se aceptan las que
    # son la palabra sola: algunas grabaciones son frases de ejemplo
    # ("was" débil se grabó como "I was there", "and" como "ham and eggs").
    audios, vistos = [], set()
    for s in e.get("sounds", []) or []:
        url = s.get("mp3_url") or s.get("ogg_url")
        if not url or url in vistos:
            continue
        nombre = nombre_audio(s.get("audio") or url)
        calidad = calidad_audio(nombre, e.get("word", ""))
        if calidad is None:
            continue
        v = variante(s.get("tags"))
        if not v:
            if nombre.startswith("en-us") or nombre.startswith("en us"):
                v = "US"
            elif nombre.startswith(("en-uk", "en uk", "en-gb", "en gb")):
                v = "UK"
        if v not in ("US", "UK"):
            continue
        vistos.add(url)
        audios.append([calidad, v, url])
    if audios:
        orden = {"US": 0, "UK": 1}
        audios.sort(key=lambda x: (x[0], orden[x[1]]))
        out["au"] = [[v, u] for _, v, u in audios][:2]

    for h in e.get("hyphenations", []) or []:
        partes = h.get("parts")
        if partes:
            out["sil"] = "·".join(partes)
            break
    if "sil" not in out:
        for h in e.get("hyphenation", []) or []:
            if isinstance(h, str) and h:
                out["sil"] = h.replace("‧", "·")
                break

    trad = list(e.get("translations", []) or [])
    for s in e.get("senses", []) or []:
        trad.extend(s.get("translations", []) or [])
    es, vistos = [], set()
    for t in trad:
        if t.get("code") == "es" or t.get("lang_code") == "es" or t.get("lang") == "Spanish":
            w = t.get("word")
            if w and w not in vistos:
                vistos.add(w)
                es.append(w)
        if len(es) >= MAX_ES:
            break
    if es:
        out["es"] = es

    defs, lema = [], None
    for s in e.get("senses", []) or []:
        for fo in (s.get("form_of") or []) + (s.get("alt_of") or []):
            if fo.get("word") and not lema:
                lema = fo["word"]
        g = s.get("glosses") or s.get("raw_glosses")
        if g and len(defs) < MAX_DEF:
            defs.append(g[-1])
    if defs:
        out["def"] = defs
    ex = ejemplos(e)
    if ex:
        out["ex"] = ex
    if lema:
        out["of"] = lema

    et = e.get("etymology_text")
    if et:
        out["et"] = et if len(et) <= MAX_ET else et[:MAX_ET].rsplit(" ", 1)[0] + "…"
    return out


# Citas con ortografía antigua o retocada por el editor: no sirven de ejemplo
ARCAICO = re.compile(r"[ſþ]|\bvv|\bVV|[a-z]vv|&c\b|\[[A-Za-z]\]|\b(thou|thee|thy|hath|doth|ye)\b")


def ejemplos(e):
    """Hasta MAX_EX ejemplos cortos de uso, primero los de los primeros sentidos;
    los ejemplos inventados antes que las citas literarias."""
    cand = []
    for i, s in enumerate(e.get("senses", []) or []):
        for x in s.get("examples") or []:
            t = (x.get("text") or "").strip()
            if 8 <= len(t) <= MAX_EX_LEN and not ARCAICO.search(t):
                cita = x.get("type") == "quotation" or bool(x.get("ref"))
                cand.append((cita, i, t))
    out = []
    for _, _, t in sorted(cand, key=lambda c: (c[0], c[1])):
        if t not in out:
            out.append(t)
        if len(out) >= MAX_EX:
            break
    return out


def recorrer(ruta, objetivo, destino):
    with open(ruta, "rb") as f:
        for linea in f:
            e = cargar(linea)
            if e.get("lang_code", "en") != "en" or e.get("word") not in objetivo:
                continue
            c = compactar(e)
            if len(c) > 1:
                destino.setdefault(e["word"], []).append(c)


def main():
    if len(sys.argv) < 4:
        print(__doc__)
        sys.exit(1)
    kaikki, lecturas, salida = sys.argv[1], sys.argv[2:-1], sys.argv[-1]
    formas = palabras_de_lecturas(lecturas)
    print(f"Formas en las lecturas: {len(formas)}")

    dic = {}
    recorrer(kaikki, formas, dic)
    # Segunda pasada: lemas de las formas flexionadas (guests -> guest)
    lemas = {x["of"] for ents in dic.values() for x in ents if "of" in x} - set(dic)
    print(f"Encontradas: {len(dic)}; lemas adicionales a buscar: {len(lemas)}")
    if lemas:
        recorrer(kaikki, lemas, dic)

    faltan = sorted(w for w in formas if w not in dic and w.lower() not in dic)
    with open(salida, "w", encoding="utf-8") as f:
        json.dump({"fuente": "Wiktionary (CC BY-SA 4.0) vía kaikki.org",
                   "palabras": dic}, f, ensure_ascii=False, separators=(",", ":"))
    print(f"Palabras en el diccionario: {len(dic)}")
    print(f"Formas sin entrada ({len(faltan)}): {', '.join(faltan[:200])}")


if __name__ == "__main__":
    main()
