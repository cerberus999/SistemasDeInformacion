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
 * Convierte las excepciones de la API en respuestas ProblemDetail (RFC 9457).
 * Conflictos de negocio: 409. NegocioException: 422. No encontrado: 404. Validación: 400.
 * Cualquier otra: 500.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Devuelve 409 con el código de negocio en la extensión del ProblemDetail. */
    @ExceptionHandler({ExcedePendienteException.class, ClaveReutilizadaException.class, ConflictoException.class})
    public ProblemDetail handleConflict(NegocioException ex) {
        log.warn("Conflicto de negocio [{}]: {}", ex.getCodigo(), ex.getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        pd.setType(URI.create("urn:construmax:error:" + ex.getCodigo().toLowerCase()));
        pd.setTitle(ex.getCodigo());
        pd.setProperty("codigo", ex.getCodigo());
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }

    /** Rol sin permiso: 403 con código ACCESO_DENEGADO. */
    @ExceptionHandler(AccesoDenegadoException.class)
    public ProblemDetail handleAccesoDenegado(AccesoDenegadoException ex) {
        log.warn("Acceso denegado: {}", ex.getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        pd.setType(URI.create("urn:construmax:error:acceso_denegado"));
        pd.setTitle(ex.getCodigo());
        pd.setProperty("codigo", ex.getCodigo());
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }

    /**
     * Una restricción de la base rechazó la escritura (p. ej. dos altas simultáneas del mismo SKU
     * o la misma clave de idempotencia). Se responde 409 sin exponer el detalle SQL.
     */
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ProblemDetail handleIntegridad(org.springframework.dao.DataIntegrityViolationException ex) {
        log.warn("Violación de integridad: {}", ex.getMostSpecificCause().getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "La operación viola una restricción de integridad de la base de datos (registro duplicado o referenciado).");
        pd.setTitle("INTEGRIDAD_DATOS");
        pd.setProperty("codigo", "INTEGRIDAD_DATOS");
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }

    /** Cualquier NegocioException que no sea de conflicto: 422. */
    @ExceptionHandler(NegocioException.class)
    public ProblemDetail handleNegocio(NegocioException ex) {
        log.warn("Regla de negocio [{}]: {}", ex.getCodigo(), ex.getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        pd.setType(URI.create("urn:construmax:error:" + ex.getCodigo().toLowerCase()));
        pd.setTitle(ex.getCodigo());
        pd.setProperty("codigo", ex.getCodigo());
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }

    /** Entidad no encontrada: 404. */
    @ExceptionHandler(EntityNotFoundException.class)
    public ProblemDetail handleNotFound(EntityNotFoundException ex) {
        log.info("Entidad no encontrada: {}", ex.getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        pd.setTitle("RECURSO_NO_ENCONTRADO");
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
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
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "El cuerpo de la solicitud contiene campos inválidos");
        pd.setTitle("VALIDACION_FALLIDA");
        pd.setProperty("errores", errores);
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }


    /** JSON mal formado o tipos incorrectos (por ejemplo texto en un campo numérico). */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadable(org.springframework.http.converter.HttpMessageNotReadableException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "El cuerpo de la solicitud no es un JSON válido");
        pd.setTitle("VALIDACION_FALLIDA");
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }

    /** Corte ISO-8601 inválido u otro argumento de entrada mal formado. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleArgumento(IllegalArgumentException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("DATO_INVALIDO");
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }

    /** Validación de parámetros de ruta o query ({@code @Validated}). */
    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ProblemDetail handleConstraint(jakarta.validation.ConstraintViolationException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                ex.getConstraintViolations().stream()
                        .map(v -> v.getMessage()).collect(Collectors.joining("; ")));
        pd.setTitle("VALIDACION_FALLIDA");
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }

    /** Error inesperado: 500 genérico, sin exponer el mensaje interno. */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneral(Exception ex) {
        log.error("Error interno no controlado", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Error interno del servidor. Contacte al administrador.");
        pd.setTitle("ERROR_INTERNO");
        pd.setProperty("timestamp", OffsetDateTime.now().toString());
        return pd;
    }
}
