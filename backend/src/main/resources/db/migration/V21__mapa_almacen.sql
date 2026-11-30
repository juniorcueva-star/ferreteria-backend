-- Mapa del almacen: ademas del texto libre (ubicacion_fisica), cada producto puede tener un lugar ordenado para
-- dibujarlo en el mapa y guiar desde la puerta: pasillo de color, estante (1 = el mas cerca de la entrada) y nivel
-- (1 = abajo, 2 = al medio, 3 = arriba). Los tres van juntos o ninguno.
ALTER TABLE stock
    ADD COLUMN pasillo VARCHAR(10),
    ADD COLUMN estante SMALLINT,
    ADD COLUMN nivel   SMALLINT,
    ADD CONSTRAINT ck_stock_pasillo CHECK (pasillo IN ('ROJO', 'AZUL', 'VERDE', 'NARANJA')),
    ADD CONSTRAINT ck_stock_estante CHECK (estante BETWEEN 1 AND 5),
    ADD CONSTRAINT ck_stock_nivel CHECK (nivel BETWEEN 1 AND 3),
    ADD CONSTRAINT ck_stock_lugar_completo CHECK (
        (pasillo IS NULL AND estante IS NULL AND nivel IS NULL)
        OR (pasillo IS NOT NULL AND estante IS NOT NULL AND nivel IS NOT NULL));

-- Para dibujar el mapa de una ubicacion sin recorrer todo el stock
CREATE INDEX ix_stock_mapa ON stock (ubicacion_id) WHERE pasillo IS NOT NULL;
