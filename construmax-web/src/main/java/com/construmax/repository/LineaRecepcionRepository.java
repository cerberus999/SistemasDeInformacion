package com.construmax.repository;

import com.construmax.domain.LineaRecepcion;
import com.construmax.domain.LineaRecepcionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Repositorio de {@link LineaRecepcion}. El guardado se hace en cascada desde
 * {@link com.construmax.domain.Recepcion}; este repositorio sirve para consultas por clave.
 */
@Repository
public interface LineaRecepcionRepository extends JpaRepository<LineaRecepcion, LineaRecepcionId> {
}
