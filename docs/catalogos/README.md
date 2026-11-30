# Catálogos de proveedores

## `catalogo-rumi-import.xlsx`

Catálogos de **RUMI IMPORT S.A.** (marcas BALLACK, BOYAT, WUSTER, BUQUE y TORAN) pasados a la plantilla de
importación del sistema: **676 productos y 1084 presentaciones**. Se cargan en *Productos → Importar Excel*.

| Marca | Qué trae | Productos |
|---|---|---|
| BALLACK / BOYAT | Brocas (metal, concreto, SDS Plus, pasamuro), puntas, adaptadores, machos, llaves Allen, discos | 233 |
| WUSTER | Pernos y tacos de expansión, remaches pop, tuercas remache, cintillos, abrazaderas, armellas, candados, bisagras, cerraduras | 140 |
| BUQUE | Clavos para concreto y alcayatas | 24 |
| TORAN | Cadenas, cables de acero, alambre y todo lo de maniobras e izaje | 279 |

**Importante:**

- **Los precios son simulados** (referencia de mercado en Lima, con IGV) porque los catálogos no traen precios.
  Hay que reemplazarlos por los reales antes de vender (en el Excel antes de importar, o después en el sistema).
- Las cantidades por caja o bolsa que el catálogo no indica se asumieron (clavos y cintillos x100, discos x25 o x10…).
- La columna **Observaciones** (resaltada en amarillo) marca lo asumido y los errores que se encontraron en los
  catálogos: códigos incompletos o repetidos, medidas que no coinciden con el código, tablas sin medidas.

**Cómo se venden** (unidad base y presentaciones):

| Productos | Se cuenta en | Se vende por |
|---|---|---|
| Brocas, puntas, llaves Allen | Unidad | Unidad, caja o bolsa del catálogo (x10, x5, x50…) |
| Machos de roscar | Unidad (= 1 juego) | Juego de 3 |
| Remaches, tuercas remache, armellas, alcayatas | Unidad | Unidad, ciento (y millar en remaches chicos) |
| Clavos y cintillos | Unidad | Caja o bolsa x100 y unidad |
| Cadenas grado 30 | Metro | Metro, **kilo** (según el peso por metro del catálogo) y rollo |
| Cables de acero y cadenas G80 | Metro | Metro y carrete o barril |
| Alambre BWG | Kilo | Kilo, medio kilo y rollo de 25 o 50 kg |
| Maniobras, candados, cerraduras, eslingas | Unidad | Unidad (bisagras también por par) |

Se reutilizan las categorías que el sistema ya trae (por ejemplo *Cadenas y cables* y *Bisagras y cerrajeria*) y solo
se agregan 5: *Anclajes y expansión*, *Discos abrasivos*, *Abrazaderas*, *Armellas* y *Maniobras e izaje*.

## Volver a generarlo

```bash
pdftotext -layout CATALOGO.pdf CATALOGO.pdf.txt     # para cada catálogo
python3 generar_catalogo_rumi.py plantilla-productos.xlsx <carpeta de los .txt> catalogo-rumi-import.xlsx
```
