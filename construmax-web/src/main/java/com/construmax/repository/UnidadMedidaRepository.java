package com.construmax.repository;

import com.construmax.domain.UnidadMedida;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UnidadMedidaRepository extends JpaRepository<UnidadMedida, Integer> {
    boolean existsByNombreIgnoreCase(String nombre);
    List<UnidadMedida> findAllByOrderByNombreAsc();
}
