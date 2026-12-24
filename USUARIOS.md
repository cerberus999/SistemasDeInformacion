# CONSTRUMAX – Usuarios de acceso

Dirección: **http://localhost:8080** (con la aplicación arrancada, ver `MANUAL_WINDOWS.md` o `MANUAL_LINUX.md`).

Contraseña inicial de todos los usuarios: **`Construmax2026!`**

| Usuario | Rol | Qué puede hacer |
|---|---|---|
| `almacen` | Almacén | Crear y editar productos, categorías y unidades; registrar entradas (recepciones), salidas y conteos. No autoriza ajustes. |
| `compras` | Compras | Ver y editar proveedores; gestionar alertas (asignar, iniciar seguimiento, registrar acción, cerrar); usar el motor de reposición y preparar y confirmar solicitudes. |
| `administracion` | Administración | Autorizar o rechazar los ajustes por conteo; ver la bitácora, los proveedores y las reposiciones. No registra movimientos. |
| `ventas` | Ventas | Solo consulta existencias, movimientos y alertas, y usa el asistente. No modifica nada. |
| `soporte` | Soporte | Administrar usuarios; ver la bitácora; ejecutar el módulo **Pruebas de aceptación**. |

Todos los usuarios pueden consultar productos, existencias, movimientos, alertas y el asistente.

## Notas

- Si un usuario cambia su contraseña con el botón **Contraseña**, la nueva sigue valiendo hasta que se vuelva a crear
  la base de datos. Al recrearla, los cinco usuarios vuelven a tener `Construmax2026!`.
- En **Pruebas de aceptación** (con `soporte`) el sistema pide la contraseña de los usuarios de demostración: es la
  misma, `Construmax2026!`.
- Tras 5 intentos fallidos seguidos, el usuario queda bloqueado 5 minutos.
- Para volver a los datos iniciales, ver el paso 9 del manual de cada sistema.
