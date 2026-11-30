package com.ferreteria.entity;

import com.ferreteria.entity.enums.PasilloAlmacen;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Cantidad de un producto en una ubicacion, siempre en unidad base.
 * Solo la modifica MovimientoStockService (con bloqueo pesimista y kardex).
 * Tabla: stock
 */
@Entity
@Table(name = "stock")
@Getter
@Setter
@NoArgsConstructor
public class Stock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ubicacion_id", nullable = false)
    private Ubicacion ubicacion;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal cantidad = BigDecimal.ZERO;

    // Por debajo de este valor el producto aparece en el reporte de stock bajo
    @Column(name = "stock_minimo", nullable = false, precision = 14, scale = 3)
    private BigDecimal stockMinimo = BigDecimal.ZERO;

    /** Donde esta el producto dentro de la ubicacion, Ej: "Pasillo 3 - Estante B" */
    @Column(name = "ubicacion_fisica", length = 40)
    private String ubicacionFisica;

    /** Lugar en el mapa del almacen (los tres juntos o ninguno). Ver PasilloAlmacen. */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private PasilloAlmacen pasillo;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    private Integer estante;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    private Integer nivel;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
