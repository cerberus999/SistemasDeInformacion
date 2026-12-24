/* Validaciones de formulario (frontend). Funciones puras; el backend repite todas las reglas. */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory();
  else root.V = factory();
})(typeof self !== 'undefined' ? self : this, function () {
  const blank = v => v === undefined || v === null || String(v).trim() === '';

  /** Código de producto: 2-20 caracteres, letras, números, punto, guion o guion bajo. */
  function codigoProducto(v) {
    if (blank(v)) return 'El código del producto es obligatorio.';
    if (!/^[A-Za-z0-9][A-Za-z0-9._-]{1,19}$/.test(String(v).trim())) return 'Use 2 a 20 caracteres: letras, números, punto, guion o guion bajo.';
    return null;
  }
  function referencia(v) {
    if (blank(v)) return 'La referencia es obligatoria.';
    if (!/^[A-Za-z0-9._-]{1,40}$/.test(String(v).trim())) return 'Hasta 40 caracteres: letras, números, punto, guion o guion bajo.';
    return null;
  }
  /** Número positivo con hasta 3 decimales y 9 enteros. */
  function cantidadPositiva(v, nombre) {
    nombre = nombre || 'La cantidad';
    if (blank(v)) return nombre + ' es obligatoria.';
    const s = String(v).trim().replace(',', '.');
    if (!/^\d+(\.\d+)?$/.test(s)) return nombre + ' debe ser un número válido.';
    if (parseFloat(s) <= 0) return nombre + ' debe ser mayor que cero.';
    if (!/^\d{1,9}(\.\d{1,3})?$/.test(s)) return nombre + ' admite hasta 9 enteros y 3 decimales.';
    return null;
  }
  function cantidadNoNegativa(v, nombre) {
    nombre = nombre || 'La cantidad';
    if (blank(v)) return nombre + ' es obligatoria.';
    const s = String(v).trim().replace(',', '.');
    if (!/^\d{1,9}(\.\d{1,3})?$/.test(s)) return nombre + ' debe ser un número igual o mayor que cero (hasta 3 decimales).';
    return null;
  }
  function email(v) {
    if (blank(v)) return null;
    return /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(String(v).trim()) ? null : 'El email no tiene un formato válido.';
  }
  function telefono(v) {
    if (blank(v)) return null;
    return /^[0-9+()\-\s]{5,30}$/.test(String(v).trim()) ? null : 'Solo números, espacios, +, - y paréntesis (mínimo 5).';
  }
  function maxLen(v, n, nombre) {
    return v && String(v).trim().length > n ? (nombre || 'El campo') + ' no puede superar ' + n + ' caracteres.' : null;
  }
  function password(v) {
    return blank(v) || String(v).length < 8 ? 'La contraseña debe tener al menos 8 caracteres.' : null;
  }
  /** Convierte texto numérico (admite coma decimal) a número o null. */
  function num(v) {
    if (blank(v)) return null;
    const n = Number(String(v).trim().replace(',', '.'));
    return Number.isFinite(n) ? n : null;
  }
  return { blank, codigoProducto, referencia, cantidadPositiva, cantidadNoNegativa, email, telefono, maxLen, password, num };
});
