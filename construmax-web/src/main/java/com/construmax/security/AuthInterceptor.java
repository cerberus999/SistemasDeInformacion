package com.construmax.security;

import com.construmax.exception.NoAutenticadoException;
import com.construmax.exception.SinPermisoException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/** Autentica por token Bearer y aplica {@link RequierePermiso}. */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String ATTR = "usuarioAutenticado";

    private final AuthService authService;

    public AuthInterceptor(AuthService authService) {
        this.authService = authService;
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(req.getMethod()) || !(handler instanceof HandlerMethod hm)) return true;
        String header = req.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
        UsuarioAutenticado u = authService.autenticar(token)
                .orElseThrow(() -> new NoAutenticadoException("Sesión no iniciada o vencida. Inicie sesión nuevamente."));
        req.setAttribute(ATTR, u);
        ContextoSeguridad.establecer(u);

        RequierePermiso rp = hm.getMethodAnnotation(RequierePermiso.class);
        if (rp == null) rp = hm.getBeanType().getAnnotation(RequierePermiso.class);
        if (rp != null && !u.puede(rp.value())) {
            throw new SinPermisoException("Su rol (" + u.rol() + ") no tiene permiso para esta operación (" + rp.value() + ").");
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest req, HttpServletResponse res, Object handler, Exception ex) {
        ContextoSeguridad.limpiar();
    }
}
