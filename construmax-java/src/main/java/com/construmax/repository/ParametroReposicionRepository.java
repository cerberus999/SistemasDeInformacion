package com.construmax.repository;

import com.construmax.domain.ParametroReposicion;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParametroReposicionRepository extends JpaRepository<ParametroReposicion, Long> {
    Optional<ParametroReposicion> findTopByProductoSkuOrderByVigenteDeDesc(String sku);
}
