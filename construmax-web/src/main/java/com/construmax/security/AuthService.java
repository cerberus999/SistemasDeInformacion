package com.construmax.security;

import com.construmax.exception.NegocioException;
import com.construmax.exception.NoAutenticadoException;
import com.construmax.service.BitacoraService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import com.construmax.domain.Usuario;
import com.construmax.repository.SesionRepository;
import com.construmax.repository.UsuarioRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login con contraseña (BCrypt) y sesiones con token opaco. En base solo se guarda el SHA-256
 * del token. Tras 5 intentos fallidos el usuario queda bloqueado 5 minutos.
 */
@Service
public class AuthService {

    private static final int MAX_INTENTOS = 5;
    private static final Duration BLOQUEO = Duration.ofMinutes(5);
    private static final Duration DURACION_SESION = Duration.ofHours(8);

    private final UsuarioRepository usuarioRepo;
    private final SesionRepository sesionRepo;
    private final BitacoraService bitacora;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();
    private final Map<String, int[]> intentos = new ConcurrentHashMap<>();
    private final Map<String, Instant> bloqueados = new ConcurrentHashMap<>();

    public AuthService(UsuarioRepository usuarioRepo, SesionRepository sesionRepo, BitacoraService bitacora) {
        this.usuarioRepo = usuarioRepo;
        this.sesionRepo = sesionRepo;
        this.bitacora = bitacora;
    }

    public String hash(String password) {
        return encoder.encode(password);
    }

    public record Sesion(String token, UsuarioAutenticado usuario, Instant expira) { }

    @Transactional
    public Sesion login(String username, String password) {
        String clave = username == null ? "" : username.trim().toLowerCase();
        Instant hasta = bloqueados.get(clave);
        if (hasta != null) {
            if (Instant.now().isBefore(hasta)) {
                throw new NegocioException("USUARIO_BLOQUEADO",
                        "Demasiados intentos fallidos. Intente de nuevo en unos minutos.");
            }
            bloqueados.remove(clave);
            intentos.remove(clave);
        }
        Optional<Usuario> encontrado = usuarioRepo.findByUsernameIgnoreCaseAndActivoTrue(clave);
        boolean ok = encontrado.isPresent() && password != null && encoder.matches(password, encontrado.get().getPasswordHash());
        if (!ok) {
            int[] c = intentos.computeIfAbsent(clave, k -> new int[1]);
            if (++c[0] >= MAX_INTENTOS) {
                bloqueados.put(clave, Instant.now().plus(BLOQUEO));
            }
            bitacora.registrarAislado(clave.isEmpty() ? "anonimo" : clave, "LOGIN_FALLIDO", "usuario", clave, "Credenciales inválidas");
            throw new NoAutenticadoException("Usuario o contraseña incorrectos.");
        }
        intentos.remove(clave);
        Usuario usr = encontrado.get();
        UsuarioAutenticado u = new UsuarioAutenticado(usr.getId(), usr.getUsername(), usr.getNombre(), usr.getRol());
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = HexFormat.of().formatHex(raw);
        Instant expira = Instant.now().plus(DURACION_SESION);
        sesionRepo.borrarVencidas(OffsetDateTime.now());
        sesionRepo.save(com.construmax.domain.Sesion.builder().tokenHash(sha256(token)).usuario(usr)
                .expira(OffsetDateTime.ofInstant(expira, ZoneOffset.UTC)).build());
        bitacora.registrar(u.username(), "LOGIN", "usuario", u.username(), "Inicio de sesión");
        return new Sesion(token, u, expira);
    }

    @Transactional(readOnly = true)
    public Optional<UsuarioAutenticado> autenticar(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        return sesionRepo.vigente(sha256(token), OffsetDateTime.now())
                .map(s -> new UsuarioAutenticado(s.getUsuario().getId(), s.getUsuario().getUsername(), s.getUsuario().getNombre(), s.getUsuario().getRol()));
    }

    @Transactional
    public void logout(String token, UsuarioAutenticado u) {
        if (token != null) sesionRepo.deleteById(sha256(token));
        bitacora.registrar(u.username(), "LOGOUT", "usuario", u.username(), "Cierre de sesión");
    }

    @Transactional
    public void cambiarPassword(UsuarioAutenticado u, String actual, String nueva) {
        validarPassword(nueva);
        Usuario usr = usuarioRepo.findById(u.id()).orElseThrow(() -> new NoAutenticadoException("Usuario no encontrado."));
        if (actual == null || !encoder.matches(actual, usr.getPasswordHash())) {
            throw new NegocioException("PASSWORD_ACTUAL_INCORRECTA", "La contraseña actual no es correcta.");
        }
        usr.setPasswordHash(encoder.encode(nueva));
        usuarioRepo.save(usr);
        bitacora.registrar(u.username(), "CAMBIO_PASSWORD", "usuario", u.username(), "Contraseña modificada");
    }

    public static void validarPassword(String p) {
        if (p == null || p.length() < 8) {
            throw new NegocioException("PASSWORD_DEBIL", "La contraseña debe tener al menos 8 caracteres.");
        }
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
