package com.construmax.repository;

import com.construmax.domain.Categoria;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CategoriaRepository extends JpaRepository<Categoria, Integer> {
    java.util.List<Categoria> findAllByOrderByNombreAsc();
}
