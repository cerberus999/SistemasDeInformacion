/* Panel principal, productos y proveedores. */
'use strict';

/* ================= PANEL ================= */
VIEWS.panel = {
  async render(el) {
    const d = await GET('/dashboard');
    const kpi = (label, value, sub, href, alert) => html`<div class="card kpi ${alert ? 'alert' : ''}"><a href="${href}"><div class="label">${label}</div><div class="value">${value}</div><div class="sub">${sub}</div></a></div>`;
    const abiertas = d.alertas.activas;
    mount(el, html`${pageHead('Panel principal', 'Resumen en vivo al ' + fdate(d.corte))}
      <div class="grid kpis">
        ${kpi('Productos activos', fmt(d.productos.activos), `${fmt(d.productos.total)} en catálogo · ${fmt(d.productos.sinPuntoConfigurado)} sin punto de reposición`, '#/productos')}
        ${kpi('Proveedores', fmt(d.proveedores.total), `${fmt(d.proveedores.activos)} activos · ${fmt(d.proveedores.incompletos)} con datos incompletos`, '#/proveedores', d.proveedores.incompletos > 0 && false)}
        ${kpi('Movimientos', fmt(d.movimientos.total), `${fmt(d.movimientos.hoy)} hoy · ${fmt(d.movimientos.entradas)} entradas · ${fmt(d.movimientos.salidas)} salidas`, '#/movimientos')}
        ${kpi('Existencias (unidades)', fmt(d.existencias.unidadesTotales), `${fmt(d.existencias.bajoStock)} registros bajo el punto · ${fmt(d.existencias.agotados)} agotados`, '#/existencias', d.existencias.bajoStock > 0)}
        ${kpi('Alertas abiertas', fmt(abiertas), `${fmt(d.alertas.pendientes)} pendientes · ${fmt(d.alertas.enSeguimiento)} en seguimiento · ${fmt(d.alertas.atendidas)} atendidas`, '#/alertas', abiertas > 0)}
        ${kpi('Pendientes de gestión', fmt(d.conteosPendientes + d.reposiciones.enRevision), `${fmt(d.conteosPendientes)} conteos por autorizar · ${fmt(d.reposiciones.enRevision)} reposiciones en revisión`, '#/existencias')}
      </div>
      <div class="grid two" style="margin-top:1rem">
        <div class="card"><h2>Productos en o bajo su punto de reposición</h2>
          ${d.productosBajos.length ? html`${d.productosBajos.map(p => { const pct = Math.min(100, Math.round(Number(p.saldo) / Number(p.puntoPedido) * 100)); return html`
            <div style="margin-bottom:.8rem"><div style="display:flex;justify-content:space-between;gap:.5rem"><span><b>${p.sku}</b> ${p.nombre} <span class="muted small">(${p.almacenId})</span></span><span class="small">${fmt(p.saldo)} / ${fmt(p.puntoPedido)}</span></div>
            <div class="bar low" role="img" aria-label="${pct}% del punto de reposición"><span style="width:${pct}%"></span></div></div>`; })}`
            : html`<div class="empty">Ningún producto está bajo su punto de reposición.</div>`}</div>
        <div class="card"><h2>Últimos movimientos</h2>${table([
          { h: 'Fecha', fn: r => fdate(r.fecha) }, { h: 'Producto', fn: r => html`<b>${r.sku}</b> ${r.producto}` },
          { h: 'Tipo', fn: r => estadoBadge(r.tipo) }, { h: 'Cantidad', cls: 'num', fn: r => fmt(r.cantidad) }], d.ultimosMovimientos, { empty: 'Aún no hay movimientos.' })}</div>
      </div>`);
  },
};

/* ================= PRODUCTOS ================= */
async function catalogosAuxiliares() { const [categorias, unidades] = await Promise.all([GET('/categorias'), GET('/unidades')]); return { categorias, unidades }; }

VIEWS.productos = {
  async render(el) {
    const { categorias, unidades } = await catalogosAuxiliares();
    const puedeEscribir = session.can('productos:escribir');
    const state = { q: '', estado: '', cat: '' };
    mount(el, html`${pageHead('Productos', 'Catálogo de productos con código único, categoría y unidad de medida.',
      puedeEscribir ? html`<button class="btn secondary" id="nCat">+ Categoría</button> <button class="btn secondary" id="nUni">+ Unidad</button> <button class="btn" id="nProd">+ Nuevo producto</button>` : '')}
      <div class="card"><div class="toolbar">
        <div class="field"><label for="q">Buscar</label><input id="q" type="search" placeholder="Código o nombre"></div>
        <div class="field"><label for="fe">Estado</label><select id="fe"><option value="">Todos</option><option>ACTIVO</option><option>INACTIVO</option></select></div>
        <div class="field"><label for="fc">Categoría</label><select id="fc"><option value="">Todas</option>${categorias.map(c => html`<option value="${c.id}">${c.nombre}</option>`)}</select></div>
      </div><div id="lista"></div></div>`);
    const load = async () => {
      const rows = await GET('/productos' + qs({ q: state.q, estado: state.estado, idCategoria: state.cat }));
      mount($('#lista'), table([
        { h: 'Código', fn: r => html`<b class="mono">${r.sku}</b>` }, { h: 'Nombre', k: 'nombre' }, { h: 'Categoría', fn: r => r.categoria || '—' }, { h: 'Unidad', fn: r => r.unidad || '—' },
        { h: 'Saldo total', cls: 'num', fn: r => fmt(r.saldoTotal) },
        { h: 'Punto de reposición', cls: 'num', fn: r => Number(r.puntoPedido) > 0 ? fmt(r.puntoPedido) : html`<span class="muted">sin configurar</span>` },
        { h: 'Estado', fn: r => estadoBadge(r.estado) },
        { h: '', cls: 'actions', fn: r => html`<button class="btn ghost sm" data-ver="${r.sku}">Ver</button>${puedeEscribir ? html`<button class="btn secondary sm" data-edit="${r.sku}">Editar</button>` : ''}` },
      ], rows, { empty: 'No hay productos que coincidan con el filtro.' }));
    };
    let t; $('#q').oninput = e => { clearTimeout(t); t = setTimeout(() => { state.q = e.target.value; load().catch(fail); }, 250); };
    $('#fe').onchange = e => { state.estado = e.target.value; load().catch(fail); };
    $('#fc').onchange = e => { state.cat = e.target.value; load().catch(fail); };
    el.onclick = async e => {
      const ver = e.target.closest('[data-ver]'), ed = e.target.closest('[data-edit]');
      if (ver) mostrarProducto(ver.dataset.ver).catch(fail);
      if (ed) editarProducto(ed.dataset.edit, await catalogosAuxiliares(), load).catch(fail);
    };
    if (puedeEscribir) {
      $('#nProd').onclick = () => formProducto(null, { categorias, unidades }, load);
      $('#nCat').onclick = () => formModal({ title: 'Nueva categoría', fields: [
        { name: 'nombre', label: 'Nombre', required: true, max: 100, full: true }, { name: 'descripcion', label: 'Descripción', type: 'textarea', full: true, max: 300 }],
        onSubmit: async (v, m) => { await POST('/categorias', v); m.close(); ok('Categoría creada', v.nombre); VIEWS.productos.render(el); } });
      $('#nUni').onclick = () => formModal({ title: 'Nueva unidad de medida', fields: [
        { name: 'nombre', label: 'Nombre', required: true, max: 50, help: 'Ej.: metros' }, { name: 'abreviatura', label: 'Abreviatura', required: true, max: 10, help: 'Ej.: m' }],
        onSubmit: async (v, m) => { await POST('/unidades', v); m.close(); ok('Unidad creada', v.nombre); VIEWS.productos.render(el); } });
    }
    await load();
  },
};

async function mostrarProducto(sku) {
  const p = await GET('/productos/' + encodeURIComponent(sku));
  modal({ title: `${p.sku} · ${p.nombre}`, wide: true, body: html`
    <dl class="kv"><dt>Código</dt><dd class="mono">${p.sku}</dd><dt>Nombre</dt><dd>${p.nombre}</dd><dt>Descripción</dt><dd>${p.descripcion || html`<span class="muted">No registrada</span>`}</dd>
      <dt>Categoría</dt><dd>${p.categoria || '—'}</dd><dt>Unidad de medida</dt><dd>${p.unidad || '—'}</dd>
      <dt>Punto de reposición</dt><dd>${Number(p.puntoPedido) > 0 ? fmt(p.puntoPedido) : html`<span class="muted">No configurado</span>`}</dd><dt>Estado</dt><dd>${estadoBadge(p.estado)}</dd></dl>
    <h3 style="margin:1rem 0 .4rem">Existencias por almacén</h3>
    ${table([{ h: 'Almacén', k: 'almacenId' }, { h: 'Saldo', cls: 'num', fn: r => fmt(r.saldo) }, { h: 'Comprometidos', cls: 'num', fn: r => fmt(r.comprometidos) }, { h: 'Disponible', cls: 'num', fn: r => fmt(r.disponible) }], p.existencias, { empty: 'Sin existencias registradas.' })}
    <h3 style="margin:1rem 0 .4rem">Proveedores relacionados</h3>
    ${table([{ h: 'Proveedor', k: 'razonSocial' }, { h: 'Precio unitario', cls: 'num', fn: r => r.precioUnitario == null ? html`<span class="muted">no registrado</span>` : money(r.precioUnitario) },
      { h: 'Plazo', cls: 'num', fn: r => r.plazoDias == null ? html`<span class="muted">no registrado</span>` : r.plazoDias + ' días' }], p.proveedores, { empty: 'Sin proveedores relacionados.' })}` });
}

async function editarProducto(sku, cat, reload) { formProducto(await GET('/productos/' + encodeURIComponent(sku)), cat, reload); }

function formProducto(p, { categorias, unidades }, reload) {
  const edit = !!p;
  formModal({
    title: edit ? `Editar producto ${p.sku}` : 'Nuevo producto', submitText: edit ? 'Guardar cambios' : 'Crear producto',
    fields: [
      { name: 'sku', label: 'Código único', required: true, max: 20, value: p?.sku, disabled: edit, validate: V.codigoProducto, help: edit ? 'El código no puede modificarse.' : 'Ej.: P004. Se convierte a mayúsculas.' },
      { name: 'nombre', label: 'Nombre', required: true, max: 150, value: p?.nombre },
      { name: 'idCategoria', label: 'Categoría', type: 'select', required: true, value: p?.idCategoria ?? '', options: options(categorias, 'id', 'nombre', { blank: 'Seleccione…' }) },
      { name: 'idUnidad', label: 'Unidad de medida', type: 'select', required: true, value: p?.idUnidad ?? '', options: options(unidades, 'id', u => `${u.nombre} (${u.abreviatura})`, { blank: 'Seleccione…' }) },
      { name: 'puntoPedido', label: 'Punto de reposición', type: 'text', value: p ? Number(p.puntoPedido) : '', help: 'Con saldo igual o menor se genera una alerta. Vacío o 0 = sin configurar.', validate: v => V.cantidadNoNegativa(v, 'El punto de reposición') },
      ...(edit ? [{ name: 'estado', label: 'Estado', type: 'select', value: p.estado, options: [{ v: 'ACTIVO', t: 'Activo' }, { v: 'INACTIVO', t: 'Inactivo' }] }] : []),
      { name: 'descripcion', label: 'Descripción', type: 'textarea', max: 500, value: p?.descripcion, full: true },
    ],
    onSubmit: async (v, m) => {
      const body = { sku: v.sku.trim(), nombre: v.nombre.trim(), descripcion: v.descripcion, idCategoria: Number(v.idCategoria), idUnidad: Number(v.idUnidad), puntoPedido: V.num(v.puntoPedido) ?? 0, estado: v.estado };
      if (edit) await PUT('/productos/' + p.sku, body); else await POST('/productos', body);
      m.close(); ok(edit ? 'Producto actualizado' : 'Producto creado', `${edit ? p.sku : body.sku.toUpperCase()} · ${body.nombre}`); reload();
    },
  });
}

/* ================= PROVEEDORES ================= */
VIEWS.proveedores = {
  perm: 'proveedores:ver',
  async render(el) {
    const puedeEscribir = session.can('proveedores:escribir');
    const state = { q: '', estado: '' };
    mount(el, html`${pageHead('Proveedores', 'Datos comerciales, condiciones de suministro y productos que abastece cada proveedor.', puedeEscribir ? html`<button class="btn" id="nProv">+ Nuevo proveedor</button>` : '')}
      <div class="card"><div class="toolbar">
        <div class="field"><label for="q">Buscar</label><input id="q" type="search" placeholder="Razón social o documento"></div>
        <div class="field"><label for="fe">Estado</label><select id="fe"><option value="">Todos</option><option>ACTIVO</option><option>INACTIVO</option></select></div>
      </div><div id="lista"></div></div>`);
    const load = async () => {
      const rows = await GET('/proveedores' + qs(state));
      mount($('#lista'), table([
        { h: 'Razón social', fn: r => html`<b>${r.razonSocial}</b>` }, { h: 'Documento fiscal', fn: r => r.documentoFiscal || html`<span class="muted">falta</span>` },
        { h: 'Contacto', fn: r => r.contacto || r.email || r.telefono || html`<span class="muted">falta</span>` },
        { h: 'Condiciones de pago', fn: r => r.condicionesPago || html`<span class="muted">falta</span>` },
        { h: 'Datos', fn: r => r.datosCompletos ? badge('Completos', 'ok') : html`<span class="badge warn" title="${r.datosFaltantes.join(', ')}">Incompletos (${r.datosFaltantes.length})</span>` },
        { h: 'Estado', fn: r => estadoBadge(r.estado) },
        { h: '', cls: 'actions', fn: r => html`<button class="btn ghost sm" data-ver="${r.id}">Ver</button>${puedeEscribir ? html`<button class="btn secondary sm" data-edit="${r.id}">Editar</button>` : ''}` },
      ], rows, { empty: 'No hay proveedores que coincidan.' }));
    };
    let t; $('#q').oninput = e => { clearTimeout(t); t = setTimeout(() => { state.q = e.target.value; load().catch(fail); }, 250); };
    $('#fe').onchange = e => { state.estado = e.target.value; load().catch(fail); };
    el.onclick = e => {
      const ver = e.target.closest('[data-ver]'), ed = e.target.closest('[data-edit]');
      if (ver) detalleProveedor(Number(ver.dataset.ver), load).catch(fail);
      if (ed) GET('/proveedores/' + ed.dataset.edit).then(p => formProveedor(p, load)).catch(fail);
    };
    if (puedeEscribir) $('#nProv').onclick = () => formProveedor(null, load);
    await load();
  },
};

function formProveedor(p, reload) {
  const edit = !!p;
  formModal({
    title: edit ? 'Editar proveedor' : 'Nuevo proveedor', submitText: edit ? 'Guardar cambios' : 'Registrar proveedor', wide: true,
    intro: 'Complete todos los datos disponibles. Lo que falte quedará marcado como incompleto y bloqueará la confirmación de pedidos de reposición.',
    fields: [
      { name: 'razonSocial', label: 'Razón social', required: true, max: 200, value: p?.razonSocial, full: true },
      { name: 'documentoFiscal', label: 'Documento fiscal (RUC/NIT)', max: 30, value: p?.documentoFiscal },
      { name: 'contacto', label: 'Persona de contacto', max: 100, value: p?.contacto },
      { name: 'telefono', label: 'Teléfono', max: 30, value: p?.telefono, validate: V.telefono },
      { name: 'email', label: 'Email', max: 120, value: p?.email, validate: V.email },
      { name: 'direccion', label: 'Dirección', max: 200, value: p?.direccion, full: true },
      { name: 'condicionesPago', label: 'Condiciones de pago', max: 200, value: p?.condicionesPago, help: 'Ej.: crédito a 30 días' },
      { name: 'condicionesSuministro', label: 'Condiciones de suministro', max: 300, value: p?.condicionesSuministro, help: 'Ej.: entrega en almacén, pedido mínimo…' },
      ...(edit ? [{ name: 'estado', label: 'Estado', type: 'select', value: p.estado, options: [{ v: 'ACTIVO', t: 'Activo' }, { v: 'INACTIVO', t: 'Inactivo' }] }] : []),
    ],
    onSubmit: async (v, m) => {
      if (edit) await PUT('/proveedores/' + p.id, v); else await POST('/proveedores', v);
      m.close(); ok(edit ? 'Proveedor actualizado' : 'Proveedor registrado', v.razonSocial); reload();
    },
  });
}

async function detalleProveedor(id, reload) {
  const puedeEscribir = session.can('proveedores:escribir');
  const m = modal({ title: 'Proveedor', wide: true, body: html`<div class="empty"><span class="spinner"></span></div>` });
  const productos = await GET('/productos/resumen');
  const pintar = async () => {
    const p = await GET('/proveedores/' + id);
    $('h2', m.el).textContent = p.razonSocial;
    mount(m.body, html`
      ${p.datosCompletos ? html`<div class="notice ok">Datos del proveedor completos.</div>` : html`<div class="notice warn"><b>Faltan datos importantes:</b><ul>${p.datosFaltantes.map(f => html`<li>${f}</li>`)}</ul></div>`}
      <dl class="kv"><dt>Estado</dt><dd>${estadoBadge(p.estado)}</dd><dt>Documento fiscal</dt><dd>${p.documentoFiscal || html`<span class="muted">No registrado</span>`}</dd>
        <dt>Contacto</dt><dd>${p.contacto || html`<span class="muted">No registrado</span>`}</dd><dt>Teléfono</dt><dd>${p.telefono || html`<span class="muted">No registrado</span>`}</dd>
        <dt>Email</dt><dd>${p.email || html`<span class="muted">No registrado</span>`}</dd><dt>Dirección</dt><dd>${p.direccion || html`<span class="muted">No registrada</span>`}</dd>
        <dt>Condiciones de pago</dt><dd>${p.condicionesPago || html`<span class="muted">No registradas</span>`}</dd><dt>Condiciones de suministro</dt><dd>${p.condicionesSuministro || html`<span class="muted">No registradas</span>`}</dd></dl>
      <h3 style="margin:1rem 0 .4rem">Productos que suministra</h3>
      ${table([{ h: 'Código', fn: r => html`<b class="mono">${r.sku}</b>` }, { h: 'Producto', k: 'nombre' },
        { h: 'Precio unitario', cls: 'num', fn: r => r.precioUnitario == null ? html`<span class="muted">falta</span>` : money(r.precioUnitario) },
        { h: 'Plazo (días)', cls: 'num', fn: r => r.plazoDias ?? html`<span class="muted">falta</span>` }, { h: 'Cant. mínima', cls: 'num', fn: r => r.cantidadMinima == null ? '—' : fmt(r.cantidadMinima) },
        { h: '', cls: 'actions', fn: r => puedeEscribir ? html`<button class="btn secondary sm" data-edit="${r.sku}">Condiciones</button><button class="btn ghost sm" data-del="${r.sku}">Quitar</button>` : '' }],
        p.productos, { empty: 'Este proveedor aún no tiene productos relacionados.' })}
      ${puedeEscribir ? html`<div class="toolbar" style="margin-top:.8rem"><div class="field"><label for="addSku">Relacionar producto</label>
        <select id="addSku"><option value="">Seleccione…</option>${productos.filter(x => !p.productos.some(q => q.sku === x.sku)).map(x => html`<option value="${x.sku}">${x.sku} · ${x.nombre}</option>`)}</select></div>
        <button class="btn" id="addBtn">Relacionar</button></div>` : ''}`);
    const condiciones = sku => { const fila = p.productos.find(q => q.sku === sku) || {}; formModal({
      title: `Condiciones de compra · ${sku}`, intro: 'Deje vacío lo que no conozca: no se inventan valores; quedará marcado como faltante.',
      fields: [
        { name: 'precioUnitario', label: 'Precio unitario pactado', value: fila.precioUnitario ?? '', validate: v => V.cantidadPositiva(v, 'El precio') },
        { name: 'plazoDias', label: 'Plazo de entrega (días)', value: fila.plazoDias ?? '', validate: v => /^\d{1,4}$/.test(v.trim()) && Number(v) > 0 ? null : 'Ingrese un número entero de días mayor que cero.' },
        { name: 'cantidadMinima', label: 'Cantidad mínima de pedido', value: fila.cantidadMinima ?? '', validate: v => V.cantidadPositiva(v, 'La cantidad mínima') },
        { name: 'observaciones', label: 'Observaciones', max: 300, value: fila.observaciones ?? '', full: true }],
      onSubmit: async (v, mm) => { await PUT(`/proveedores/${id}/productos/${sku}`, { precioUnitario: v.precioUnitario.trim() || null, plazoDias: v.plazoDias.trim() || null, cantidadMinima: v.cantidadMinima.trim() || null, observaciones: v.observaciones });
        mm.close(); ok('Condiciones guardadas', sku); await pintar(); reload(); } }); };
    m.body.onclick = async e => {
      const ed = e.target.closest('[data-edit]'), del = e.target.closest('[data-del]');
      try {
        if (ed) condiciones(ed.dataset.edit);
        if (del && await confirmDialog('Quitar producto', `¿Quitar ${del.dataset.del} de los productos de este proveedor?`, 'Quitar', true)) { await DEL(`/proveedores/${id}/productos/${del.dataset.del}`); ok('Producto desvinculado'); await pintar(); reload(); }
        if (e.target.id === 'addBtn') { const sku = $('#addSku', m.body).value; if (!sku) { warn('Seleccione un producto'); return; } await PUT(`/proveedores/${id}/productos/${sku}`, {}); ok('Producto relacionado', sku + '. Complete precio y plazo.'); await pintar(); reload(); condiciones(sku); }
      } catch (err) { fail(err); }
    };
  };
  await pintar();
}
