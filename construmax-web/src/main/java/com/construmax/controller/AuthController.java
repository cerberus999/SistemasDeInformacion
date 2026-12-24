package com.construmax.controller;

import com.construmax.exception.NegocioException;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.AuthService;
import com.construmax.security.UsuarioAutenticado;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Autenticación", description = "Inicio y cierre de sesión, usuario actual")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, String> body) {
        String u = body.get("username");
        String p = body.get("password");
        if (u == null || u.isBlank() || p == null || p.isEmpty()) {
            throw new NegocioException("VALIDACION", "Ingrese usuario y contraseña.");
        }
        AuthService.Sesion s = auth.login(u, p);
        Map<String, Object> r = perfil(s.usuario());
        r.put("token", s.token());
        r.put("expira", s.expira().toString());
        return r;
    }

    @GetMapping("/me")
    public Map<String, Object> me(@RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return perfil(u);
    }

    @PostMapping("/logout")
    public Map<String, String> logout(HttpServletRequest req, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        String h = req.getHeader("Authorization");
        auth.logout(h == null ? null : h.substring(7).trim(), u);
        return Map.of("mensaje", "Sesión cerrada.");
    }

    @PostMapping("/password")
    public Map<String, String> password(@RequestBody Map<String, String> body, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        auth.cambiarPassword(u, body.get("actual"), body.get("nueva"));
        return Map.of("mensaje", "Contraseña actualizada.");
    }

    private Map<String, Object> perfil(UsuarioAutenticado u) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("username", u.username());
        r.put("nombre", u.nombre());
        r.put("rol", u.rol());
        r.put("permisos", new TreeSet<>(u.permisos()));
        return r;
    }
}
