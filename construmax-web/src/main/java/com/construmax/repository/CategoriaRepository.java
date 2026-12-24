package com.construmax.repository;

import com.construmax.domain.Categoria;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoriaRepository extends JpaRepository<Categoria, Integer> {
    boolean existsByNombreIgnoreCase(String nombre);
    List<Categoria> findAllByOrderByNombreAsc();
}
