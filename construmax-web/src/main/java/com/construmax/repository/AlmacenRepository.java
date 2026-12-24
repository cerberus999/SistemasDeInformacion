package com.construmax.repository;

import com.construmax.domain.Almacen;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AlmacenRepository extends JpaRepository<Almacen, String> {

    /** Almacenes ordenados por id. */
    List<Almacen> findAllByOrderByIdAsc();

    List<Almacen> findByEstadoOrderByIdAsc(String estado);
}
