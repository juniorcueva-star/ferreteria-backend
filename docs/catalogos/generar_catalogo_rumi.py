"""
Pasa los catalogos de RUMI IMPORT S.A. (BALLACK, BOYAT, WUSTER, BUQUE y TORAN) a la plantilla de importacion de Ivera.

Uso: python3 -I generar.py <plantilla.xlsx> <carpeta con los .txt de pdftotext> <salida.xlsx>

Los precios son SIMULADOS (referencia de mercado en Lima, con IGV) porque los catalogos no traen precios. Las
cantidades por caja que el catalogo no indica se asumen segun la costumbre del rubro y quedan marcadas.
"""
import math
import re
import sys
from fractions import Fraction

import openpyxl
from openpyxl.styles import PatternFill

PLANTILLA, CARPETA, SALIDA = sys.argv[1], sys.argv[2], sys.argv[3]
SIMULADO = "Precio simulado"
filas = []          # filas de la hoja Productos
codigos = set()


# ---------------------------------------------------------------- utilidades

def pulgadas(texto):
    """'1/4' -> 0.25; '1.1/2' o '1 1/2' -> 1.5; '7/8"' -> 0.875."""
    t = texto.replace('"', '').replace('”', '').replace('*', '').strip()
    t = t.replace('.', ' ') if re.match(r'^\d+\.\d+/\d+$', t) else t
    total = 0.0
    for parte in t.split():
        total += float(Fraction(parte))
    return total


def redondear(precio):
    """Precios de vitrina: centimos de 0.01 bajo S/ 0.50, de 0.05 bajo S/ 10, de 0.10 bajo S/ 100 y enteros arriba."""
    if precio < 0.5:
        paso = 0.01
    elif precio < 10:
        paso = 0.05
    elif precio < 100:
        paso = 0.10
    else:
        paso = 1.0
    return round(math.ceil(precio / paso - 1e-9) * paso, 2)


def interpolar(tabla, x):
    """tabla = [(x, y), ...] ordenada; interpolacion lineal (y extrapolacion por los extremos)."""
    if x <= tabla[0][0]:
        return tabla[0][1] * x / tabla[0][0] if tabla[0][0] else tabla[0][1]
    for (x1, y1), (x2, y2) in zip(tabla, tabla[1:]):
        if x <= x2:
            return y1 + (y2 - y1) * (x - x1) / (x2 - x1)
    (x1, y1), (x2, y2) = tabla[-2], tabla[-1]
    return y2 + (y2 - y1) * (x - x2) / (x2 - x1)


def codigo_libre(base):
    c = re.sub(r'[^A-Z0-9.\-]', '', base.upper().replace('/', '-').replace(' ', '').replace('"', ''))[:30]
    original, n = c, 2
    while c in codigos:
        sufijo = f"-{n}"
        c = original[:30 - len(sufijo)] + sufijo
        n += 1
    codigos.add(c)
    return c


# Se reutilizan las categorias que el sistema ya trae (V2 y V9) para no repetirlas en la caja
CATEGORIA = {
    "Clavos": "Clavos y tornillos", "Alcayatas": "Clavos y tornillos",
    "Bisagras": "Bisagras y cerrajeria", "Candados": "Bisagras y cerrajeria", "Cerraduras y chapas": "Bisagras y cerrajeria",
    "Cadenas": "Cadenas y cables", "Cables de acero": "Cadenas y cables", "Alambres": "Cadenas y cables",
    "Puntas y accesorios": "Herramientas", "Machos de roscar": "Herramientas", "Llaves Allen": "Herramientas",
    "Cintillos": "Electricidad",
    "Templadores": "Maniobras e izaje", "Grapas para cable": "Maniobras e izaje", "Grilletes": "Maniobras e izaje",
    "Ganchos": "Maniobras e izaje", "Poleas y patescas": "Maniobras e izaje", "Guardacabos": "Maniobras e izaje",
    "Cáncamos": "Maniobras e izaje", "Tensores y winches": "Maniobras e izaje", "Eslingas": "Maniobras e izaje",
}


def producto(codigo, nombre, categoria, marca, unidad, presentaciones, tipo="", medida="", acabado="",
             descripcion="", observacion=""):
    """presentaciones = [(nombre, factor, precio, principal)]. La primera fila lleva los datos del producto."""
    codigo = codigo_libre(codigo)
    categoria = CATEGORIA.get(categoria, categoria)
    nota = "; ".join(x for x in [SIMULADO, observacion] if x)
    for i, (pres, factor, precio, principal) in enumerate(presentaciones):
        primera = i == 0
        filas.append([
            codigo,
            nombre[:150],
            categoria if primera else None,
            marca if primera else None,
            unidad,
            (tipo or None) if primera else None,
            (medida or None) if primera else None,
            (acabado or None) if primera else None,
            (descripcion[:300] or None) if primera else None,
            pres,
            factor,
            redondear(precio),
            None,
            None,
            "SI" if principal else "NO",
            nota if primera else None,
        ])


def caja(unitario, cantidad, descuento=0.10):
    return unitario * cantidad * (1 - descuento)


def leer(nombre):
    with open(f"{CARPETA}/{nombre}", encoding="utf-8") as f:
        return f.read()


def con_codigo(texto):
    """Lineas '43100120000 DESCRIPCION...' del catalogo."""
    for linea in texto.splitlines():
        m = re.match(r'^\s*(\d{9,11})\s+(.+?)\s*$', linea)
        if m:
            yield m.group(1), re.sub(r'\s{2,}', ' ', m.group(2))


def limpiar(descripcion):
    d = descripcion.replace('""', '"').replace('”', '"').rstrip('"').strip()
    d = re.sub(r'\s*-\s*(BALLACK|BOYAT|WUSTER)\s*$', '', d)
    return re.sub(r'\s+', ' ', d)


# ---------------------------------------------------------------- BALLACK y BOYAT: brocas

# Precio de referencia de una broca HSS-M2 con 5% de cobalto segun el diametro en pulgadas
COBALTO = [(1 / 32, 3.0), (1 / 16, 3.5), (3 / 32, 4.0), (1 / 8, 4.5), (5 / 32, 5.5), (3 / 16, 6.5), (7 / 32, 8.0),
           (1 / 4, 9.5), (9 / 32, 11.0), (5 / 16, 13.0), (3 / 8, 18.0), (7 / 16, 24.0), (1 / 2, 30.0), (5 / 8, 55.0),
           (3 / 4, 75.0)]
FAMILIAS_BROCA = {
    # prefijo: (nombre base, tipo, acabado, factor de precio, marca, empaque)
    "431": ("Broca HSS-M2 +5% cobalto", "HSS-M2 cobalto", "", 1.0, "BALLACK", "Caja"),
    "497": ("Broca HSS-M2 +5% cobalto", "HSS-M2 cobalto", "", 1.0, "BALLACK", "Empaque cartón"),
    "432": ("Broca HSS-M2 nitrurada ámbar", "HSS-M2 nitrurada", "Ámbar", 0.65, "BALLACK", "Caja"),
    "498": ("Broca HSS-M2 nitrurada ámbar", "HSS-M2 nitrurada", "Ámbar", 0.65, "BALLACK", "Empaque cartón"),
    "509": ("Broca HSS-M2 milimétrica +5% cobalto", "HSS-M2 cobalto", "", 1.0, "BALLACK", "Caja"),
    "499": ("Broca HSS-M2 milimétrica +5% cobalto", "HSS-M2 cobalto", "", 1.0, "BALLACK", "Empaque cartón"),
    "513": ("Broca HSS-M2", "HSS-M2", "", 0.55, "BOYAT", "Caja"),
    "514": ("Broca HSS-M2 con hélice de titanio ámbar", "HSS-M2 titanio", "Ámbar", 0.70, "BOYAT", "Caja"),
}
SDS_POR_DIAMETRO = [(3 / 16, 7.0), (1 / 4, 8.0), (5 / 16, 10.0), (3 / 8, 12.0), (1 / 2, 18.0), (5 / 8, 28.0), (3 / 4, 40.0)]
SDS_POR_LARGO = [(110, 1.0), (160, 1.2), (210, 1.45), (310, 1.9), (450, 2.6)]
CONCRETO = [(3 / 16, 4.0), (1 / 4, 5.0), (5 / 16, 6.0), (3 / 8, 8.0), (1 / 2, 12.0), (5 / 8, 18.0), (3 / 4, 25.0)]
PASAMURO = [(1 / 4, 10.0), (5 / 16, 12.0), (3 / 8, 15.0), (1 / 2, 22.0), (5 / 8, 35.0), (3 / 4, 48.0)]
PASAMURO_LARGO = [(200, 1.0), (300, 1.35), (400, 1.7)]


def brocas():
    for codigo, desc in con_codigo(leer("CATALOGO_FERRETERIA-BALLACK.pdf.txt")):
        prefijo = codigo[:3]
        d = limpiar(desc)
        if prefijo in FAMILIAS_BROCA:
            base, tipo, acabado, factor, marca, empaque = FAMILIAS_BROCA[prefijo]
            mm = re.search(r'(\d+(?:\.\d+)?)\s?MM', d.replace('1 0MM', '10MM'))
            if mm:
                medida = f"{mm.group(1)} mm"
                diam = float(mm.group(1)) / 25.4
            else:
                frac = re.search(r'(\d+/\d+)\s*"', d)
                medida = f'{frac.group(1)}"'
                diam = pulgadas(frac.group(1))
            piezas = int(re.search(r'/\s*(\d+)\s*PZA', d.replace('//', '/')).group(1))
            unitario = interpolar(COBALTO, diam) * factor
            mango = " con mango reducido a 1/2\"" if "MANGO" in d else ""
            sufijo = " (empaque cartón)" if empaque == "Empaque cartón" else ""
            pres = [("Unidad", 1, unitario, True)]
            if piezas > 1:
                pres.append((f"{empaque} x{piezas}", piezas, caja(unitario, piezas), False))
            producto(codigo, f"{base} {medida}{mango}{sufijo}", "Brocas", marca, "UNIDAD", pres, tipo=tipo, medida=medida,
                     acabado=acabado, descripcion=f"{d} ({marca})")
        elif prefijo == "510":
            m = re.search(r'(\d+/\d+)"\s*X\s*(\d+)mm', d)
            diam, largo = pulgadas(m.group(1)), int(m.group(2))
            precio = interpolar(SDS_POR_DIAMETRO, diam) * interpolar(SDS_POR_LARGO, largo)
            producto(codigo, f'Broca SDS Plus {m.group(1)}" x {largo} mm', "Brocas", "BALLACK", "UNIDAD",
                     [("Unidad", 1, precio, True)], tipo="SDS Plus", medida=f'{m.group(1)}" x {largo} mm',
                     descripcion="Broca para rotomartillo con encastre SDS Plus, para concreto")
        elif prefijo == "511":
            m = re.search(r'(\d+/\d+)"\s*X\s*(\d+)mm', d)
            diam, largo = pulgadas(m.group(1)), int(m.group(2))
            producto(codigo, f'Broca para concreto {m.group(1)}" x {largo} mm', "Brocas", "BALLACK", "UNIDAD",
                     [("Unidad", 1, interpolar(CONCRETO, diam), True)], tipo="Concreto", medida=f'{m.group(1)}" x {largo} mm',
                     descripcion="Broca con punta de carburo para concreto y ladrillo")
        elif prefijo == "512":
            m = re.search(r'(\d+/\d+)"\s*X\s*(\d+)mm', d.replace("P /", "P/"))
            diam, largo = pulgadas(m.group(1)), int(m.group(2))
            nota = ""
            por_codigo = int(codigo[-3:])
            if por_codigo != largo:
                nota = f"El catálogo dice {largo} mm pero el código indica {por_codigo} mm: se usó {por_codigo} mm"
                largo = por_codigo
            precio = interpolar(PASAMURO, diam) * interpolar(PASAMURO_LARGO, largo)
            producto(codigo, f'Broca pasamuro para concreto {m.group(1)}" x {largo} mm', "Brocas", "BALLACK", "UNIDAD",
                     [("Unidad", 1, precio, True)], tipo="Pasamuro", medida=f'{m.group(1)}" x {largo} mm',
                     descripcion="Broca larga para atravesar muros de concreto", observacion=nota)


# ---------------------------------------------------------------- BALLACK: accesorios y abrasivos

def accesorios():
    for tipo, nombre in (("PH", "Phillips"), ("PZ", "Pozidriv")):
        for num in (1, 2, 3):
            for largo, por_caja, precio in ((25, 50, 1.50), (50, 30, 2.50)):
                producto(f"BAL-PUNTA-{tipo}{num}-{largo}", f"Punta de destornillador {nombre} {tipo}{num} 1/4\" x {largo} mm",
                         "Puntas y accesorios", "BALLACK", "UNIDAD",
                         [("Unidad", 1, precio, True), (f"Caja x{por_caja}", por_caja, caja(precio, por_caja, 0.15), False)],
                         tipo=nombre, medida=f'{tipo}{num} 1/4" x {largo} mm', descripcion="Encastre hexagonal de 1/4\"")
    adaptadores = [("1/4", 48), ("1/4", 65), ("5/16", 48), ("5/16", 65), ("3/8", 48), ("3/8", 65), ("7/16", 48), ("7/16", 65)]
    base = {"1/4": 4.50, "5/16": 5.00, "3/8": 5.50, "7/16": 6.00}
    for med, largo in adaptadores:
        nota = "El catálogo lista 7/16 x 65 mm dos veces: se asumió que una es 7/16 x 48 mm" if (med, largo) == ("7/16", 48) else ""
        producto(f"BAL-ADAP-{med}-{largo}", f'Adaptador magnético para tuerca hexagonal {med}" x {largo} mm', "Puntas y accesorios",
                 "BALLACK", "UNIDAD", [("Unidad", 1, base[med] + (1.0 if largo == 65 else 0), True)], tipo="Magnético",
                 medida=f'{med}" x {largo} mm', descripcion="Dado magnético para atornillar autoperforantes con taladro",
                 observacion=nota)
    for med, precio in (("5/32", 18), ("3/16", 20), ("1/4", 22), ("5/16", 26), ("3/8", 30), ("7/16", 36), ("1/2", 42), ("5/8", 60)):
        producto(f"BAL-MACHO-{med}", f'Macho de roscar HSS {med}" (juego de 3)', "Machos de roscar", "BALLACK", "UNIDAD",
                 [("Juego de 3", 1, precio, True)], tipo="Pulgada", medida=f'{med}"',
                 descripcion="Acero de alta velocidad. Juego de 3 piezas: cónico, intermedio y plano. Se vende por juego")
    for med, precio in (("4", 18), ("5", 19), ("6", 21), ("8", 25), ("10", 30), ("12", 40)):
        producto(f"BAL-MACHO-M{med}", f"Macho de roscar HSS {med} mm (juego de 3)", "Machos de roscar", "BALLACK", "UNIDAD",
                 [("Juego de 3", 1, precio, True)], tipo="Milimétrico", medida=f"{med} mm",
                 descripcion="Acero de alta velocidad. Juego de 3 piezas: cónico, intermedio y plano. Se vende por juego")
    allen_pulg = [("1/8", 50, 1.00), ("5/32", 20, 1.20), ("3/16", 20, 1.50), ("1/4", 20, 2.00), ("5/16", 10, 3.00),
                  ("3/8", 10, 4.00), ("1/2", 10, 6.00)]
    for med, bolsa, precio in allen_pulg:
        producto(f"BAL-ALLEN-{med}", f'Llave Allen {med}" acero grado 8', "Llaves Allen", "BALLACK", "UNIDAD",
                 [("Unidad", 1, precio, True), (f"Bolsa x{bolsa}", bolsa, caja(precio, bolsa, 0.15), False)],
                 tipo="Pulgada", medida=f'{med}"', acabado="Arenado")
    allen_mm = [("3", 50, 1.00), ("4", 20, 1.20), ("5", 20, 1.50), ("6", 20, 2.00), ("8", 10, 3.00), ("10", 10, 4.00),
                ("12", 10, 5.50), ("14", 5, 7.00)]
    for med, bolsa, precio in allen_mm:
        producto(f"BAL-ALLEN-M{med}", f"Llave Allen {med} mm acero grado 8", "Llaves Allen", "BALLACK", "UNIDAD",
                 [("Unidad", 1, precio, True), (f"Bolsa x{bolsa}", bolsa, caja(precio, bolsa, 0.15), False)],
                 tipo="Milimétrica", medida=f"{med} mm", acabado="Arenado")
    discos = [
        ("BAL-DISCO-FLAP-412", 'Disco flap 4.1/2" x 7/8" grano 120', "Flap", '4.1/2" x 7/8" G120', 6.50, 10),
        ("BAL-DISCO-DESB-412", 'Disco de desbaste 4.1/2" x 1/4" x 7/8"', "Desbaste", '4.1/2" x 1/4" x 7/8"', 7.00, 25),
        ("BAL-DISCO-CORTE-412", 'Disco de corte para metal 4.1/2" x 3/64" x 7/8"', "Corte metal", '4.1/2" x 3/64" x 7/8"', 3.00, 25),
        ("BAL-DISCO-CORTE-7", 'Disco de corte para metal 7" x 1/16" x 7/8"', "Corte metal", '7" x 1/16" x 7/8"', 6.50, 10),
        ("BAL-DISCO-CORTE-9", 'Disco de corte para metal 9" x 1/8" x 7/8"', "Corte metal", '9" x 1/8" x 7/8"', 10.00, 10),
        ("BAL-DISCO-CORTE-14", 'Disco de corte para metal 14" x 7/64" x 1"', "Corte metal", '14" x 7/64" x 1"', 22.00, 5),
        ("BAL-DISCO-ABR-412", 'Disco abrasivo de corte para metal 4.1/2" x 5/64" x 7/8"', "Abrasivo metal", '4.1/2" x 5/64" x 7/8"', 3.50, 25),
        ("BAL-DISCO-INOX-412", 'Disco de corte para metal e inox 4.1/2" x 1 mm x 7/8"', "Corte inox", '4.1/2" x 1 mm x 7/8"', 3.80, 25),
        ("BAL-DISCO-INOX-7", 'Disco de corte para metal e inox 7" x 1/16" x 7/8"', "Corte inox", '7" x 1/16" x 7/8"', 7.50, 10),
    ]
    for codigo, nombre, tipo, medida, precio, por_caja in discos:
        nota = 'El catálogo dice 4.1/2" x 1" x 7/8": el espesor real es 1 mm' if codigo == "BAL-DISCO-INOX-412" else ""
        producto(codigo, nombre, "Discos abrasivos", "BALLACK", "UNIDAD",
                 [("Unidad", 1, precio, True), (f"Caja x{por_caja}", por_caja, caja(precio, por_caja), False)],
                 tipo=tipo, medida=medida, observacion="; ".join(x for x in ["Cantidad por caja asumida", nota] if x))


# ---------------------------------------------------------------- WUSTER

REMACHE = {3 / 32: 0.04, 1 / 8: 0.06, 5 / 32: 0.09, 3 / 16: 0.14, 1 / 4: 0.28}


def wuster():
    texto = leer("CATALOGO-WUSTER_f_comp.pdf.txt")
    for med, perno, taco, por_caja in (("1/4", 1.00, 0.60, 50), ("3/8", 2.20, 1.20, 50), ("1/2", 3.50, 2.00, 25),
                                       ("5/8", 6.00, 3.50, 25), ("3/4", 9.00, 5.00, 10)):
        producto(f"WUS-PEXP-{med}", f'Perno de expansión {med}" zincado', "Anclajes y expansión", "WUSTER", "UNIDAD",
                 [("Unidad", 1, perno, True), (f"Caja x{por_caja}", por_caja, caja(perno, por_caja), False)],
                 tipo="Perno de expansión", medida=f'{med}"', acabado="Zincado",
                 descripcion="ANSI B18.2.1, acero bajo carbono A36, 75,000 PSI",
                 observacion="El catálogo no indica el largo ni la cantidad por caja: confirmar")
        producto(f"WUS-TEXP-{med}", f'Taco de expansión {med}" zincado', "Anclajes y expansión", "WUSTER", "UNIDAD",
                 [("Unidad", 1, taco, True), (f"Caja x{por_caja}", por_caja, caja(taco, por_caja), False)],
                 tipo="Taco de expansión", medida=f'{med}"', acabado="Zincado",
                 observacion="Cantidad por caja asumida")
    # Remaches pop: el texto viene en dos columnas
    for m in re.finditer(r'(\d{9,11})\s+REMACHES POP DE ALUMINIO\s+(\d+/\d+)\*\s*(\d+(?:/\d+)?)', texto):
        codigo, diam, largo = m.group(1), m.group(2), m.group(3)
        # Patron del codigo: 0610 + diametro (014 = 1/4, 316 = 3/16...) + largo (0012 = 1/2, 0100 = 1")
        d3 = {"1/4": "014", "1/8": "018", "3/16": "316", "3/32": "332", "5/32": "532"}[diam]
        l4 = (largo.replace("/", "").rjust(4, "0")) if "/" in largo else largo.ljust(3, "0").rjust(4, "0")
        esperado = "0610" + d3 + l4
        nota = "" if codigo == esperado else f"El catálogo dice {codigo}: por el patrón de códigos se usó {esperado}"
        codigo = esperado
        unitario = REMACHE[pulgadas(diam)] * (1 + pulgadas(largo) * 0.6)
        pres = [("Unidad", 1, unitario, False), ("Ciento", 100, unitario * 100 * 0.85, True)]
        if pulgadas(diam) <= 5 / 32:
            pres.append(("Millar", 1000, unitario * 1000 * 0.75, False))
        producto(codigo, f'Remache pop de aluminio {diam}" x {largo}"', "Remaches pop", "WUSTER", "UNIDAD", pres,
                 tipo="Pop aluminio", medida=f'{diam}" x {largo}"', observacion=nota)
    for med, codigo, precio in (("M5", "27300500000", 0.50), ("M6", "27300600000", 0.60), ("M8", "27300800000", 0.90),
                                ("M10", "27300100000", 1.30)):
        producto(codigo, f"Tuerca remache zincada {med}", "Tuercas", "WUSTER", "UNIDAD",
                 [("Unidad", 1, precio, True), ("Ciento", 100, precio * 100 * 0.85, False)], tipo="Remache",
                 medida=med, acabado="Zincado",
                 observacion="El código de M5 aparece junto a otro código repetido en el catálogo: revisar" if med == "M5" else "")
    cintillos = [("2.5 x 80", 2.5), ("2.5 x 100", 3.0), ("2.5 x 200", 5.0), ("3.6 x 150", 5.0), ("3.6 x 200", 6.5),
                 ("4.8 x 200", 9.0), ("4.8 x 250", 11.0), ("4.8 x 280", 12.0), ("4.8 x 300", 13.0), ("4.8 x 380", 16.0),
                 ("4.8 x 400", 17.0), ("4.8 x 450", 19.0), ("4.8 x 500", 22.0), ("4.8 x 550", 24.0), ("7.6 x 300", 22.0),
                 ("7.6 x 370", 26.0), ("7.6 x 400", 28.0), ("7.6 x 500", 34.0), ("9 x 500", 40.0), ("9 x 600", 48.0),
                 ("9 x 750", 60.0)]
    for med, bolsa in cintillos:
        producto(f"WUS-CINT-{med.replace(' x ', 'X')}", f"Cintillo amarra cable de nylon {med} mm", "Cintillos", "WUSTER",
                 "UNIDAD", [("Bolsa x100", 100, bolsa, True), ("Unidad", 1, max(0.05, bolsa / 100 * 1.4), False)],
                 tipo="Nylon", medida=f"{med} mm", observacion="Cantidad por bolsa asumida (100)")
    abrazaderas = ["3/8", "1/2", "5/8", "3/4", "7/8", "1", "1.1/4", "1.1/2", "1.3/4", "2", "2.1/4", "2.1/2", "2.3/4", "3",
                   "3.1/4", "3.1/2", "4", "5", "6"]
    for med in abrazaderas:
        d = pulgadas(med)
        precio = 0.40 + d * 0.75
        pres = [("Unidad", 1, precio, True)]
        if d < 1:
            pres.append(("Ciento", 100, precio * 100 * 0.85, False))
        producto(f"WUS-ABRAZ-{med}", f'Abrazadera galvanizada {med}"', "Abrazaderas", "WUSTER", "UNIDAD", pres,
                 tipo="Galvanizada", medida=f'{med}"', acabado="Galvanizado")
    armellas = [("cerrada", "366", ["00#", "0#", "1#", "2#", "3#", "4#", "5#", "6#", "8#", "12#", "14#"]),
                ("abierta", "365", ["1/2", "5/8", "3/4", "1", "1.1/4", "1.1/2"]),
                ("tipo L", "367", ["1/2", "5/8", "3/4", "1", "1.1/4", "1.1/2"])]
    for tipo, cod, medidas in armellas:
        for i, med in enumerate(medidas):
            precio = 0.08 + 0.05 * i
            etiqueta = med if "#" in med else f'{med}"'
            producto(f"WUS-ARM{cod}-{med.replace('#', 'N')}", f"Armella {tipo} dorada {etiqueta}", "Armellas", "WUSTER",
                     "UNIDAD", [("Unidad", 1, precio, False), ("Ciento", 100, precio * 100 * 0.8, True)],
                     tipo=tipo.capitalize(), medida=etiqueta, acabado="Dorado", descripcion=f"Código de familia {cod}")
    for mm, codigo, precio in ((30, "35200300003", 6), (40, "35200400003", 8), (50, "35200500003", 11),
                               (60, "35200600003", 14), (70, "35200700004", 18)):
        producto(codigo, f"Candado de hierro {mm} mm con 3 llaves", "Candados", "WUSTER", "UNIDAD",
                 [("Unidad", 1, precio, True)], tipo="Hierro", medida=f"{mm} mm")
    for med, codigo, precio in (("1", "05501000000", 1.00), ("1.1/2", "05501120000", 1.50), ("2", "05502000000", 2.20),
                                ("2.1/2", "05502120000", 3.00), ("3", "05503000000", 4.00), ("3.1/2", "05503120000", 5.00),
                                ("4", "05504000000", 6.50)):
        producto(codigo, f'Bisagra pesada fija aluminizada {med}" con tornillos', "Bisagras", "WUSTER", "UNIDAD",
                 [("Unidad", 1, precio, True), ("Par", 2, precio * 2, False)], tipo="Pesada fija", medida=f'{med}"',
                 acabado="Aluminizado")
    for med, codigo, precio in (("2.1/2", "06902120000", 4.00), ("3", "06903000000", 5.50), ("3.1/2", "06903120000", 7.00),
                                ("4", "06904000000", 9.00)):
        producto(codigo, f'Bisagra pesada pin removible aluminizada {med}" con tornillos', "Bisagras", "WUSTER", "UNIDAD",
                 [("Unidad", 1, precio, True), ("Par", 2, precio * 2, False)], tipo="Pin removible", medida=f'{med}"',
                 acabado="Aluminizado")
    producto("05000400300", 'Bisagra capuchina cromada 4" x 3" con tornillos', "Bisagras", "WUSTER", "UNIDAD",
             [("Unidad", 1, 6.0, True), ("Par", 2, 12.0, False)], tipo="Capuchina", medida='4" x 3"', acabado="Cromado",
             observacion="El catálogo dice 5000400300 (falta un dígito): se usó 05000400300")
    producto("05100400300", 'Bisagra capuchina dorada 4" x 3" con tornillos', "Bisagras", "WUSTER", "UNIDAD",
             [("Unidad", 1, 6.5, True), ("Par", 2, 13.0, False)], tipo="Capuchina", medida='4" x 3"', acabado="Dorado",
             observacion="Este código aparece repetido en otras filas del catálogo: revisar")
    cerraduras = [
        ("WUS-POMO-BANO", "Cerradura de pomo para baño acero inoxidable", 35.0, "Pomo baño", "Placa 75 mm, pomo SS201, caja de 20"),
        ("WUS-POMO-DORM", "Cerradura de pomo para dormitorio acero inoxidable", 38.0, "Pomo dormitorio", "Placa 75 mm, 3 llaves, caja de 20"),
        ("WUS-MANIJA-DORM", "Cerradura de manija para dormitorio", 45.0, "Manija dormitorio", "Placa 64 mm, manija de aluminio, 3 llaves"),
        ("WUS-CREMONA", "Chapa cremona para gabinete", 15.0, "Cremona", "Zinc cromado, 2 llaves de bronce"),
        ("WUS-H202", "Chapa para muebles con llaves mod. H202", 6.0, "Muebles", ""),
        ("WUS-103-16", "Cerradura de lengüeta corta con llaves mod. 103-16", 7.0, "Lengüeta", ""),
        ("WUS-105-23", "Cerradura de botón para vitrina con llaves mod. 105-23", 8.0, "Vitrina", ""),
        ("WUS-288-16", "Cerradura trampa liviana con llaves mod. 288-16", 9.0, "Trampa liviana", ""),
        ("WUS-288-19", "Cerradura trampa pesada con llaves mod. 288-19", 11.0, "Trampa pesada", ""),
        ("WUS-138-22", "Chapa para muebles de melamine con llaves mod. 138-22", 7.0, "Melamine", ""),
        ("WUS-603", "Cerradura para caja térmica con llaves mod. 603", 10.0, "Caja térmica", ""),
    ]
    for codigo, nombre, precio, tipo, desc in cerraduras:
        producto(codigo, nombre, "Cerraduras y chapas", "WUSTER", "UNIDAD", [("Unidad", 1, precio, True)], tipo=tipo,
                 descripcion=desc)


# ---------------------------------------------------------------- BUQUE

def buque():
    estriados = [("2.7 x 25", 5.0), ("2.7 x 30", 5.5), ("2.7 x 40", 6.5), ("3.5 x 50", 9.0), ("3.5 x 60", 10.5),
                 ("4.0 x 75", 14.0), ("4.0 x 90", 16.0), ("4.5 x 90", 18.0), ("4.5 x 100", 20.0)]
    for med, cja in estriados:
        producto(f"BUQ-CLAVO-EST-{med.replace(' x ', 'X')}", f"Clavo de acero para concreto estriado {med} mm", "Clavos",
                 "BUQUE", "UNIDAD", [("Caja x100", 100, cja, True), ("Unidad", 1, max(0.05, cja / 100 * 1.4), False)],
                 tipo="Estriado", medida=f"{med} mm", observacion="Cantidad por caja asumida (100)")
    lisos = [("2.0 x 20", 3.5), ("2.0 x 25", 4.0), ("2.0 x 30", 4.5), ("2.5 x 30", 5.0), ("2.5 x 40", 6.0),
             ("2.5 x 50", 7.0), ("3.0 x 60", 8.5), ("3.0 x 75", 10.0)]
    for med, cja in lisos:
        producto(f"BUQ-CLAVO-LIS-{med.replace(' x ', 'X')}", f"Clavo de acero para concreto liso negro {med} mm", "Clavos",
                 "BUQUE", "UNIDAD", [("Caja x100", 100, cja, True), ("Unidad", 1, max(0.05, cja / 100 * 1.4), False)],
                 tipo="Liso", medida=f"{med} mm", acabado="Negro", observacion="Cantidad por caja asumida (100)")
    alcayatas = [("28703000300", "3.0 x 30", "3.0 x 30"), ("28703500400", "3.5 x 40", "3.5 x 40"),
                 ("28703500500", "3.0 x 50", "3.5 x 50"), ("28704000650", "4.0 x 65", "4.0 x 65"),
                 ("28704000750", "3.0 x 75", "4.0 x 75"), ("28704500900", "4.5 x 90", "4.5 x 90"),
                 ("28704501000", "4.5 x 100", "4.5 x 100")]
    for i, (codigo, dice, segun_codigo) in enumerate(alcayatas):
        nota = "" if dice == segun_codigo else f"El catálogo dice {dice} mm pero el código indica {segun_codigo} mm: se usó {segun_codigo}"
        precio = 0.10 + 0.05 * i
        producto(codigo, f"Alcayata estriada galvanizada {segun_codigo} mm", "Alcayatas", "BUQUE", "UNIDAD",
                 [("Unidad", 1, precio, False), ("Ciento", 100, precio * 100 * 0.8, True)], tipo="Estriada",
                 medida=f"{segun_codigo} mm", acabado="Galvanizado", observacion=nota)


# ---------------------------------------------------------------- TORAN (maniobras)

def toran():
    # Cadena grado 30 galvanizada: (medida, mm, peso kg por 100 m, presentacion en metros)
    g30 = [('3/32"', "5.5", 62, 200), ('1/8"', "3.2", 19, 130), ('5/32"', "4.0", 31, 80), ('3/16"', "4.7", 44, 60),
           ('7/16"', "11.11", 277, 60), ('1/4"', "6.35", 84, 59), ('5/16"', "7.94", 135, 38), ('3/8"', "9.50", 206, 24),
           ('7/8"', "22.20", 1104, 24), ('1/2"', "12.70", 353, 14), ('5/8"', "15.84", 563, 12), ('3/4"', "19.00", 816, 8.5)]
    for med, mm, peso, rollo in g30:
        kg_por_m = peso / 100
        por_metro = max(1.0, kg_por_m * 12.5)
        nota = {'7/16"': 'El catálogo la lista como 3/16" (11.11 mm): por el grosor se asumió 7/16"',
                '7/8"': 'El catálogo la lista como 3/8" (22.20 mm): por el grosor se asumió 7/8"',
                '3/32"': 'El catálogo dice 3/32" (5.5 mm): revisar la medida'}.get(med, "")
        producto(f"TOR-CAD30-{med}", f"Cadena galvanizada grado 30 eslabón corto {med}", "Cadenas", "TORAN", "METRO",
                 [("Metro", 1, por_metro, True), ("Kilo", round(1 / kg_por_m, 3), 12.5, False),
                  (f"Rollo {rollo:g} m", rollo, caja(por_metro, rollo, 0.12), False)],
                 tipo="Grado 30", medida=f"{med} ({mm} mm)", acabado="Galvanizado",
                 descripcion=f"Peso aprox. {peso} kg por 100 m; se puede vender por metro o por kilo", observacion=nota)
    for med, mm, barril, precio in (('1/4"', "6", 600, 18.0), ('5/16"', "8", 300, 28.0), ('3/8"', "10", 200, 40.0),
                                    ('1/2"', "13", 100, 60.0)):
        producto(f"TOR-CADG80-{med}", f"Cadena grado 80 negra eslabón corto {med}", "Cadenas", "TORAN", "METRO",
                 [("Metro", 1, precio, True), (f"Barril {barril} m", barril, caja(precio, barril, 0.12), False)],
                 tipo="Grado 80", medida=f"{med} ({mm} mm)", acabado="Negro", descripcion="Cadena de aleación para izaje")
    for mm, precio in (("1.6", 1.50), ("2.0", 2.00), ("2.5", 2.50), ("3.0", 3.00)):
        producto(f"TOR-CADPLANA-{mm}", f"Cadena eslabonada plana cromada {mm} mm", "Cadenas", "TORAN", "METRO",
                 [("Metro", 1, precio, True), ("Rollo 25 m", 25, caja(precio, 25), False)], tipo="Eslabonada plana",
                 medida=f"{mm} mm", acabado="Cromado")
    pvc = [("1.5-2.0", 0.60), ("1.5-2.5", 0.70), ("2.0-3.0", 0.90), ("2.5-3.5", 1.10), ("3.0-4.0", 1.40),
           ("4.0-5.0", 2.00), ("5.0-6.0", 2.80), ("6.0-7.0", 3.50), ("7.0-8.0", 4.20)]
    for med, precio in pvc:
        producto(f"TOR-CAB6X7PVC-{med}", f"Cable de acero 6x7 forrado PVC transparente {med} mm", "Cables de acero", "TORAN",
                 "METRO", [("Metro", 1, precio, True), ("Rollo 200 m", 200, caja(precio, 200, 0.15), False)],
                 tipo="6x7 FC PVC", medida=f"{med} mm", descripcion="Resistencia 1770 MPa; forro de PVC transparente")
    for mm, precio in (("1.5", 0.40), ("2.0", 0.50), ("2.5", 0.70), ("3.0", 0.90), ("4.0", 1.50)):
        producto(f"TOR-CAB6X7-{mm}", f"Cable de acero 6x7 FC {mm} mm", "Cables de acero", "TORAN", "METRO",
                 [("Metro", 1, precio, True), ("Rollo 200 m", 200, caja(precio, 200, 0.15), False)], tipo="6x7 FC",
                 medida=f"{mm} mm", descripcion="Alma de fibra. Resistencia 180 kg/mm2")
    precios_6x19 = {"1/8": 1.20, "5/32": 1.60, "3/16": 2.00, "1/4": 3.00, "5/16": 4.50, "3/8": 6.00, "1/2": 10.0,
                    "5/8": 16.0, "3/4": 22.0}
    rotura = {"1/4": 2400, "5/16": 3860, "3/8": 5530, "1/2": 9710, "5/8": 15100, "3/4": 21600}
    for med, precio in precios_6x19.items():
        desc = f"Alma de fibra. Carga de rotura mín. {rotura[med]} kg-f" if med in rotura else "Alma de fibra"
        producto(f"TOR-CAB6X19-{med}", f'Cable de acero 6x19 FC {med}"', "Cables de acero", "TORAN", "METRO",
                 [("Metro", 1, precio, True), ("Carrete 200 m", 200, caja(precio, 200, 0.15), False)], tipo="6x19 FC",
                 medida=f'{med}"', descripcion=desc)
    boa = [("1/4", 2740, 4.0), ("5/16", 4250, 5.8), ("3/8", 6080, 7.8), ("1/2", 10680, 13.0), ("5/8", 16670, 20.0),
           ("3/4", 23350, 28.0), ("7/8", 32130, 38.0)]
    for med, carga, precio in boa:
        nota = 'El catálogo dice 1" pero el diámetro de la tabla es 7/8": se usó 7/8"' if med == "7/8" else ""
        producto(f"TOR-CABBOA-{med}", f'Cable alma de acero tipo boa 6x19S+IWRC {med}"', "Cables de acero", "TORAN", "METRO",
                 [("Metro", 1, precio, True), ("Carrete 200 m", 200, caja(precio, 200, 0.15), False)], tipo="6x19S+IWRC",
                 medida=f'{med}"', acabado="Negro lubricado",
                 descripcion=f"Grasa asfáltica. Carga de rotura mín. {carga} kg-f", observacion=nota)
    for med, carrete, precio in (("3/16", 200, 2.50), ("1/4", 200, 3.50), ("5/16", 500, 5.00), ("3/8", 500, 7.00),
                                 ("1/2", 500, 12.0)):
        producto(f"TOR-CAB7X19-{med}", f'Cable alma de acero galvanizado 7x19 IWSC {med}"', "Cables de acero", "TORAN",
                 "METRO", [("Metro", 1, precio, True), (f"Carrete {carrete} m", carrete, caja(precio, carrete, 0.15), False)],
                 tipo="7x19 IWSC", medida=f'{med}"', acabado="Galvanizado", descripcion="Resistencia 1770 MPa")
    for med, carrete, precio in (("1/2", 550, 14.0), ("5/8", 550, 20.0), ("3/4", 550, 28.0), ("1", 1000, 45.0)):
        producto(f"TOR-CABBALL-{med}", f'Cable ballena con fibra sintética galvanizado 6x24S+7PP {med}"', "Cables de acero",
                 "TORAN", "METRO", [("Metro", 1, precio, True), (f"Carrete {carrete} m", carrete, caja(precio, carrete, 0.15), False)],
                 tipo="6x24S+7PP", medida=f'{med}"', acabado="Galvanizado", descripcion="API-9A, resistencia 1770 MPa")
    for med, carrete, precio in (("1/2", 500, 16.0), ("5/8", 500, 24.0), ("7/8", 1000, 42.0), ("1", 500, 55.0),
                                 ("1.1/4", 500, 85.0), ("1.1/2", 500, 120.0)):
        producto(f"TOR-CABCASC-{med}", f'Cable cascabel 6x36S+IWRC {med}"', "Cables de acero", "TORAN", "METRO",
                 [("Metro", 1, precio, True), (f"Carrete {carrete} m", carrete, caja(precio, carrete, 0.15), False)],
                 tipo="6x36S+IWRC", medida=f'{med}"', acabado="Grasa asfáltica", descripcion="Resistencia 1770 MPa")
    for med, precio in (("3/8", 6.5), ("1/2", 10.0), ("5/8", 15.0)):
        producto(f"TOR-CABASC-{med}", f'Cable para ascensor 8x19(S) con núcleo de sisal {med}"', "Cables de acero", "TORAN",
                 "METRO", [("Metro", 1, precio, True), ("Carrete 200 m", 200, caja(precio, 200, 0.15), False)],
                 tipo="8x19(S) sisal", medida=f'{med}"', descripcion="Código de familia 308",
                 observacion="El catálogo no trae medidas: se asumieron 3/8, 1/2 y 5/8 (confirmar)")

    def unidades(prefijo, nombre, categoria, filas_medida, tipo, acabado="", descripcion="", observacion=""):
        for med, precio, desc in filas_medida:
            producto(f"TOR-{prefijo}-{med}", f"{nombre} {med}", categoria, "TORAN", "UNIDAD", [("Unidad", 1, precio, True)],
                     tipo=tipo, medida=med, acabado=acabado, descripcion=desc or descripcion, observacion=observacion)

    def tabla(medidas, precios, carga=None, texto="Carga límite {} kg"):
        return [(m, p, texto.format(c) if c else "") for m, p, c in zip(medidas, precios, carga or [None] * len(medidas))]

    unidades("TEMPL-OG-F", "Templador ojo-gancho forjado", "Templadores",
             tabla(['1/2" x 9"', '1/2" x 12"', '5/8" x 12"', '3/4" x 12"', '3/4" x 18"', '1" x 18"', '1" x 24"'],
                   [18, 22, 30, 40, 52, 80, 95], [700, 700, 1050, 1400, 1400, 2300, 2300]), "Ojo-gancho forjado", "Galvanizado")
    unidades("TEMPL-OO-F", "Templador ojo-ojo forjado", "Templadores",
             tabla(['1/2" x 9"', '1/2" x 12"', '5/8" x 12"', '3/4" x 12"', '3/4" x 18"', '1" x 18"', '1" x 24"'],
                   [18, 22, 30, 40, 52, 80, 95], [1100, 1100, 1600, 2400, 2400, 4600, 4600]), "Ojo-ojo forjado", "Galvanizado")
    unidades("TEMPL-QQ-F", "Templador quijada-quijada forjado", "Templadores",
             tabla(['1/2" x 9"', '1/2" x 12"', '5/8" x 12"', '3/4" x 12"', '3/4" x 18"', '1" x 18"', '1" x 24"'],
                   [22, 26, 35, 46, 60, 90, 110]), "Quijada-quijada forjado", "Galvanizado", "Código de familia 477",
             "El catálogo no trae medidas: se usaron las del templador forjado ojo-ojo (confirmar)")
    unidades("TEMPL-OG-P", "Templador ojo-gancho pesado", "Templadores",
             tabla(['1/4"', '5/16"', '3/8"', '1/2"', '5/8"', '3/4"', '7/8"', '1"'], [4, 5, 6.5, 9, 14, 20, 28, 38],
                   [180, 320, 550, 800, 1000, 1200, 1700, 2200]), "Ojo-gancho pesado", "Galvanizado")
    unidades("TEMPL-OO-P", "Templador ojo-ojo pesado", "Templadores",
             tabla(['1/2"', '5/8"', '3/4"', '1"'], [9, 14, 20, 38], [1000, 1500, 2200, 4400]), "Ojo-ojo pesado", "Galvanizado")
    unidades("TEMPL-OG-L", "Templador ojo-gancho liviano", "Templadores",
             tabla(["M6", "M8", "M10", "M12", "M16", "M20", "M22", "M24"], [2.5, 3, 4, 5.5, 9, 13, 17, 22],
                   [100, 200, 300, 500, 900, 1100, 1600, 2000]), "Ojo-gancho liviano", "Galvanizado")
    unidades("GRAPA-F", "Grapa tipo Crosby forjada", "Grapas para cable",
             tabla(['1/4"', '3/8"', '1/2"', '5/8"', '3/4"'], [2.5, 3.5, 5, 7, 9]), "Crosby forjada", "Galvanizado")
    unidades("GRAPA-P", "Grapa tipo Crosby pesada", "Grapas para cable",
             tabla(['1/8"', '3/16"', '1/4"', '5/16"', '3/8"', '1/2"', '5/8"', '3/4"'], [1, 1.3, 1.6, 2, 2.5, 3.5, 5, 6.5]),
             "Crosby pesada", "Galvanizado")
    unidades("GRAPA-L", "Grapa tipo Crosby liviana", "Grapas para cable",
             tabla(["3 mm", "5 mm", "6.5 mm", "8 mm", "10 mm", "11 mm", "13 mm", "14 mm", "16 mm", "19 mm", "22 mm", "26 mm"],
                   [0.6, 0.7, 0.8, 1.0, 1.3, 1.4, 1.8, 2.0, 2.5, 3.2, 4.0, 5.0]), "Crosby liviana", "Galvanizado",
             "Código de familia 446", "El catálogo indica la medida en pulgadas, pero los valores son milímetros: revisar")
    unidades("GRILL-LIRA", "Grillete tipo lira forjado", "Grilletes",
             tabla(['1/4"', '5/16"', '3/8"', '1/2"', '5/8"', '3/4"', '7/8"', '1"', '1.1/4"'],
                   [3.5, 4.5, 6, 10, 18, 28, 40, 55, 95], [500, 750, 1000, 2000, 3250, 4750, 5600, 8500, 9500]),
             "Lira forjado", "Zincado, pin rojo", "Código de familia 413")
    unidades("GRILL-EUR", "Grillete liviano tipo europeo", "Grilletes",
             tabla(['3/16"', '1/4"', '5/16"', '3/8"', '1/2"', '5/8"', '3/4"', '7/8"', '1"'],
                   [1.2, 1.5, 2, 2.5, 4, 6, 9, 13, 18]), "Europeo liviano", "Zincado")
    unidades("GANCHO-BOMB", "Gancho bombero sin seguro", "Ganchos",
             tabla(["4x40", "5x50", "6x60", "7x70", "8x80", "9x90", "10x100", "11x120", "12x140"],
                   [1, 1.5, 2, 2.8, 3.5, 4.5, 6, 8, 10], [100, 160, 260, 335, 400, 500, 650, 700, 800],
                   "Carga de trabajo {} lb"), "Bombero", "Zincado")
    unidades("GANCHO-BOMBS", "Gancho bombero con seguro rosca", "Ganchos",
             tabla(["4x40", "5x50", "6x60", "7x70", "8x80", "9x90", "10x100", "11x120", "12x140"],
                   [1.5, 2, 2.8, 3.5, 4.5, 5.5, 7.5, 9.5, 12], [100, 150, 250, 320, 400, 500, 650, 700, 800],
                   "Carga de trabajo {} lb"), "Bombero con seguro", "Zincado")
    unidades("ESLABON", "Eslabón con seguro rosca", "Ganchos",
             tabla(['1/4"', '5/16"', '3/8"', '1/2"'], [2, 2.8, 4, 6], [220, 400, 660, 880], "Carga de trabajo {} lb"),
             "Eslabón rápido", "Zincado")
    unidades("GANCHO-US", "Gancho fijo tipo U.S.", "Ganchos",
             tabla(["0.5 t", "0.75 t", "1 t", "1.5 t", "2 t", "3 t", "5 t", "7.5 t", "10 t", "15 t", "20 t"],
                   [12, 15, 18, 25, 32, 50, 85, 140, 200, 320, 480]), "Fijo U.S.", "Zincado")
    unidades("GANCHO-GIR", "Gancho giratorio pesado", "Ganchos",
             tabla(['1/4"', '5/16"', '3/8"', '1/2"', '5/8"', '3/4"', '7/8"', '1"'], [15, 17, 22, 32, 38, 55, 90, 130]),
             "Giratorio pesado", "Esmaltado rojo")
    unidades("GANCHO-CAD", "Gancho fijo para cadena pesado", "Ganchos", tabla(['3/8"', '1/2"'], [12, 18]),
             "Fijo para cadena", "Esmaltado rojo", "Viene en sacos de 50 (3/8\") y 25 (1/2\")")
    unidades("GANCHO-OCHO", "Gancho ocho giratorio G-402", "Ganchos",
             tabla(['1/4"', '5/16"', '3/8"', '1/2"', '5/8"', '3/4"', '1"'], [8, 10, 13, 18, 26, 36, 60]),
             "Ocho giratorio", "Galvanizado en caliente")
    unidades("PATESCA-MAD", "Patesca de madera con gancho 6\"", "Poleas y patescas",
             tabla(["1 polea", "2 poleas"], [45, 75]), "Madera", "", "Para cuerda de 3/4\"")
    unidades("PATESCA-AZUL", "Patesca industrial azul con gancho rojo", "Poleas y patescas",
             tabla(['3"', '4.1/2"', '5"', '6"'], [35, 55, 65, 85]), "Industrial", "Azul",
             observacion='El catálogo no trae datos de la medida 5": confirmar')
    unidades("PATESCA-AB", "Patesca abierta con 1 polea y gancho", "Poleas y patescas",
             tabla(['3"', '4.1/2"', '5"', '6"'], [30, 45, 55, 70]), "Abierta", "Naranja")
    unidades("PATESCA-CE", "Patesca cerrada con 1 polea y gancho", "Poleas y patescas",
             tabla(['3"', '4.1/2"', '5"', '6"'], [30, 45, 55, 70]), "Cerrada", "Rojo")
    unidades("PATESCA-LIV", "Patesca liviana con seguro", "Poleas y patescas",
             tabla(['3"', '4.1/2"', '5"', '6"'], [22, 32, 40, 52]), "Liviana", "Naranja")
    unidades("GUARD-G411", "Guardacabo G411", "Guardacabos",
             tabla(['3/16"', '1/4"', '5/16"', '3/8"', '1/2"', '5/8"', '3/4"'], [0.6, 0.7, 0.9, 1.2, 2, 3.5, 5.5]),
             "G411", "Zincado")
    unidades("GUARD-G414", "Guardacabo pesado G414", "Guardacabos",
             tabla(['3/8"', '1/2"', '5/8"', '3/4"', '7/8"', '1"'], [3.5, 6, 9, 15, 20, 30]), "G414 pesado", "Zincado")
    unidades("CANC-M", "Cáncamo macho DIN 580", "Cáncamos",
             tabla(['1/4"', '5/16"', '3/8"', '7/16"', '1/2"', '5/8"', '3/4"', '7/8"', '1"'],
                   [3, 3.5, 5, 7, 8, 10, 14, 20, 28], [70, 140, 230, 490, 340, 700, 1200, 1500, 1800],
                   "Carga de trabajo {} kg"), "Macho DIN 580", "Zincado",
             observacion="El catálogo lista 7/16 después de 1/2 con más carga: revisar el orden")
    unidades("CANC-H", "Cáncamo hembra DIN 582", "Cáncamos",
             tabla(['1/4"', '5/16"', '1/2"', '5/8"', '3/4"', '7/8"', '1"'], [3, 3.5, 8, 10, 14, 20, 28],
                   [70, 140, 340, 700, 1200, 1500, 1800], "Carga de trabajo {} kg"), "Hembra DIN 582", "Zincado")
    unidades("TENSOR", "Tensor de carga para cadena", "Tensores y winches",
             tabla(['5/16" - 3/8"', '3/8" - 1/2"', '1/2" - 5/8"'], [95, 130, 170], [5400, 9200, 13000],
                   "Carga de trabajo {} lb"), "Tensor de palanca", "Pintado rojo")
    unidades("WINCHE", "Winche manual", "Tensores y winches",
             tabla(["1000 lb", "1400 lb", "2000 lb"], [85, 110, 150]), "Manual", "Zincado",
             "Incluye cable de 10 m (4.5 a 5.1 mm)")
    for calibre, rollo, precio in ((8, 50, 6.5), (10, 50, 6.8), (12, 50, 7.0), (14, 50, 7.5), (16, 50, 8.0), (18, 25, 8.5),
                                   (20, 25, 9.0), (22, 25, 9.5), (24, 25, 10.0)):
        producto(f"TOR-ALAMBRE-BWG{calibre}", f"Alambre BWG N° {calibre}", "Alambres", "TORAN", "KILO",
                 [("Kilo", 1, precio, True), ("Medio kilo", 0.5, precio / 2 * 1.05, False),
                  (f"Rollo {rollo} kg", rollo, caja(precio, rollo, 0.12), False)],
                 tipo="BWG", medida=f"N° {calibre}", descripcion=f"Se vende por kilo o en rollos de {rollo} kg")
    for ton, color, ancho, base in ((2, "verde", 60, 30), (3, "amarillo", 90, 42), (4, "gris", 120, 55), (5, "rojo", 150, 70)):
        for largo in (2, 3, 4):
            producto(f"TOR-ESLINGA-{ton}T-{largo}M", f"Eslinga plana de poliéster {ton} t {color} {largo} m", "Eslingas",
                     "TORAN", "UNIDAD", [("Unidad", 1, base + (largo - 2) * base * 0.35, True)], tipo="Plana poliéster",
                     medida=f"{ton} t x {largo} m", acabado=color.capitalize(),
                     descripcion=f"EN1492-1, factor de seguridad 7:1, ancho {ancho} mm",
                     observacion="El catálogo no trae los largos: se asumieron 2, 3 y 4 m (confirmar)")
    for ton, color, precio in ((2, "verde", 28), (3, "amarillo", 38), (4, "gris", 50)):
        producto(f"TOR-FAJA-{ton}T", f"Faja para eslinga de poliéster {ton} t {color}", "Eslingas", "TORAN", "UNIDAD",
                 [("Unidad", 1, precio, True)], tipo="Faja poliéster", medida=f"{ton} t", acabado=color.capitalize(),
                 descripcion="Factor de seguridad 7:1. Código de familia 255",
                 observacion="El catálogo no trae medidas ni capacidades: se asumieron por el color (confirmar)")


brocas()
accesorios()
wuster()
buque()
toran()

libro = openpyxl.load_workbook(PLANTILLA)
hoja = libro["Productos"]
amarillo = PatternFill("solid", fgColor="FFF6CC")
for r, fila in enumerate(filas, start=2):
    for c, valor in enumerate(fila, start=1):
        celda = hoja.cell(row=r, column=c, value=valor)
        if c in (1, 14):
            celda.number_format = "@"
        if c == 16 and valor and valor != SIMULADO:
            celda.fill = amarillo
libro.save(SALIDA)
productos = {f[0] for f in filas}
print(f"{len(productos)} productos, {len(filas)} filas")
