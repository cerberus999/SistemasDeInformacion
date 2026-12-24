package com.construmax.repository;

import com.construmax.domain.UnidadMedida;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UnidadMedidaRepository extends JpaRepository<UnidadMedida, Integer> {
    java.util.List<UnidadMedida> findAllByOrderByNombreAsc();
}
