package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.IntegracionBase;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Autenticación, sesiones, roles y permisos. */
class AutenticacionIT extends IntegracionBase {

    @Test
    void AUT01_loginCorrectoDevuelveTokenRolYPermisos() throws Exception {
        Resp r = post("/api/auth/login", null, m("username", "soporte", "password", PASSWORD));
        assertEquals(200, r.status());
        assertFalse(r.texto("token").isBlank());
        assertEquals("SOPORTE", r.texto("rol"));
        assertTrue(r.body().path("permisos").toString().contains("usuarios:administrar"));
    }

    @Test
    void AUT02_credencialesInvalidasDan401SinPistas() throws Exception {
        Resp r = post("/api/auth/login", null, m("username", "soporte", "password", "incorrecta"));
        assertEquals(401, r.status());
        assertEquals("Usuario o contraseña incorrectos.", r.texto("detail"));
        assertEquals(401, post("/api/auth/login", null, m("username", "noexiste", "password", "x")).status());
    }

    @Test
    void AUT03_sinTokenOTokenFalsoDan401() throws Exception {
        assertEquals(401, get("/api/productos", null).status());
        MvcCall falso = new MvcCall();
        assertEquals(401, falso.conToken("abc123").status());
    }

    @Test
    void AUT04_logoutInvalidaElToken() throws Exception {
        assertEquals(200, get("/api/auth/me", "soporte").status());
        assertEquals(200, post("/api/auth/logout", "soporte", null).status());
        assertEquals(401, get("/api/auth/me", "soporte").status());
    }

    @Test
    void AUT05_rolSinPermisoRecibe403() throws Exception {
        assertEquals(403, post("/api/productos", "ventas", m("sku", "X1", "nombre", "X")).status());
        assertEquals(403, get("/api/proveedores", "almacen").status());
        assertEquals(403, get("/api/usuarios", "compras").status());
        assertEquals(403, get("/api/bitacora", "almacen").status());
        // Matriz de actores del A4 §1.3
        assertEquals(403, post("/api/movimientos/salidas", "administracion", m("sku", "P002", "almacenId", "Central", "cantidad", 1, "referencia", "X-ADM")).status(),
                "Administración no opera la carga de movimientos");
        assertEquals(403, post("/api/movimientos/salidas", "ventas", m("sku", "P002", "almacenId", "Central", "cantidad", 1, "referencia", "X-VEN")).status(),
                "Ventas no modifica inventario");
        assertEquals(403, post("/api/movimientos/salidas", "soporte", m("sku", "P002", "almacenId", "Central", "cantidad", 1, "referencia", "X-SOP")).status(),
                "Soporte no reemplaza al área dueña del dato");
        assertEquals(403, post("/api/reposiciones/solicitudes", "almacen", m("sku", "P003", "almacenId", "Central")).status());
    }

    @Test
    void AUT10_elServicioExigeElPermisoAunqueSeLlameSinPasarPorElControlador() {
        // A4 §3.4: el servicio vuelve a exigir el permiso. Se simula una ruta alternativa invocando el servicio directamente.
        com.construmax.security.UsuarioAutenticado ventas = new com.construmax.security.UsuarioAutenticado(99, "ventas", "Ventas", "VENTAS");
        try {
            var m = com.construmax.security.ContextoSeguridad.class.getDeclaredMethod("establecer", com.construmax.security.UsuarioAutenticado.class);
            m.setAccessible(true);
            m.invoke(null, ventas);
            assertThrows(com.construmax.exception.SinPermisoException.class,
                    () -> com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.MOVIMIENTOS_REGISTRAR));
        } catch (ReflectiveOperationException e) {
            fail(e);
        } finally {
            try {
                var l = com.construmax.security.ContextoSeguridad.class.getDeclaredMethod("limpiar");
                l.setAccessible(true);
                l.invoke(null);
            } catch (ReflectiveOperationException ignored) { }
        }
    }

    @Test
    void AUT06_bloqueoTrasCincoIntentosFallidos() throws Exception {
        String u = "usr" + UUID.randomUUID().toString().substring(0, 6);
        for (int i = 0; i < 5; i++) assertEquals(401, post("/api/auth/login", null, m("username", u, "password", "mal")).status());
        Resp r = post("/api/auth/login", null, m("username", u, "password", "mal"));
        assertEquals(422, r.status());
        assertEquals("USUARIO_BLOQUEADO", r.texto("codigo"));
    }

    @Test
    void AUT07_cambioDeContrasenaValidaLaActualYLongitudMinima() throws Exception {
        assertEquals(422, post("/api/auth/password", "ventas", m("actual", "incorrecta", "nueva", "NuevaClave123")).status());
        assertEquals(422, post("/api/auth/password", "ventas", m("actual", PASSWORD, "nueva", "corta")).status());
        assertEquals(200, post("/api/auth/password", "ventas", m("actual", PASSWORD, "nueva", "NuevaClave123")).status());
        assertEquals(200, post("/api/auth/login", null, m("username", "ventas", "password", "NuevaClave123")).status());
    }

    @Test
    void AUT08_contrasenasSeGuardanConHashNoEnTextoPlano() {
        String h = jdbc.queryForObject("SELECT password_hash FROM usuario WHERE username='soporte'", String.class);
        assertTrue(h.startsWith("$2"), "Debe ser BCrypt");
        assertNotEquals(PASSWORD, h);
    }

    @Test
    void AUT09_adminAdministraUsuariosYNoPuedeAutobloquearse() throws Exception {
        Resp c = post("/api/usuarios", "soporte", m("username", "nuevo.user", "nombre", "Nuevo", "rol", "ALMACEN", "password", "ClaveSegura1"));
        assertEquals(200, c.status());
        assertEquals(409, post("/api/usuarios", "soporte", m("username", "nuevo.user", "nombre", "Otro", "rol", "ALMACEN", "password", "ClaveSegura1")).status());
        assertEquals(400, post("/api/usuarios", "soporte", m("username", "x1", "nombre", "X", "rol", "INVENTADO", "password", "ClaveSegura1")).status());
        int idAdmin = jdbc.queryForObject("SELECT id FROM usuario WHERE username='soporte'", Integer.class);
        assertEquals(422, put("/api/usuarios/" + idAdmin, "soporte", m("activo", false)).status());
    }

    /** Llamada con token arbitrario. */
    private class MvcCall {
        Resp conToken(String t) throws Exception {
            var r = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/productos")
                    .header("Authorization", "Bearer " + t)).andReturn();
            return new Resp(r.getResponse().getStatus(), JSON.createObjectNode());
        }
    }
}
