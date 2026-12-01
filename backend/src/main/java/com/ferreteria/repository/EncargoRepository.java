package com.ferreteria.repository;

import com.ferreteria.entity.Encargo;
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

public interface EncargoRepository extends JpaRepository<Encargo, Long>, JpaSpecificationExecutor<Encargo> {

    // Secuencia creada en la migracion V11
    @Query(value = "SELECT nextval('encargo_codigo_seq')", nativeQuery = true)
    long siguienteNumero();

    /** Bloquea el encargo para que no se entregue o anule dos veces al mismo tiempo. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Encargo e where e.id = :id")
    Optional<Encargo> bloquear(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = {"ubicacion", "cliente", "producto", "presentacion", "venta", "usuario"})
    Page<Encargo> findAll(Specification<Encargo> spec, Pageable pageable);

    /** Encargos pendientes con entrega prometida entre dos fechas, para el calendario (ubicacionId null = todas). */
    @Query("""
            select e from Encargo e join fetch e.ubicacion left join fetch e.cliente join fetch e.producto
                   join fetch e.presentacion
            where e.estado = com.ferreteria.entity.enums.EstadoEncargo.PENDIENTE
              and e.fechaEntrega between :desde and :hasta
              and (:ubicacionId is null or e.ubicacion.id = :ubicacionId)
            order by e.fechaEntrega, e.id
            """)
    List<Encargo> pendientesPorEntregar(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta,
                                        @Param("ubicacionId") Long ubicacionId, Pageable limite);

    @Query("""
            select count(e) from Encargo e
            where e.estado = com.ferreteria.entity.enums.EstadoEncargo.PENDIENTE and e.fechaEntrega is null
              and (:ubicacionId is null or e.ubicacion.id = :ubicacionId)
            """)
    long contarPendientesSinFecha(@Param("ubicacionId") Long ubicacionId);
}
