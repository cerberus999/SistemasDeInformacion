/* Reposiciones y asistente. */
'use strict';

/* ================= REPOSICIONES ================= */
VIEWS.reposiciones = {
  perm: 'reposiciones:ver',
  async render(el) {
    const prepara = session.can('reposiciones:preparar'), confirma = session.can('reposiciones:confirmar');
    mount(el, html`${pageHead('Gestión de reposiciones', 'Productos en o bajo su punto de reposición, proveedores y solicitudes. Un pedido solo se confirma con todos los datos críticos.')}
      <div id="cand"></div><div class="card" style="margin-top:1rem"><h2>Solicitudes de reposición</h2><div class="toolbar"><div class="field"><label for="se">Estado</label>
      <select id="se"><option value="">Todas</option><option value="EN_REVISION">En revisión</option><option value="LISTA">Lista</option><option value="CONFIRMADA">Confirmada</option><option value="CANCELADA">Cancelada</option></select></div></div><div id="sol"></div></div>`);
    let candidatos = [];
    const cargar = async () => { await Promise.all([cargarCandidatos(), cargarSolicitudes()]); };
    const cargarCandidatos = async () => {
      candidatos = await GET('/reposiciones/candidatos');
      if (!candidatos.length) { mount($('#cand'), html`<div class="card"><h2>Productos que necesitan reposición</h2><div class="empty">Ningún producto está en o bajo su punto de reposición.</div></div>`); return; }
      mount($('#cand'), html`<div class="card"><h2>Productos que necesitan reposición <span class="badge warn">${candidatos.length}</span></h2>${candidatos.map((c, i) => html`
        <div class="test" style="margin-top:.8rem"><div class="test-head"><h3><span class="mono">${c.sku}</span> · ${c.nombre} <span class="muted small">(${c.almacenId})</span></h3>
          ${c.solicitud ? html`<span>Solicitud #${c.solicitud.id}: ${estadoBadge(c.solicitud.estado)}</span>` : prepara ? html`<button class="btn" data-prep="${i}">Preparar solicitud</button>` : ''}</div>
          <dl class="kv" style="margin:.6rem 0"><dt>Saldo actual</dt><dd><b style="color:var(--err)">${fmt(c.saldo)}</b> ${c.unidad || ''} · comprometidos ${fmt(c.comprometidos)} · disponible ${fmt(c.disponible)}</dd><dt>Punto de reposición</dt><dd>${fmt(c.puntoPedido)}</dd>
          <dt>Motor de reposición</dt><dd><span class="badge ${c.sugerenciaMotor.decision === 'SUGERIR' ? 'warn' : 'gray'}">${c.sugerenciaMotor.decision}</span> <span class="small">${c.sugerenciaMotor.motivo || ''}</span>${c.sugerenciaMotor.entradasElegibles > 0 ? html`<br><span class="small muted">Hay ${fmt(c.sugerenciaMotor.entradasElegibles)} unidades en órdenes aprobadas pendientes de recibir.</span>` : ''}</dd></dl>
          ${c.proveedores.length ? table([{ h: 'Proveedor', fn: p => html`<b>${p.razonSocial}</b>` }, { h: 'Precio unitario', cls: 'num', fn: p => p.precioUnitario == null ? html`<span class="badge warn">falta</span>` : money(p.precioUnitario) },
            { h: 'Plazo', cls: 'num', fn: p => p.plazoDias == null ? html`<span class="badge warn">falta</span>` : p.plazoDias + ' días' }, { h: 'Cond. de pago', fn: p => p.condicionesPago || html`<span class="badge warn">falta</span>` },
            { h: 'Cond. de suministro', fn: p => p.condicionesSuministro || html`<span class="badge warn">falta</span>` }, { h: 'Documento', fn: p => p.documentoFiscal || html`<span class="badge warn">falta</span>` }], c.proveedores)
            : html`<div class="notice warn">Este producto no tiene proveedores relacionados. Relaciónelo desde el módulo Proveedores.</div>`}</div>`)}</div>`);
    };
    const cargarSolicitudes = async () => {
      const rows = await GET('/reposiciones/solicitudes' + qs({ estado: $('#se').value }));
      mount($('#sol'), table([{ h: '#', k: 'id' }, { h: 'Fecha', cls: 'nowrap', fn: r => fdate(r.fecha) }, { h: 'Producto', fn: r => html`<b class="mono">${r.sku}</b> ${r.producto} <span class="muted small">(${r.almacenId})</span>` },
        { h: 'Proveedor', fn: r => r.proveedor ? r.proveedor.razonSocial : html`<span class="muted">sin asignar</span>` }, { h: 'Cantidad', cls: 'num', fn: r => r.cantidad == null ? html`<span class="muted">falta</span>` : fmt(r.cantidad) },
        { h: 'Estado', fn: r => estadoBadge(r.estado) },
        { h: 'Datos que faltan', fn: r => r.faltantes.length ? html`<ul class="small" style="margin:0;padding-left:1rem">${r.faltantes.map(f => html`<li>${f}</li>`)}</ul>` : r.idOrden ? html`Orden generada: <b class="mono">${r.idOrden}</b>` : html`<span class="muted">Completa</span>` },
        { h: '', cls: 'actions', fn: r => ['EN_REVISION', 'LISTA'].includes(r.estado) ? html`${prepara ? html`<button class="btn secondary sm" data-edit="${r.id}">Editar</button><button class="btn ghost sm" data-cancel="${r.id}">Cancelar</button>` : ''}
          ${confirma ? html`<button class="btn sm" data-conf="${r.id}" ${r.puedeConfirmar ? '' : 'disabled title="Faltan datos críticos: la solicitud permanece en revisión"'}>Confirmar pedido</button>` : ''}` : '' }], rows, { empty: 'No hay solicitudes de reposición.' }));
    };
    $('#se').onchange = () => cargarSolicitudes().catch(fail);
    el.onclick = async e => {
      const prep = e.target.closest('[data-prep]'), ed = e.target.closest('[data-edit]'), cn = e.target.closest('[data-cancel]'), cf = e.target.closest('[data-conf]');
      try {
        if (prep) formSolicitud(candidatos[Number(prep.dataset.prep)], null, cargar);
        if (ed) { const s = await GET('/reposiciones/solicitudes/' + ed.dataset.edit); const c = candidatos.find(x => x.sku === s.sku && x.almacenId === s.almacenId); formSolicitud(c || { sku: s.sku, nombre: s.producto, almacenId: s.almacenId, proveedores: s.proveedor ? [s.proveedor] : [], sugerenciaMotor: {} }, s, cargar); }
        if (cn && await confirmDialog('Cancelar solicitud', `¿Cancelar la solicitud #${cn.dataset.cancel}?`, 'Cancelar solicitud', true)) { await POST(`/reposiciones/solicitudes/${cn.dataset.cancel}/cancelar`); ok('Solicitud cancelada'); cargar(); }
        if (cf && await confirmDialog('Confirmar pedido', `Se generará una orden de compra aprobada con los datos de la solicitud #${cf.dataset.conf}.`, 'Confirmar pedido')) { const r = await POST(`/reposiciones/solicitudes/${cf.dataset.conf}/confirmar`); ok('Pedido confirmado', `Orden de compra ${r.idOrden} generada.`); cargar(); }
      } catch (err) { fail(err); cargar().catch(() => {}); }
    };
    await cargar();
  },
};

function formSolicitud(c, s, recargar) {
  const edit = !!s;
  const sug = c.sugerenciaMotor && c.sugerenciaMotor.cantidad != null ? `El motor sugiere ${fmt(c.sugerenciaMotor.cantidad)}.` : 'El motor no sugiere una cantidad: ingrésela solo si la conoce.';
  formModal({
    title: edit ? `Editar solicitud #${s.id}` : `Preparar solicitud · ${c.sku}`, submitText: edit ? 'Guardar' : 'Crear solicitud',
    intro: `${esc(c.nombre)} en ${esc(c.almacenId)}. ${esc(sug)} Lo que deje vacío quedará como dato faltante y la solicitud permanecerá <b>en revisión</b>.`,
    fields: [
      { name: 'idProveedor', label: 'Proveedor', type: 'select', value: s?.idProveedor ?? '', options: [{ v: '', t: c.proveedores.length ? 'Sin asignar (quedará en revisión)' : 'No hay proveedores relacionados' }, ...c.proveedores.map(p => ({ v: p.id, t: p.razonSocial }))] },
      { name: 'cantidad', label: 'Cantidad a solicitar', value: s?.cantidad ?? '', validate: v => V.cantidadPositiva(v, 'La cantidad') },
      { name: 'nota', label: 'Nota', type: 'textarea', max: 300, value: s?.nota ?? '', full: true }],
    onSubmit: async (v, m) => {
      const body = { sku: c.sku, almacenId: c.almacenId, idProveedor: v.idProveedor ? Number(v.idProveedor) : null, cantidad: v.cantidad.trim() ? V.num(v.cantidad) : null, nota: v.nota };
      const r = edit ? await PUT('/reposiciones/solicitudes/' + s.id, body) : await POST('/reposiciones/solicitudes', body);
      m.close();
      if (r.estado === 'EN_REVISION') warn('Solicitud en revisión', `Faltan datos: ${r.faltantes.join('; ')}.`); else ok('Solicitud lista', 'Todos los datos críticos están completos; ya puede confirmarse.');
      recargar();
    },
  });
}

/* ================= ASISTENTE (A5: motor de reposición + asistente IA/local) ================= */
const CASO_A4 = { tipo: 'REPOSICION', sku: 'P003', almacen: 'Central', corte: '2026-12-11T18:00:00-04:00', umbral: '10',
  d: '2', L: '6', SS: '6', R: '3', minimo: '10', multiplo: '5', fisico: '16', comprometidos: '4', entradas: '6' };
const PARAMS = [['d', 'd (demanda/día)', 'dec'], ['L', 'L (plazo días)', 'int'], ['SS', 'SS (stock de seguridad)', 'dec'], ['R', 'R (revisión días)', 'int'],
  ['minimo', 'Mínimo', 'dec'], ['multiplo', 'Múltiplo', 'dec'], ['fisico', 'Físico override', 'dec'], ['comprometidos', 'Comprometidos override', 'dec'], ['entradas', 'Entradas elegibles override', 'dec']];
const MODOS = { IA_REAL: 'ok', LOCAL_FALLBACK: 'warn', LOCAL_ERROR_FUENTE: 'err' };
const DECISIONES = { SUGERIR: 'err', SIN_SUGERENCIA: 'ok', DATOS_INSUFICIENTES: 'warn', DATO_INVALIDO: 'warn' };

VIEWS.asistente = {
  async render(el) {
    const verRepo = session.can('reposiciones:ver');
    const [productos, almacenes] = await Promise.all([GET('/productos/resumen'), GET('/almacenes?estado=ACTIVO')]);
    const campo = (id, label, extra = '') => html`<div class="field"><label for="${id}">${label}</label><input id="${id}" inputmode="decimal" autocomplete="off" ${raw(extra)}><span class="err-msg" id="${id}-e"></span></div>`;
    mount(el, html`${pageHead('Asistente de inventario (A5)', 'Motor de reposición + asistente con IA real y respaldo local. Muestra fuente, corte y snapshot, y conserva la misma instantánea en el respaldo.')}
      <div class="card" id="chatCard"><h2>Consulta del asistente (P7)</h2>
        <p class="muted small" style="margin:0 0 .6rem">Responde saldo, disponible, punto de pedido, alerta y movimientos de un producto, con fuente y corte. Si falta el producto pide aclaración; si la consulta es de otra área la deriva. Nunca inventa un saldo.</p>
        <div id="chatLog" aria-live="polite"></div>
        <div class="toolbar" style="margin-top:.6rem"><input id="chatQ" maxlength="500" placeholder="Ej.: ¿Cuál es el saldo y el punto de pedido de P003? · ¿Cuánto cemento hay?" style="flex:1;min-width:14rem" aria-label="Pregunta">
          <button type="button" class="btn" id="chatEnviar">Preguntar</button></div>
        <div id="chatSug" class="toolbar small" style="margin-top:.4rem"></div></div>
      <form id="caso" novalidate><div class="card"><h2>1. Caso (SKU + almacén)</h2>
        <div class="form-grid">
          <div class="field"><label for="tipo">Tipo de consulta</label><select id="tipo">${verRepo ? html`<option value="REPOSICION">REPOSICION</option>` : ''}<option value="EXISTENCIA">EXISTENCIA</option></select></div>
          <div class="field"><label for="sku">Producto (SKU) <span class="req">*</span></label><select id="sku"><option value="">Seleccione…</option>${productos.map(p => html`<option value="${p.sku}">${p.sku} · ${p.nombre}</option>`)}</select><span class="err-msg" id="sku-e"></span></div>
          <div class="field"><label for="alm">Almacén <span class="req">*</span></label><select id="alm">${almacenes.map(a => html`<option value="${a.id}">${a.id} · ${a.descripcion}</option>`)}</select></div>
          <div class="field"><label for="corte">Corte (ISO-8601)</label><input id="corte" placeholder="Vacío = ahora · ej. 2026-12-11T18:00:00-04:00" autocomplete="off"><span class="err-msg" id="corte-e"></span></div>
          ${verRepo ? campo('umbral', 'Umbral crítico', 'placeholder="Vacío = punto de pedido"') : ''}
        </div>
        ${verRepo ? html`<h3 style="margin:1rem 0 .2rem">Parámetros / cambio controlado</h3><p class="muted small" style="margin:0 0 .6rem">Vacío = usar la base de datos (parametro_reposicion, existencia, órdenes APROBADAS). Solo se usan en consultas de REPOSICION.</p>
          <div class="form-grid">${PARAMS.map(([k, l]) => campo('p_' + k, l))}</div>
          <div class="toolbar" style="margin:1rem 0 0"><button type="button" class="btn" id="calc">Calcular reposición</button>
            <button type="button" class="btn secondary" id="a4">Cargar caso A4 (P003 ESC-01)</button><button type="button" class="btn ghost" id="limpiar">Limpiar parámetros</button></div>` : ''}
        <div id="casoMsg"></div></div></form>
      ${verRepo ? html`<div class="card" id="motorCard" hidden></div>` : ''}
      <div class="card"><h2>2. Asistente (IA real + respaldo local)</h2>
        <p class="muted small" style="margin:0 0 .6rem">Consulta el mismo SKU, almacén y corte. La IA recibe solo los hechos autorizados del snapshot. Si falla o su salida no cumple el contrato, se usa el respaldo local con la misma instantánea.</p>
        <div class="field"><label for="preg">Pregunta</label><input id="preg" maxlength="500" value="¿Debemos reponer este producto? ¿Cuánto y por qué?"><span class="err-msg" id="preg-e"></span></div>
        <div class="toolbar" style="margin-top:.8rem"><button type="button" class="btn" id="ia">Consultar con IA (real si configurada)</button>
          <button type="button" class="btn secondary" id="falla">Simular falla IA / modo local</button><span id="spin"></span></div>
        <div id="asis"></div></div>`);


    const chatLog = [];
    const SUG0 = ['¿Cuál es el saldo y el punto de pedido de P003?', '¿Cuánto cemento hay?', '¿Tiene alerta el tubo PVC?', 'Últimos movimientos de P001', 'ayuda'];
    const TIPO = { RESPUESTA: ['Respuesta', 'ok'], PEDIR_ACLARACION: ['Pide aclaración', 'warn'], DERIVAR: ['Derivada', ''], NEGAR: ['Sin permiso', 'err'] };
    const pintarSug = lista => { mount($('#chatSug'), html`${lista.map(t => html`<button type="button" class="btn ghost sug">${t}</button>`)}`); $$('#chatSug .sug').forEach(b => { b.onclick = () => { $('#chatQ').value = b.textContent; preguntar(); }; }); };
    const pintarChat = () => mount($('#chatLog'), html`${chatLog.map(m => html`<div class="notice" style="margin:.4rem 0"><b>Usted:</b> ${m.q}</div>
      <div class="notice ${(TIPO[m.r.resultado] || ['', ''])[1]}" style="margin:.4rem 0;white-space:pre-wrap" data-intencion="${m.r.intencion}" data-resultado="${m.r.resultado}"><b>Asistente</b> ${badge((TIPO[m.r.resultado] || [m.r.resultado])[0], 'gray')}${m.r.derivarA ? html` ${badge('Área: ' + m.r.derivarA, 'gray')}` : ''}
${m.r.respuesta}</div>`)}`);
    const preguntar = async () => {
      const q = $('#chatQ').value.trim(); if (!q) { $('#chatQ').focus(); return; }
      $('#chatEnviar').disabled = true;
      try { const r = await POST('/asistente/preguntar', { pregunta: q }); chatLog.push({ q, r }); if (chatLog.length > 6) chatLog.shift(); pintarChat(); pintarSug(r.sugerencias?.length ? r.sugerencias : SUG0); $('#chatQ').value = ''; }
      catch (e) { fail(e); } finally { $('#chatEnviar').disabled = false; $('#chatQ').focus(); }
    };
    $('#chatEnviar').onclick = preguntar; $('#chatQ').onkeydown = e => { if (e.key === 'Enter') { e.preventDefault(); preguntar(); } };
    pintarSug(SUG0);
    const val = id => { const e = $('#' + id); return e ? e.value.trim() : ''; };
    const setErr = (id, m) => { const e = $('#' + id + '-e'); if (e) e.textContent = m || ''; const f = $('#' + id)?.closest('.field'); if (f) f.classList.toggle('invalid', !!m); };
    $('#tipo').onchange = () => { const r = val('tipo') === 'REPOSICION'; $$('[id^=p_],#umbral').forEach(i => { i.disabled = !r; }); $('#preg').value = r ? '¿Debemos reponer este producto? ¿Cuánto y por qué?' : '¿Cuál es la existencia actual de este producto?'; };

    /** Valida en el frontend y arma el ReposicionRequestDTO. Devuelve null si hay errores. */
    const leer = (paraReposicion) => {
      let ok = true;
      const sku = val('sku'); setErr('sku', sku ? '' : 'Indique el código del producto (SKU).'); if (!sku) ok = false;
      const corte = val('corte');
      const mc = corte && !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:\d{2})$/.test(corte) ? 'Formato ISO-8601 con zona, ej. 2026-12-11T18:00:00-04:00.' : '';
      setErr('corte', mc); if (mc) ok = false;
      const preg = val('preg'); const mp = V.maxLen(preg, 500, 'La pregunta'); setErr('preg', mp); if (mp) ok = false;
      const num = (id, tipo) => {
        const v = val(id); if (!v) { setErr(id, ''); return null; }
        const s = v.replace(',', '.'); const okFmt = tipo === 'int' ? /^-?\d{1,4}$/.test(s) : /^-?\d{1,9}(\.\d{1,3})?$/.test(s);
        setErr(id, okFmt ? '' : tipo === 'int' ? 'Número entero.' : 'Número (hasta 3 decimales).'); if (!okFmt) { ok = false; return null; }
        return Number(s);
      };
      const r = { sku, almacenId: val('alm'), corte: corte || null };
      if (paraReposicion && verRepo) {
        r.umbralCritico = num('umbral', 'dec');
        r.demandaDiaria = num('p_d', 'dec'); r.leadTimeDias = num('p_L', 'int'); r.stockSeguridad = num('p_SS', 'dec');
        r.revisionDias = num('p_R', 'int'); r.minimo = num('p_minimo', 'dec'); r.multiplo = num('p_multiplo', 'dec');
        r.fisicoOverride = num('p_fisico', 'dec'); r.comprometidosOverride = num('p_comprometidos', 'dec'); r.entradasElegiblesOverride = num('p_entradas', 'dec');
      }
      if (!ok) { mount($('#casoMsg'), html`<div class="notice warn" role="alert">Revise los campos marcados.</div>`); return null; }
      mount($('#casoMsg'), ''); return r;
    };

    const kv = (pares) => html`<dl class="kv">${pares.map(([k, v]) => html`<dt>${k}</dt><dd>${v ?? '—'}</dd>`)}</dl>`;
    const pintarMotor = r => {
      const card = $('#motorCard'); card.hidden = false;
      mount(card, html`<h2>Decisión del motor: <span class="badge ${DECISIONES[r.decision] || 'gray'}" style="font-size:.95rem">${r.decision}</span></h2>
        <div class="notice ${DECISIONES[r.decision] || ''}">${r.motivo}</div>
        ${r.faltantes?.length ? html`<div class="notice warn"><b>Faltan datos críticos (no se inventan):</b> ${r.faltantes.join(', ')}</div>` : ''}
        ${r.invalidos?.length ? html`<div class="notice warn"><b>Datos inválidos:</b> ${r.invalidos.join(', ')}</div>` : ''}
        <div class="grid two">${kv([['SKU', `${r.sku} ${r.nombreProducto || ''}`], ['Almacén', r.almacenId], ['Físico', fmt(r.fisico)], ['Comprometidos', fmt(r.comprometidos)],
          ['Disponible', fmt(r.disponible)], ['Entradas elegibles', fmt(r.entradasElegibles)], ['Punto de pedido / umbral crítico', `${fmt(r.puntoPedido)} / ${fmt(r.umbralCritico)}`]])}
          ${kv([['P (posición proyectada)', fmt(r.posicionProyectadaP)], ['s (punto de reposición)', fmt(r.puntoReposicionS)], ['S (objetivo de cobertura)', fmt(r.objetivoCoberturaSmax)],
          ['Brecha', fmt(r.brecha)], ['Q sugerida', r.cantidadSugeridaQ == null ? 'null' : `${fmt(r.cantidadSugeridaQ)} ${r.unidad}`],
          ['Alerta stock / crítica', html`${r.alertaStock ? badge('SÍ', 'warn') : badge('NO', 'ok')} / ${r.alertaCritica ? badge('SÍ', 'err') : badge('NO', 'ok')}`],
          ['Parámetros d / L / SS / R / mín / múlt', [r.demandaDiaria, r.leadTimeDias, r.stockSeguridad, r.revisionDias, r.minimo, r.multiplo].map(fmt).join(' / ')]])}</div>
        <dl class="kv" style="margin-top:.8rem"><dt>Corte</dt><dd class="mono small">${r.corte}</dd><dt>Snapshot</dt><dd class="mono small">${r.snapshotId}</dd>
          <dt>Fuente</dt><dd class="small">${r.fuenteDatos}</dd><dt>Política</dt><dd class="small mono">${r.politica}</dd></dl>`);
    };

    if (verRepo) {
      $('#a4').onclick = () => {
        const c = CASO_A4; $('#tipo').value = c.tipo; $('#tipo').onchange(); $('#sku').value = c.sku; $('#alm').value = c.almacen; $('#corte').value = c.corte; $('#umbral').value = c.umbral;
        PARAMS.forEach(([k]) => { $('#p_' + k).value = c[k]; }); ok('Caso A4 cargado', 'P003 / Central · corte 2026-12-11T18:00:00-04:00');
      };
      $('#limpiar').onclick = () => { PARAMS.forEach(([k]) => { $('#p_' + k).value = ''; setErr('p_' + k, ''); }); $('#umbral').value = ''; };
      $('#calc').onclick = async () => {
        const r = leer(true); if (!r) return;
        $('#calc').disabled = true;
        try { pintarMotor(await POST('/reposicion/calcular', r)); } catch (e) { mount($('#casoMsg'), html`<div class="notice err" role="alert"><b>${e.codigo || 'Error'}:</b> ${e.message}</div>`); fail(e); }
        finally { $('#calc').disabled = false; }
      };
    }

    const consultar = async simular => {
      const tipo = val('tipo'); const r = leer(tipo === 'REPOSICION'); if (!r) return;
      const body = { tipoConsulta: tipo, sku: r.sku, almacenId: r.almacenId, corte: r.corte, pregunta: val('preg'), simularFalloIa: simular,
        datosReposicion: tipo === 'REPOSICION' ? r : null };
      $('#ia').disabled = $('#falla').disabled = true; mount($('#spin'), html`<span class="spinner"></span> <span class="small muted">Consultando${simular ? '' : ' (la IA local puede tardar)'}…</span>`);
      try {
        const a = await POST('/asistente/consultar', body);
        const hechos = a.hechos ? Object.entries(a.hechos).filter(([k]) => !['politica', 'formula', 'faltantes', 'invalidos'].includes(k)) : [];
        mount($('#asis'), html`<div style="margin-top:1rem"><div class="test-head"><h3>Modo: <span class="badge ${MODOS[a.modo] || 'gray'}" style="font-size:.95rem" id="modo">${a.modo}</span></h3></div>
          <dl class="kv" style="margin-top:.6rem"><dt>Motivo del modo</dt><dd>${a.motivoModo}</dd><dt>Snapshot</dt><dd class="mono small">${a.snapshotId || '—'}</dd>
            <dt>Corte</dt><dd class="mono small">${a.corte || '—'}</dd><dt>Fuente</dt><dd class="small">${a.fuenteDatos || '—'}</dd>
            <dt>Validación IA</dt><dd>${a.validacionIa ? badge('válida', 'ok') : badge('no aplicada / inválida', 'gray')} <span class="small muted">${a.detalleValidacionIa || ''}</span></dd></dl>
          <h3 style="margin:1rem 0 .3rem">Respuesta</h3><div class="notice ${MODOS[a.modo] || ''}" id="respuesta" style="white-space:pre-wrap">${a.respuesta}</div>
          ${hechos.length ? html`<details style="margin-top:.6rem"><summary class="small" style="cursor:pointer">Hechos del snapshot (${hechos.length})</summary>
            <div class="table-wrap"><table><tbody>${hechos.map(([k, v]) => html`<tr><td class="mono small">${k}</td><td class="small">${v === null ? 'null' : typeof v === 'object' ? JSON.stringify(v) : String(v)}</td></tr>`)}</tbody></table></div></details>` : ''}</div>`);
        if (a.modo === 'LOCAL_ERROR_FUENTE') warn('Sin datos comprobables', a.motivoModo);
      } catch (e) { mount($('#asis'), html`<div class="notice err" role="alert">${e.message}</div>`); fail(e); }
      finally { $('#ia').disabled = $('#falla').disabled = false; mount($('#spin'), ''); }
    };
    $('#ia').onclick = () => consultar(false);
    $('#falla').onclick = () => consultar(true);
    $('#tipo').onchange();
  },
};
