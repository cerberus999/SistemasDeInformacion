/* Bitácora, usuarios y pruebas de aceptación. */
'use strict';

/* ================= BITÁCORA ================= */
VIEWS.bitacora = {
  perm: 'bitacora:ver',
  async render(el) {
    mount(el, html`${pageHead('Bitácora de operaciones', 'Registro de las operaciones importantes: quién, cuándo y qué.')}
      <div class="card"><div class="toolbar"><div class="field"><label for="bu">Usuario</label><input id="bu" placeholder="Ej.: almacen"></div><div class="field"><label for="ba">Acción</label><input id="ba" placeholder="Ej.: SALIDA_REGISTRADA"></div>
      <button class="btn secondary" id="bf">Filtrar</button></div><div id="bl"></div></div>`);
    const load = async () => {
      const rows = await GET('/bitacora' + qs({ usuario: $('#bu').value, accion: $('#ba').value, limite: 300 }));
      mount($('#bl'), table([{ h: 'Fecha', cls: 'nowrap', fn: r => fdate(r.fecha) }, { h: 'Usuario', k: 'usuario' }, { h: 'Acción', fn: r => html`<span class="mono small">${r.accion}</span>` },
        { h: 'Entidad', fn: r => r.entidad ? html`${r.entidad} <span class="mono small">${r.entidadId || ''}</span>` : '—' }, { h: 'Detalle', fn: r => r.detalle || '' }], rows, { empty: 'Sin registros.' }));
    };
    $('#bf').onclick = () => load().catch(fail);
    await load();
  },
};

/* ================= USUARIOS ================= */
VIEWS.usuarios = {
  perm: 'usuarios:administrar',
  async render(el) {
    const roles = [['ALMACEN', 'Almacén'], ['COMPRAS', 'Compras'], ['ADMINISTRACION', 'Administración'], ['VENTAS', 'Ventas'], ['SOPORTE', 'Soporte']];
    mount(el, html`${pageHead('Usuarios y roles', 'Los roles son los actores del A2/A4: Almacén, Compras, Administración, Ventas y Soporte. Cada uno tiene permisos fijos.', html`<button class="btn" id="nu">+ Nuevo usuario</button>`)}
      <div class="card"><div id="ul"></div></div>
      <div class="card"><h2>Permisos por rol</h2><div class="table-wrap"><table><thead><tr><th>Operación</th>${roles.map(r => html`<th>${r[1]}</th>`)}</tr></thead><tbody>${[
        ['Consultar productos, existencias, movimientos, alertas y asistente', '1,1,1,1,1'], ['Registrar catálogo: productos, categorías y unidades (P1)', '1,0,0,0,0'],
        ['Recibir mercadería, registrar salidas y conteos (P3, P4)', '1,0,0,0,0'], ['Ver proveedores y condiciones de compra', '0,1,1,0,0'], ['Crear/editar proveedores (P2)', '0,1,0,0,0'],
        ['Gestionar alertas: asignar, atender, cerrar (P5)', '0,1,0,0,0'], ['Ver reposiciones y sugerencias del motor (P6)', '0,1,1,0,0'], ['Preparar y confirmar reposiciones (P6)', '0,1,0,0,0'],
        ['Autorizar o rechazar ajustes por conteo (P4)', '0,0,1,0,0'], ['Revisar bitácora y trazabilidad', '0,0,1,0,1'], ['Administrar usuarios y permisos; pruebas de aceptación', '0,0,0,0,1']]
        .map(([t, m]) => html`<tr><td>${t}</td>${m.split(',').map(x => html`<td style="text-align:center">${x === '1' ? html`<span class="badge ok">Sí</span>` : html`<span class="muted">—</span>`}</td>`)}</tr>`)}</tbody></table></div></div>`);
    const load = async () => {
      const rows = await GET('/usuarios');
      mount($('#ul'), table([{ h: 'Usuario', fn: r => html`<b>${r.username}</b>` }, { h: 'Nombre', k: 'nombre' }, { h: 'Rol', fn: r => badge(r.rol) }, { h: 'Estado', fn: r => r.activo ? badge('Activo', 'ok') : badge('Inactivo', 'gray') },
        { h: '', cls: 'actions', fn: r => html`<button class="btn secondary sm" data-ed="${r.id}">Editar</button>` }], rows));
      $('#ul').onclick = e => { const b = e.target.closest('[data-ed]'); if (!b) return; const u = rows.find(x => String(x.id) === b.dataset.ed);
        formModal({ title: `Editar ${u.username}`, fields: [{ name: 'rol', label: 'Rol', type: 'select', value: u.rol, options: roles.map(r => ({ v: r[0], t: r[1] })) },
          { name: 'activo', label: 'Estado', type: 'select', value: String(u.activo), options: [{ v: 'true', t: 'Activo' }, { v: 'false', t: 'Inactivo' }] },
          { name: 'password', label: 'Nueva contraseña (opcional)', type: 'password', full: true, validate: V.password, help: 'Déjela vacía para no cambiarla.' }],
          onSubmit: async (v, m) => { await PUT('/usuarios/' + u.id, { rol: v.rol, activo: v.activo === 'true', password: v.password }); m.close(); ok('Usuario actualizado'); load(); } }); };
    };
    $('#nu').onclick = () => formModal({ title: 'Nuevo usuario', fields: [
      { name: 'username', label: 'Usuario', required: true, max: 50, validate: v => /^[a-z0-9._-]{3,50}$/.test(v.trim()) ? null : 'Use 3 a 50 caracteres: minúsculas, números, punto o guion.' },
      { name: 'nombre', label: 'Nombre completo', required: true, max: 100 },
      { name: 'rol', label: 'Rol', type: 'select', required: true, value: 'VENTAS', options: roles.map(r => ({ v: r[0], t: r[1] })) },
      { name: 'password', label: 'Contraseña inicial', type: 'password', required: true, validate: V.password, help: 'Mínimo 8 caracteres.' }],
      onSubmit: async (v, m) => { await POST('/usuarios', v); m.close(); ok('Usuario creado', v.username); load(); } });
    await load();
  },
};

/* ================= PRUEBAS DE ACEPTACIÓN (A4 §4.4 CP-01..CP-12, A4 §5.4, A5) ================= */
/* Cada caso se ejecuta con la sesión del rol que corresponde (Almacén, Compras, Ventas...), no con un superusuario. */
const ROL_USUARIO = { ALMACEN: 'almacen', COMPRAS: 'compras', ADMINISTRACION: 'administracion', VENTAS: 'ventas' };
const tokensRol = {};
async function tokenDe(rol) {
  if (tokensRol[rol]) return tokensRol[rol];
  const password = $('#pwdDemo')?.value || '';
  const res = await fetch('/api/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ username: ROL_USUARIO[rol], password }) });
  const d = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(`No se pudo iniciar sesión como ${ROL_USUARIO[rol]} (${rol}): ${d.detail || res.status}. Revise la contraseña de los usuarios de demostración.`);
  tokensRol[rol] = d.token; return d.token;
}
async function call(method, path, body, rol, headers = {}) {
  const t = await tokenDe(rol);
  const res = await fetch('/api' + path, { method, headers: { Accept: 'application/json', Authorization: 'Bearer ' + t, ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}), ...headers },
    body: body === undefined ? undefined : typeof body === 'string' ? body : JSON.stringify(body) });
  const txt = await res.text(); let data = {}; try { data = txt ? JSON.parse(txt) : {}; } catch { data = { detail: txt }; }
  return { status: res.status, data };
}
const N = x => Number(x);
const ESC01 = { sku: 'P003', almacenId: 'Central', corte: '2026-12-11T18:00:00-04:00', fisicoOverride: 16, comprometidosOverride: 4, entradasElegiblesOverride: 6,
  umbralCritico: 10, demandaDiaria: 2, leadTimeDias: 6, stockSeguridad: 6, revisionDias: 3, minimo: 10, multiplo: 5 };
const recA4 = (ref, nroLinea, sku, cantidad, orden = 'OC-E02') => ({ referencia: ref, orden, almacenId: 'Central', lineas: [{ nroLinea, sku, cantidad, unidad: 'bolsas' }] });
const saldoDe = async (sku, rol = 'VENTAS') => N((await call('GET', `/existencias/${sku}?almacenId=Central`, undefined, rol)).data.fisico);
const lineaDe = async (orden, n) => (await call('GET', '/ordenes/' + orden, undefined, 'ALMACEN')).data.lineas?.find(x => x.nroLinea === n);

const CASOS = [
  { id: 'CP-01', rol: 'ALMACEN', req: 'RF-05, RN-02', titulo: 'Recepción parcial base: E03, P001 18 de 30',
    esperado: '201 CONFIRMADA con Idempotency-Key REC-T01: saldo 26 (8 + 18) y pendiente 12. Si REC-T01 ya se registró, 200 DUPLICADA con el resultado previo.',
    async run(log) {
      const l = await lineaDe('OC-E02', 1); if (!l) return ['INCONCLUSA', 'No existe la orden OC-E02 línea 1.'];
      log(`Antes: pedido ${l.cantidadPedida}, recibido ${l.recibidaAcum}, pendiente ${l.pendiente}; saldo P001 ${await saldoDe('P001')}`);
      const r = await call('POST', '/recepciones', recA4('REC-T01', 1, 'P001', 18), 'ALMACEN', { 'Idempotency-Key': 'REC-T01' });
      log(`POST /recepciones (Idempotency-Key REC-T01) → HTTP ${r.status} ${r.data.estado}`);
      if (r.status === 409) return ['INCONCLUSA', `${r.data.estado}: ${r.data.mensaje}`];
      const ln = r.data.lineas?.[0] || {}; log(`Respuesta: idRecepcion ${r.data.idRecepcion}, línea ${ln.nroLinea}: cantidad ${ln.cantidad}, saldo ${ln.saldo}, pendiente ${ln.pendiente}; movimientos ${r.data.movimientos}`);
      if (r.status === 201) return N(ln.saldo) === 26 && N(ln.pendiente) === 12 ? ['PASS', 'Saldo 26 y pendiente 12.'] : ['FAIL', `Saldo ${ln.saldo}, pendiente ${ln.pendiente}.`];
      return r.status === 200 && r.data.estado === 'DUPLICADA' ? ['PASS', 'REC-T01 ya estaba registrada: se devolvió el resultado previo sin sumar de nuevo.'] : ['FAIL', 'Respuesta inesperada.'];
    } },
  { id: 'CP-02', rol: 'ALMACEN', req: 'RF-07, RN-04', titulo: 'Reenvío idéntico de REC-T01',
    esperado: '200 DUPLICADA con el mismo idRecepcion y movimientos; el saldo no cambia.',
    async run(log) {
      const a = await call('POST', '/recepciones', recA4('REC-T01', 1, 'P001', 18), 'ALMACEN', { 'Idempotency-Key': 'REC-T01' });
      if (![200, 201].includes(a.status)) return ['INCONCLUSA', a.data.mensaje || 'No se pudo registrar REC-T01.'];
      const s0 = await saldoDe('P001');
      const b = await call('POST', '/recepciones', recA4('REC-T01', 1, 'P001', 18), 'ALMACEN', { 'Idempotency-Key': 'REC-T01' });
      const s1 = await saldoDe('P001');
      log(`Reenvío → HTTP ${b.status} ${b.data.estado} · id ${b.data.idRecepcion} (original ${a.data.idRecepcion}) · saldo ${s0} → ${s1}`);
      return b.status === 200 && b.data.estado === 'DUPLICADA' && b.data.idRecepcion === a.data.idRecepcion && s0 === s1 ? ['PASS', 'Duplicado idempotente; saldo intacto.'] : ['FAIL', 'El reenvío no fue idempotente.'];
    } },
  { id: 'CP-03', rol: 'ALMACEN', req: 'RF-07, RN-04', titulo: 'Referencia reutilizada: REC-T01 con cantidad 10',
    esperado: '409 CLAVE_REUTILIZADA; no escribe.',
    async run(log) {
      await call('POST', '/recepciones', recA4('REC-T01', 1, 'P001', 18), 'ALMACEN');
      const s0 = await saldoDe('P001');
      const r = await call('POST', '/recepciones', recA4('REC-T01', 1, 'P001', 10), 'ALMACEN', { 'Idempotency-Key': 'REC-T01' });
      const s1 = await saldoDe('P001'); log(`HTTP ${r.status} ${r.data.estado}: ${r.data.mensaje} · saldo ${s0} → ${s1}`);
      return r.status === 409 && r.data.estado === 'CLAVE_REUTILIZADA' && s0 === s1 ? ['PASS', 'Clave reutilizada rechazada sin escribir.'] : ['FAIL', 'Resultado distinto del esperado.'];
    } },
  { id: 'CP-04', rol: 'ALMACEN', req: 'RF-05, RN-02', titulo: 'Cantidad sobre el pendiente (exceso)',
    esperado: '409 EXCEDE_PENDIENTE con línea, solicitado y pendiente real; rollback completo. El límite exacto (30 confirma) se verifica en la prueba automática A4_CP04.',
    async run(log) {
      const l = await lineaDe('OC-E02', 1); const p = N(l.pendiente); const s0 = await saldoDe('P001');
      const r = await call('POST', '/recepciones', recA4(genRef('REC-EXC'), 1, 'P001', p + 1), 'ALMACEN');
      const s1 = await saldoDe('P001');
      log(`Pendiente ${p}; se envía ${p + 1} → HTTP ${r.status} ${r.data.estado} (linea ${r.data.linea}, solicitado ${r.data.solicitado}, pendiente ${r.data.pendiente}) · saldo ${s0} → ${s1}`);
      return r.status === 409 && r.data.estado === 'EXCEDE_PENDIENTE' && N(r.data.pendiente) === p && s0 === s1 ? ['PASS', 'Exceso rechazado; no se registró nada.'] : ['FAIL', 'Resultado distinto del esperado.'];
    } },
  { id: 'CP-05', rol: 'ALMACEN', req: 'Validación', titulo: 'Cantidad inválida: 0, −1 o texto',
    esperado: '400 VALIDACION en los tres casos; no escribe.',
    async run(log) {
      const s0 = await saldoDe('P001'); const st = [];
      for (const q of [0, -1]) { const r = await call('POST', '/recepciones', recA4(genRef('REC-INV'), 1, 'P001', q), 'ALMACEN'); st.push(r); log(`cantidad ${q} → HTTP ${r.status} ${r.data.estado}`); }
      const t = await call('POST', '/recepciones', '{"referencia":"REC-TXT","orden":"OC-E02","lineas":[{"nroLinea":1,"sku":"P001","cantidad":"diez"}]}', 'ALMACEN'); st.push(t); log(`cantidad "diez" → HTTP ${t.status} ${t.data.estado}`);
      return st.every(r => r.status === 400 && r.data.estado === 'VALIDACION') && s0 === await saldoDe('P001') ? ['PASS', 'Las tres entradas inválidas se rechazan con 400 VALIDACION.'] : ['FAIL', 'Alguna cantidad inválida no se rechazó.'];
    } },
  { id: 'CP-06', rol: 'ALMACEN', req: 'RF-06, RN-03', titulo: 'E04: salida de 15 de P002 con saldo 12',
    esperado: 'Rechazo STOCK_INSUFICIENTE; el saldo permanece en 12 y no se crea movimiento.',
    async run(log) {
      const e0 = (await call('GET', '/existencias/P002?almacenId=Central', undefined, 'ALMACEN')).data;
      log(`P002 antes: saldo ${e0.fisico}, disponible ${e0.disponible}`);
      if (N(e0.disponible) >= 15) return ['INCONCLUSA', `El disponible (${e0.disponible}) permite la salida.`];
      const r = await call('POST', '/movimientos/salidas', { sku: 'P002', almacenId: 'Central', cantidad: 15, referencia: genRef('E04') }, 'ALMACEN');
      const s1 = await saldoDe('P002'); log(`HTTP ${r.status} ${r.data.estado}: ${r.data.mensaje} · saldo después ${s1}`);
      return r.status === 422 && r.data.estado === 'STOCK_INSUFICIENTE' && s1 === N(e0.fisico) ? ['PASS', 'Salida rechazada; saldo sin cambio.'] : ['FAIL', 'La salida no se rechazó correctamente.'];
    } },
  { id: 'CP-07', rol: 'ALMACEN', req: 'RF-10, RF-11, RN-05', titulo: 'E06: conteo 13 contra saldo 16 de P003',
    esperado: 'Diferencia −3 en revisión (PENDIENTE); no ajusta solo y Almacén no puede autorizarlo.',
    async run(log) {
      const s0 = await saldoDe('P003'); if (s0 !== 16) return ['INCONCLUSA', `El saldo de P003 es ${s0}, no 16.`];
      const r = await call('POST', '/conteos', { sku: 'P003', almacenId: 'Central', contado: 13, observacion: 'Prueba CP-07 (E06)' }, 'ALMACEN');
      if (r.status === 409) return ['INCONCLUSA', 'Ya hay un conteo pendiente de P003: resuélvalo con el rol Administración.'];
      log(`POST /conteos → registrado ${r.data.saldoRegistrado}, contado ${r.data.contado}, diferencia ${r.data.diferencia}, estado ${r.data.estado}`);
      const ap = await call('POST', `/conteos/${r.data.id}/aprobar`, {}, 'ALMACEN'); log(`Almacén intenta aprobar → HTTP ${ap.status} ${ap.data.estado}`);
      const s1 = await saldoDe('P003');
      return N(r.data.diferencia) === -3 && r.data.estado === 'PENDIENTE' && ap.status === 403 && s1 === 16 ? ['PASS', 'Diferencia −3 en revisión; saldo 16 hasta que Administración autorice.'] : ['FAIL', 'Resultado distinto del esperado.'];
    } },
  { id: 'CP-08', rol: 'COMPRAS', req: 'RF-12, RF-13, RN-06', titulo: 'Umbral de alerta: P003 (16 ≤ 18) sí, P002 (12 > 8) no',
    esperado: 'P003 tiene alerta activa con saldo, punto 18, destinatario de Compras y estado; P002 no tiene alerta.',
    async run(log) {
      const al = (await call('GET', '/alertas', undefined, 'COMPRAS')).data.filter(a => a.almacenId === 'Central' && a.estado !== 'CERRADA');
      const p3 = al.find(a => a.sku === 'P003'), p2 = al.find(a => a.sku === 'P002');
      if (p3) log(`P003: alerta #${p3.id} ${p3.estado} · saldo ${p3.saldo}, punto ${p3.puntoPedido}, destinatario ${p3.destinatario} · ${p3.motivo}`);
      log(`P002: ${p2 ? 'alerta ' + p2.estado + ' (saldo ' + p2.saldo + ')' : 'sin alerta'}`);
      const s2 = await saldoDe('P002');
      return p3 && N(p3.puntoPedido) === 18 && p3.destinatario && (s2 > 8 ? !p2 : true) ? ['PASS', 'La alerta coincide con el saldo frente al punto de pedido.'] : ['FAIL', 'La alerta no coincide con el dato de inventario.'];
    } },
  { id: 'CP-09', rol: 'VENTAS', req: 'RF-16, RN-07', titulo: 'Asistente: saldo y punto de pedido de P003',
    esperado: 'RESPUESTA con saldo, disponible, punto de pedido, alerta, fuente «existencias + alertas» y corte; cifras iguales a Existencias.',
    async run(log) {
      const e = (await call('GET', '/existencias/P003?almacenId=Central', undefined, 'VENTAS')).data;
      const a = (await call('POST', '/asistente/preguntar', { pregunta: '¿Cuál es el saldo y el punto de pedido de P003?' }, 'VENTAS')).data;
      log(`${a.resultado}: ${a.respuesta}`);
      const d = a.datos || {};
      return a.resultado === 'RESPUESTA' && N(d.saldo) === N(e.fisico) && N(d.disponible) === N(e.disponible) && N(d.puntoPedido) === N(e.puntoPedido) && a.fuente === 'existencias + alertas' && a.corte
        ? ['PASS', 'Respuesta sustentada con fuente y corte.'] : ['FAIL', 'La respuesta no coincide con la base.'];
    } },
  { id: 'CP-10', rol: 'VENTAS', req: 'RF-17, RN-07', titulo: 'Asistente: «¿Cuánto hay?» sin código',
    esperado: 'PEDIR_ACLARACION: pide el código o nombre del producto y no informa ningún saldo.',
    async run(log) {
      const a = (await call('POST', '/asistente/preguntar', { pregunta: '¿Cuánto hay?' }, 'VENTAS')).data; log(`${a.resultado}: ${a.respuesta}`);
      return a.resultado === 'PEDIR_ACLARACION' && !/saldo \d/.test(a.respuesta) && !a.datos ? ['PASS', 'Pide aclaración sin inventar un saldo.'] : ['FAIL', 'Respondió sin identificar el producto.'];
    } },
  { id: 'CP-11', rol: 'VENTAS', req: 'RF-17, RN-07', titulo: 'Asistente: consulta sin fuente vigente',
    esperado: 'P003 no tiene saldo en Norte: DERIVAR al área dueña (Almacén), sin cifras.',
    async run(log) {
      const a = (await call('POST', '/asistente/preguntar', { pregunta: 'saldo de P003 en Norte' }, 'VENTAS')).data; log(`${a.resultado} → ${a.derivarA}: ${a.respuesta}`);
      return a.resultado === 'DERIVAR' && a.derivarA === 'Almacén' && !a.datos ? ['PASS', 'Deriva al área dueña del dato sin inventar valores.'] : ['FAIL', 'No derivó la consulta.'];
    } },
  { id: 'CP-12', rol: 'ALMACEN', req: 'RN-02, RC-02', titulo: 'Concurrencia: dos recepciones simultáneas que juntas superan el pendiente',
    esperado: 'Sobre OC-E03 línea 1 se envían a la vez dos recepciones de 60 % del pendiente: una confirma y la otra recibe 409; nunca se supera lo pedido.',
    async run(log) {
      const l = await lineaDe('OC-E03', 1); if (!l || N(l.pendiente) < 2) return ['INCONCLUSA', 'OC-E03 línea 1 no tiene pendiente suficiente.'];
      const q = Math.ceil(N(l.pendiente) * 0.6);
      const [a, b] = await Promise.all([call('POST', '/recepciones', recA4(genRef('CP12-A'), 1, 'P002', q, 'OC-E03'), 'ALMACEN'), call('POST', '/recepciones', recA4(genRef('CP12-B'), 1, 'P002', q, 'OC-E03'), 'ALMACEN')]);
      const l2 = await lineaDe('OC-E03', 1);
      log(`Pendiente ${l.pendiente}; dos envíos de ${q} → HTTP ${a.status} y ${b.status}. Recibido ${l.recibidaAcum} → ${l2.recibidaAcum} de ${l2.cantidadPedida}`);
      const st = [a.status, b.status].sort();
      return st[0] === 201 && st[1] === 409 && N(l2.recibidaAcum) <= N(l2.cantidadPedida) ? ['PASS', 'Una confirma y la otra se rechaza; el pendiente nunca es negativo.'] : ['FAIL', 'La concurrencia no se controló.'];
    } },
  { id: 'RF-15', rol: 'COMPRAS', req: 'RF-14, RF-15', titulo: 'Reposición de P003 con datos de proveedor incompletos',
    esperado: 'P003 figura a reponer; la solicitud queda EN_REVISION con los faltantes y la confirmación se rechaza.',
    async run(log) {
      const c = (await call('GET', '/reposiciones/candidatos', undefined, 'COMPRAS')).data.find(x => x.sku === 'P003' && x.almacenId === 'Central');
      if (!c) return ['FAIL', 'P003 no figura como producto a reponer.'];
      log(`P003: saldo ${c.saldo}, punto ${c.puntoPedido}; motor: ${c.sugerenciaMotor?.decision}`);
      let s = c.solicitud;
      if (!s) { const r = await call('POST', '/reposiciones/solicitudes', { sku: 'P003', almacenId: 'Central' }, 'COMPRAS'); if (r.status >= 400) return ['FAIL', r.data.mensaje]; s = r.data; }
      s = (await call('GET', '/reposiciones/solicitudes/' + s.id, undefined, 'COMPRAS')).data; log(`Solicitud #${s.id} ${s.estado}. Faltan: ${s.faltantes.join('; ') || 'nada'}`);
      if (!s.faltantes.length) return ['INCONCLUSA', 'La solicitud ya tiene todos los datos (se cargaron precio, plazo y condiciones).'];
      const cf = await call('POST', `/reposiciones/solicitudes/${s.id}/confirmar`, {}, 'COMPRAS'); log(`Confirmar → HTTP ${cf.status} ${cf.data.estado}`);
      return cf.status === 422 ? ['PASS', 'Sigue EN_REVISION sin orden de compra.'] : ['FAIL', 'El pedido no debió confirmarse.'];
    } },
  { id: 'ESC-01', rol: 'COMPRAS', req: 'RF-14 (A4 §5.2)', titulo: 'Motor: caso base P003/Central',
    esperado: 'P=18, s=18, S=24, brecha 6 → SUGERIR 10 tubos; alerta RN-06 sí, crítica no; corte, fuente y fotografía en sugerencia_reposicion.',
    async run(log) {
      const r = (await call('POST', '/reposicion/calcular', ESC01, 'COMPRAS')).data;
      log(`${r.decision} Q=${r.cantidadSugeridaQ} ${r.unidad} · P=${r.posicionProyectadaP} s=${r.puntoReposicionS} S=${r.objetivoCoberturaSmax} brecha=${r.brecha} · sugerencia #${r.idSugerencia} · ${r.snapshotId}`);
      return r.decision === 'SUGERIR' && N(r.cantidadSugeridaQ) === 10 && N(r.posicionProyectadaP) === 18 && N(r.puntoReposicionS) === 18 && N(r.objetivoCoberturaSmax) === 24 && r.alertaStock && !r.alertaCritica && r.idSugerencia
        ? ['PASS', 'Coincide con el cálculo manual del A4.'] : ['FAIL', 'Alguna cifra no coincide.'];
    } },
  { id: 'ESC-04', rol: 'COMPRAS', req: 'RF-14 (A4 §5.4)', titulo: 'Motor: físico 17 (límite por encima)',
    esperado: 'P=19 > s=18 → SIN_SUGERENCIA y la alerta RN-06 se mantiene (17 ≤ 18).',
    async run(log) {
      const r = (await call('POST', '/reposicion/calcular', { ...ESC01, fisicoOverride: 17 }, 'COMPRAS')).data;
      log(`${r.decision} Q=${r.cantidadSugeridaQ} P=${r.posicionProyectadaP} alertaStock=${r.alertaStock}`);
      return r.decision === 'SIN_SUGERENCIA' && r.cantidadSugeridaQ === null && N(r.posicionProyectadaP) === 19 && r.alertaStock ? ['PASS', 'Señales separadas: no se sugiere, la alerta sigue.'] : ['FAIL', 'Resultado distinto del esperado.'];
    } },
  { id: 'ESC-08', rol: 'COMPRAS', req: 'RF-15 (A4 §5.4)', titulo: 'Motor: dato crítico inválido o ausente',
    esperado: 'Con L = 0 el motor devuelve DATO_INVALIDO; sin parámetros, DATOS_INSUFICIENTES. Nunca calcula Q.',
    async run(log) {
      const r = (await call('POST', '/reposicion/calcular', { ...ESC01, leadTimeDias: 0 }, 'COMPRAS')).data; log(`L=0 → ${r.decision} (${(r.invalidos || []).join(', ')}) Q=${r.cantidadSugeridaQ}`);
      const n = (await call('POST', '/reposicion/calcular', { sku: 'P003', almacenId: 'Norte', corte: ESC01.corte }, 'COMPRAS')).data; log(`P003/Norte sin parámetros → ${n.decision} (${(n.faltantes || []).join(', ')})`);
      return r.decision === 'DATO_INVALIDO' && r.cantidadSugeridaQ == null && n.decision === 'DATOS_INSUFICIENTES' && n.cantidadSugeridaQ == null ? ['PASS', 'No inventa datos ni calcula Q.'] : ['FAIL', 'Resultado distinto del esperado.'];
    } },
  { id: 'A5-I03', rol: 'COMPRAS', req: 'A5 §3.3', titulo: 'Asistente IA: respaldo local con la misma instantánea',
    esperado: 'Con simularFalloIa el modo es LOCAL_FALLBACK con el mismo snapshot, decisión y cantidad del motor; la dependencia simulada es el proveedor IA.',
    async run(log) {
      const m = (await call('POST', '/reposicion/calcular', ESC01, 'COMPRAS')).data;
      const a = (await call('POST', '/asistente/consultar', { tipoConsulta: 'REPOSICION', sku: 'P003', almacenId: 'Central', corte: ESC01.corte, simularFalloIa: true, datosReposicion: ESC01 }, 'COMPRAS')).data;
      log(`${a.modo} · ${a.motivoModo}`); log(`snapshot ${a.snapshotId} (motor ${m.snapshotId}) · decisión ${a.hechos?.decision} · Q ${a.hechos?.cantidadSugeridaQ}`);
      return a.modo === 'LOCAL_FALLBACK' && a.snapshotId === m.snapshotId && a.hechos.decision === 'SUGERIR' && N(a.hechos.cantidadSugeridaQ) === 10 ? ['PASS', 'El respaldo conserva los hechos del motor.'] : ['FAIL', 'El respaldo no conserva la instantánea.'];
    } },
];

VIEWS.pruebas = {
  perm: 'pruebas:ejecutar',
  async render(el) {
    Object.keys(tokensRol).forEach(k => delete tokensRol[k]);
    mount(el, html`${pageHead('Pruebas de aceptación', 'Casos CP-01 a CP-12 del A4 §4.4, reposición (RF-15), escenarios del motor (A4 §5.4) y respaldo del asistente (A5). Cada caso se ejecuta con la sesión del rol responsable.',
      html`<button class="btn" id="all">Ejecutar todas</button>`)}
      <div class="card"><div class="form-grid"><div class="field"><label for="pwdDemo">Contraseña de los usuarios de demostración <span class="req">*</span></label><input id="pwdDemo" type="password" autocomplete="off">
        <span class="help">Se usa para iniciar sesión como almacen, compras y ventas. No se guarda.</span></div></div></div>
      <div class="notice warn"><b>Estas pruebas operan sobre datos reales:</b> CP-01 registra REC-T01 (repetirla es idempotente), CP-07 deja un conteo pendiente y CP-12 recibe parte de OC-E03. Ejecútelas sobre la base de demostración.</div>
      ${CASOS.map(c => html`<div class="test" id="t-${c.id}"><div class="test-head"><span class="badge">${c.id}</span><h3>${c.titulo}</h3><span class="badge gray">${ROLES[c.rol]}</span><span class="badge gray">${c.req}</span><span data-res></span><button class="btn secondary sm" data-run="${c.id}">Ejecutar</button></div>
        <p class="muted small" style="margin:.4rem 0 0"><b>Resultado esperado:</b> ${c.esperado}</p><div data-out></div></div>`)}`);
    const run = async id => {
      const c = CASOS.find(x => x.id === id), box = $('#t-' + id), res = $('[data-res]', box), out = $('[data-out]', box);
      const lines = []; const log = l => lines.push(l);
      mount(res, html`<span class="spinner"></span>`); mount(out, '');
      let r;
      try { r = await c.run(log); } catch (e) { r = ['FAIL', e.message]; }
      const [estado, resumen] = r; const kind = { PASS: 'ok', FAIL: 'err', INCONCLUSA: 'warn' }[estado];
      mount(res, html`<span class="badge ${kind}">${estado === 'PASS' ? 'APROBADA' : estado === 'FAIL' ? 'FALLÓ' : 'INCONCLUSA'}</span>`);
      mount(out, html`<div class="notice ${kind}" style="margin-bottom:0">${resumen}</div><pre class="evidence">${lines.join('\n')}</pre>`);
      return estado;
    };
    el.onclick = e => { const b = e.target.closest('[data-run]'); if (b) run(b.dataset.run); };
    $('#all').onclick = async () => { $('#all').disabled = true; const r = []; for (const c of CASOS) r.push(await run(c.id)); $('#all').disabled = false;
      const p = r.filter(x => x === 'PASS').length; (p === r.length ? ok : warn)('Pruebas finalizadas', `${p} de ${r.length} aprobadas.`); };
  },
};
