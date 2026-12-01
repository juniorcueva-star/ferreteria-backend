package com.ferreteria.repository;

import com.ferreteria.entity.Cotizacion;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CotizacionRepository extends JpaRepository<Cotizacion, Long>, JpaSpecificationExecutor<Cotizacion> {

    // Secuencia creada en la migracion V12
    @Query(value = "SELECT nextval('cotizacion_codigo_seq')", nativeQuery = true)
    long siguienteNumero();

    Optional<Cotizacion> findByTokenPublico(String tokenPublico);

    /** Bloquea la cotizacion para que no se edite, anule o convierta dos veces al mismo tiempo. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cotizacion c where c.id = :id")
    Optional<Cotizacion> bloquear(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = {"ubicacion", "cliente", "usuario", "venta"})
    Page<Cotizacion> findAll(Specification<Cotizacion> spec, Pageable pageable);

    /** Cotizaciones vigentes (no anuladas ni convertidas) que vencen entre dos fechas, para llamar al cliente. */
    @Query("""
            select c from Cotizacion c join fetch c.ubicacion left join fetch c.cliente
            where c.estado <> com.ferreteria.entity.enums.EstadoCotizacion.ANULADA and c.venta is null
              and c.fechaValidez between :desde and :hasta
              and (:ubicacionId is null or c.ubicacion.id = :ubicacionId)
            order by c.fechaValidez, c.id
            """)
    List<Cotizacion> porVencer(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta,
                               @Param("ubicacionId") Long ubicacionId, Pageable limite);
}
