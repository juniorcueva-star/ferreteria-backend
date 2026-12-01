-- =====================================================================
-- V22: calendario de cobranzas y entregas (parte 6 de mejoras)
-- * encargo.fecha_entrega: dia prometido al cliente (opcional). Solo se
--   usa mientras el encargo esta PENDIENTE.
-- * Indices parciales para que el calendario lea rapido solo lo que esta
--   por cobrar, por entregar o por vencer.
-- =====================================================================

ALTER TABLE encargo ADD COLUMN fecha_entrega DATE;

CREATE INDEX ix_encargo_fecha_entrega ON encargo(fecha_entrega)
    WHERE estado = 'PENDIENTE' AND fecha_entrega IS NOT NULL;

CREATE INDEX ix_venta_fiado_vencimiento ON venta(fecha_vencimiento)
    WHERE condicion = 'CREDITO' AND estado = 'EMITIDA' AND saldo_pendiente > 0;

CREATE INDEX ix_cotizacion_validez ON cotizacion(fecha_validez)
    WHERE estado <> 'ANULADA' AND venta_id IS NULL;
