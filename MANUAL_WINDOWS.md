# CONSTRUMAX – Manual de instalación en Windows

Guía para hacer funcionar CONSTRUMAX en cualquier computadora con Windows 10 u 11. Se hace una sola vez; después
solo hay que arrancarlo (paso 6).

Tiempo aproximado: 20 a 30 minutos, la mayor parte en descargas.

## Qué se necesita

| Programa | Para qué | Obligatorio |
|---|---|---|
| Java 17 (JDK) | Ejecutar la aplicación | Sí |
| PostgreSQL 15, 16, 17 o 18 | Base de datos | Sí |
| Navegador (Chrome, Edge, Firefox) | Usar el sistema | Sí |
| Ollama | Asistente con IA real (sin él funciona con el respaldo local) | No |
| Node.js 20 o superior | Pruebas de interfaz automáticas | No |

**No hace falta instalar Maven**: el proyecto trae `mvnw.cmd`, que lo descarga solo la primera vez.

---

## 1. Instalar Java 17

1. Entrar a https://adoptium.net/temurin/releases/?version=17 y descargar el instalador **.msi** de
   **Windows x64, JDK 17**.
2. Ejecutarlo. En la pantalla de componentes, activar **«Set JAVA_HOME variable»** y **«Add to PATH»**
   (elegir «Will be installed on local hard drive»).
3. Abrir una ventana **nueva** de PowerShell y comprobar:

   ```powershell
   java -version
   ```

   Debe decir `17.x`. Si dice otra versión o «no se reconoce», ver *Problemas frecuentes*.

## 2. Instalar PostgreSQL

1. Entrar a https://www.postgresql.org/download/windows/ → **Download the installer** (EDB) y bajar la versión 17.
2. Ejecutar el instalador con las opciones por defecto:
   - Puerto: **5432**.
   - Contraseña del usuario `postgres`: elegir una y **anotarla** (en este manual la llamamos `TU_CLAVE`).
   - Stack Builder al final: se puede cerrar sin instalar nada.
3. Agregar las herramientas de PostgreSQL al PATH para esta ventana de PowerShell (ajustar el `17` si se instaló otra versión):

   ```powershell
   $env:Path += ";C:\Program Files\PostgreSQL\17\bin"
   ```

   Para que quede siempre: *Configuración → Sistema → Acerca de → Configuración avanzada del sistema → Variables de
   entorno → Path → Editar → Nuevo* y pegar `C:\Program Files\PostgreSQL\17\bin`.

## 3. Crear las dos bases de datos

En PowerShell (pedirá la contraseña de `postgres`):

```powershell
createdb -U postgres construmax_final
createdb -U postgres construmax_test
```

- `construmax_final` es la base de la aplicación.
- `construmax_test` la usan las pruebas automáticas (se borra y se vuelve a crear en cada prueba).

Alternativa sin consola: abrir **pgAdmin 4** → *Servers → PostgreSQL → Databases* → clic derecho → *Create → Database*
y crear las dos con esos nombres.

No hace falta crear tablas ni cargar datos: la aplicación lo hace sola al arrancar (migraciones Flyway V1 a V7).

## 4. Descomprimir el proyecto

1. Copiar `construmax-proyecto-final.zip` a una carpeta **sin espacios ni tildes**, por ejemplo `C:\construmax\`.
2. Clic derecho → **Extraer todo**.
3. Queda la carpeta `C:\construmax\construmax-proyecto-final\construmax-web\`.

Evitar carpetas dentro de OneDrive o con nombres como `Mis Documentos`: los espacios y la sincronización causan errores.

## 5. Configurar la conexión a la base

La aplicación lee la conexión de variables de entorno. En la misma ventana de PowerShell donde se va a arrancar:

```powershell
$env:DB_USER = "postgres"
$env:DB_PASSWORD = "TU_CLAVE"
```

Para no escribirlas cada vez, guardarlas de forma permanente (luego abrir una ventana nueva):

```powershell
setx DB_USER "postgres"
setx DB_PASSWORD "TU_CLAVE"
```

Variables opcionales:

| Variable | Valor por defecto | Cuándo cambiarla |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/construmax_final` | Otro puerto u otro nombre de base |
| `TEST_DB_URL` | `jdbc:postgresql://localhost:5432/construmax_test` | Otra base para las pruebas |
| `CONSTRUMAX_SEED_PASSWORD` | `Construmax2026!` | Otra contraseña inicial para los usuarios |
| `AI_BASE_URL` | vacío (respaldo local) | Para usar Ollama: `http://127.0.0.1:11434/v1` |

## 6. Arrancar la aplicación

```powershell
cd C:\construmax\construmax-proyecto-final\construmax-web
.\mvnw.cmd spring-boot:run
```

- La primera vez descarga Maven y las librerías (varios minutos, necesita internet).
- Está listo cuando aparece la línea **`Started ConstrumaxApplication`**.
- Abrir **http://localhost:8080** en el navegador.
- Para detenerlo: `Ctrl + C` en esa ventana (responder `S` si pregunta).

Si el Firewall de Windows pregunta por Java, permitir el acceso en **redes privadas**.

## 7. Ingresar

Contraseña de todos: **`Construmax2026!`**

| Usuario | Rol |
|---|---|
| `almacen` | Almacén: catálogo, recepciones, salidas y conteos |
| `compras` | Compras: proveedores, alertas y reposiciones |
| `administracion` | Administración: autoriza ajustes, bitácora |
| `ventas` | Ventas: solo consulta y asistente |
| `soporte` | Soporte: usuarios, bitácora y pruebas de aceptación |

Más detalle en `USUARIOS.md`.

## 8. Ejecutar las pruebas automáticas

Con la misma configuración del paso 5:

```powershell
cd C:\construmax\construmax-proyecto-final\construmax-web
.\mvnw.cmd test
```

Resultado esperado: `Tests run: 172, Failures: 0, Errors: 0` y `BUILD SUCCESS`. Las pruebas usan solo la base
`construmax_test`; no tocan los datos de `construmax_final`.

## 9. Volver a los datos iniciales

Detener la aplicación (`Ctrl + C`) y luego:

```powershell
dropdb -U postgres construmax_final
createdb -U postgres construmax_final
.\mvnw.cmd spring-boot:run
```

## 10. Opcional: asistente con IA real (Ollama)

1. Descargar e instalar Ollama desde https://ollama.com/download/windows.
2. En PowerShell: `ollama pull qwen2.5-coder:3b` (unos 2 GB).
3. Antes de arrancar la aplicación: `$env:AI_BASE_URL = "http://127.0.0.1:11434/v1"`.

En el módulo **Asistente** el modo pasa a `IA_REAL`. Cada respuesta tarda entre 10 y 60 segundos según la
computadora. Sin Ollama el asistente funciona igual en modo `LOCAL_FALLBACK`.

## 11. Opcional: pruebas de interfaz (navegador automático)

Requiere Node.js (https://nodejs.org, versión LTS). Con la aplicación corriendo sobre una base **recién creada**
(paso 9), en **otra** ventana de PowerShell:

```powershell
mkdir C:\construmax\uitest; cd C:\construmax\uitest
npm init -y
npm install playwright-core@1.66
npx playwright-core install chromium
$env:E2E_MODULES = "C:\construmax\uitest\node_modules"
cd C:\construmax\construmax-proyecto-final\construmax-web
node src\test\e2e\e2e.mjs
```

Resultado esperado: `25/25 pruebas de interfaz aprobadas`. Las capturas quedan en `target\e2e\`.

---

## Problemas frecuentes

| Síntoma | Causa y solución |
|---|---|
| `'java' no se reconoce como un comando` | Java no quedó en el PATH. Reinstalar marcando «Add to PATH» o abrir una ventana nueva de PowerShell |
| `JAVA_HOME not found` o `invalid target release: 17` | Falta JAVA_HOME o apunta a otra versión. `setx JAVA_HOME "C:\Program Files\Eclipse Adoptium\jdk-17..."` (copiar la ruta real) y abrir otra ventana |
| `'createdb' no se reconoce` | Falta el PATH de PostgreSQL (paso 2.3) |
| `password authentication failed for user "postgres"` | `DB_PASSWORD` no coincide con la contraseña elegida al instalar PostgreSQL |
| `Connection refused` o `Connection to localhost:5432 refused` | PostgreSQL no está corriendo: *Servicios* (services.msc) → `postgresql-x64-17` → Iniciar |
| `database "construmax_final" does not exist` | Falta el paso 3 |
| `Port 8080 was already in use` | Otra aplicación usa el puerto. Arrancar con `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"` y abrir http://localhost:8081 |
| `Migration checksum mismatch` | La base se creó con una versión anterior del proyecto. Recrearla (paso 9) |
| `No se puede cargar el archivo ... mvnw.cmd porque la ejecución de scripts está deshabilitada` | Ejecutar una vez: `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned` |
| La pantalla no cambia tras actualizar el proyecto | Recargar con `Ctrl + Shift + R` |
| La descarga inicial falla | Revisar la conexión a internet o el proxy; volver a ejecutar el mismo comando |
