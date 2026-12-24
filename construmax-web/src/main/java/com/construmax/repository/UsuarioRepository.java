package com.construmax.repository;

import com.construmax.domain.Usuario;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UsuarioRepository extends JpaRepository<Usuario, Integer> {
    Optional<Usuario> findByUsernameIgnoreCaseAndActivoTrue(String username);
    boolean existsByUsername(String username);
    List<Usuario> findAllByOrderByUsernameAsc();
    Optional<Usuario> findFirstByRolAndActivoTrueOrderByIdAsc(String rol);
    boolean existsByUsernameAndRolAndActivoTrue(String username, String rol);
}
