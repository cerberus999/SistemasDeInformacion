# CONSTRUMAX – Manual de instalación en Linux

Guía para hacer funcionar CONSTRUMAX en cualquier computadora con Linux: Ubuntu, Debian, Linux Mint, Fedora, Arch,
Manjaro o CachyOS. Se hace una sola vez; después solo hay que arrancarlo (paso 6).

Tiempo aproximado: 15 a 25 minutos, la mayor parte en descargas.

## Qué se necesita

| Programa | Para qué | Obligatorio |
|---|---|---|
| Java 17 (JDK) | Ejecutar la aplicación | Sí |
| PostgreSQL 15, 16, 17 o 18 | Base de datos | Sí |
| Navegador | Usar el sistema | Sí |
| Ollama | Asistente con IA real (sin él funciona con el respaldo local) | No |
| Node.js 20 o superior | Pruebas de interfaz automáticas | No |

**No hace falta instalar Maven**: el proyecto trae `./mvnw`, que lo descarga solo la primera vez.

---

## 1. Instalar Java 17

| Distribución | Comando |
|---|---|
| Ubuntu, Debian, Mint | `sudo apt update && sudo apt install -y openjdk-17-jdk` |
| Fedora | `sudo dnf install -y java-17-openjdk-devel` |
| Arch, Manjaro, CachyOS | `sudo pacman -S --needed jdk17-openjdk` |

Comprobar:

```bash
java -version
```

Debe decir `17.x`. Si dice otra versión (por ejemplo 8 u 11):

- Ubuntu/Debian: `sudo update-alternatives --config java` y elegir la 17.
- Arch: `sudo archlinux-java set java-17-openjdk`.
- Fedora: `sudo alternatives --config java`.

**Sin permisos de administrador:** descargar el `.tar.gz` de JDK 17 desde https://adoptium.net/temurin/releases/?version=17,
descomprimirlo en la carpeta personal y, en cada terminal donde se use:

```bash
export JAVA_HOME=~/jdk-17.0.x+y          # la carpeta descomprimida
export PATH="$JAVA_HOME/bin:$PATH"
```

## 2. Instalar PostgreSQL

| Distribución | Comandos |
|---|---|
| Ubuntu, Debian, Mint | `sudo apt install -y postgresql` (queda activo solo) |
| Fedora | `sudo dnf install -y postgresql-server postgresql` y luego `sudo postgresql-setup --initdb` y `sudo systemctl enable --now postgresql` |
| Arch, Manjaro, CachyOS | `sudo pacman -S --needed postgresql`, luego `sudo -u postgres initdb -D /var/lib/postgres/data` y `sudo systemctl enable --now postgresql` |

Comprobar que está activo:

```bash
pg_isready -h localhost
```

Debe responder `accepting connections`.

## 3. Crear un usuario de base de datos y las dos bases

Crear un rol de PostgreSQL con **el mismo nombre que tu usuario de Linux** y una contraseña (te la pide dos veces;
en este manual la llamamos `TU_CLAVE`):

```bash
sudo -u postgres createuser --superuser --pwprompt "$USER"
```

Crear las bases (pedirá `TU_CLAVE`):

```bash
createdb -h localhost construmax_final
createdb -h localhost construmax_test
```

- `construmax_final` es la base de la aplicación.
- `construmax_test` la usan las pruebas automáticas (se borra y se vuelve a crear en cada prueba).

No hace falta crear tablas ni cargar datos: la aplicación lo hace sola al arrancar (migraciones Flyway V1 a V7).

**Solo en Fedora:** por defecto rechaza contraseñas en conexiones locales (`ident`). Editar
`/var/lib/pgsql/data/pg_hba.conf`, cambiar `ident` por `scram-sha-256` en las líneas `host ... 127.0.0.1/32` y
`host ... ::1/128`, y reiniciar con `sudo systemctl restart postgresql`.

## 4. Descomprimir el proyecto

```bash
mkdir -p ~/construmax && cd ~/construmax
unzip /ruta/donde/esta/construmax-proyecto-final.zip
cd construmax-proyecto-final/construmax-web
chmod +x mvnw
```

## 5. Configurar la conexión a la base

El usuario de la base se toma de tu usuario de Linux (`$USER`); solo falta la contraseña:

```bash
export DB_PASSWORD='TU_CLAVE'
```

Para no escribirla cada vez:

```bash
echo "export DB_PASSWORD='TU_CLAVE'" >> ~/.bashrc     # o ~/.zshrc si usas zsh
source ~/.bashrc
```

Si prefieres usar el usuario `postgres` en lugar de uno propio: `export DB_USER=postgres` y su contraseña en `DB_PASSWORD`.

Variables opcionales:

| Variable | Valor por defecto | Cuándo cambiarla |
|---|---|---|
| `DB_USER` | tu usuario de Linux | Otro rol de PostgreSQL |
| `DB_URL` | `jdbc:postgresql://localhost:5432/construmax_final` | Otro puerto u otro nombre de base |
| `TEST_DB_URL` | `jdbc:postgresql://localhost:5432/construmax_test` | Otra base para las pruebas |
| `CONSTRUMAX_SEED_PASSWORD` | `Construmax2026!` | Otra contraseña inicial para los usuarios |
| `AI_BASE_URL` | vacío (respaldo local) | Para usar Ollama: `http://127.0.0.1:11434/v1` |

## 6. Arrancar la aplicación

```bash
cd ~/construmax/construmax-proyecto-final/construmax-web
./mvnw spring-boot:run
```

- La primera vez descarga Maven y las librerías (varios minutos, necesita internet).
- Está listo cuando aparece la línea **`Started ConstrumaxApplication`**.
- Abrir **http://localhost:8080** en el navegador.
- Para detenerlo: `Ctrl + C`.

Desde un celular o tablet en la misma red Wi-Fi: `http://<IP-de-la-computadora>:8080` (la IP se ve con `ip -4 addr`).
Si hay firewall: `sudo ufw allow 8080` (Ubuntu) o `sudo firewall-cmd --add-port=8080/tcp` (Fedora).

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

```bash
cd ~/construmax/construmax-proyecto-final/construmax-web
./mvnw test
```

Resultado esperado: `Tests run: 172, Failures: 0, Errors: 0` y `BUILD SUCCESS`. Las pruebas usan solo la base
`construmax_test`; no tocan los datos de `construmax_final`.

## 9. Volver a los datos iniciales

Detener la aplicación (`Ctrl + C`) y ejecutar **en una sola línea**:

```bash
dropdb -h localhost construmax_final && createdb -h localhost construmax_final && ./mvnw spring-boot:run
```

## 10. Opcional: asistente con IA real (Ollama)

```bash
curl -fsSL https://ollama.com/install.sh | sh
ollama pull qwen2.5-coder:3b                 # unos 2 GB
export AI_BASE_URL=http://127.0.0.1:11434/v1
./mvnw spring-boot:run
```

En el módulo **Asistente** el modo pasa a `IA_REAL`. Cada respuesta tarda entre 10 y 60 segundos según la
computadora. Sin Ollama el asistente funciona igual en modo `LOCAL_FALLBACK`.

## 11. Opcional: pruebas de interfaz (navegador automático)

Requiere Node.js 20 o superior (`sudo apt install nodejs npm`, `sudo dnf install nodejs` o `sudo pacman -S nodejs npm`).
Con la aplicación corriendo sobre una base **recién creada** (paso 9), en **otra** terminal:

```bash
mkdir -p ~/construmax/uitest && cd ~/construmax/uitest
npm init -y
npm install playwright-core@1.66
npx playwright-core install --with-deps chromium
export E2E_MODULES=~/construmax/uitest/node_modules
cd ~/construmax/construmax-proyecto-final/construmax-web
node src/test/e2e/e2e.mjs
```

Resultado esperado: `25/25 pruebas de interfaz aprobadas`. Las capturas quedan en `target/e2e/`.
En Arch y derivados, quitar `--with-deps` (las dependencias de Chromium suelen estar instaladas).

---

## Problemas frecuentes

| Síntoma | Causa y solución |
|---|---|
| `./mvnw: Permiso denegado` | Falta `chmod +x mvnw` (paso 4) |
| `invalid target release: 17` o `JAVA_HOME is not defined correctly` | Java activo no es el 17: ver paso 1 o definir `JAVA_HOME` |
| `password authentication failed` | `DB_PASSWORD` no coincide con la contraseña del rol (paso 3) |
| `Ident authentication failed` (Fedora) | Falta cambiar `ident` por `scram-sha-256` en `pg_hba.conf` (paso 3) |
| `role "tuusuario" does not exist` | Falta crear el rol (paso 3) o usar `DB_USER=postgres` |
| `Connection refused` en 5432 | PostgreSQL apagado: `sudo systemctl start postgresql` |
| `database "construmax_final" does not exist` | Falta el paso 3 |
| `Port 8080 was already in use` | Otra aplicación usa el puerto: `./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8081` y abrir http://localhost:8081 |
| `Migration checksum mismatch` | La base se creó con una versión anterior del proyecto: recrearla (paso 9) |
| `bash: construmax_final: command not found` | El comando del paso 9 se partió en dos líneas al copiarlo: escribirlo en una sola línea |
| La pantalla no cambia tras actualizar el proyecto | Recargar con `Ctrl + Shift + R` |
