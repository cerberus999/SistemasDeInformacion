package com.construmax.exception;

import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Convierte las excepciones de la API en respuestas ProblemDetail (RFC 9457) con los estados del
 * contrato del A4 §4.2: VALIDACION (400), SIN_PERMISO (403), EXCEDE_PENDIENTE / CLAVE_REUTILIZADA (409),
 * FALLA_TECNICA (500/503). Cada respuesta lleva "estado" y "codigo" con el mismo valor y "mensaje".
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static ProblemDetail problema(HttpStatus status, String estado, String mensaje) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, mensaje);
        pd.setTitle(estado);
        pd.setProperty("estado", estado);
        pd.setProperty("codigo", estado);
        pd.setProperty("mensaje", mensaje);
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }

    private static ProblemDetail negocio(HttpStatus status, NegocioException ex) {
        ProblemDetail pd = problema(status, ex.getCodigo(), ex.getMessage());
        pd.setType(URI.create("urn:construmax:error:" + ex.getCodigo().toLowerCase()));
        ex.getDetalles().forEach(pd::setProperty);
        return pd;
    }

    /** Devuelve 409 con el código de negocio en la extensión del ProblemDetail. */
    @ExceptionHandler({ExcedePendienteException.class, ClaveReutilizadaException.class, ConflictoException.class})
    public ProblemDetail handleConflict(NegocioException ex) {
        log.warn("Conflicto de negocio [{}]: {}", ex.getCodigo(), ex.getMessage());
        return negocio(HttpStatus.CONFLICT, ex);
    }


    /** Sin sesión válida: 401. */
    @ExceptionHandler(NoAutenticadoException.class)
    public ProblemDetail handleNoAutenticado(NoAutenticadoException ex) {
        return problema(HttpStatus.UNAUTHORIZED, "NO_AUTENTICADO", ex.getMessage());
    }

    /** Rol sin permiso para la operación: 403. */
    @ExceptionHandler(SinPermisoException.class)
    public ProblemDetail handleSinPermiso(SinPermisoException ex) {
        log.warn("Acceso denegado: {}", ex.getMessage());
        return problema(HttpStatus.FORBIDDEN, "SIN_PERMISO", ex.getMessage());
    }

    /** Violación de unicidad o integridad detectada por la base: 409. */
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ProblemDetail handleIntegridad(org.springframework.dao.DataIntegrityViolationException ex) {
        log.warn("Violación de integridad: {}", ex.getMostSpecificCause().getMessage());
        return problema(HttpStatus.CONFLICT, "CONFLICTO_DATOS",
                "La operación entra en conflicto con datos existentes (duplicado o referencia inválida).");
    }

    /** Parámetro de ruta o query con tipo incorrecto: 400. */
    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTipo(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException ex) {
        return problema(HttpStatus.BAD_REQUEST, "VALIDACION", "Valor inválido para el parámetro '" + ex.getName() + "'.");
    }

    /** Rutas /api inexistentes: 404 en JSON. */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ProblemDetail handleNoResource(org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        return problema(HttpStatus.NOT_FOUND, "RECURSO_NO_ENCONTRADO", "Recurso no encontrado");
    }

    /** NegocioException: VALIDACION es 400 (dato con formato o rango inválido); las demás reglas, 422. */
    @ExceptionHandler(NegocioException.class)
    public ProblemDetail handleNegocio(NegocioException ex) {
        log.warn("Regla de negocio [{}]: {}", ex.getCodigo(), ex.getMessage());
        return negocio("VALIDACION".equals(ex.getCodigo()) ? HttpStatus.BAD_REQUEST : HttpStatus.UNPROCESSABLE_ENTITY, ex);
    }

    /** Entidad no encontrada: 404. */
    @ExceptionHandler(EntityNotFoundException.class)
    public ProblemDetail handleNotFound(EntityNotFoundException ex) {
        log.info("Entidad no encontrada: {}", ex.getMessage());
        return problema(HttpStatus.NOT_FOUND, "RECURSO_NO_ENCONTRADO", ex.getMessage());
    }

    /** Falla de @Valid en el body: 400 con el mensaje de cada campo inválido. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errores = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .collect(Collectors.toMap(
                        FieldError::getField,
                        fe -> fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "inválido",
                        (a, b) -> a + "; " + b));
        log.debug("Errores de validación: {}", errores);
        ProblemDetail pd = problema(HttpStatus.BAD_REQUEST, "VALIDACION", "El cuerpo de la solicitud contiene campos inválidos");
        pd.setProperty("errores", errores);
        return pd;
    }


    /** JSON mal formado o tipos incorrectos (por ejemplo texto en un campo numérico). */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadable(org.springframework.http.converter.HttpMessageNotReadableException ex) {
        return problema(HttpStatus.BAD_REQUEST, "VALIDACION", "El cuerpo de la solicitud no es un JSON válido o un campo tiene un tipo incorrecto.");
    }

    /** Corte ISO-8601 inválido u otro argumento de entrada mal formado. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleArgumento(IllegalArgumentException ex) {
        // El A5 (motor) documenta este caso como 400 DATO_INVALIDO; el estado del contrato A4 es VALIDACION.
        ProblemDetail pd = problema(HttpStatus.BAD_REQUEST, "VALIDACION", ex.getMessage());
        pd.setTitle("DATO_INVALIDO");
        return pd;
    }

    /** Validación de parámetros de ruta o query ({@code @Validated}). */
    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ProblemDetail handleConstraint(jakarta.validation.ConstraintViolationException ex) {
        return problema(HttpStatus.BAD_REQUEST, "VALIDACION", ex.getConstraintViolations().stream()
                .map(v -> v.getMessage()).collect(Collectors.joining("; ")));
    }

    /** Base de datos no disponible o tiempo agotado: 503 FALLA_TECNICA (A4 §4.2). Hubo rollback. */
    @ExceptionHandler({org.springframework.dao.DataAccessResourceFailureException.class,
            org.springframework.transaction.CannotCreateTransactionException.class,
            org.springframework.dao.QueryTimeoutException.class})
    public ProblemDetail handleIndisponible(Exception ex) {
        log.error("Falla técnica (base de datos no disponible)", ex);
        return problema(HttpStatus.SERVICE_UNAVAILABLE, "FALLA_TECNICA",
                "Servicio no disponible momentáneamente. No se confirmó la operación: consulte la referencia antes de reintentar.");
    }

    /** Error inesperado: 500 FALLA_TECNICA, sin exponer el mensaje interno. */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneral(Exception ex) {
        log.error("Error interno no controlado", ex);
        return problema(HttpStatus.INTERNAL_SERVER_ERROR, "FALLA_TECNICA",
                "Error interno del servidor. No se confirmó la operación: consulte la referencia antes de reintentar.");
    }
}
