#!/usr/bin/env python3
"""
Genera el diccionario inglés descargable de Crátilo (SQLite) desde Wiktionary
(kaikki.org): las N palabras más frecuentes del inglés (lista de wordfreq),
las palabras de las lecturas incluidas y los lemas de las formas flexionadas.

Uso:  python3 generar_db.py <kaikki-English.jsonl> <N> <salida.db> [lectura.json ...]

Cada fila: w = palabra (sensible a mayúsculas), j = lista JSON de entradas con
el mismo formato compacto de ingles.json (ver extraer_diccionario.py).
Tabla meta: fuente, fecha, palabras, version.
Fuente: Wiktionary (CC BY-SA 4.0) vía kaikki.org; frecuencias: wordfreq.
"""
import json
import os
import sqlite3
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from extraer_diccionario import palabras_de_lecturas, recorrer  # noqa: E402

from wordfreq import top_n_list  # noqa: E402

VERSION = 3  # 2: ejemplos de uso ("ex"); 3: sin citas de ortografía antigua


def main():
    if len(sys.argv) < 4:
        print(__doc__)
        sys.exit(1)
    kaikki, n, salida, lecturas = sys.argv[1], int(sys.argv[2]), sys.argv[3], sys.argv[4:]

    frecuentes = [w.replace("’", "'") for w in top_n_list("en", n)]
    objetivo = set(frecuentes)
    if lecturas:
        objetivo |= palabras_de_lecturas(lecturas)
    print(f"Palabras objetivo: {len(objetivo)} ({n} frecuentes + lecturas)")

    dic = {}
    recorrer(kaikki, objetivo, dic)

    # Segunda pasada: lemas de las formas flexionadas y nombres propios
    # (wordfreq los da en minúscula: "john" -> "John")
    lemas = {x["of"] for ents in dic.values() for x in ents if "of" in x}
    propios = {w.capitalize() for w in frecuentes if w not in dic}
    segunda = (lemas | propios) - set(dic)
    print(f"Encontradas: {len(dic)}; segunda pasada (lemas y nombres propios): {len(segunda)}")
    recorrer(kaikki, segunda, dic)

    if os.path.exists(salida):
        os.remove(salida)
    db = sqlite3.connect(salida)
    db.execute("CREATE TABLE palabras (w TEXT PRIMARY KEY, j TEXT NOT NULL) WITHOUT ROWID")
    db.execute("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT)")
    db.executemany("INSERT INTO palabras VALUES (?, ?)",
                   ((w, json.dumps(e, ensure_ascii=False, separators=(",", ":")))
                    for w, e in sorted(dic.items())))
    db.executemany("INSERT INTO meta VALUES (?, ?)", [
        ("fuente", "Wiktionary (CC BY-SA 4.0) vía kaikki.org"),
        ("fecha", time.strftime("%Y-%m-%d")),
        ("palabras", str(len(dic))),
        ("version", str(VERSION)),
    ])
    db.commit()
    db.execute("VACUUM")
    db.close()

    faltan = [w for w in frecuentes if w not in dic and w.capitalize() not in dic]
    con_audio = sum(1 for ents in dic.values() if any("au" in x for x in ents))
    print(f"Palabras en el diccionario: {len(dic)} (con voz humana: {con_audio})")
    print(f"Tamaño: {os.path.getsize(salida) / 1e6:.1f} MB")
    print(f"Frecuentes sin entrada ({len(faltan)}): {', '.join(faltan[:300])}")


if __name__ == "__main__":
    main()
