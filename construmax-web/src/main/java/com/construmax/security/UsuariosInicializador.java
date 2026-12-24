package com.construmax.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import com.construmax.domain.Usuario;
import com.construmax.repository.UsuarioRepository;
import org.springframework.stereotype.Component;

/**
 * Crea los usuarios iniciales (uno por rol) solo si la tabla está vacía. La contraseña inicial
 * se toma de CONSTRUMAX_SEED_PASSWORD; cámbiela tras el primer ingreso.
 */
@Component
public class UsuariosInicializador implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UsuariosInicializador.class);

    private final UsuarioRepository usuarioRepo;
    private final AuthService auth;
    private final String password;
    private final com.construmax.service.AlertaService alertas;

    public UsuariosInicializador(UsuarioRepository usuarioRepo, AuthService auth, com.construmax.service.AlertaService alertas,
                                 @Value("${construmax.seed.password}") String password) {
        this.usuarioRepo = usuarioRepo;
        this.auth = auth;
        this.password = password;
        this.alertas = alertas;
    }

    @Override
    public void run(ApplicationArguments args) {
        sembrar();
        int n = alertas.evaluarTodo();
        log.info("Evaluación inicial de alertas: {} abierta(s).", n);
    }

    @org.springframework.transaction.annotation.Transactional
    public void sembrar() {
        if (usuarioRepo.count() > 0) return;
        String hash = auth.hash(password);
        String[][] usuarios = {
                {"almacen", "Encargado de almacén", "ALMACEN"},
                {"compras", "Responsable de compras", "COMPRAS"},
                {"administracion", "Administración (autoriza ajustes)", "ADMINISTRACION"},
                {"ventas", "Ventas", "VENTAS"},
                {"soporte", "Soporte técnico", "SOPORTE"}};
        for (String[] u : usuarios) {
            usuarioRepo.save(Usuario.builder().username(u[0]).nombre(u[1]).passwordHash(hash).rol(u[2]).activo(true).build());
        }
        log.info("Usuarios iniciales creados (almacen, compras, administracion, ventas, soporte).");
    }
}
