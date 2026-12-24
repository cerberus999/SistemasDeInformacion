package com.construmax.repository;

import com.construmax.domain.SugerenciaReposicion;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SugerenciaReposicionRepository extends JpaRepository<SugerenciaReposicion, Long> {
    List<SugerenciaReposicion> findTop20BySkuAndAlmacenIdOrderByIdDesc(String sku, String almacenId);
}
