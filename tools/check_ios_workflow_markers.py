#!/usr/bin/env python3
"""Prueba sin red las condiciones de .github/workflows/ios.yml: qué push compila y cuál no (marcas [ios-ipa],
[ios-ipa+simulador] y [ios-simulador] exactas al principio del mensaje), qué trabajos van y en qué grupo. Imita startsWith de GitHub (sin distinguir mayúsculas; null = vacío).
Uso, desde la raíz del repositorio: python tools/check_ios_workflow_markers.py   (código 1 si algún caso falla)
"""
import yaml, re, sys
g = yaml.safe_load(open(".github/workflows/ios.yml", encoding="utf-8"))
def ev(expr, ctx):
    e = expr.strip()
    if e.startswith("${{"): e = e[3:-2].strip()
    # startsWith de GitHub: sin distinguir mayúsculas; null cuenta como cadena vacía
    e = re.sub(r"startsWith\(github\.event\.head_commit\.message, '([^']*)'\)", lambda m: f"(m or '').lower().startswith({m.group(1).lower()!r})", e)
    assert "contains(" not in e and "head_commit" not in e, e
    e = e.replace("github.event_name", "ev").replace("inputs.simulador", "sim").replace("github.run_id", "rid").replace("github.ref", "ref")
    e = e.replace("||", " or ").replace("&&", " and ")
    return eval(e, {}, ctx)
grp = re.findall(r"\$\{\{(.*?)\}\}", g["concurrency"]["group"])[1]
assert g["concurrency"]["group"].startswith("ios-${{ github.ref }}-${{") and g["concurrency"]["cancel-in-progress"] is True
for j in ("ipa", "simulador"): assert g["jobs"][j]["needs"] == "pruebas", j
T = "\n\nCo-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
casos = [  # (nombre, evento, mensaje, sim, esperado pruebas, esperado simulador[, esperado ipa; si falta, como pruebas])
 ("positivo: [ios-ipa]", "push", "[ios-ipa] Compilar iPhone" + T, False, True, False),
 ("positivo: mayúsculas", "push", "[IOS-IPA] Compilar", False, True, False),
 ("positivo: +simulador", "push", "[ios-ipa+simulador] Compilar y probar" + T, False, True, True),
 ("positivo: solo simulador", "push", "[ios-simulador] Probar" + T, False, True, True, False),
 ("positivo: solo simulador, mayúsc.", "push", "[IOS-SIMULADOR] Probar", False, True, True, False),
 ("manual sin simulador", "workflow_dispatch", None, False, True, False),
 ("manual con simulador", "workflow_dispatch", None, True, True, True),
 ("negativo: sin marca", "push", "Arreglo de textos" + T, False, False, False),
 ("negativo: marca al final", "push", "Compilar iPhone [ios-ipa]", False, False, False),
 ("negativo: reversión", "push", 'Revert "[ios-ipa] Compilar iPhone"\n\nThis reverts commit abc.', False, False, False),
 ("negativo: en el cuerpo", "push", "Docs\n\n[ios-ipa] se usa así", False, False, False),
 ("negativo: prefijo [ios-ipa", "push", "[ios-ipa Compilar", False, False, False),
 ("negativo: [ios-ipa]x", "push", "[ios-ipa]x Compilar", False, False, False),
 ("negativo: [ios-ipa] sin espacio", "push", "[ios-ipa]", False, False, False),
 ("negativo: [ios-ipa-no]", "push", "[ios-ipa-no] nada", False, False, False),
 ("negativo: [ios-ipa+sim]", "push", "[ios-ipa+sim] Compilar", False, False, False),
 ("negativo: espacio delante", "push", " [ios-ipa] Compilar", False, False, False),
 ("negativo: ios-ipa sin corchetes", "push", "ios-ipa Compilar", False, False, False),
 ("negativo: [ios-simulador]x", "push", "[ios-simulador]x Probar", False, False, False),
 ("negativo: [ios-simulador] sin esp.", "push", "[ios-simulador]", False, False, False),
 ("negativo: [ios-simulador al final", "push", "Probar [ios-simulador] ", False, False, False),
 ("negativo: reversión simulador", "push", 'Revert "[ios-simulador] Probar"', False, False, False),
 ("negativo: simulador en el cuerpo", "push", "Docs\n\n[ios-simulador] se usa así", False, False, False),
 ("negativo: [ios-simulador+ipa]", "push", "[ios-simulador+ipa] Probar", False, False, False),
 ("negativo: espacio delante, simul.", "push", " [ios-simulador] Probar", False, False, False),
 ("negativo: sin head_commit", "push", None, False, False, False),
]
fallos = 0
for n, e, m, sim, ep, es, *resto in casos:
    ei = resto[0] if resto else ep
    ctx = dict(ev=e, m=m, sim=sim, rid="99", ref="refs/heads/ios")
    p = bool(ev(g["jobs"]["pruebas"]["if"], ctx))
    ipa = p and bool(ev(g["jobs"]["ipa"]["if"], ctx))
    s = p and bool(ev(g["jobs"]["simulador"]["if"], ctx))
    gr = ev(grp, ctx)
    # Grupo: la IPA en «compila», el simulador solo en el suyo (no cancela una IPA) y lo que no compila en uno por ejecución.
    eg = "compila" if ei else "simulador" if ep else "99"
    ok = (p == ep and ipa == ei and s == es and gr == eg)
    fallos += not ok
    print(f"{'OK ' if ok else 'MAL'} {n:34} pruebas={p!s:5} ipa={ipa!s:5} simulador={s!s:5} grupo={gr}")
print(f"{len(casos)} casos, {fallos} fallos"); sys.exit(1 if fallos else 0)
