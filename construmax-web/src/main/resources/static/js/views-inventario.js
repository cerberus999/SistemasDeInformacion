/* Movimientos, existencias y conteos, alertas. */
'use strict';

const genRef = prefijo => prefijo + '-' + new Date().toISOString().replace(/[-:T]/g, '').slice(0, 14) + '-' + Math.random().toString(36).slice(2, 5).toUpperCase();
const signed = n => (Number(n) > 0 ? '+' : '') + fmt(n);

/* ================= MOVIMIENTOS ================= */
VIEWS.movimientos = {
  async render(el) {
    const puedeRegistrar = session.can('movimientos:registrar');
    const tabs = [['hist', 'Historial'], ...(puedeRegistrar ? [['ent', 'Registrar entrada'], ['sal', 'Registrar salida']] : [])];
    mount(el, html`${pageHead('Movimientos de inventario', 'Entradas (incluye recepciones parciales), salidas e historial completo.')}
      <div class="card"><div class="tabs" role="tablist">${tabs.map(([k, t], i) => html`<button role="tab" data-tab="${k}" class="${i ? '' : 'active'}">${t}</button>`)}</div><div id="tabBody"></div></div>`);
    const [productos, almacenes] = await Promise.all([GET('/productos/resumen'), GET('/almacenes?estado=ACTIVO')]);
    const body = $('#tabBody');
    const show = k => { $$('.tabs button', el).forEach(b => b.classList.toggle('active', b.dataset.tab === k)); ({ hist: tabHistorial, ent: tabEntrada, sal: tabSalida })[k](body, productos, almacenes).catch(fail); };
    $('.tabs', el).onclick = e => { const b = e.target.closest('[data-tab]'); if (b) show(b.dataset.tab); };
    show((location.hash.split('?')[1] || '').includes('tab=ent') && puedeRegistrar ? 'ent' : 'hist');
  },
};

async function tabHistorial(body, productos, almacenes) {
  mount(body, html`<div class="toolbar">
    <div class="field"><label for="hs">Producto</label><select id="hs"><option value="">Todos</option>${productos.map(p => html`<option value="${p.sku}">${p.sku} · ${p.nombre}</option>`)}</select></div>
    <div class="field"><label for="ha">Almacén</label><select id="ha"><option value="">Todos</option>${almacenes.map(a => html`<option>${a.id}</option>`)}</select></div>
    <div class="field"><label for="ht">Tipo</label><select id="ht"><option value="">Todos</option><option>ENTRADA</option><option>SALIDA</option><option>AJUSTE</option><option>APERTURA</option></select></div>
  </div><div id="hl"></div>`);
  const load = async () => {
    const rows = await GET('/movimientos' + qs({ sku: $('#hs').value, almacenId: $('#ha').value, tipo: $('#ht').value, limite: 200 }));
    mount($('#hl'), table([{ h: 'Fecha', cls: 'nowrap', fn: r => fdate(r.fecha) }, { h: 'Producto', fn: r => html`<b class="mono">${r.sku}</b> ${r.producto}` }, { h: 'Almacén', k: 'almacenId' },
      { h: 'Tipo', fn: r => estadoBadge(r.tipo) }, { h: 'Cantidad', cls: 'num', fn: r => r.tipo === 'SALIDA' ? '−' + fmt(r.cantidad) : r.tipo === 'AJUSTE' ? signed(r.cantidad) : fmt(r.cantidad) },
      { h: 'Referencia', fn: r => html`<span class="mono small">${r.referencia}</span>` }, { h: 'Usuario', fn: r => r.usuario || '—' }, { h: 'Observación', fn: r => r.observacion || '' }], rows, { empty: 'No hay movimientos con esos filtros.' }));
  };
  ['hs', 'ha', 'ht'].forEach(i => $('#' + i).onchange = () => load().catch(fail));
  await load();
}

async function tabEntrada(body, productos, almacenes) {
  const ordenes = (await GET('/ordenes?estado=APROBADA')).filter(o => o.lineasPendientes > 0);
  mount(body, html`<form id="fe" novalidate><div class="form-grid">
    <div class="field"><label for="ea">Almacén <span class="req">*</span></label><select id="ea">${almacenes.map(a => html`<option value="${a.id}">${a.id} · ${a.descripcion}</option>`)}</select></div>
    <div class="field"><label for="er">Referencia del remito <span class="req">*</span></label><div style="display:flex;gap:.4rem"><input id="er" maxlength="40" placeholder="Ej.: REC-T01"><button type="button" class="btn ghost sm" id="eg">Generar</button><button type="button" class="btn ghost sm" id="ebuscar">Consultar</button></div>
      <span class="help">Clave anti-duplicados (Idempotency-Key): reenviar la misma referencia no vuelve a procesar el movimiento. «Consultar» verifica si ya se registró.</span><span class="err-msg" id="er-e"></span></div>
    <div class="field full"><label for="eo">Orden de compra</label><select id="eo"><option value="">Entrada directa (sin orden)</option>${ordenes.map(o => html`<option value="${o.id}">${o.id} · ${o.proveedor} · ${o.lineasPendientes} línea(s) pendiente(s)</option>`)}</select></div>
  </div><div id="lineas" style="margin-top:1rem"></div><div id="eres"></div>
  <div style="margin-top:1rem"><button class="btn" id="esend">Confirmar recepción</button></div></form>`);
  let orden = null;
  const pintarLineas = () => {
    if (!orden) {
      mount($('#lineas'), html`<div class="form-grid"><div class="field"><label for="dsku">Producto <span class="req">*</span></label><select id="dsku"><option value="">Seleccione…</option>${productos.map(p => html`<option value="${p.sku}" data-u="${p.unidad || ''}">${p.sku} · ${p.nombre}</option>`)}</select><span class="err-msg" id="dsku-e"></span></div>
        <div class="field"><label for="dqty">Cantidad recibida <span class="req">*</span></label><input id="dqty" inputmode="decimal"><span class="err-msg" id="dqty-e"></span></div></div>`);
    } else {
      mount($('#lineas'), html`<h3>Líneas de la orden ${orden.id} <span class="muted small">(${orden.proveedor})</span></h3>${table([
        { h: 'Línea', k: 'nroLinea' }, { h: 'Producto', fn: l => html`<b class="mono">${l.sku}</b> ${l.producto}` }, { h: 'Pedido', cls: 'num', fn: l => fmt(l.cantidadPedida) },
        { h: 'Recibido', cls: 'num', fn: l => fmt(l.recibidaAcum) }, { h: 'Pendiente', cls: 'num', fn: l => html`<b>${fmt(l.pendiente)}</b>` },
        { h: 'Recibir ahora', cls: 'num', fn: l => Number(l.pendiente) > 0 ? html`<input class="qty" data-l="${l.nroLinea}" inputmode="decimal" style="width:110px" aria-label="Cantidad a recibir línea ${l.nroLinea}"><div class="err-msg small" style="color:var(--err)" id="q${l.nroLinea}-e"></div>` : badge('Completa', 'ok') }], orden.lineas)}
        <p class="muted small">Puede recibir menos que lo pendiente (recepción parcial). El saldo pendiente queda abierto en la orden.</p>`);
    }
  };
  pintarLineas();
  const consultarReferencia = async r => {
    try {
      const d = await GET('/recepciones/' + encodeURIComponent(r));
      mount($('#eres'), html`<div class="notice ok" role="status"><b>${r} ya está registrada</b> (${d.idRecepcion}, ${fdate(d.corte)}). No la reenvíe.</div>`);
    } catch (e) {
      if (e.status === 404) mount($('#eres'), html`<div class="notice" role="status"><b>${r} no está registrada.</b> Puede reenviarla con la misma referencia.</div>`);
      else fail(e);
    }
  };
  $('#ebuscar').onclick = () => { const r = $('#er').value.trim(); const m = V.referencia(r); $('#er-e').textContent = m || ''; if (!m) consultarReferencia(r); };
  $('#eg').onclick = () => { $('#er').value = genRef('REC'); };
  $('#eo').onchange = async e => { orden = e.target.value ? await GET('/ordenes/' + e.target.value) : null; pintarLineas(); };
  $('#fe').onsubmit = async e => {
    e.preventDefault(); mount($('#eres'), '');
    const ref = $('#er').value.trim(); const errs = [];
    const re = V.referencia(ref); $('#er-e').textContent = re || ''; if (re) errs.push(re);
    let lineas = [];
    if (orden) {
      $$('.qty').forEach(i => {
        const l = orden.lineas.find(x => String(x.nroLinea) === i.dataset.l); const err = $('#q' + l.nroLinea + '-e'); err.textContent = '';
        if (V.blank(i.value)) return;
        const m = V.cantidadPositiva(i.value, 'La cantidad');
        // Superar lo pendiente solo se advierte: si es un reenvío del mismo remito el servidor lo
        // identifica como duplicado; si no, lo rechaza con un mensaje claro (409 EXCEDE_PENDIENTE).
        if (!m && V.num(i.value) > Number(l.pendiente)) { err.style.color = 'var(--warn)'; err.textContent = `Supera lo pendiente (${fmt(l.pendiente)}); se rechazará salvo que sea un reenvío ya registrado.`; }
        if (m) { err.style.color = 'var(--err)'; err.textContent = m; errs.push(m); } else lineas.push({ nroLinea: l.nroLinea, sku: l.sku, cantidad: V.num(i.value), unidad: l.unidad });
      });
      if (!lineas.length && !errs.length) errs.push('Indique la cantidad recibida en al menos una línea.');
    } else {
      const sku = $('#dsku').value, q = $('#dqty').value; $('#dsku-e').textContent = sku ? '' : 'Seleccione un producto.'; if (!sku) errs.push('Seleccione un producto.');
      const m = V.cantidadPositiva(q); $('#dqty-e').textContent = m || ''; if (m) errs.push(m);
      if (!errs.length) lineas.push({ sku, cantidad: V.num(q), unidad: $('#dsku').selectedOptions[0].dataset.u });
    }
    if (errs.length) { mount($('#eres'), html`<div class="notice warn" role="alert"><b>Revise los datos:</b><ul>${errs.map(m => html`<li>${m}</li>`)}</ul></div>`); return; }
    $('#esend').disabled = true;
    try {
      // Contrato A4 §4.2: Idempotency-Key + { referencia, orden, lineas: [{ nroLinea, sku, cantidad, unidad }] }
      const { data } = await api('POST', '/recepciones', { referencia: ref, orden: orden ? orden.id : null, almacenId: $('#ea').value, lineas }, { 'Idempotency-Key': ref });
      const detalle = html`<ul class="small" style="margin:.3rem 0 0">${data.lineas.map(l => html`<li>${l.nroLinea ? 'Línea ' + l.nroLinea + ' · ' : ''}${l.sku}: ${fmt(l.cantidad)} recibidas · saldo ${fmt(l.saldo)}${l.pendiente !== null && l.pendiente !== undefined ? ' · pendiente ' + fmt(l.pendiente) : ''}</li>`)}</ul>`;
      if (data.estado === 'DUPLICADA') { warn('Movimiento duplicado', `La referencia ${ref} ya estaba registrada; no se procesó de nuevo.`); mount($('#eres'), html`<div class="notice warn" role="status"><b>DUPLICADO.</b> ${data.mensaje} (${data.idRecepcion}). No se modificaron existencias.${detalle}</div>`); }
      else { ok('Recepción confirmada', `${data.idRecepcion}`); mount($('#eres'), html`<div class="notice ok" role="status"><b>Recepción CONFIRMADA</b> (${data.idRecepcion}) · movimientos ${data.movimientos.join(', ')}.${detalle}</div>`); }
      if (orden) { orden = await GET('/ordenes/' + orden.id); pintarLineas(); const pend = orden.lineas.map(l => `L${l.nroLinea} ${l.sku}: pendiente ${fmt(l.pendiente)}`).join(' · '); $('#eres').insertAdjacentHTML('beforeend', `<div class="notice">${esc('Estado de la orden ' + orden.id + ': ' + pend)}</div>`); }
    } catch (err) {
      // A4 §4.4: si se perdió la respuesta (red o FALLA_TECNICA) no se reintenta a ciegas: primero se consulta la referencia.
      const incierta = err.status === 0 || err.status >= 500;
      mount($('#eres'), html`<div class="notice err" role="alert"><b>${incierta ? 'Resultado incierto.' : 'No se registró.'}</b> ${err.message}
        ${incierta ? html`<div style="margin-top:.4rem"><button type="button" class="btn secondary sm" id="econs">Consultar ${ref} antes de reintentar</button></div>` : ''}</div>`);
      if (incierta) $('#econs').onclick = () => consultarReferencia(ref);
      fail(err);
    }
    finally { $('#esend').disabled = false; }
  };
}

async function tabSalida(body, productos, almacenes) {
  mount(body, html`<form id="fs" novalidate><div class="form-grid">
    <div class="field"><label for="sa">Almacén <span class="req">*</span></label><select id="sa">${almacenes.map(a => html`<option value="${a.id}">${a.id} · ${a.descripcion}</option>`)}</select></div>
    <div class="field"><label for="sp">Producto <span class="req">*</span></label><select id="sp"><option value="">Seleccione…</option>${productos.map(p => html`<option value="${p.sku}">${p.sku} · ${p.nombre}</option>`)}</select><span class="err-msg" id="sp-e"></span></div>
    <div class="field"><label for="sq">Cantidad a retirar <span class="req">*</span></label><input id="sq" inputmode="decimal"><span class="help" id="sdisp">Seleccione un producto para ver el disponible.</span><span class="err-msg" id="sq-e"></span></div>
    <div class="field"><label for="sr">Referencia <span class="req">*</span></label><div style="display:flex;gap:.4rem"><input id="sr" maxlength="40" placeholder="Ej.: VTA-0001"><button type="button" class="btn ghost sm" id="sg">Generar</button></div>
      <span class="help">Clave anti-duplicados del movimiento.</span><span class="err-msg" id="sr-e"></span></div>
    <div class="field full"><label for="so">Observación</label><input id="so" maxlength="300" placeholder="Motivo o destino (opcional)"></div>
  </div><div id="sres"></div><div style="margin-top:1rem"><button class="btn" id="ssend">Registrar salida</button></div></form>`);
  let disp = null;
  const refreshDisp = async () => {
    const sku = $('#sp').value; disp = null; if (!sku) { $('#sdisp').textContent = 'Seleccione un producto para ver el disponible.'; return; }
    try { const e = await GET(`/existencias/${sku}?almacenId=${encodeURIComponent($('#sa').value)}`); disp = Number(e.disponible); $('#sdisp').textContent = `Saldo ${fmt(e.fisico)} · comprometidos ${fmt(e.comprometidos)} · disponible ${fmt(e.disponible)}`; checkQty(); }
    catch (e) { $('#sdisp').textContent = e.message; }
  };
  const checkQty = () => { const q = V.num($('#sq').value); const el2 = $('#sq-e'); el2.style.color = 'var(--warn)'; el2.textContent = disp !== null && q !== null && q > disp ? `Supera el disponible (${fmt(disp)}). El sistema rechazará la salida.` : ''; };
  $('#sp').onchange = refreshDisp; $('#sa').onchange = refreshDisp; $('#sq').oninput = checkQty;
  $('#sg').onclick = () => { $('#sr').value = genRef('SAL'); };
  $('#fs').onsubmit = async e => {
    e.preventDefault(); mount($('#sres'), ''); const errs = [];
    const sku = $('#sp').value; $('#sp-e').textContent = sku ? '' : 'Seleccione un producto.'; if (!sku) errs.push('Seleccione un producto.');
    const mq = V.cantidadPositiva($('#sq').value, 'La cantidad'); if (mq) { $('#sq-e').style.color = 'var(--err)'; $('#sq-e').textContent = mq; errs.push(mq); }
    const mr = V.referencia($('#sr').value); $('#sr-e').textContent = mr || ''; if (mr) errs.push(mr);
    if (errs.length) { mount($('#sres'), html`<div class="notice warn" role="alert"><b>Revise los datos:</b><ul>${errs.map(m => html`<li>${m}</li>`)}</ul></div>`); return; }
    $('#ssend').disabled = true;
    try {
      const { data } = await api('POST', '/movimientos/salidas', { sku, almacenId: $('#sa').value, cantidad: V.num($('#sq').value), referencia: $('#sr').value.trim(), observacion: $('#so').value });
      if (data.resultado === 'DUPLICADA') { warn('Movimiento duplicado', data.mensaje); mount($('#sres'), html`<div class="notice warn"><b>DUPLICADO.</b> ${data.mensaje} Saldo actual: ${fmt(data.saldo)}.</div>`); }
      else { ok('Salida registrada', `Saldo actual: ${fmt(data.saldo)}`); mount($('#sres'), html`<div class="notice ok"><b>Salida registrada.</b> Saldo: ${fmt(data.saldo)} · disponible: ${fmt(data.disponible)}.</div>`); }
      refreshDisp();
    } catch (err) { mount($('#sres'), html`<div class="notice err" role="alert"><b>Salida rechazada.</b> ${err.message}</div>`); fail(err); }
    finally { $('#ssend').disabled = false; }
  };
}

/* ================= EXISTENCIAS Y CONTEOS ================= */
VIEWS.existencias = {
  async render(el) {
    const almacenes = await GET('/almacenes?estado=ACTIVO');
    mount(el, html`${pageHead('Existencias y conteos físicos', 'Saldo del sistema frente al conteo físico. Los ajustes solo se aplican con autorización.')}
      <div class="card"><div class="tabs"><button data-tab="ex" class="active">Existencias</button><button data-tab="co">Conteos físicos</button></div><div id="tabBody"></div></div>`);
    const body = $('#tabBody');
    const show = k => { $$('.tabs button', el).forEach(b => b.classList.toggle('active', b.dataset.tab === k)); (k === 'ex' ? tabExistencias : tabConteos)(body, almacenes, show).catch(fail); };
    $('.tabs', el).onclick = e => { const b = e.target.closest('[data-tab]'); if (b) show(b.dataset.tab); };
    show('ex');
  },
};

async function tabExistencias(body, almacenes, show) {
  const puedeContar = session.can('conteos:registrar');
  mount(body, html`<div class="toolbar">
    <div class="field"><label for="xa">Almacén</label><select id="xa">${almacenes.map(a => html`<option value="${a.id}">${a.id}</option>`)}</select></div>
    <div class="field"><label for="xq">Buscar</label><input id="xq" type="search" placeholder="Código o nombre"></div>
    <div class="field"><label for="xb">Mostrar</label><select id="xb"><option value="">Todos los productos</option><option value="1">Solo bajo stock o agotados</option></select></div>
  </div><div id="xl"></div>`);
  let rows = [];
  const load = async () => {
    rows = await GET('/existencias' + qs({ almacenId: $('#xa').value, q: $('#xq').value, soloBajos: $('#xb').value ? 'true' : '' }));
    mount($('#xl'), table([{ h: 'Código', fn: r => html`<b class="mono">${r.sku}</b>` }, { h: 'Producto', k: 'nombre' }, { h: 'Saldo', cls: 'num', fn: r => html`<b>${fmt(r.saldo)}</b> <span class="muted small">${r.unidad || ''}</span>` },
      { h: 'Comprometidos', cls: 'num', fn: r => fmt(r.comprometidos) }, { h: 'Disponible', cls: 'num', fn: r => fmt(r.disponible) },
      { h: 'Punto de reposición', cls: 'num', fn: r => Number(r.puntoPedido) > 0 ? fmt(r.puntoPedido) : '—' }, { h: 'Estado', fn: r => estadoBadge(r.estadoInventario) },
      { h: 'Último conteo', fn: r => r.ultimoConteo == null ? html`<span class="muted">sin conteo</span>` : html`${fmt(r.ultimoConteo)} ${estadoBadge(r.estadoConteo)}` },
      { h: '', cls: 'actions', fn: r => puedeContar ? html`<button class="btn secondary sm" data-cnt="${r.sku}">Registrar conteo</button>` : '' }], rows));
  };
  ['xa', 'xb'].forEach(i => $('#' + i).onchange = () => load().catch(fail));
  let t; $('#xq').oninput = () => { clearTimeout(t); t = setTimeout(() => load().catch(fail), 250); };
  body.onclick = e => { const b = e.target.closest('[data-cnt]'); if (b) registrarConteo(rows.find(r => r.sku === b.dataset.cnt), () => show('co')); };
  await load();
}

function registrarConteo(r, alTerminar) {
  const m = formModal({
    title: `Registrar conteo físico · ${r.sku}`, submitText: 'Registrar conteo',
    intro: `<b>${esc(r.nombre)}</b> en ${esc(r.almacenId)}. Saldo registrado en el sistema: <b>${fmt(r.saldo)}</b>. Registrar el conteo no modifica el saldo: cualquier diferencia queda pendiente de autorización.`,
    fields: [
      { name: 'contado', label: 'Cantidad contada físicamente', required: true, validate: v => V.cantidadNoNegativa(v, 'La cantidad contada'), full: true },
      { name: 'observacion', label: 'Observaciones sobre la diferencia', type: 'textarea', max: 300, full: true, help: 'Explique la posible causa si hay diferencia.' }],
    onSubmit: async (v, mm) => {
      const c = await POST('/conteos', { sku: r.sku, almacenId: r.almacenId, contado: V.num(v.contado), observacion: v.observacion });
      mm.close();
      if (c.estado === 'SIN_DIFERENCIA') ok('Conteo coincide', `Sin diferencia en ${r.sku}.`);
      else warn('Diferencia detectada', `Sistema ${fmt(c.saldoSistema)} · contado ${fmt(c.contado)} · diferencia ${signed(c.diferencia)}. El saldo no se modificó; falta autorización.`);
      alTerminar();
    },
  });
}

async function tabConteos(body) {
  const autoriza = session.can('conteos:autorizar');
  mount(body, html`<div class="toolbar"><div class="field"><label for="ce">Estado</label><select id="ce"><option value="">Todos</option><option>PENDIENTE</option><option>APROBADO</option><option>RECHAZADO</option><option>SIN_DIFERENCIA</option></select></div></div><div id="cl"></div>`);
  const load = async () => {
    const rows = await GET('/conteos' + qs({ estado: $('#ce').value }));
    mount($('#cl'), table([{ h: '#', k: 'id' }, { h: 'Fecha', cls: 'nowrap', fn: r => fdate(r.fecha) }, { h: 'Producto', fn: r => html`<b class="mono">${r.sku}</b> ${r.producto} <span class="muted small">(${r.almacenId})</span>` },
      { h: 'Saldo sistema', cls: 'num', fn: r => fmt(r.saldoSistema) }, { h: 'Contado', cls: 'num', fn: r => fmt(r.contado) },
      { h: 'Diferencia', cls: 'num', fn: r => html`<b style="color:${Number(r.diferencia) === 0 ? 'inherit' : 'var(--err)'}">${signed(r.diferencia)}</b>` }, { h: 'Estado', fn: r => estadoBadge(r.estado) },
      { h: 'Observación', fn: r => r.observacion || '' }, { h: 'Registró', k: 'usuario' }, { h: 'Resolvió', fn: r => r.resueltoPor ? html`${r.resueltoPor}<div class="muted small">${r.notaResolucion || ''}</div>` : '—' },
      { h: '', cls: 'actions', fn: r => autoriza && r.estado === 'PENDIENTE' ? html`<button class="btn sm" data-ap="${r.id}">Aprobar ajuste</button><button class="btn ghost sm" data-re="${r.id}">Rechazar</button>` : '' }], rows, { empty: 'No hay conteos registrados.' }));
  };
  $('#ce').onchange = () => load().catch(fail);
  body.onclick = e => {
    const ap = e.target.closest('[data-ap]'), re = e.target.closest('[data-re]');
    if (ap) formModal({ title: `Aprobar ajuste del conteo #${ap.dataset.ap}`, submitText: 'Aprobar y ajustar saldo', intro: 'Al aprobar, el saldo del sistema se ajustará al valor contado y quedará un movimiento de AJUSTE auditado.',
      fields: [{ name: 'nota', label: 'Nota de autorización', type: 'textarea', max: 300, full: true }],
      onSubmit: async (v, m) => { const c = await POST(`/conteos/${ap.dataset.ap}/aprobar`, { nota: v.nota }); m.close(); ok('Ajuste aprobado', `Saldo de ${c.sku} actualizado a ${fmt(c.contado)}.`); load(); } });
    if (re) formModal({ title: `Rechazar conteo #${re.dataset.re}`, submitText: 'Rechazar conteo', intro: 'El saldo del sistema permanece sin cambios.',
      fields: [{ name: 'nota', label: 'Motivo del rechazo', type: 'textarea', required: true, max: 300, full: true }],
      onSubmit: async (v, m) => { await POST(`/conteos/${re.dataset.re}/rechazar`, { nota: v.nota }); m.close(); ok('Conteo rechazado'); load(); } });
  };
  await load();
}

/* ================= ALERTAS (A4 Fig. 7) ================= */
const ACCIONES_ALERTA = {
  PENDIENTE: ['asignar', 'Asignar a Compras'], ASIGNADA: ['iniciar-seguimiento', 'Iniciar seguimiento'],
  EN_ATENCION: ['registrar-accion', 'Registrar acción'], ATENDIDA: ['cerrar', 'Cerrar'], REABIERTA: ['reasignar', 'Reasignar'],
};
VIEWS.alertas = {
  async render(el) {
    const gestiona = session.can('alertas:gestionar');
    mount(el, html`${pageHead('Alertas de punto de pedido', 'Se generan cuando el saldo es igual o inferior al punto de pedido. Ciclo: Pendiente → Asignada (Compras) → En atención → Atendida → Cerrada (con saldo sobre el punto); una nueva señal la reabre.',
      gestiona ? html`<button class="btn secondary" id="reev">Reevaluar todo</button>` : '')}
      <div class="card"><div class="toolbar"><div class="field"><label for="ae">Estado</label><select id="ae"><option value="">Todos</option>${['PENDIENTE', 'ASIGNADA', 'EN_ATENCION', 'ATENDIDA', 'CERRADA', 'REABIERTA'].map(e => html`<option value="${e}">${ESTADOS[e][0]}</option>`)}</select></div></div><div id="al"></div></div>`);
    const load = async () => {
      const rows = await GET('/alertas' + qs({ estado: $('#ae').value }));
      mount($('#al'), table([{ h: 'Generada', cls: 'nowrap', fn: r => fdate(r.fecha) }, { h: 'Producto', fn: r => html`<b class="mono">${r.sku}</b> ${r.producto}` }, { h: 'Almacén', k: 'almacenId' },
        { h: 'Saldo', cls: 'num', fn: r => html`<b style="color:${Number(r.saldo) <= Number(r.puntoPedido) ? 'var(--err)' : 'inherit'}">${fmt(r.saldo)}</b>` }, { h: 'Punto de pedido', cls: 'num', fn: r => fmt(r.puntoPedido) },
        { h: 'Destinatario', fn: r => r.destinatario || html`<span class="badge warn">Sin destinatario</span>` }, { h: 'Estado', fn: r => estadoBadge(r.estado) },
        { h: 'Detalle', fn: r => html`<span class="small">${r.motivo}${r.fechaAsignacion ? html`<br><span class="muted">Asignada ${fdate(r.fechaAsignacion)}</span>` : ''}${r.atendidaPor ? html`<br><span class="muted">Atendida por ${r.atendidaPor}: ${r.evidencia || ''}</span>` : ''}${r.fechaCierre ? html`<br><span class="muted">Cerrada ${fdate(r.fechaCierre)}</span>` : ''}${r.fechaReapertura && r.estado === 'REABIERTA' ? html`<br><span class="muted">Reabierta ${fdate(r.fechaReapertura)}</span>` : ''}</span>` },
        { h: '', cls: 'actions', fn: r => gestiona && ACCIONES_ALERTA[r.estado] ? html`<button class="btn sm" data-acc="${ACCIONES_ALERTA[r.estado][0]}" data-id="${r.id}">${ACCIONES_ALERTA[r.estado][1]}</button>` : '' }], rows, { empty: 'No hay alertas.' }));
    };
    $('#ae').onchange = () => load().catch(fail);
    if (gestiona) $('#reev').onclick = async () => { try { const r = await POST('/alertas/evaluar'); ok('Evaluación completada', `${r.alertasAbiertas} alerta(s) activa(s).`); load(); refreshBadge(); } catch (e) { fail(e); } };
    el.onclick = async e => {
      const b = e.target.closest('[data-acc]'); if (!b) return;
      const acc = b.dataset.acc, id = b.dataset.id;
      const hecho = a => { ok('Alerta actualizada', `Estado: ${ESTADOS[a.estado][0]}`); load(); refreshBadge(); };
      try {
        if (acc === 'registrar-accion') formModal({ title: 'Registrar acción sobre la alerta', submitText: 'Marcar atendida',
          fields: [{ name: 'evidencia', label: 'Evidencia de la acción (orden, solicitud o comprobante)', type: 'textarea', required: true, max: 300, full: true }],
          onSubmit: async (v, m) => { const a = await POST(`/alertas/${id}/registrar-accion`, { evidencia: v.evidencia }); m.close(); hecho(a); } });
        else hecho(await POST(`/alertas/${id}/${acc}`));
      } catch (err) { fail(err); }
    };
    await load();
  },
};
