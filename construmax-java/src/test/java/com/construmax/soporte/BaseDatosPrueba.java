package com.construmax.soporte;

import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base de las pruebas con persistencia real. Usa PostgreSQL (perfil "test", base construmax_test) y,
 * antes de cada prueba, borra el esquema y aplica las migraciones V1..V5: cada caso parte de la
 * misma semilla del A2/A4, sin depender del orden de ejecución ni de la base de desarrollo.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class BaseDatosPrueba {

    @Autowired protected Flyway flyway;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;

    @BeforeEach
    void recrearEsquema() throws Exception {
        String url;
        try (var c = dataSource.getConnection()) {
            url = c.getMetaData().getURL();
        }
        // Guarda: nunca limpiar una base que no sea de prueba.
        assertTrue(url.matches(".*/[A-Za-z0-9_]+_test(\\?.*)?$"), "La base de pruebas debe terminar en _test: " + url);
        flyway.clean();
        flyway.migrate();
    }

    protected java.math.BigDecimal fisicoEnBd(String sku, String almacen) {
        return jdbc.queryForObject("SELECT fisico FROM existencia WHERE sku = ? AND almacen_id = ?",
                java.math.BigDecimal.class, sku, almacen);
    }

    protected int movimientosEnBd(String sku, String almacen) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE sku = ? AND almacen_id = ?",
                Integer.class, sku, almacen);
    }

    protected java.math.BigDecimal saldoDelLibro(String sku, String almacen) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE tipo WHEN 'SALIDA' THEN -cantidad ELSE cantidad END), 0)
                FROM movimiento_inventario WHERE sku = ? AND almacen_id = ?""",
                java.math.BigDecimal.class, sku, almacen);
    }
}
