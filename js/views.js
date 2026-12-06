/* Zintonia - pantallas: inicio, búsqueda, favoritos, listas y agregar lista. ES5. */
(function () {
  'use strict';
  var Z = window.Z = window.Z || {};

  Z.state = { view: 'home', q: '', group: '' };
  Z.srcs = {};
  Z.version = '0.4.0';

  function $(id) { return document.getElementById(id); }
  var esc = Z.esc;

  var ICON_SEARCH = '<svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg>';
  var ICON_STAR = '<svg class="fav" width="18" height="18" viewBox="0 0 24 24" fill="#A3E635" stroke="#A3E635" stroke-width="2" stroke-linejoin="round" aria-hidden="true"><path d="M12 3l2.8 5.8 6.2.9-4.5 4.4 1 6.2L12 17.3 6.5 20.3l1-6.2L3 9.7l6.2-.9z"/></svg>';
  var LEGAL = 'Zintonia es solo un reproductor: no incluye canales ni listas. Agrega únicamente listas que tengas derecho a usar.';

  /* ---------- utilidades de vista ---------- */
  Z.toast = function (msg) {
    var t = $('toast');
    t.innerHTML = esc(msg);
    Z.addClass(t, 'on');
    if (Z.toastTimer) { window.clearTimeout(Z.toastTimer); }
    Z.toastTimer = window.setTimeout(function () { Z.removeClass(t, 'on'); }, 2600);
  };

  // Logo del canal (tvg-logo). Si no hay o no carga, queda la inicial.
  function logoImg(ch) {
    var u = ch && ch.logo ? String(ch.logo) : '';
    if (!/^https?:\/\//i.test(u)) { return ''; }
    return '<img src="' + esc(u) + '" alt="" onerror="this.parentNode.removeChild(this)">';
  }
  Z.logoImg = logoImg;

  function nameHtml(parts) {
    var out = '', i;
    for (i = 0; i < parts.length; i++) {
      out += parts[i].hl ? '<b>' + esc(parts[i].t) + '</b>' : esc(parts[i].t);
    }
    return out;
  }

  // Fila de canal (mismo diseño que TV en vivo): número, logo, nombre, grupo, favorito y calidad.
  function rowHtml(ch, src, i, parts) {
    var q = Z.qualityTag(ch.name);
    return '<div class="crow f' + (Z.isFav(ch.url) ? ' isfav' : '') + '" tabindex="0" data-act="play" data-src="' + src + '" data-i="' + i + '">' +
      '<span class="cnum">' + esc(ch.num) + '</span>' +
      '<div class="logo">' + esc(Z.initials(ch.name)) + logoImg(ch) + '</div>' +
      '<div class="cinfo"><div class="cname">' + nameHtml(parts || [{ t: ch.name, hl: false }]) + '</div>' +
      '<div class="csub">' + esc(ch.group) + '</div></div>' + ICON_STAR +
      (q ? '<span class="qtag">' + q + '</span>' : '') + '</div>';
  }

  Z.resolveUrls = resolveUrls;
  Z.resolveRecents = resolveRecents;
  function resolveUrls(urls, max) {
    var out = [], i, ch;
    for (i = 0; i < urls.length && out.length < max; i++) {
      ch = Z.channelByUrl(urls[i]);
      if (ch) { out.push(ch); }
    }
    return out;
  }

  function resolveRecents(max) {
    var out = [], i, r, ch;
    for (i = 0; i < Z.recents.length && out.length < max; i++) {
      r = Z.recents[i];
      ch = Z.channelByUrl(r.url) || r;
      // Copia con la hora en que se vio, para "Visto hace..."
      out.push({ list: ch.list, name: ch.name, group: ch.group, url: ch.url, num: ch.num, logo: ch.logo || '', ua: ch.ua, ref: ch.ref, at: r.at || 0 });
    }
    return out;
  }

  /* ---------- inicio (estilo cine: banner grande + filas) ---------- */
  var SVG = '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">';
  var ICON_PLAY = '<svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M7 4.5v15l12-7.5z"/></svg>';
  var ICON_HEART = SVG + '<path d="M12 3l2.8 5.8 6.2.9-4.5 4.4 1 6.2L12 17.3 6.5 20.3l1-6.2L3 9.7l6.2-.9z"/></svg>';
  var ICON_GRID = SVG + '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/></svg>';

  function emptyHome() {
    if (Z.state.updating) {
      return '<div class="empty"><h1>Actualizando tus listas...</h1>' +
        '<p>Estamos descargando tus canales. Esto puede tardar unos segundos.</p>' +
        '<button class="f btn" tabindex="0" data-first="1" data-act="nav" data-view="lists">Ver mis listas</button></div>';
    }
    if (Z.data.lists.length) {
      return '<div class="empty"><h1>Tus listas necesitan actualizarse</h1>' +
        '<p>No encontramos canales guardados. Entra a tus listas y pulsa Actualizar.</p>' +
        '<button class="f btn primary" tabindex="0" data-first="1" data-act="nav" data-view="lists">Ir a mis listas</button></div>';
    }
    return '<div class="empty"><img src="img/logo-512.png" width="132" height="132" alt="">' +
      '<h1>Bienvenido a Zintonia</h1>' +
      '<p>Para empezar, agrega tu primera lista M3U con el enlace que te dio tu proveedor.</p>' +
      '<button class="f btn primary" tabindex="0" data-first="1" data-act="nav" data-view="add">Agregar mi primera lista</button>' +
      '<p class="legal">' + LEGAL + '</p></div>';
  }

  // Banner: el último canal visto (o el primer favorito, o el primer canal de la lista).
  function heroHtml(ch, kind) {
    var logo = ch.logo && /^https?:\/\//i.test(ch.logo) ? esc(ch.logo) : '', meta = [], h, fav = Z.isFav(ch.url);
    if (ch.num) { meta.push('Canal ' + esc(ch.num)); }
    if (ch.group) { meta.push(esc(ch.group)); }
    if (kind === 'recent' && ch.at) { meta.push('Visto ' + esc(Z.since(ch.at))); }
    h = '<div class="hero"><div class="hart">' +
      (logo ? '<img class="hblur" src="' + logo + '" alt="" onerror="this.parentNode.removeChild(this)">' : '') +
      '<div class="hshade"></div><div class="hfade"></div>' +
      '<div class="hcard"><span class="hini">' + esc(Z.initials(ch.name)) + '</span>' + logoImg(ch) + '<span class="live">EN VIVO</span></div></div>' +
      '<div class="hkick"><span class="dot"></span>' + (kind === 'recent' ? 'Último canal que viste' : kind === 'fav' ? 'De tus favoritos' : 'En tu lista') + '</div>' +
      '<div class="htitle">' + esc(ch.name) + '</div>' +
      '<div class="hmeta">' + meta.join('<i></i>') + '</div>' +
      '<div class="hbtns">' +
        '<button class="f btn primary" tabindex="0" data-first="1" data-top="1" data-act="play" data-src="hero" data-i="0">' + ICON_PLAY + (kind === 'recent' ? 'Seguir viendo' : 'Ver ahora') + '</button>' +
        '<button class="f btn' + (fav ? ' on' : '') + '" tabindex="0" data-top="1" data-act="hero-fav">' + ICON_HEART + (fav ? 'En favoritos' : 'Favorito') + '</button>' +
        (ch.group ? '<button class="f btn" tabindex="0" data-top="1" data-act="hero-group">' + ICON_GRID + 'Ver grupo</button>' : '') +
      '</div></div>';
    return h;
  }

  function renderHome(el) {
    var h = '', i, rec, fav, groups, ch, hero, kind;
    if (!Z.data.channels.length) { el.innerHTML = emptyHome(); return; }
    rec = resolveRecents(12);
    fav = resolveUrls(Z.favs, 20);
    groups = Z.data.groups.slice(0, 14);
    if (rec.length) { hero = rec[0]; kind = 'recent'; }
    else if (fav.length) { hero = fav[0]; kind = 'fav'; }
    else { hero = Z.data.channels[0]; kind = 'list'; }
    Z.srcs.hero = [hero];
    Z.srcs.recents = rec;
    Z.srcs.favs = fav;
    Z.srcs.groups = groups;

    h += '<div id="home" class="scroller free" data-pad="60">' + heroHtml(hero, kind);
    if (rec.length) {
      h += '<div class="hsec"><h2>Continuar viendo</h2><div class="scroller hrow">';
      for (i = 0; i < rec.length; i++) {
        ch = rec[i];
        h += '<div class="ccard f" tabindex="0" data-act="play" data-src="recents" data-i="' + i + '">' +
          '<div class="cthumb"><span class="ini">' + esc(Z.initials(ch.name)) + '</span>' + logoImg(ch) +
          (i === 0 ? '<span class="bar"></span>' : '') + '</div>' +
          '<div class="cn">' + esc(ch.name) + '</div><div class="cg">' +
          (ch.at ? 'Visto ' + esc(Z.since(ch.at)) : esc(ch.num) + ' · ' + esc(ch.group)) + '</div></div>';
      }
      h += '</div></div>';
    }
    if (fav.length) {
      h += '<div class="hsec"><h2>Canales favoritos<span>' + Z.favs.length + '</span></h2><div class="scroller hrow">';
      for (i = 0; i < fav.length; i++) {
        ch = fav[i];
        h += '<div class="fcard f" tabindex="0" data-act="play" data-src="favs" data-i="' + i + '">' +
          '<div class="logo">' + esc(Z.initials(ch.name)) + logoImg(ch) + '</div>' +
          '<div class="fi"><div class="cn">' + esc(ch.name) + '</div><div class="cg">' + esc(ch.num) + ' · ' + esc(ch.group) + '</div></div></div>';
      }
      h += '</div></div>';
    }
    h += '<div class="hsec"><h2>Grupos<span>' + Z.data.groups.length + '</span></h2><div class="scroller hrow">' +
      '<div class="f gtile all" tabindex="0" data-act="live-group" data-k="all"><div class="gn">Todos los canales</div><div class="gc">' + Z.data.channels.length + ' canales</div></div>';
    for (i = 0; i < groups.length; i++) {
      h += '<div class="f gtile" tabindex="0" data-act="live-group" data-k="' + esc('g:' + groups[i].name) + '"><div class="gn">' + esc(groups[i].name) + '</div><div class="gc">' + groups[i].count + ' canales</div></div>';
    }
    h += '</div></div></div>';
    el.innerHTML = h;
    // Al bajar por las filas se esconde la barra superior para que no tape nada.
    $('home').addEventListener('scroll', function () {
      if (this.scrollTop > 20) { Z.addClass($('top'), 'dim'); } else { Z.removeClass($('top'), 'dim'); }
    }, false);
  }

  /* ---------- barra superior: listas y reloj ---------- */
  Z.updateTop = function () {
    var c = Z.clock(new Date()), l = Z.data.lists, p = $('tLists'), name;
    $('tTime').innerHTML = c.time + '<small>' + c.ampm + '</small>';
    $('tDate').innerHTML = c.date;
    if (!l.length) { Z.addClass(p, 'hidden'); return; }
    name = l.length === 1 ? l[0].name : l.length + ' listas';
    p.innerHTML = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3l9 5-9 5-9-5z"/><path d="M3 13l9 5 9-5"/></svg>' +
      esc(name) + '<span>' + Z.data.channels.length + ' canales</span>';
    Z.removeClass(p, 'hidden');
  };

  /* ---------- búsqueda ---------- */
  function updateQuery() {
    var q = Z.state.q, t = $('qtext'), p = $('qph'), g = $('gfilter');
    if (t) { t.innerHTML = esc(q); }
    if (p) { p.style.display = q ? 'none' : 'block'; }
    if (g) {
      g.innerHTML = Z.state.group
        ? '<button class="f chip" tabindex="0" data-act="clear-group">Solo en: ' + esc(Z.state.group) + ' &nbsp;&times;</button>'
        : '';
    }
    var tt = $('rtitle');
    if (tt) { tt.innerHTML = Z.state.group ? esc(Z.state.group) : 'Buscar'; }
  }

  function runSearch() {
    var box = $('results'), cnt = $('rcount'), res, html = '', i, it;
    if (!box) { return; }
    Z.srcs.results = [];
    if (!Z.data.channels.length) {
      box.innerHTML = '<div class="msg">Aún no hay canales. Agrega una lista en &quot;Mis listas&quot;.</div>';
      cnt.innerHTML = '';
      return;
    }
    if (!Z.state.q && !Z.state.group) {
      box.innerHTML = '<div class="msg">Escribe con el teclado de la izquierda. Puedes buscar por nombre, grupo o número de canal.</div>';
      cnt.innerHTML = '';
      return;
    }
    res = Z.search(Z.state.q, Z.state.group, 120);
    for (i = 0; i < res.items.length; i++) {
      it = res.items[i];
      Z.srcs.results.push(it.ch);
      html += rowHtml(it.ch, 'results', i, Z.parts(it.ch.name, it.ranges));
    }
    if (!res.items.length) { html = '<div class="msg">No hay resultados. Prueba con menos letras.</div>'; }
    box.innerHTML = html;
    box.scrollTop = 0;
    cnt.innerHTML = res.total + (res.total === 1 ? ' resultado' : ' resultados') + (res.total > 120 ? ' (mostrando 120)' : '');
    if (document.activeElement === document.body) { Z.focusFirst(); }
  }

  Z.refreshSearch = function () {
    updateQuery();
    if (Z.searchTimer) { window.clearTimeout(Z.searchTimer); }
    Z.searchTimer = window.setTimeout(runSearch, 110);
  };

  Z.typeKey = function (c) { Z.state.q += c; Z.refreshSearch(); };
  Z.typeDel = function () { Z.state.q = Z.state.q.substring(0, Z.state.q.length - 1); Z.refreshSearch(); };
  Z.typeClear = function () { Z.state.q = ''; Z.refreshSearch(); };

  function renderSearch(el) {
    var chars = 'abcdefghijklmnopqrstuvwxyz0123456789', keys = '', i;
    for (i = 0; i < chars.length; i++) {
      keys += '<button class="f key" tabindex="0" data-act="key" data-ch="' + chars.charAt(i) + '"' + (i === 0 ? ' data-first="1"' : '') + '>' + chars.charAt(i).toUpperCase() + '</button>';
    }
    el.innerHTML =
      '<div class="s-left">' +
        '<div class="qbox">' + ICON_SEARCH + '<span id="qtext"></span><span id="qph" class="ph">Nombre, grupo o número</span></div>' +
        '<div class="kb">' + keys + '</div>' +
        '<div class="kb2"><button class="f key wide" tabindex="0" data-act="space">Espacio</button><button class="f key del" tabindex="0" data-act="del">Borrar</button></div>' +
        '<button class="f key link" tabindex="0" data-act="clear">Limpiar búsqueda</button>' +
      '</div>' +
      '<div class="s-right">' +
        '<div class="rhead"><h1 id="rtitle">Buscar</h1><span id="rcount"></span></div>' +
        '<div class="tip">Encuentra aunque escribas sin tildes, con errores o en otro orden.</div>' +
        '<div id="gfilter"></div>' +
        '<div class="scroller col" id="results"></div>' +
      '</div>';
    updateQuery();
    runSearch();
  }

  /* ---------- favoritos ---------- */
  function renderFavs(el) {
    var chs = resolveUrls(Z.favs, 500), h = '', i;
    Z.srcs.favs2 = chs;
    h = '<div class="fhead"><h1>Favoritos</h1><div class="crumb"><span id="lvGroup">' + chs.length + (chs.length === 1 ? ' canal' : ' canales') + '</span></div></div>';
    if (!chs.length) {
      h += '<div id="favlist"><div class="msg">Todavía no tienes favoritos.<br>En cualquier canal pulsa el botón <b>amarillo</b> del control para agregarlo.</div></div>';
    } else {
      h += '<div class="scroller col" id="favlist">';
      for (i = 0; i < chs.length; i++) { h += rowHtml(chs[i], 'favs2', i); }
      h += '</div>';
    }
    h += '<div class="fside"><span class="big">' + chs.length + '</span>' + (chs.length === 1 ? 'canal favorito' : 'canales favoritos') +
      '<br><br>Pulsa <b>OK</b> para ver un canal y el botón <b>amarillo</b> para quitarlo de favoritos.</div>';
    el.innerHTML = h;
  }

  /* ---------- mis listas ---------- */
  function ago(ts) {
    if (!ts) { return 'sin actualizar'; }
    var m = Math.round((new Date().getTime() - ts) / 60000);
    if (m < 1) { return 'actualizada ahora'; }
    if (m < 60) { return 'actualizada hace ' + m + ' min'; }
    if (m < 1440) { return 'actualizada hace ' + Math.round(m / 60) + ' h'; }
    return 'actualizada hace ' + Math.round(m / 1440) + ' d';
  }

  var ICON_LAYERS = '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3l9 5-9 5-9-5z"/><path d="M3 13l9 5 9-5"/></svg>';
  var ICON_PLUS = '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" aria-hidden="true"><path d="M12 5v14M5 12h14"/></svg>';

  function renderLists(el) {
    var lists = Z.data.lists, h, i, l;
    h = '<div class="fhead"><h1>Mis listas</h1><div class="crumb"><span id="lvGroup">' + lists.length + (lists.length === 1 ? ' lista' : ' listas') + '</span><i></i>' +
      Z.data.channels.length + ' canales</div></div>' +
      '<div class="lwrap"><div class="lbar"><button class="f btn primary" tabindex="0" data-first="1" data-act="nav" data-view="add">' + ICON_PLUS + 'Agregar lista</button></div>';
    if (!lists.length) {
      h += '<div class="msg">Aún no tienes listas. Agrega la primera con el enlace de tu proveedor.</div>';
    } else {
      h += '<div class="scroller" id="lrows">';
      for (i = 0; i < lists.length; i++) {
        l = lists[i];
        h += '<div class="lrow"><div class="lic">' + ICON_LAYERS + '</div><div class="li"><div class="ln">' + esc(l.name) + '</div>' +
          '<div class="lm"><b>' + (l.count || 0) + ' canales</b> · ' + ago(l.updated) + '</div>' +
          '<div class="lu">' + esc(l.url) + '</div></div>' +
          '<button class="f btn" tabindex="0" data-act="list-refresh" data-i="' + i + '">Actualizar</button>' +
          '<button class="f btn danger" tabindex="0" data-act="list-del" data-i="' + i + '">Quitar</button></div>';
      }
      h += '</div>';
    }
    h += '<p class="legal">' + LEGAL + '</p></div>';
    el.innerHTML = h;
  }

  /* ---------- agregar lista ---------- */
  function renderAdd(el) {
    el.innerHTML =
      '<div class="fhead"><h1>Agregar una lista</h1><div class="crumb"><span id="lvGroup">Lista M3U</span><i></i>con el enlace de tu proveedor</div></div>' +
      '<div class="acard">' +
      '<p class="sub">Escribe un nombre y el enlace (URL) de tu lista. Pulsa OK sobre un campo para abrir el teclado.</p>' +
      '<label for="inName">Nombre de la lista</label>' +
      '<input class="f inp" tabindex="0" data-first="1" id="inName" type="text" value="Mi lista">' +
      '<label for="inUrl">Enlace de la lista M3U</label>' +
      '<input class="f inp" tabindex="0" id="inUrl" type="url" placeholder="http://...">' +
      '<div class="actions"><button class="f btn primary" tabindex="0" data-act="save-list">Guardar lista</button>' +
      '<button class="f btn" tabindex="0" data-act="nav" data-view="lists">Cancelar</button></div>' +
      '<div class="status" id="addStatus"></div>' +
      '<p class="legal">' + LEGAL + '</p></div>' +
      '<div class="aside"><p><b>¿Dónde está el enlace?</b>Te lo da tu proveedor. Suele terminar en <code>.m3u</code> o <code>.m3u8</code>.</p>' +
      '<p><b>Varias listas</b>Puedes agregar más de una: sus canales se juntan en TV en vivo.</p>' +
      '<p class="soon">Subir la lista desde el celular (QR) o desde USB: próximamente.</p></div>';
  }

  /* ---------- cambio de vista ---------- */
  var RENDER = Z.views = { home: renderHome, search: renderSearch, favs: renderFavs, lists: renderLists, add: renderAdd };

  Z.showView = function (name, keepFocus) {
    var el = $('main'), navs = ['home', 'search', 'live', 'favs', 'lists'], i, b, active;
    if (!RENDER[name]) { name = 'home'; }
    // La vista previa solo vive en TV en vivo.
    if (name !== 'live' && Z.previewStop) { Z.previewStop(); }
    Z.state.view = name;
    el.className = 'v-' + name;
    RENDER[name](el);
    active = name === 'add' ? 'lists' : name;
    for (i = 0; i < navs.length; i++) {
      b = $('n-' + navs[i]);
      if (navs[i] === active) { Z.addClass(b, 'on'); } else { Z.removeClass(b, 'on'); }
    }
    Z.removeClass($('top'), 'dim');
    Z.updateTop();
    if (!keepFocus) { Z.focusFirst(el); }
  };

  /* ---------- acciones ---------- */
  function toggleFavOf(el) {
    var src = el.getAttribute('data-src'), i = parseInt(el.getAttribute('data-i'), 10), ch, added, keep;
    if (!src || isNaN(i) || !Z.srcs[src] || !Z.srcs[src][i]) { return; }
    ch = Z.srcs[src][i];
    added = Z.toggleFav(ch.url);
    Z.toast(added ? 'Agregado a favoritos' : 'Quitado de favoritos');
    if (Z.state.view === 'favs' && !added) {
      Z.showView('favs', true);
      keep = $('favlist') ? $('favlist').querySelectorAll('.crow') : [];
      if (keep.length) { Z.focusEl(keep[Math.min(i, keep.length - 1)]); } else { Z.focusFirst(); }
    } else if (added) { Z.addClass(el, 'isfav'); } else { Z.removeClass(el, 'isfav'); }
  }
  Z.toggleFavOf = toggleFavOf;

  function saveList() {
    var name = $('inName').value.replace(/^\s+|\s+$/g, ''), url = $('inUrl').value.replace(/^\s+|\s+$/g, ''), st = $('addStatus');
    if (!/^https?:\/\//i.test(url)) {
      st.className = 'status err';
      st.innerHTML = 'El enlace debe empezar por http:// o https://';
      return;
    }
    st.className = 'status';
    st.innerHTML = 'Descargando la lista, puede tardar unos segundos...';
    Z.addList(name, url, function (err, count, cached) {
      if (err) { st.className = 'status err'; st.innerHTML = esc(err); return; }
      st.className = 'status ok';
      st.innerHTML = 'Listo: ' + count + ' canales cargados.' + (cached ? '' : ' (No se pudo guardar copia local; se descargará de nuevo al abrir la app.)');
      Z.toast(count + ' canales cargados');
      window.setTimeout(function () { Z.showView('home'); }, 900);
    });
  }

  Z.activate = function (el) {
    var act = el.getAttribute('data-act'), i = parseInt(el.getAttribute('data-i'), 10), src, arr;
    if (act === 'nav') { Z.showView(el.getAttribute('data-view')); }
    else if (act === 'play') {
      src = el.getAttribute('data-src');
      arr = Z.srcs[src] || [];
      if (arr[i]) { Z.play(arr[i], arr, i); }
    }
    else if (act === 'group') { Z.state.group = Z.srcs.groups[i].name; Z.state.q = ''; Z.showView('search'); }
    else if (act === 'hero-fav') {
      arr = Z.srcs.hero || [];
      if (!arr[0]) { return; }
      var added = Z.toggleFav(arr[0].url);
      Z.toast(added ? 'Agregado a favoritos' : 'Quitado de favoritos');
      el.innerHTML = ICON_HEART + (added ? 'En favoritos' : 'Favorito');
    }
    else if (act === 'hero-group') {
      arr = Z.srcs.hero || [];
      if (arr[0]) { Z.state.liveKey = 'g:' + arr[0].group; Z.state.liveUrl = arr[0].url; Z.showView('live'); }
    }
    else if (act === 'live-group') { Z.state.liveKey = el.getAttribute('data-k'); Z.showView('live'); }
    else if (act === 'lgroup') { Z.liveActivate(el); }
    else if (act === 'group-all') { Z.state.group = ''; Z.state.q = ''; Z.showView('search'); }
    else if (act === 'clear-group') { Z.state.group = ''; Z.refreshSearch(); Z.focusFirst(); }
    else if (act === 'key') { Z.typeKey(el.getAttribute('data-ch')); }
    else if (act === 'space') { if (Z.state.q && Z.state.q.charAt(Z.state.q.length - 1) !== ' ') { Z.typeKey(' '); } }
    else if (act === 'del') { Z.typeDel(); }
    else if (act === 'clear') { Z.typeClear(); }
    else if (act === 'save-list') { saveList(); }
    else if (act === 'list-refresh') {
      var l = Z.data.lists[i];
      if (!l) { return; }
      Z.toast('Actualizando ' + l.name + '...');
      Z.downloadList(l, function (err, count) {
        if (err) { Z.toast(err); return; }
        Z.toast(count + ' canales actualizados');
        Z.showView('lists', true);
      });
    }
    else if (act === 'list-del') {
      if (el.getAttribute('data-armed') !== '1') {
        el.setAttribute('data-armed', '1');
        el.innerHTML = 'Confirmar';
      } else {
        Z.removeList(Z.data.lists[i].id);
        Z.toast('Lista quitada');
        Z.showView('lists');
      }
    }
  };
})();
