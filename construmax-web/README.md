# CONSTRUMAX – Sistema de gestión de ferretería (versión final)

Aplicación web para administrar productos, proveedores, movimientos de inventario, existencias,
alertas, reposiciones y consultas mediante un asistente. Evoluciona el prototipo de
`../construmax-java` (API) y `../construmax-gui` (cliente Rust), que se conservan sin cambios.

## Tecnologías

| Capa | Tecnología |
|---|---|
| Backend | Java 17, Spring Boot 3.2.5 (Web, Data JPA, JDBC, Validation), BCrypt (spring-security-crypto) |
| Base de datos | PostgreSQL, migraciones Flyway V1–V7 (V7 alinea el esquema con el A4) |
| Frontend | HTML, CSS y JavaScript sin dependencias, servido por el mismo Spring Boot; diseño responsive |
| Pruebas | JUnit 5 + MockMvc sobre PostgreSQL real, `node:test` (validaciones del frontend), Playwright + Chromium (interfaz) |

## Estructura

```
src/main/java/com/construmax/
  controller/   API REST (/api/...)
  service/      reglas de negocio (productos, proveedores, movimientos, conteos, alertas, reposiciones, asistente, panel, bitácora)
  security/     login, sesiones, roles y permisos
src/main/resources/
  db/migration/ V1..V5 del prototipo + V6 (usuarios, bitácora, alertas, conteos, solicitudes) + V7 (alineación con el A4)
  static/       interfaz web (index.html, css/, js/)
src/test/
  java/         pruebas unitarias y de integración
  js/           pruebas de validaciones del frontend
  e2e/          pruebas de interfaz en navegador
```

## Inicio rápido

Los pasos completos para otra computadora están en `MANUAL_WINDOWS.md` y `MANUAL_LINUX.md`. No hace falta instalar
Maven: use `./mvnw` (Linux) o `mvnw.cmd` (Windows).

Requisitos: Java 17 y PostgreSQL en `localhost:5432`. El usuario de la base es `DB_USER` (por defecto, el usuario
del sistema en Linux o `postgres` en Windows) y su contraseña `DB_PASSWORD`.

```bash
createdb construmax_final           # base de la aplicación
createdb construmax_test            # base para pruebas (se borra en cada prueba)
./mvnw spring-boot:run              # http://localhost:8080 (Windows: mvnw.cmd spring-boot:run)
```

Usuarios iniciales (actores del A2/A4): `almacen`, `compras`, `administracion`, `ventas` y `soporte`. Todos usan la contraseña
inicial `Construmax2026!` (variable `CONSTRUMAX_SEED_PASSWORD`). Cámbiela desde el botón
«Contraseña» después del primer ingreso.

Variables opcionales: `DB_URL`, `DB_USER`, `DB_PASSWORD`, `CONSTRUMAX_SEED_PASSWORD`.

## Pruebas

```bash
mvn test                                    # 169 pruebas Java (unitarias + integración con PostgreSQL)
node --test src/test/js/validators.test.js  # 6 pruebas de validaciones del frontend
node src/test/e2e/e2e.mjs                   # 25 pruebas de interfaz (requiere la app corriendo sobre una base recién creada)
```

Además, el módulo «Pruebas de aceptación» (rol Soporte) ejecuta los casos CP-01 a CP-12 del A4 §4.4, RF-15,
ESC-01/04/08 y A5-I03 con la sesión del rol responsable y muestra la evidencia. El detalle y los resultados están en
[`../PRUEBAS_DE_SOFTWARE.md`](../PRUEBAS_DE_SOFTWARE.md).

## Roles (actores del A4 §1.3)

| Operación | Almacén | Compras | Administración | Ventas | Soporte |
|---|:-:|:-:|:-:|:-:|:-:|
| Consultar productos, existencias, movimientos, alertas, asistente | ✔ | ✔ | ✔ | ✔ | ✔ |
| Registrar catálogo (productos, categorías, unidades) | ✔ | | | | |
| Recibir mercadería, registrar salidas y conteos | ✔ | | | | |
| Ver proveedores | | ✔ | ✔ | | |
| Crear/editar proveedores y condiciones | | ✔ | | | |
| Gestionar alertas (Fig. 7) | | ✔ | | | |
| Ver reposiciones y motor | | ✔ | ✔ | | |
| Preparar y confirmar reposiciones | | ✔ | | | |
| Autorizar ajustes por conteo | | | ✔ | | |
| Bitácora | | | ✔ | | ✔ |
| Usuarios y pruebas de aceptación | | | | | ✔ |

El permiso se exige en el interceptor (controlador) y otra vez dentro del servicio (A4 §3.4).

## Capas

Vista (`static/`) → controlador (`controller/`, sin acceso a datos) → servicio (`service/`, reglas y transacción) →
repositorio (`repository/`, interfaces Spring Data con JPQL y `@Lock` para los bloqueos de fila) → entidades (`domain/`).
Ningún servicio ejecuta SQL: todos siguen el patrón del motor de reposición. `ArquitecturaTest` falla en `mvn test` si alguien
vuelve a usar `JdbcTemplate`, `DataSource` o `EntityManager` fuera de los repositorios.
