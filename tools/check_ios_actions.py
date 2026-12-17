#!/usr/bin/env python3
"""Comprueba en los metadatos de App Intents (Metadata.appintents/extract.actionsdata) qué parámetros de cada acción salen
en la frase principal de Atajos. Acepta la carpeta Metadata.appintents, el archivo extract.actionsdata o una IPA.

Motivo (17-dic, iPhone real con iOS 27): en «Registrar gasto en AllThis» la flecha se desplegaba sin mostrar ningún campo,
así que Importe y Comercio no se podían conectar. Desde la 0.16.1 van en la frase principal y esta comprobación lo exige.

Uso: check_ios_actions.py <Metadata.appintents | extract.actionsdata | app.ipa>   (código 1 si falta algo)
"""
import json
import sys
import zipfile
from pathlib import Path

# Acción -> parámetros que tienen que verse sin desplegar la flecha.
EN_LA_FRASE = {
    "RegistrarGastoIntent": {"importe", "comercio", "fuente"},
}


def cargar(ruta: Path) -> dict:
    if ruta.suffix == ".ipa":
        with zipfile.ZipFile(ruta) as z:
            nombre = next(n for n in z.namelist() if n.endswith("Metadata.appintents/extract.actionsdata"))
            return json.loads(z.read(nombre).decode("utf-8"))
    if ruta.is_dir():
        ruta = ruta / "extract.actionsdata"
    return json.loads(ruta.read_text(encoding="utf-8"))


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__)
        return 2
    acciones = cargar(Path(sys.argv[1])).get("actions", {})
    fallos = 0
    for nombre, quiere in EN_LA_FRASE.items():
        accion = acciones.get(nombre)
        if accion is None:
            print(f"::error::Falta la acción {nombre} en los metadatos")
            fallos += 1
            continue
        resumen = ((accion.get("actionConfiguration") or {}).get("actionSummary") or {}).get("wrapper") or {}
        frase = resumen.get("summaryString") or {}
        en_frase = set(frase.get("parameterIdentifiers") or [])
        faltan = sorted(quiere - en_frase)
        print(f"{nombre}: «{frase.get('formatString', '')}» · desplegables: {resumen.get('otherParameterIdentifiers', [])}")
        if faltan:
            print(f"::error::{nombre} no muestra {', '.join(faltan)} en la frase principal de Atajos")
            fallos += 1
    # Informe de las demás acciones (no falla): qué queda solo tras la flecha.
    for nombre, accion in sorted(acciones.items()):
        if nombre in EN_LA_FRASE:
            continue
        resumen = ((accion.get("actionConfiguration") or {}).get("actionSummary") or {}).get("wrapper") or {}
        print(f"  {nombre}: tras la flecha {resumen.get('otherParameterIdentifiers', [])}")
    return 1 if fallos else 0


if __name__ == "__main__":
    sys.exit(main())
