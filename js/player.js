/* Zintonia - reproductor: cambio de canal, lista lateral, mensajes y reconexión automática. ES5.
   Android TV / Fire TV: usa el reproductor nativo ZPlayer (ExoPlayer), que abre TS y HLS.
   LG webOS (o si el nativo no está): usa la etiqueta <video> con reconexión automática. */
(function () {
  'use strict';
  var Z = window.Z = window.Z || {};
  function $(id) { return document.getElementById(id); }
  var esc = Z.esc;

  Z.pl = {
    open: false, list: [], idx: 0, panel: false, uiTimer: null,
    attempts: 0, hadPlayed: false, stallTimer: null, retryTimer: null, watchTimer: null, stableTimer: null,
    lastT: -1, lastTAt: 0, userPaused: false, failed: false, numBuf: '', numTimer: null,
    pv: false, pvRect: null
  };

  function video() { return $('video'); }

  /* ---------- reproductor nativo (Android) ---------- */
  var NP = null;
  function findNative() {
    var C = window.Capacitor;
    if (!C || !C.isNativePlatform || !C.isNativePlatform()) { return null; }
    if (C.Plugins && C.Plugins.ZPlayer) { return C.Plugins.ZPlayer; }
    if (C.registerPlugin) { return C.registerPlugin('ZPlayer'); }
    return null;
  }
  function nativeCall(name, args) {
    if (!NP) { return; }
    try {
      var p = NP[name](args || {});
      if (p && p.then) { p.then(null, function () { /* nada */ }); }
    } catch (e) { /* nada */ }
  }
  function setNativeMode(on) {
    var h = document.documentElement;
    if (on) { Z.addClass(h, 'nv'); } else { Z.removeClass(h, 'nv'); }
  }

  // Formatos de imagen: contain = original, cover = llenar (recorta), fill = estirar
  var ASPECTS = [
    { fit: 'contain', name: 'Formato: Original' },
    { fit: 'cover', name: 'Formato: Llenar pantalla' },
    { fit: 'fill', name: 'Formato: Estirar' }
  ];
  function curFit() { return ASPECTS[Z.pl.aspect || 0].fit; }
  function applyAspect(toast) {
    var a = ASPECTS[Z.pl.aspect || 0], v = video();
    v.style.objectFit = a.fit;
    v.style['object-fit'] = a.fit;
    if (NP) { nativeCall('setFit', { fit: a.fit }); }
    if (toast) { flash(a.name); }
  }
  Z.cycleAspect = function () {
    Z.pl.aspect = ((Z.pl.aspect || 0) + 1) % ASPECTS.length;
    Z.store.set('aspect', Z.pl.aspect);
    applyAspect(true);
  };

  function showUi() {
    var ui = $('pui');
    setClock();
    Z.removeClass(ui, 'off');
    if (Z.pl.uiTimer) { window.clearTimeout(Z.pl.uiTimer); }
    Z.pl.uiTimer = window.setTimeout(function () {
      if (!Z.pl.panel && !Z.pl.failed) { Z.addClass(ui, 'off'); }
    }, 4000);
  }
  Z.playerPing = showUi;

  function message(txt, busy) {
    var m = $('pMsg');
    if (!txt) { Z.addClass(m, 'hidden'); m.innerHTML = ''; return; }
    Z.removeClass(m, 'hidden');
    m.innerHTML = (busy ? '<div class="spin"></div>' : '') + '<div>' + esc(txt) + '</div>';
  }
  // Mensaje corto que se borra solo (sin tapar un error o una reconexión).
  var flashTimer = null;
  function flash(txt) {
    message(txt, false);
    if (flashTimer) { window.clearTimeout(flashTimer); }
    flashTimer = window.setTimeout(function () {
      flashTimer = null;
      if (!Z.pl.failed && Z.pl.hadPlayed) { message(''); }
    }, 1500);
  }

  function setInfo(ch) {
    $('pLogo').innerHTML = '<span class="pini">' + esc(Z.initials(ch.name)) + '</span>' + Z.logoImg(ch);
    $('pTitle').innerHTML = esc(ch.name);
    $('pNum').innerHTML = ch.num ? 'Canal ' + esc(ch.num) : '';
    $('pGroup').innerHTML = esc(ch.group || '');
    setQuality(0);
  }
  // Calidad real del video (cuando se conoce) o la que dice el nombre del canal.
  function setQuality(h) {
    var ch = Z.pl.list[Z.pl.idx], q = '', el = $('pQ');
    if (h >= 2000) { q = '4K'; } else if (h >= 1000) { q = 'FHD'; } else if (h >= 700) { q = 'HD'; } else if (h > 0) { q = 'SD'; }
    if (!q && ch) { q = Z.qualityTag(ch.name); }
    el.innerHTML = q;
    if (q) { Z.removeClass(el, 'hidden'); } else { Z.addClass(el, 'hidden'); }
  }
  function setClock() {
    var c = Z.clock(new Date());
    $('pClock').innerHTML = c.time + '<small>' + c.ampm + '</small>';
  }

  function curChannel() { return Z.pl.list[Z.pl.idx]; }

  /* ---------- temporizadores ---------- */
  function clearTimers() {
    var p = Z.pl;
    if (p.stallTimer) { window.clearTimeout(p.stallTimer); p.stallTimer = null; }
    if (p.retryTimer) { window.clearTimeout(p.retryTimer); p.retryTimer = null; }
    if (p.stableTimer) { window.clearTimeout(p.stableTimer); p.stableTimer = null; }
    if (p.watchTimer) { window.clearInterval(p.watchTimer); p.watchTimer = null; }
  }

  function stopVideo() {
    var v = video();
    try { v.pause(); } catch (e) { /* nada */ }
    v.removeAttribute('src');
    try { v.load(); } catch (e2) { /* nada */ }
  }

  function stopEngine() {
    clearTimers();
    if (NP) { nativeCall('stop'); } else { stopVideo(); }
  }

  function fail(why) {
    clearTimers();
    Z.pl.failed = true;
    message(why || 'Este canal no se pudo reproducir. Usa CH+ / CH- para probar otro.', false);
    showUi();
  }

  /* ---------- motor HTML5 (<video>) con reconexión ---------- */
  function htmlRetry(why) {
    var p = Z.pl, max;
    if (!(p.open || p.pv) || NP) { return; }
    clearTimers();
    stopVideo();
    p.attempts++;
    max = Z.retryMax(p.hadPlayed);
    if (p.attempts > max) {
      fail(why + (p.hadPlayed ? ' No se pudo recuperar la señal. Pulsa OK para reintentar o cambia de canal.' : ' Prueba otro canal o revisa tu lista.'));
      return;
    }
    message(why + ' Reconectando (intento ' + p.attempts + ' de ' + max + ')...', true);
    showUi();
    p.retryTimer = window.setTimeout(function () { p.retryTimer = null; if (p.open || p.pv) { htmlStart(); } }, Z.retryDelay(p.attempts));
  }

  function htmlArmStall() {
    var p = Z.pl, v = video();
    if (p.stallTimer) { return; }
    p.stallTimer = window.setTimeout(function () {
      p.stallTimer = null;
      if ((p.open || p.pv) && !NP && v.readyState < 3 && !p.userPaused) {
        htmlRetry(p.hadPlayed ? 'La señal se cortó.' : 'El canal tarda demasiado en responder.');
      }
    }, p.hadPlayed ? 15000 : 20000);
  }

  function htmlStart() {
    var v = video(), p = Z.pl, ch = curChannel(), pr;
    clearTimers();
    stopVideo();
    v.src = ch.url;
    try { pr = v.play(); if (pr && pr['catch']) { pr['catch'](function () { /* se maneja con eventos */ }); } } catch (e) { /* nada */ }
    p.lastT = -1;
    p.lastTAt = new Date().getTime();
    htmlArmStall();
    // Imagen congelada: el tiempo del video no avanza aunque "está reproduciendo".
    p.watchTimer = window.setInterval(function () {
      var now = new Date().getTime();
      if (!(p.open || p.pv) || NP) { return; }
      if (v.paused || p.userPaused || v.readyState < 3) { p.lastTAt = now; return; }
      if (v.currentTime !== p.lastT) { p.lastT = v.currentTime; p.lastTAt = now; }
      else if (now - p.lastTAt > 12000) { htmlRetry('La imagen se congeló.'); }
    }, 3000);
  }

  function bindVideo() {
    var v = video(), p = Z.pl;
    function active() { return (p.open || p.pv) && !NP; }
    v.addEventListener('playing', function () {
      if (!active()) { return; }
      if (p.stallTimer) { window.clearTimeout(p.stallTimer); p.stallTimer = null; }
      p.hadPlayed = true;
      p.failed = false;
      if (!flashTimer) { message(''); }
      if (p.stableTimer) { window.clearTimeout(p.stableTimer); }
      p.stableTimer = window.setTimeout(function () { p.stableTimer = null; if (!v.paused) { p.attempts = 0; } }, 10000);
    }, false);
    v.addEventListener('waiting', function () {
      if (!active()) { return; }
      message('Cargando...', true);
      htmlArmStall();
    }, false);
    v.addEventListener('stalled', function () { if (active()) { htmlArmStall(); } }, false);
    v.addEventListener('loadedmetadata', function () { if (active()) { setQuality(v.videoHeight); } }, false);
    // Un canal en vivo no termina: si "termina" es que se cayó la conexión.
    v.addEventListener('ended', function () { if (active()) { htmlRetry('La transmisión se detuvo.'); } }, false);
    v.addEventListener('error', function () {
      if (!active() || !v.getAttribute('src')) { return; }
      var c = v.error ? v.error.code : 0;
      if (c === 4 && !p.hadPlayed) { fail('El formato de este canal no es compatible con este televisor. Prueba otro con CH+ / CH-.'); return; }
      htmlRetry('Error al reproducir.');
    }, false);
  }

  /* ---------- eventos del reproductor nativo ---------- */
  function onNative(d) {
    var p = Z.pl;
    if (!(p.open || p.pv) || !d) { return; }
    if (d.state === 'loading') { return; }
    if (d.state === 'buffering') { message('Cargando...', true); return; }
    if (d.state === 'playing') { p.hadPlayed = true; p.failed = false; if (!flashTimer) { message(''); } return; }
    if (d.state === 'video') { setQuality(d.height); return; }
    if (d.state === 'retry') {
      message(d.message + ' Reconectando (intento ' + d.attempt + ' de ' + d.max + ')...', true);
      showUi();
      return;
    }
    if (d.state === 'error') { fail(d.message); }
  }

  /* ---------- abrir / cambiar canal ---------- */
  function load(ch) {
    var p = Z.pl;
    setInfo(ch);
    p.attempts = 0;
    p.hadPlayed = false;
    p.failed = false;
    p.userPaused = false;
    message('Cargando ' + ch.name + '...', true);
    showUi();
    clearTimers();
    if (NP) {
      var r;
      try { r = NP.play({ url: ch.url, userAgent: ch.ua || '', referrer: ch.ref || '', fit: curFit(), rect: p.pv ? p.pvRect : null }); } catch (e) { r = null; }
      if (r && r.then) {
        r.then(null, function () {
          // Si el reproductor nativo no responde, seguimos con el del navegador.
          NP = null;
          setNativeMode(false);
          if (p.open || p.pv) { htmlStart(); }
        });
        return;
      }
      if (!r) { NP = null; setNativeMode(false); }
    }
    htmlStart();
  }

  /* ---------- vista previa (TV en vivo): el canal se ve en un recuadro ---------- */
  function placePreview() {
    var pl = $('player'), r = Z.pl.pvRect;
    pl.style.left = r.x + 'px';
    pl.style.top = r.y + 'px';
    pl.style.width = r.w + 'px';
    pl.style.height = r.h + 'px';
    Z.addClass(pl, 'pv');
  }
  function placeFull() {
    var pl = $('player');
    pl.style.left = pl.style.top = pl.style.width = pl.style.height = '';
    Z.removeClass(pl, 'pv');
  }

  // rect: {x, y, w, h} en puntos de la página (1280x720)
  Z.previewStart = function (ch, list, idx, rect) {
    var p = Z.pl;
    if (p.open) { return; }
    p.list = list && list.length ? list : [ch];
    p.idx = idx || 0;
    p.pvRect = rect;
    if (p.pv && p.curUrl === ch.url) { return; }
    p.pv = true;
    p.curUrl = ch.url;
    setNativeMode(!!NP);
    placePreview();
    Z.removeClass($('player'), 'hidden');
    load(ch);
  };

  Z.previewStop = function () {
    var p = Z.pl;
    if (!p.pv) { return; }
    p.pv = false;
    p.curUrl = '';
    stopEngine();
    message('');
    setNativeMode(false);
    Z.addClass($('player'), 'hidden');
    placeFull();
  };
  Z.previewUrl = function () { return Z.pl.pv ? Z.pl.curUrl : ''; };

  Z.play = function (ch, list, idx) {
    var p = Z.pl;
    // Si el canal ya se ve en la vista previa, pasa a pantalla completa sin recargar.
    if (p.pv && p.curUrl === ch.url) {
      p.pv = false;
      p.open = true;
      p.panel = false;
      p.openedAt = new Date().getTime();
      if (list && list.length) { p.list = list; p.idx = idx || 0; }
      placeFull();
      if (NP) { nativeCall('setRect', {}); }
      Z.addClass($('stage'), 'hidden');
      Z.removeClass($('pPanel'), 'on');
      Z.pushRecent(ch);
      showUi();
      return;
    }
    if (p.pv) { Z.previewStop(); }
    p.curUrl = ch.url;
    Z.pl.list = list && list.length ? list : [ch];
    Z.pl.idx = idx || 0;
    Z.pl.open = true;
    Z.pl.panel = false;
    Z.pl.openedAt = new Date().getTime();
    setNativeMode(!!NP);
    Z.removeClass($('player'), 'hidden');
    Z.addClass($('stage'), 'hidden');
    Z.removeClass($('pPanel'), 'on');
    Z.pushRecent(ch);
    load(ch);
  };

  Z.closePlayer = function () {
    var p = Z.pl;
    if (Z.state.view === 'live' && Z.liveBox && !p.failed) {
      clearNum();
      if (panelTimer) { window.clearTimeout(panelTimer); panelTimer = null; }
      Z.removeClass($('pPanel'), 'on');
      p.open = false;
      p.panel = false;
      p.pv = true;
      Z.removeClass($('stage'), 'hidden');
      p.pvRect = Z.liveBox();
      placePreview();
      if (NP) { nativeCall('setRect', { rect: p.pvRect }); }
      Z.liveSync();
      return;
    }
    p.curUrl = '';
    stopEngine();
    clearNum();
    if (panelTimer) { window.clearTimeout(panelTimer); panelTimer = null; }
    Z.removeClass($('pPanel'), 'on');
    Z.pl.open = false;
    Z.pl.panel = false;
    setNativeMode(false);
    Z.addClass($('player'), 'hidden');
    Z.removeClass($('stage'), 'hidden');
    message('');
    Z.showView(Z.state.view, true);
    if (Z.state.view === 'live' && Z.liveSync) { Z.liveSync(); }
    var first = Z.candidates()[0];
    if (document.activeElement === document.body && first) { Z.focusEl(first); }
  };

  function switchTo(i) {
    Z.pl.idx = i;
    var ch = Z.pl.list[i];
    Z.pl.curUrl = ch.url;
    Z.pushRecent(ch);
    load(ch);
  }

  Z.zap = function (d) {
    var n = Z.pl.list.length;
    if (n < 2) { return; }
    switchTo((Z.pl.idx + d + n) % n);
  };

  /* ---------- número de canal con el control (como en un TV) ---------- */
  function clearNum() {
    if (Z.pl.numTimer) { window.clearTimeout(Z.pl.numTimer); Z.pl.numTimer = null; }
    Z.pl.numBuf = '';
  }
  function goNumber() {
    var want = Z.pl.numBuf, list = Z.pl.list, i;
    clearNum();
    if (!want) { return; }
    for (i = 0; i < list.length; i++) {
      if (String(list[i].num) === want) { switchTo(i); return; }
    }
    flash('No hay canal ' + want + ' en esta lista');
  }
  function typeDigit(dg) {
    if (Z.pl.numBuf.length >= 5) { return; }
    Z.pl.numBuf += dg;
    message('Canal ' + Z.pl.numBuf + '_', false);
    if (Z.pl.numTimer) { window.clearTimeout(Z.pl.numTimer); }
    Z.pl.numTimer = window.setTimeout(goNumber, 1800);
  }

  /* ---------- panel lateral con la lista de canales ---------- */
  var PANEL_MAX = 150, PANEL_IDLE_MS = 8000, panelTimer = null;
  // La lista se cierra sola si no se toca el control por unos segundos.
  function armPanelTimer() {
    if (panelTimer) { window.clearTimeout(panelTimer); }
    panelTimer = window.setTimeout(function () { panelTimer = null; if (Z.pl.panel) { closePanel(); } }, PANEL_IDLE_MS);
  }
  function sameGroup(list) {
    var g = list.length ? list[0].group : '', i;
    for (i = 1; i < list.length; i++) { if (list[i].group !== g) { return ''; } }
    return g;
  }
  function openPanel() {
    var list = Z.pl.list, h = '', i, ch, box = $('pList'), from, to, cur;
    // Con listas grandes se muestran 150 canales alrededor del actual.
    from = Math.max(0, Math.min(Z.pl.idx - PANEL_MAX / 2, list.length - PANEL_MAX));
    to = Math.min(list.length, from + PANEL_MAX);
    $('pPanelTitle').innerHTML = esc(sameGroup(list) || 'Canales');
    $('pPanelCount').innerHTML = list.length;
    for (i = from; i < to; i++) {
      ch = list[i];
      h += '<div class="prow f' + (i === Z.pl.idx ? ' cur' : '') + '" tabindex="0" data-act="pswitch" data-i="' + i + '">' +
        '<span class="pn">' + esc(ch.num) + '</span><span class="plg">' + esc(Z.initials(ch.name)) + Z.logoImg(ch) + '</span><span class="pnm">' + esc(ch.name) + '</span></div>';
    }
    box.innerHTML = h;
    Z.pl.panel = true;
    armPanelTimer();
    Z.addClass($('pPanel'), 'on');
    Z.removeClass($('pui'), 'off');
    cur = box.querySelectorAll('.prow')[Z.pl.idx - from];
    if (cur) { box.scrollTop = Math.max(0, cur.offsetTop - 120); Z.focusEl(cur); }
  }
  function closePanel() {
    if (panelTimer) { window.clearTimeout(panelTimer); panelTimer = null; }
    Z.pl.panel = false;
    Z.removeClass($('pPanel'), 'on');
    if (document.activeElement && document.activeElement.blur) { document.activeElement.blur(); }
    showUi();
  }

  function setPaused(on) {
    Z.pl.userPaused = on;
    if (NP) { nativeCall(on ? 'pause' : 'resume'); return; }
    try { if (on) { video().pause(); } else { video().play(); } } catch (e) { /* nada */ }
  }

  Z.playerKey = function (e, k) {
    // k: nombre lógico de la tecla
    showUi();
    // OK que se queda apretado (o repetido por el control) justo al abrir un canal: no abre la lista.
    if (k === 'ok' && (e.repeat || new Date().getTime() - Z.pl.openedAt < 700)) { return true; }
    if (Z.pl.panel) {
      armPanelTimer();
      if (k === 'back') { closePanel(); return true; }
      if (k === 'up' || k === 'down') { Z.nav(k); return true; }
      if (k === 'ok') {
        var el = document.activeElement;
        if (el && el.getAttribute('data-act') === 'pswitch') {
          var i = parseInt(el.getAttribute('data-i'), 10);
          closePanel();
          if (i !== Z.pl.idx) { switchTo(i); }
        }
        return true;
      }
      return true;
    }
    if (k.charAt(0) === 'd' && k.length === 2) { typeDigit(k.charAt(1)); return true; }
    if (Z.pl.numBuf && k === 'ok') { goNumber(); return true; }
    if (k === 'back' && Z.pl.numBuf) { clearNum(); message(''); return true; }
    if (k === 'back' || k === 'stop' || k === 'red') { Z.closePlayer(); return true; }
    if (k === 'left' || k === 'green') { Z.cycleAspect(); return true; }
    if (k === 'chup' || k === 'up') { Z.zap(1); return true; }
    if (k === 'chdown' || k === 'down') { Z.zap(-1); return true; }
    // Si el canal falló, OK lo vuelve a intentar.
    if (k === 'ok' && Z.pl.failed) { Z.pl.curUrl = curChannel().url; load(curChannel()); return true; }
    if (k === 'ok' || k === 'right' || k === 'blue') { openPanel(); return true; }
    if (k === 'toggle') { setPaused(!Z.pl.userPaused); return true; }
    if (k === 'pause') { setPaused(true); return true; }
    if (k === 'play') { setPaused(false); return true; }
    if (k === 'yellow') {
      var added = Z.toggleFav(curChannel().url);
      flash(added ? 'Agregado a favoritos' : 'Quitado de favoritos');
      return true;
    }
    return false;
  };

  Z.debugKey = function (code) {
    var d = $('pDbg');
    if (!d) { return; }
    d.innerHTML = 'Tecla ' + code;
    Z.removeClass(d, 'hidden');
    if (Z.dbgTimer) { window.clearTimeout(Z.dbgTimer); }
    Z.dbgTimer = window.setTimeout(function () { Z.addClass(d, 'hidden'); }, 2500);
  };

  Z.initPlayer = function () {
    NP = findNative();
    if (NP && NP.addListener) {
      try { NP.addListener('state', onNative); } catch (e) { NP = null; }
    }
    Z.pl.aspect = Z.store.get('aspect', 0);
    applyAspect(false);
    bindVideo();
  };
  Z.usingNativePlayer = function () { return !!NP; };
})();
