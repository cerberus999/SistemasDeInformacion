// Pruebas de interfaz de extremo a extremo con Chromium headless.
// Requiere la API en ejecución sobre una base recién creada y playwright-core instalado.
//   E2E_BASE=http://localhost:8080 E2E_PASSWORD='...' E2E_MODULES=/ruta/node_modules node src/test/e2e/e2e.mjs
import { createRequire } from 'module';
import fs from 'fs';
import path from 'path';

const require = createRequire((process.env.E2E_MODULES || (process.env.HOME || process.env.USERPROFILE) + '/construmax-env/uitest/node_modules') + '/');
const { chromium } = require('playwright-core');

// La consulta con IA real (Ollama en CPU) puede tardar; las demás esperas son cortas.
const BASE = process.env.E2E_BASE || 'http://localhost:8080';
const PASSWORD = process.env.E2E_PASSWORD || 'Construmax2026!';
const OUT = process.env.E2E_OUT || 'target/e2e';
fs.mkdirSync(OUT, { recursive: true });

const resultados = [];
const errores = [];
let page;
const shot = async nombre => page.screenshot({ path: path.join(OUT, nombre + '.png'), fullPage: false });

async function paso(id, titulo, fn) {
  const t0 = Date.now();
  try { await fn(); resultados.push({ id, titulo, ok: true, ms: Date.now() - t0 }); console.log('PASS', id, titulo); }
  catch (e) { resultados.push({ id, titulo, ok: false, ms: Date.now() - t0, error: String(e.message).split('\n')[0] }); console.log('FAIL', id, titulo, '->', String(e.message).split('\n')[0]); try { await shot('fallo-' + id); } catch {} }
}
const assert = (c, m) => { if (!c) throw new Error(m || 'Aserción fallida'); };
const texto = async sel => (await page.locator(sel).first().innerText()).replace(/\s+/g, ' ');

async function login(usuario) {
  await page.goto(BASE + '/#/login');
  await page.evaluate(() => sessionStorage.clear());
  await page.goto(BASE + '/');
  await page.waitForSelector('#loginForm');
  await page.fill('#u', usuario); await page.fill('#p', PASSWORD);
  await page.click('#loginBtn');
  await page.waitForSelector('#view');
}
const ir = async ruta => { await page.evaluate(r => { location.hash = '#/' + r; }, ruta); await page.waitForTimeout(500); await page.waitForSelector('#view *'); };
const toastVisible = async re => { await page.waitForFunction(r => [...document.querySelectorAll('.toast')].some(t => new RegExp(r, 'i').test(t.innerText)), re.source ?? re, { timeout: 6000 }); };

const browser = await chromium.launch();
const ctx = await browser.newContext({ viewport: { width: 1366, height: 800 }, locale: 'es' });
page = await ctx.newPage();
page.setDefaultTimeout(8000);
page.on('pageerror', e => errores.push('pageerror: ' + e.message));
page.on('console', m => { if (m.type() === 'error' && !/401|403|404|409|422|400/.test(m.text())) errores.push('console: ' + m.text()); });

await paso('UI-01', 'La pantalla de inicio carga con la identidad visual (violeta #7628D7)', async () => {
  await page.goto(BASE + '/'); await page.evaluate(() => sessionStorage.clear()); await page.goto(BASE + '/');
  await page.waitForSelector('#loginForm');
  const color = await page.evaluate(() => getComputedStyle(document.querySelector('#loginBtn')).backgroundColor);
  assert(color === 'rgb(118, 40, 215)', 'Color del botón: ' + color);
  await shot('01-login');
});
await paso('UI-02', 'Login con credenciales incorrectas muestra el error y no entra', async () => {
  await page.fill('#u', 'soporte'); await page.fill('#p', 'incorrecta'); await page.click('#loginBtn');
  await page.waitForSelector('#loginErr .notice.err');
  assert(/incorrectos/.test(await texto('#loginErr')), 'Sin mensaje de error');
});
await paso('UI-03', 'Login vacío advierte que faltan datos', async () => {
  await page.fill('#u', ''); await page.fill('#p', ''); await page.click('#loginBtn');
  await page.waitForSelector('#loginErr .notice.warn');
});
await paso('UI-04', 'Soporte ingresa y ve el panel con indicadores de los cinco ámbitos', async () => {
  await login('soporte');
  await page.waitForSelector('.kpi');
  const t = await texto('#view');
  for (const k of ['Productos activos', 'Proveedores', 'Movimientos', 'Existencias (unidades)', 'Alertas abiertas']) assert(t.includes(k), 'Falta KPI ' + k);
  assert((await page.locator('.kpi').count()) >= 5, 'Menos de 5 KPIs');
  await shot('02-panel-escritorio');
});
await paso('UI-05', 'Cada rol (Almacén, Compras, Administración, Ventas, Soporte) abre todos sus módulos sin errores', async () => {
  for (const u of ['almacen', 'compras', 'administracion', 'ventas', 'soporte']) {
    await login(u);
    const rutas = await page.$$eval('.nav a[data-r]', as => as.map(a => a.dataset.r));
    for (const r of rutas) {
      await ir(r);
      assert(!(await page.locator('#view .notice.err').count()), `Error visible en ${r} (${u})`);
      assert((await texto('#view')).length > 40, `Vista vacía: ${r} (${u})`);
    }
  }
  assert(errores.length === 0, 'Errores JS: ' + errores.join(' | '));
});

await paso('UI-06', 'Pruebas de aceptación por rol: CP-01 a CP-12 del A4, RF-15, ESC-01/04/08 y A5-I03', async () => {
  await login('soporte'); await ir('pruebas');
  await page.fill('#pwdDemo', PASSWORD);
  await page.click('#all');
  await page.waitForFunction(() => document.querySelectorAll('.test [data-res] .badge').length === document.querySelectorAll('.test').length && ![...document.querySelectorAll('.test [data-res] .spinner')].length, null, { timeout: 90000 });
  const estados = await page.$$eval('.test', ts => ts.map(t => t.querySelector('.badge').textContent + ':' + t.querySelector('[data-res]').innerText.trim()));
  await shot('03-pruebas-aceptacion');
  assert(estados.length === 17, 'Se esperaban 17 casos, hay ' + estados.length);
  console.log('   ' + estados.join(' · '));
  const malos = estados.filter(e => !/APROBADA/.test(e));
  assert(malos.length === 0, 'No aprobadas: ' + malos.join(', '));
});

await paso('UI-07', 'Productos (Almacén): el formulario vacío se bloquea con mensajes por campo', async () => {
  await login('almacen'); await ir('productos'); await page.click('#nProd');
  await page.click('.modal [data-r=ok]');
  await page.waitForSelector('.modal .field.invalid');
  const n = await page.locator('.modal .field.invalid').count();
  assert(n >= 4, 'Campos marcados: ' + n);
  assert(/obligatorio/.test(await texto('.modal .field.invalid .err-msg')), 'Sin mensaje');
  await page.click('.modal [data-r=cancel]');
});
await paso('UI-08', 'Productos: crea un producto y rechaza el código duplicado', async () => {
  await ir('productos'); await page.click('#nProd');
  await page.fill('#f_sku', 'p004'); await page.fill('#f_nombre', 'Pintura látex 4L');
  await page.selectOption('#f_idCategoria', { index: 1 }); await page.selectOption('#f_idUnidad', { index: 1 }); await page.fill('#f_puntoPedido', '5');
  await page.click('.modal [data-r=ok]'); await toastVisible(/Producto creado/);
  await page.waitForSelector('td:has-text("P004")');
  await page.click('#nProd');
  await page.fill('#f_sku', 'P004'); await page.fill('#f_nombre', 'Duplicado');
  await page.selectOption('#f_idCategoria', { index: 1 }); await page.selectOption('#f_idUnidad', { index: 1 });
  await page.click('.modal [data-r=ok]');
  await page.waitForSelector('#formErr .notice.err');
  assert(/Ya existe un producto con el código P004/.test(await texto('#formErr')), 'Sin mensaje de duplicado');
  await shot('04-producto-duplicado');
  await page.click('.modal [data-r=cancel]');
});
await paso('UI-09', 'Proveedores (Compras): marca datos incompletos y los lista en el detalle', async () => {
  await login('compras'); await ir('proveedores');
  assert(/Incompletos/.test(await texto('#lista')), 'Sin badge Incompletos');
  await page.click('[data-ver]');
  await page.waitForSelector('.modal .notice.warn');
  const t = await texto('.modal');
  assert(/Documento fiscal/.test(t) && /Condiciones de pago/.test(t), 'No lista los datos faltantes');
  await shot('05-proveedor-incompleto');
  await page.click('.modal .x');
});
await paso('UI-10', 'Movimientos (Almacén): reenviar REC-T01 se identifica como DUPLICADO', async () => {
  await login('almacen'); await ir('movimientos'); await page.click('[data-tab=ent]');
  await page.waitForSelector('#eo');
  await page.waitForTimeout(300);
  const opciones = await page.$$eval('#eo option', o => o.map(x => x.value));
  // CP-01 ya consumió 18 de 30 pero la orden sigue con pendiente 12, por eso aún aparece.
  assert(opciones.includes('OC-E02'), 'OC-E02 debería seguir con pendiente');
  await page.selectOption('#eo', 'OC-E02'); await page.waitForSelector('.qty');
  await page.fill('#er', 'REC-T01'); await page.locator('.qty').first().fill('18');
  await page.click('#esend');
  await page.waitForSelector('#eres .notice.warn');
  assert(/DUPLICADO/.test(await texto('#eres')), 'No indicó duplicado');
  await shot('06-duplicado');
});
await paso('UI-11', 'Movimientos: una salida mayor que el disponible (E04) se advierte y se rechaza', async () => {
  await page.click('[data-tab=sal]'); await page.waitForSelector('#sp');
  await page.selectOption('#sp', 'P003'); await page.waitForFunction(() => /disponible \d/.test(document.querySelector('#sdisp').innerText));
  const disp = Number((await texto('#sdisp')).match(/disponible (\d+)/)[1]);
  await page.fill('#sq', String(disp + 3)); await page.click('#sg');
  assert(/Supera el disponible/.test(await texto('#sq-e')), 'Sin advertencia previa');
  await page.click('#ssend');
  await page.waitForSelector('#sres .notice.err');
  assert(/Stock insuficiente/.test(await texto('#sres')), await texto('#sres'));
  await shot('07-salida-rechazada');
});
await paso('UI-12', 'Movimientos: valida cantidad y referencia en el frontend', async () => {
  await page.fill('#sq', '-2'); await page.fill('#sr', 'con espacios'); await page.click('#ssend');
  await page.waitForSelector('#sres .notice.warn');
  const t = await texto('#sres');
  assert(/mayor que cero|número válido/.test(t) && /Hasta 40/.test(t), t);
});
await paso('UI-13', 'Existencias: el conteo pendiente (13 vs 16) no cambia el saldo hasta autorizar', async () => {
  await ir('existencias'); await page.waitForSelector('[data-cnt]');
  await ir('existencias'); await page.click('[data-tab=co]'); await page.waitForSelector('#cl table');
  const fila = page.locator('#cl tr', { hasText: 'PENDIENTE' }).first();
  assert(/−?-3/.test(await fila.innerText()), 'No muestra diferencia -3: ' + await fila.innerText());
  await page.click('[data-tab=ex]'); await page.waitForSelector('#xl table');
  const p003 = page.locator('#xl tr', { hasText: 'P003' });
  assert(/16/.test(await p003.innerText()), 'El saldo debería seguir en 16');
  await shot('08-conteo-pendiente');
});
await paso('UI-14', 'Existencias: Administración autoriza el ajuste y el saldo pasa a 13 con movimiento de ajuste', async () => {
  await login('administracion'); await ir('existencias'); await page.click('[data-tab=co]'); await page.waitForSelector('[data-ap]');
  await page.click('[data-ap]'); await page.fill('#f_nota', 'Merma verificada'); await page.click('.modal [data-r=ok]');
  await toastVisible(/Ajuste aprobado/);
  await page.click('[data-tab=ex]'); await page.waitForSelector('#xl table');
  assert(/13/.test(await page.locator('#xl tr', { hasText: 'P003' }).innerText()), 'Saldo no actualizado');
});
await paso('UI-15', 'Alertas (Compras): P003 con saldo, punto y destinatario; ciclo de la Fig. 7 hasta Atendida', async () => {
  await login('compras'); await ir('alertas'); await page.waitForSelector('#al table');
  const fila = () => page.locator('#al tr', { hasText: 'P003' }).first();
  const t = await fila().innerText();
  assert(/13/.test(t) && /18/.test(t) && /compras/.test(t) && /Pendiente/i.test(t), t);
  await shot('09-alertas');
  await fila().locator('[data-acc=asignar]').click(); await page.waitForFunction(() => /Asignada/.test(document.querySelector('#al').innerText));
  await fila().locator('[data-acc=iniciar-seguimiento]').click(); await page.waitForFunction(() => /En atención/.test(document.querySelector('#al').innerText));
  await fila().locator('[data-acc=registrar-accion]').click(); await page.fill('#f_evidencia', 'Solicitud de reposición de P003'); await page.click('.modal [data-r=ok]');
  await page.waitForFunction(() => /Atendida por compras/.test(document.querySelector('#al').innerText));
  assert(/Cerrar/.test(await fila().innerText()), 'Debe ofrecer Cerrar');
  await login('almacen'); await ir('alertas'); await page.waitForSelector('#al table');
  assert((await page.locator('#al [data-acc]').count()) === 0, 'Almacén no gestiona alertas');
});
await paso('UI-16', 'Reposiciones: P003 queda EN REVISIÓN y el botón de confirmar permanece deshabilitado', async () => {
  await login('compras'); await ir('reposiciones'); await page.waitForSelector('#cand .test');
  const tarjeta = page.locator('#cand .test', { hasText: 'P003' });
  if (await tarjeta.locator('[data-prep]').count()) {
    await tarjeta.locator('[data-prep]').click();
    await page.click('.modal [data-r=ok]'); await toastVisible(/Solicitud en revisión/);
  } else {
    assert(/En revisión/.test(await tarjeta.innerText()), 'La solicitud existente debería estar en revisión');
  }
  await page.waitForSelector('#sol table');
  const t = await texto('#sol');
  assert(/En revisión/.test(t) && /Cantidad a solicitar/.test(t) && /Precio unitario/.test(t), t);
  assert(await page.locator('[data-conf]').first().isDisabled(), 'El botón de confirmar debería estar deshabilitado');
  await shot('10-reposicion-en-revision');
});
await paso('UI-17', 'Asistente A5: caso ESC-01, motor SUGERIR 10, respaldo con el mismo snapshot y consulta ambigua', async () => {
  await login('compras'); await ir('asistente');
  await page.click('#a4'); await page.click('#calc');
  await page.waitForSelector('#motorCard:not([hidden]) .badge');
  let t = await texto('#motorCard');
  assert(/SUGERIR/.test(t) && /10 tubos/.test(t) && /snap-P003-Central-1797026400/.test(t), t.slice(0, 300));
  await shot('11-asistente-motor');
  await page.click('#falla'); await page.waitForSelector('#modo');
  t = await texto('#asis');
  assert(/LOCAL_FALLBACK/.test(t) && /snap-P003-Central-1797026400/.test(t) && /Cantidad sugerida=10 tubos/.test(t), t.slice(0, 300));
  await shot('11b-asistente-fallback');
  await page.fill('#p_fisico', '17'); await page.click('#calc');
  await page.waitForFunction(() => /SIN_SUGERENCIA/.test(document.querySelector('#motorCard').innerText));
  await page.selectOption('#tipo', 'EXISTENCIA'); await page.selectOption('#sku', 'P003'); await page.fill('#corte', '');
  await page.click('#ia'); await page.waitForFunction(() => /Estado de inventario/.test(document.querySelector('#asis')?.innerText || ''), null, { timeout: 130000 });
  t = await texto('#asis');
  assert(/Fuente/.test(t) && /Corte/.test(t) && /punto de pedido=18/.test(t), t.slice(0, 300));
  await page.selectOption('#sku', ''); await page.click('#ia');
  assert(/Indique el código del producto/.test(await texto('#sku-e')), 'No pidió el código');
  await page.fill('#corte', '11/12/2026'); await page.selectOption('#sku', 'P003'); await page.click('#ia');
  assert(/ISO-8601/.test(await texto('#corte-e')), 'No validó el corte');
});
await paso('UI-18', 'Roles: Ventas no ve módulos restringidos ni botones de escritura', async () => {
  await login('ventas');
  const menu = await texto('.nav');
  assert(!/Proveedores|Reposiciones|Bitácora|Usuarios|Pruebas/.test(menu), 'Menú: ' + menu);
  await ir('productos');
  assert((await page.locator('#nProd').count()) === 0, 'Ve el botón Nuevo producto');
  await page.evaluate(() => { location.hash = '#/usuarios'; }); await page.waitForTimeout(400);
  assert(/Acceso restringido/.test(await texto('#view')), 'No bloqueó la ruta');
});
await paso('UI-19', 'Roles: Almacén no puede autorizar conteos', async () => {
  await login('almacen'); await ir('existencias'); await page.click('[data-tab=co]'); await page.waitForSelector('#cl');
  assert((await page.locator('[data-ap]').count()) === 0, 'Ve botón de aprobar');
});
await paso('UI-23', 'Asistente (Ventas): responde con fuente y corte, pide aclaración y deriva lo que no le corresponde', async () => {
  await login('ventas'); await ir('asistente');
  const preguntar = async q => { const n = await page.locator('#chatLog [data-resultado]').count(); await page.fill('#chatQ', q); await page.click('#chatEnviar');
    await page.waitForFunction(k => document.querySelectorAll('#chatLog [data-resultado]').length > k, n, { timeout: 8000 });
    const el = page.locator('#chatLog [data-resultado]').last(); return [await el.getAttribute('data-resultado'), (await el.innerText()).replace(/\s+/g, ' ')]; };
  let [r, t] = await preguntar('¿Cuál es el saldo y el punto de pedido de P003?');
  assert(r === 'RESPUESTA' && /saldo 13 tubos/.test(t) && /punto de pedido 18/.test(t) && /Fuente: existencias \+ alertas/.test(t) && /Corte:/.test(t), t.slice(0, 300));
  await shot('16-asistente-respuesta');
  [r, t] = await preguntar('¿Cuánto hay?');
  assert(r === 'PEDIR_ACLARACION' && !/saldo \d/.test(t), t.slice(0, 300));
  [r, t] = await preguntar('¿Qué proveedor vende el cemento?');
  assert(r === 'DERIVAR' && /Compras/.test(t) && !/Proveedor Demo/.test(t), t.slice(0, 300));
  await page.click('#chatSug .sug'); await page.waitForTimeout(600);
  await shot('17-asistente-chat');
});
await paso('UI-24', 'RC-03 / A4 §4.4: recepción completa solo con el teclado y foco visible', async () => {
  await login('almacen'); await ir('movimientos'); await page.click('[data-tab=ent]'); await page.waitForSelector('#eo');
  await page.focus('#er'); await page.keyboard.type('REC-TECLADO-01');
  for (let i = 0; i < 3; i++) await page.keyboard.press('Tab');
  assert(await page.evaluate(() => document.activeElement.id) === 'eo', 'El foco no llegó a la orden: ' + await page.evaluate(() => document.activeElement.id));
  assert(await page.evaluate(() => document.activeElement.matches(':focus-visible') && getComputedStyle(document.activeElement).outlineStyle !== 'none'), 'Foco no visible');
  await page.keyboard.press('ArrowDown'); await page.waitForSelector('.qty');
  await page.keyboard.press('Tab');
  assert(await page.evaluate(() => document.activeElement.classList.contains('qty')), 'El foco no pasó a la cantidad');
  await page.keyboard.type('1'); await page.keyboard.press('Enter');
  await page.waitForSelector('#eres .notice.ok');
  assert(/CONFIRMADA/.test(await texto('#eres')), await texto('#eres'));
});
await paso('UI-25', 'RC-03: la consulta de existencias responde en menos de 1 segundo', async () => {
  const ms = await page.evaluate(async () => { const t0 = performance.now(); const r = await fetch('/api/existencias?almacenId=Central', { headers: { Authorization: 'Bearer ' + sessionStorage.getItem('cm_token') } }); await r.json(); return performance.now() - t0; });
  console.log('   Tiempo de respuesta de /api/existencias: ' + ms.toFixed(0) + ' ms');
  assert(ms < 1000, 'Tardó ' + ms + ' ms');
});
await paso('UI-20', 'Cierre de sesión devuelve al login y protege las rutas', async () => {
  await login('soporte'); await page.click('#logoutBtn'); await page.waitForSelector('#loginForm');
  const r = await page.evaluate(async () => (await fetch('/api/productos')).status);
  assert(r === 401, 'API sin token respondió ' + r);
});

// Responsive
const movil = await browser.newContext({ viewport: { width: 390, height: 800 }, locale: 'es', isMobile: true, hasTouch: true });
page = await movil.newPage();
page.setDefaultTimeout(8000);
page.on('pageerror', e => errores.push('pageerror(móvil): ' + e.message));
await paso('UI-21', 'Celular: menú hamburguesa, sin desbordamiento horizontal y tablas en tarjetas', async () => {
  await login('soporte');
  assert(await page.locator('#menuBtn').isVisible(), 'Sin botón de menú');
  const sidebarX = await page.evaluate(() => document.querySelector('#sidebar').getBoundingClientRect().right);
  assert(sidebarX <= 0, 'El menú debería estar oculto (right=' + sidebarX + ')');
  await shot('12-panel-movil');
  await page.click('#menuBtn'); await page.waitForTimeout(300);
  assert(await page.evaluate(() => document.querySelector('#sidebar').getBoundingClientRect().left >= 0), 'El menú no se abrió');
  await shot('13-menu-movil');
  await page.click('.nav a[data-r=productos]'); await page.waitForSelector('#lista table.stack'); await page.waitForTimeout(350);
  assert(await page.evaluate(() => document.querySelector('#sidebar').getBoundingClientRect().right <= 0), 'El menú no se cerró al navegar');
  const hdr = await page.evaluate(() => getComputedStyle(document.querySelector('#lista thead')).display);
  assert(hdr === 'none', 'La tabla no se apila (thead=' + hdr + ')');
  const desborda = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 1);
  assert(!desborda, 'Hay desbordamiento horizontal');
  await shot('14-productos-movil');
});
const tablet = await browser.newContext({ viewport: { width: 820, height: 1100 }, locale: 'es' });
page = await tablet.newPage();
page.setDefaultTimeout(8000);
await paso('UI-22', 'Tablet: el contenido se adapta sin desbordar', async () => {
  await login('soporte'); await ir('existencias'); await page.waitForSelector('#xl table');
  const desborda = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 1);
  assert(!desborda, 'Desbordamiento horizontal en tablet');
  await shot('15-existencias-tablet');
});

await browser.close();
const resumen = { fecha: new Date().toISOString(), total: resultados.length, aprobados: resultados.filter(r => r.ok).length, erroresJs: errores, resultados };
fs.writeFileSync(path.join(OUT, 'resultados.json'), JSON.stringify(resumen, null, 2));
console.log(`\n${resumen.aprobados}/${resumen.total} pruebas de interfaz aprobadas. Errores JS: ${errores.length}`);
process.exit(resumen.aprobados === resumen.total && errores.length === 0 ? 0 : 1);
