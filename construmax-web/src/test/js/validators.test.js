// Pruebas de las validaciones del frontend. Ejecutar: node --test src/test/js
const test = require('node:test');
const assert = require('node:assert');
const V = require('../../main/resources/static/js/validators.js');

test('FE01 código de producto', () => {
  assert.strictEqual(V.codigoProducto('P003'), null);
  assert.strictEqual(V.codigoProducto('ab-1.2_3'), null);
  assert.match(V.codigoProducto(''), /obligatorio/);
  assert.match(V.codigoProducto('A'), /2 a 20/);
  assert.match(V.codigoProducto('con espacio'), /2 a 20/);
  assert.match(V.codigoProducto('x'.repeat(21)), /2 a 20/);
});
test('FE02 cantidad positiva', () => {
  assert.strictEqual(V.cantidadPositiva('15'), null);
  assert.strictEqual(V.cantidadPositiva('0,5'), null);
  assert.strictEqual(V.cantidadPositiva('12.345'), null);
  assert.match(V.cantidadPositiva(''), /obligatoria/);
  assert.match(V.cantidadPositiva('0'), /mayor que cero/);
  assert.match(V.cantidadPositiva('-3'), /número válido/);
  assert.match(V.cantidadPositiva('abc'), /número válido/);
  assert.match(V.cantidadPositiva('1.2345'), /3 decimales/);
  assert.match(V.cantidadPositiva('1234567890'), /9 enteros/);
});
test('FE03 cantidad no negativa admite cero', () => {
  assert.strictEqual(V.cantidadNoNegativa('0'), null);
  assert.strictEqual(V.cantidadNoNegativa('13'), null);
  assert.match(V.cantidadNoNegativa('-1'), /igual o mayor que cero/);
  assert.match(V.cantidadNoNegativa(''), /obligatoria/);
});
test('FE04 referencia', () => {
  assert.strictEqual(V.referencia('REC-T01'), null);
  assert.match(V.referencia(''), /obligatoria/);
  assert.match(V.referencia('con espacios'), /Hasta 40/);
  assert.match(V.referencia('a'.repeat(41)), /Hasta 40/);
});
test('FE05 email, teléfono y contraseña', () => {
  assert.strictEqual(V.email(''), null);
  assert.strictEqual(V.email('a@b.co'), null);
  assert.match(V.email('mal'), /formato/);
  assert.strictEqual(V.telefono('+51 999 111 222'), null);
  assert.match(V.telefono('abc'), /Solo números/);
  assert.match(V.password('corta'), /8 caracteres/);
  assert.strictEqual(V.password('suficiente1'), null);
});
test('FE06 conversión numérica', () => {
  assert.strictEqual(V.num('1,5'), 1.5);
  assert.strictEqual(V.num(' 12 '), 12);
  assert.strictEqual(V.num(''), null);
  assert.strictEqual(V.num('x'), null);
});
