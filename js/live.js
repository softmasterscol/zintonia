/* Zintonia - TV en vivo: grupos | canales | vista previa del canal enfocado. ES5. */
(function () {
  'use strict';
  var Z = window.Z = window.Z || {};
  function $(id) { return document.getElementById(id); }
  var esc = Z.esc;

  var WIN = 80;            // filas de canales que se dibujan a la vez (listas grandes)
  var PREVIEW_MS = 650;    // espera antes de abrir la vista previa al moverse por la lista
  var GROUP_MS = 350;      // espera antes de cambiar de grupo al moverse por los grupos

  Z.live = { key: '', list: [], from: 0, pvTimer: null, gTimer: null };

  var ICON_STAR = '<svg class="fav" width="18" height="18" viewBox="0 0 24 24" fill="#A3E635" stroke="#A3E635" stroke-width="2" stroke-linejoin="round" aria-hidden="true"><path d="M12 3l2.8 5.8 6.2.9-4.5 4.4 1 6.2L12 17.3 6.5 20.3l1-6.2L3 9.7l6.2-.9z"/></svg>';
  var ICON_ALL = '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="5" width="18" height="13" rx="2"/><path d="M8 21h8"/></svg>';
  var ICON_FAV = '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3l2.8 5.8 6.2.9-4.5 4.4 1 6.2L12 17.3 6.5 20.3l1-6.2L3 9.7l6.2-.9z"/></svg>';
  var ICON_REC = '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>';

  /* ---------- datos ---------- */
  function groupList() {
    var out = [{ key: 'all', name: 'Todos', count: Z.data.channels.length, icon: ICON_ALL }], i, g = Z.data.groups;
    if (Z.favs.length) { out.push({ key: 'favs', name: 'Favoritos', count: Z.resolveUrls(Z.favs, 5000).length, icon: ICON_FAV }); }
    if (Z.recents.length) { out.push({ key: 'recent', name: 'Vistos hace poco', count: Z.resolveRecents(50).length, icon: ICON_REC }); }
    for (i = 0; i < g.length; i++) { out.push({ key: 'g:' + g[i].name, name: g[i].name, count: g[i].count }); }
    return out;
  }

  function channelsOf(key) {
    var out = [], i, chs = Z.data.channels, name;
    if (key === 'favs') { return Z.resolveUrls(Z.favs, 5000); }
    if (key === 'recent') { return Z.resolveRecents(50); }
    if (key.indexOf('g:') === 0) {
      name = key.substring(2);
      for (i = 0; i < chs.length; i++) { if (chs[i].group === name) { out.push(chs[i]); } }
      return out;
    }
    return chs;
  }

  function groupName(key) {
    if (key === 'favs') { return 'Favoritos'; }
    if (key === 'recent') { return 'Vistos hace poco'; }
    if (key.indexOf('g:') === 0) { return key.substring(2); }
    return 'Todos los canales';
  }

  function indexOfUrl(list, url) {
    var i;
    if (!url) { return -1; }
    for (i = 0; i < list.length; i++) { if (list[i].url === url) { return i; } }
    return -1;
  }

  /* ---------- dibujo ---------- */
  function rowHtml(ch, i, showGroup) {
    var q = Z.qualityTag(ch.name), playing = Z.previewUrl() === ch.url;
    return '<div class="crow f' + (Z.isFav(ch.url) ? ' isfav' : '') + (playing ? ' playing' : '') + '" tabindex="0" data-act="play" data-src="live" data-i="' + i + '">' +
      '<span class="cnum">' + esc(ch.num) + '</span>' +
      '<div class="logo">' + esc(Z.initials(ch.name)) + Z.logoImg(ch) + '</div>' +
      '<div class="cinfo"><div class="cname">' + esc(ch.name) + '</div>' +
      (showGroup ? '<div class="csub">' + esc(ch.group) + '</div>' : '') + '</div>' +
      ICON_STAR + (q ? '<span class="qtag">' + q + '</span>' : '') +
      '<span class="eq"><i></i><i></i><i></i></span></div>';
  }

  // Dibuja una "ventana" de canales alrededor de idx y deja el foco en focusIdx (si se pide).
  function drawRows(idx, focusIdx) {
    var L = Z.live, box = $('lvList'), h = '', i, to, showGroup = L.key.indexOf('g:') !== 0, keepOff = null, cur, r;
    if (!box) { return; }
    cur = document.activeElement;
    if (cur && cur.parentNode === box) { keepOff = cur.getBoundingClientRect().top - box.getBoundingClientRect().top; }
    L.from = Math.max(0, Math.min(idx - Math.floor(WIN / 2), L.list.length - WIN));
    to = Math.min(L.list.length, L.from + WIN);
    for (i = L.from; i < to; i++) { h += rowHtml(L.list[i], i, showGroup); }
    if (!L.list.length) {
      h = '<div class="msg">' + (L.key === 'favs' ? 'Aún no tienes favoritos. Pulsa el botón amarillo sobre un canal para agregarlo.' : 'No hay canales en este grupo.') + '</div>';
    }
    box.innerHTML = h;
    box.scrollTop = 0;
    if (focusIdx !== undefined && focusIdx !== null) {
      r = rowAt(focusIdx);
      if (r) {
        if (keepOff !== null) { box.scrollTop = Math.max(0, r.offsetTop - keepOff); }
        Z.focusEl(r);
      }
    } else if (idx > 0) {
      r = rowAt(idx);
      if (r) { box.scrollTop = Math.max(0, r.offsetTop - 120); }
    }
  }

  function rowAt(i) {
    var box = $('lvList');
    return box ? box.querySelector('.crow[data-i="' + i + '"]') : null;
  }

  function setGroup(key, focusIdx, startIdx) {
    var L = Z.live, groups, i, el;
    L.key = key;
    L.list = channelsOf(key);
    Z.srcs.live = L.list;
    Z.store.set('liveGroup', key);
    $('lvGroup').innerHTML = esc(groupName(key));
    $('lvCount').innerHTML = L.list.length + (L.list.length === 1 ? ' canal' : ' canales');
    groups = $('lvGroups').querySelectorAll('.grow');
    for (i = 0; i < groups.length; i++) {
      el = groups[i];
      if (el.getAttribute('data-k') === key) { Z.addClass(el, 'on'); } else { Z.removeClass(el, 'on'); }
    }
    drawRows(startIdx || 0, focusIdx);
  }

  function info(ch) {
    var q = Z.qualityTag(ch.name), box = $('lvInfo');
    if (!box) { return; }
    box.innerHTML =
      '<div class="pvh"><div class="logo big">' + esc(Z.initials(ch.name)) + Z.logoImg(ch) + '</div>' +
      '<div class="pvt"><div class="pvn">' + esc(ch.num) + '</div><div class="pvname">' + esc(ch.name) + '</div></div></div>' +
      '<div class="pvchips"><span class="lchip red">EN VIVO</span>' + (q ? '<span class="lchip">' + q + '</span>' : '') +
      '<span class="lchip ghost">' + esc(ch.group) + '</span>' + (Z.isFav(ch.url) ? '<span class="lchip lime">Favorito</span>' : '') + '</div>' +
      '<p class="pvtip">Pulsa <b>OK</b> para verlo en pantalla completa.</p>';
    $('lvPh').innerHTML = '<span class="ini">' + esc(Z.initials(ch.name)) + '</span>';
  }

  // Recuadro de la vista previa en la página (para el reproductor).
  Z.liveBox = function () {
    var b = $('lvBox'), r;
    if (!b) { return null; }
    r = b.getBoundingClientRect();
    return { x: Math.round(r.left), y: Math.round(r.top), w: Math.round(r.width), h: Math.round(r.height) };
  };

  function markPlaying() {
    var box = $('lvList'), rows, i, url = Z.previewUrl();
    if (!box) { return; }
    rows = box.querySelectorAll('.crow');
    for (i = 0; i < rows.length; i++) {
      if (Z.live.list[parseInt(rows[i].getAttribute('data-i'), 10)].url === url) { Z.addClass(rows[i], 'playing'); }
      else { Z.removeClass(rows[i], 'playing'); }
    }
  }

  function schedulePreview(i) {
    var L = Z.live;
    if (L.pvTimer) { window.clearTimeout(L.pvTimer); }
    L.pvTimer = window.setTimeout(function () {
      var rect = Z.liveBox(), ch = L.list[i];
      L.pvTimer = null;
      if (!rect || !ch || Z.state.view !== 'live' || Z.pl.open) { return; }
      Z.previewStart(ch, L.list, i, rect);
      markPlaying();
    }, PREVIEW_MS);
  }

  /* ---------- foco ---------- */
  function onFocus(e) {
    var t = e.target, L = Z.live, i, key;
    if (Z.state.view !== 'live' || !t || !t.getAttribute) { return; }
    if (Z.hasClass(t, 'crow')) {
      i = parseInt(t.getAttribute('data-i'), 10);
      if (isNaN(i) || !L.list[i]) { return; }
      info(L.list[i]);
      schedulePreview(i);
      // Cerca del borde de la ventana: se dibujan más canales sin perder el foco.
      if ((i - L.from < 4 && L.from > 0) || (L.from + WIN - i < 5 && L.from + WIN < L.list.length)) { drawRows(i, i); }
    } else if (Z.hasClass(t, 'grow')) {
      key = t.getAttribute('data-k');
      if (L.gTimer) { window.clearTimeout(L.gTimer); }
      if (key === L.key) { return; }
      L.gTimer = window.setTimeout(function () { L.gTimer = null; if (Z.state.view === 'live') { setGroup(key); } }, GROUP_MS);
    }
  }

  /* ---------- pantalla ---------- */
  function render(el) {
    var L = Z.live, groups, h = '', i, g, key, start, cur;
    if (!Z.data.channels.length) {
      el.innerHTML = '<div class="empty"><h1>Aún no hay canales</h1><p>Agrega una lista para ver tus canales en vivo.</p>' +
        '<button class="f btn primary" tabindex="0" data-first="1" data-act="nav" data-view="add">Agregar lista</button></div>';
      return;
    }
    groups = groupList();
    key = Z.state.liveKey || L.key || Z.store.get('liveGroup', 'all');
    Z.state.liveKey = '';
    if (key !== 'all' && channelsOf(key).length === 0) { key = 'all'; }
    for (i = 0; i < groups.length; i++) {
      g = groups[i];
      h += '<div class="grow f" tabindex="0" data-act="lgroup" data-k="' + esc(g.key) + '">' +
        (g.icon ? '<span class="gi">' + g.icon + '</span>' : '') +
        '<span class="gname">' + esc(g.name) + '</span><span class="gcount">' + g.count + '</span></div>';
    }
    el.innerHTML =
      '<div class="lvhead"><h1>TV en vivo</h1><div class="crumb"><span id="lvGroup"></span><i></i><span id="lvCount"></span></div></div>' +
      '<div class="lvg scroller col" id="lvGroups">' + h + '</div>' +
      '<div class="lvc scroller col" id="lvList"></div>' +
      '<div class="lvp"><div class="lvbox" id="lvBox"><div class="lvph" id="lvPh"></div><span class="lvlive">EN VIVO</span></div><div id="lvInfo"></div></div>' +
      '<div class="lvkeys"><span><b>OK</b>Ver</span><span><b>&#9664;</b>Grupos</span><span><b class="yk"></b>Favorito</span><span><b>Atr&aacute;s</b>Inicio</span></div>';
    $('main').addEventListener('focus', onFocus, true);
    // Arranca en el canal que se está viendo (o el último visto) si está en este grupo.
    L.list = channelsOf(key);
    cur = Z.previewUrl() || Z.state.liveUrl || (Z.recents[0] ? Z.recents[0].url : '');
    Z.state.liveUrl = '';
    start = Math.max(0, indexOfUrl(L.list, cur));
    setGroup(key, null, start);
    cur = rowAt(start);
    if (cur) { cur.setAttribute('data-first', '1'); }
  }

  // Al volver de pantalla completa: la lista sigue en el canal que se estaba viendo.
  Z.liveSync = function () {
    var L = Z.live, i = indexOfUrl(L.list, Z.pl.curUrl);
    if (i < 0) { i = 0; }
    drawRows(i, i);
    if (L.list[i]) { info(L.list[i]); }
    markPlaying();
  };

  Z.liveActivate = function (el) {
    var key = el.getAttribute('data-k'), L = Z.live, r;
    if (L.gTimer) { window.clearTimeout(L.gTimer); L.gTimer = null; }
    if (key !== L.key) { setGroup(key, 0); return; }
    r = $('lvList').querySelector('.crow.playing') || $('lvList').querySelector('.crow');
    if (r) { Z.focusEl(r); }
  };

  Z.views.live = render;
})();
