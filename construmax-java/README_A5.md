# CONSTRUMAX API — A5 (motor de reposición + asistente IA)

Backend Spring Boot 3.2.5 / Java 17+. La base se migra con Flyway (V1..V5); V5 agrega los parámetros de reposición del caso P003.

## Arranque

Con PostgreSQL local en `localhost:5432/construmax` y usuario `cerberus97` sin contraseña, basta:

```bash
mvn spring-boot:run
```

Si la base o el proveedor IA están en otra dirección, sobrescriba los valores con variables de entorno:

```bash
export DB_URL='jdbc:postgresql://localhost:5432/construmax'
export DB_USER='cerberus97'
export DB_PASSWORD=''
export AI_BASE_URL='http://127.0.0.1:11434/v1'
export AI_MODEL='qwen2.5-coder:3b'
export AI_TIMEOUT_MS=120000
mvn spring-boot:run
```

El proveedor IA real de la demo es Ollama local:

```bash
ollama serve
ollama pull qwen2.5-coder:3b
```

Sin Ollama (o con `simularFalloIa=true`) el asistente responde en `LOCAL_FALLBACK` con los mismos hechos del motor. Sin fuente interna válida responde `LOCAL_ERROR_FUENTE`, sin cifras.

## Pruebas

```bash
mvn test
# 15 pruebas: 5 unitarias (ReposicionServiceTest),
# 6 integración (AsistenteIntegracionTest), 4 funcionales (ApiFuncionalTest).
```

## Endpoints A5

- `POST /api/reposicion/calcular` — devuelve decisión, cantidad, unidad, fuente, corte y `snapshotId`.
- `POST /api/asistente/consultar` — modo `IA_REAL`, `LOCAL_FALLBACK` o `LOCAL_ERROR_FUENTE`.

Caso base: `P003` / `Central` / corte `2026-12-11T18:00:00-04:00`, `fisicoOverride=16`, `comprometidosOverride=4`, `entradasElegiblesOverride=6`, `umbralCritico=10` ⇒ `SUGERIR 10 tubos`.
Cambio controlado: `fisicoOverride=17` ⇒ `SIN_SUGERENCIA` (P=19 > s=18), pero `alertaStock=true`.

```bash
curl -s -X POST http://localhost:8080/api/reposicion/calcular \
  -H 'Content-Type: application/json' \
  -d '{"sku":"P003","almacenId":"Central","corte":"2026-12-11T18:00:00-04:00",
       "fisicoOverride":16,"comprometidosOverride":4,
       "entradasElegiblesOverride":6,"umbralCritico":10}'

curl -s -X POST http://localhost:8080/api/asistente/consultar \
  -H 'Content-Type: application/json' \
  -d '{"tipoConsulta":"REPOSICION","sku":"P003","almacenId":"Central",
       "corte":"2026-12-11T18:00:00-04:00","simularFalloIa":true,
       "datosReposicion":{"sku":"P003","almacenId":"Central",
         "corte":"2026-12-11T18:00:00-04:00","fisicoOverride":16,
         "comprometidosOverride":4,"entradasElegiblesOverride":6,
         "umbralCritico":10}}'
```

Para activar un fallo real del proveedor: detener `ollama serve` o fijar `AI_TIMEOUT_MS=1`. El flag `simularFalloIa` no altera la instantánea.
