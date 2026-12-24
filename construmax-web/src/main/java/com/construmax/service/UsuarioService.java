package com.construmax.service;

import com.construmax.exception.ConflictoException;
import com.construmax.exception.NegocioException;
import com.construmax.security.AuthService;
import com.construmax.security.ContextoSeguridad;
import com.construmax.security.Permisos;
import jakarta.persistence.EntityNotFoundException;
import java.util.List;
import java.util.Map;
import com.construmax.domain.Usuario;
import com.construmax.repository.SesionRepository;
import com.construmax.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Administración de usuarios y roles (Soporte: "permisos y bitácoras", A4 §1.3). */
@Service
public class UsuarioService {

    private final UsuarioRepository usuarioRepo;
    private final SesionRepository sesionRepo;
    private final AuthService auth;
    private final BitacoraService bitacora;

    public UsuarioService(UsuarioRepository usuarioRepo, SesionRepository sesionRepo, AuthService auth, BitacoraService bitacora) {
        this.usuarioRepo = usuarioRepo;
        this.sesionRepo = sesionRepo;
        this.auth = auth;
        this.bitacora = bitacora;
    }

    private static Map<String, Object> fila(Usuario u) {
        return Mapas.m("id", u.getId(), "username", u.getUsername(), "nombre", u.getNombre(), "rol", u.getRol(),
                "activo", u.isActivo(), "creado", u.getCreado());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar() {
        ContextoSeguridad.exigir(Permisos.USUARIOS_ADMINISTRAR);
        return usuarioRepo.findAllByOrderByUsernameAsc().stream().map(UsuarioService::fila).toList();
    }

    @Transactional
    public Map<String, Object> crear(String username, String nombre, String rol, String password, String actor) {
        ContextoSeguridad.exigir(Permisos.USUARIOS_ADMINISTRAR);
        String u = username == null ? "" : username.trim().toLowerCase();
        String n = nombre == null ? "" : nombre.trim();
        if (!u.matches("[a-z0-9._-]{3,50}")) throw new NegocioException("VALIDACION", "El usuario debe tener 3 a 50 caracteres (letras minúsculas, números, punto, guion).");
        if (n.isEmpty() || n.length() > 100) throw new NegocioException("VALIDACION", "El nombre es obligatorio (máx. 100 caracteres).");
        if (rol == null || !Permisos.esRolValido(rol)) throw new NegocioException("VALIDACION", "Rol inválido.");
        AuthService.validarPassword(password);
        if (usuarioRepo.existsByUsername(u)) throw new ConflictoException("USUARIO_DUPLICADO", "Ya existe el usuario " + u + ".");
        Usuario nuevo = usuarioRepo.saveAndFlush(Usuario.builder().username(u).nombre(n).passwordHash(auth.hash(password)).rol(rol).activo(true).build());
        bitacora.registrarCambio(actor, "USUARIO_CREADO", "usuario", u, null, "rol=" + rol + ", activo=true", null, n);
        return fila(usuarioRepo.findById(nuevo.getId()).orElseThrow());
    }

    @Transactional
    public Map<String, Object> editar(int id, String rolNuevo, Boolean activoNuevo, String password, int idActor, String actor) {
        ContextoSeguridad.exigir(Permisos.USUARIOS_ADMINISTRAR);
        Usuario usr = usuarioRepo.findById(id).orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado: " + id));
        String rolAnt = usr.getRol();
        boolean actAnt = usr.isActivo();
        String rol = rolNuevo == null ? rolAnt : rolNuevo;
        boolean activo = activoNuevo == null ? actAnt : activoNuevo;
        if (!Permisos.esRolValido(rol)) throw new NegocioException("VALIDACION", "Rol inválido.");
        if (idActor == id && (!activo || !"SOPORTE".equals(rol))) {
            throw new NegocioException("AUTO_BLOQUEO", "No puede desactivarse ni quitarse el rol SOPORTE a sí mismo.");
        }
        usr.setRol(rol);
        usr.setActivo(activo);
        if (password != null && !password.isEmpty()) {
            AuthService.validarPassword(password);
            usr.setPasswordHash(auth.hash(password));
        }
        usuarioRepo.saveAndFlush(usr);
        if (!activo) sesionRepo.borrarDeUsuario(id);
        bitacora.registrarCambio(actor, "USUARIO_EDITADO", "usuario", usr.getUsername(),
                "rol=" + rolAnt + ", activo=" + actAnt, "rol=" + rol + ", activo=" + activo, null,
                password != null && !password.isEmpty() ? "Contraseña restablecida" : null);
        return fila(usr);
    }
}
