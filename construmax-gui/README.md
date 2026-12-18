# construmax-gui

Cliente gráfico en Rust (egui/eframe) para la API Java de CONSTRUMAX.
Implementa los prototipos del dossier A4 §4.1 (recepción parcial P3, Fig. 16;
consulta de existencias P4/P7, Fig. 17) y la pestaña A5 "Reposición/IA".
No accede a la base de datos: solo HTTP.

## Ejecutar
1. Levantar la API Java (ver `../construmax-java/README_A5.md`); Flyway aplica V1..V5 (V5 agrega parámetros de reposición).
2. `cargo run` (usa `http://localhost:8080`; otra dirección: `CONSTRUMAX_API=http://host:puerto cargo run`).

## Demo A5
En la pestaña "A5 Reposición/IA": fijar corte `2026-12-11T18:00:00-04:00`,
umbral crítico `10` y físico `16`; "Calcular reposición" debe dar `SUGERIR 10 tubos`.
Cambiar físico a `17` y recalcular: `SIN_SUGERENCIA` con alerta de stock activa.
"Simular falla IA / modo local" fuerza `LOCAL_FALLBACK` sin cambiar la instantánea;
sin esa marca se usa el proveedor configurado (`AI_BASE_URL`, `AI_MODEL`).

## Flujo de prueba (evento E03)
Elegir `OC-E02` en el selector de órdenes > línea 1 (P001) > cantidad `18` > referencia `Generar` o `REC-T01` > usuario `UALM-01` > Confirmar.
Resultado esperado: saldo P001 = 26, pendiente = 12. Repetir con la misma referencia: "ya registrada".

## Pruebas
- `cargo test`: validación de ingreso y traducción de errores.
- `CONSTRUMAX_API=... cargo test -- --ignored`: flujo E03 contra la API real (requiere base recién creada).
