/* Zintonia - reproductor: video nativo, cambio de canal, lista lateral y mensajes. ES5. */
(function () {
  'use strict';
  var Z = window.Z = window.Z || {};
  function $(id) { return document.getElementById(id); }
  var esc = Z.esc;

  Z.pl = { open: false, list: [], idx: 0, panel: false, uiTimer: null, stallTimer: null, retried: false, numBuf: '', numTimer: null };

  function video() { return $('video'); }

  /* Android: reproductor nativo ExoPlayer (plugin ZPlayer). En webOS se usa el <video>. */
  function nat() {
    var C = window.Capacitor;
    return (C && C.Plugins && C.Plugins.ZPlayer) ? C.Plugins.ZPlayer : null;
  }
  function natMode(on) {
    var b = document.body, h = document.documentElement;
    if (on) { Z.addClass(b, 'nat'); Z.addClass(h, 'nat'); } else { Z.removeClass(b, 'nat'); Z.removeClass(h, 'nat'); }
  }
  var natBound = false;
  function bindNative() {
    var N = nat();
    if (!N || natBound) { return; }
    natBound = true;
    N.addListener('state', function (e) {
      if (!Z.pl.open) { return; }
      if (e.state === 'ready') {
        if (Z.pl.stallTimer) { window.clearTimeout(Z.pl.stallTimer); Z.pl.stallTimer = null; }
        message('');
      } else if (e.state === 'buffering') { message('Cargando...', true); }
    });
    N.addListener('error', function (e) {
      if (!Z.pl.open) { return; }
      if (!Z.pl.retried) { Z.pl.retried = true; load(Z.pl.list[Z.pl.idx]); return; }
      fail('No se pudo reproducir este canal (' + (e.message || 'error') + '). Prueba otro con CH+ / CH-.');
    });
  }

  // Formatos de imagen: contain = original, cover = llenar (recorta), fill = estirar
  var ASPECTS = [
    { fit: 'contain', name: 'Formato: Original' },
    { fit: 'cover', name: 'Formato: Llenar pantalla' },
    { fit: 'fill', name: 'Formato: Estirar' }
  ];
  function applyAspect(toast) {
    var a = ASPECTS[Z.pl.aspect || 0], v = video();
    v.style.objectFit = a.fit;
    v.style['object-fit'] = a.fit;
    if (nat()) { try { nat().setAspect({ fit: a.fit }); } catch (e0) { /* nada */ } }
    if (toast) { message(a.name, false); window.setTimeout(function () { message(''); }, 1500); }
  }
  Z.cycleAspect = function () {
    Z.pl.aspect = ((Z.pl.aspect || 0) + 1) % ASPECTS.length;
    Z.store.set('aspect', Z.pl.aspect);
    applyAspect(true);
  };

  function showUi() {
    var ui = $('pui');
    Z.removeClass(ui, 'off');
    if (Z.pl.uiTimer) { window.clearTimeout(Z.pl.uiTimer); }
    Z.pl.uiTimer = window.setTimeout(function () {
      if (!Z.pl.panel) { Z.addClass(ui, 'off'); }
    }, 4000);
  }
  Z.playerPing = showUi;

  function message(txt, busy) {
    var m = $('pMsg');
    if (!txt) { Z.addClass(m, 'hidden'); m.innerHTML = ''; return; }
    Z.removeClass(m, 'hidden');
    m.innerHTML = (busy ? '<div class="spin"></div>' : '') + '<div>' + esc(txt) + '</div>';
  }

  function setInfo(ch) {
    $('pLogo').innerHTML = '<span class="pini">' + esc(Z.initials(ch.name)) + '</span>' + Z.logoImg(ch);
    $('pTitle').innerHTML = esc(ch.name);
    $('pGroup').innerHTML = esc(ch.group || '');
    $('pQ').innerHTML = esc(ch.num || '');
  }

  function stopVideo() {
    var v = video();
    if (Z.pl.stallTimer) { window.clearTimeout(Z.pl.stallTimer); Z.pl.stallTimer = null; }
    if (nat()) { try { nat().stop(); } catch (e3) { /* nada */ } }
    try { v.pause(); } catch (e) { /* nada */ }
    v.removeAttribute('src');
    try { v.load(); } catch (e2) { /* nada */ }
  }

  function fail(why) {
    if (Z.pl.stallTimer) { window.clearTimeout(Z.pl.stallTimer); Z.pl.stallTimer = null; }
    message(why || 'Este canal no se pudo reproducir. Usa CH+ / CH- para probar otro.', false);
    showUi();
  }

  function load(ch) {
    var v = video();
    setInfo(ch);
    message('Cargando ' + ch.name + '...', true);
    showUi();
    stopVideo();
    if (nat()) {
      bindNative();
      natMode(true);
      nat().setAspect({ fit: ASPECTS[Z.pl.aspect || 0].fit });
      var su = Z.splitUrl(ch.url);
      nat().play({ url: su.url, ua: su.ua, ref: su.ref, alt: !!Z.pl.retried });
      Z.pl.stallTimer = window.setTimeout(function () {
        if (!Z.pl.retried) { Z.pl.retried = true; load(ch); }
        else { fail('El canal tarda demasiado en cargar. Prueba otro con CH+ / CH-.'); }
      }, 20000);
      return;
    }
    v.src = Z.splitUrl(ch.url).url;
    var p;
    try { p = v.play(); if (p && p.catch) { p.catch(function () { /* se maneja con eventos */ }); } } catch (e) { /* nada */ }
    Z.pl.stallTimer = window.setTimeout(function () {
      if (v.readyState < 3) {
        if (!Z.pl.retried) { Z.pl.retried = true; load(ch); }
        else { fail('El canal tarda demasiado o su formato no es compatible con este televisor.'); }
      }
    }, 15000);
  }

  Z.play = function (ch, list, idx) {
    Z.pl.list = list && list.length ? list : [ch];
    Z.pl.idx = idx || 0;
    Z.pl.retried = false;
    Z.pl.open = true;
    Z.pl.panel = false;
    Z.removeClass($('player'), 'hidden');
    Z.addClass($('stage'), 'hidden');
    Z.removeClass($('pPanel'), 'on');
    Z.pushRecent(ch);
    load(ch);
  };

  Z.closePlayer = function () {
    stopVideo();
    natMode(false);
    Z.pl.open = false;
    Z.pl.panel = false;
    Z.addClass($('player'), 'hidden');
    Z.removeClass($('stage'), 'hidden');
    message('');
    Z.showView(Z.state.view, true);
    var first = Z.candidates()[0];
    if (document.activeElement === document.body && first) { Z.focusEl(first); }
  };

  Z.zap = function (d) {
    var n = Z.pl.list.length;
    if (n < 2) { return; }
    Z.pl.idx = (Z.pl.idx + d + n) % n;
    Z.pl.retried = false;
    var ch = Z.pl.list[Z.pl.idx];
    Z.pushRecent(ch);
    load(ch);
  };

  function bindVideo() {
    var v = video();
    v.addEventListener('playing', function () {
      if (Z.pl.stallTimer) { window.clearTimeout(Z.pl.stallTimer); Z.pl.stallTimer = null; }
      message('');
    }, false);
    v.addEventListener('timeupdate', function () { if (Z.pl.open && v.currentTime > 0 && !Z.pl.panel) { Z.pl.stallTimer && (window.clearTimeout(Z.pl.stallTimer), Z.pl.stallTimer = null); if ($('pMsg').innerHTML.indexOf('Formato') < 0) { message(''); } } }, false);
    v.addEventListener('waiting', function () { if (Z.pl.open) { message('Cargando...', true); } }, false);
    v.addEventListener('error', function () {
      if (!Z.pl.open) { return; }
      var c = v.error ? v.error.code : 0;
      fail(c === 4 ? 'Formato no compatible con este televisor.' : 'Error al reproducir este canal. Prueba otro con CH+ / CH-.');
    }, false);
  }

  /* panel lateral con la lista de canales */
  function openPanel() {
    var list = Z.pl.list, h = '', i, ch, box = $('pList');
    $('pPanelTitle').innerHTML = 'Canales';
    $('pPanelCount').innerHTML = list.length;
    for (i = 0; i < list.length && i < 400; i++) {
      ch = list[i];
      h += '<div class="prow f' + (i === Z.pl.idx ? ' cur' : '') + '" tabindex="0" data-act="pswitch" data-i="' + i + '">' +
        '<span class="pn">' + esc(ch.num) + '</span><span class="plg">' + esc(Z.initials(ch.name)) + Z.logoImg(ch) + '</span><span class="pnm">' + esc(ch.name) + '</span></div>';
    }
    box.innerHTML = h;
    Z.pl.panel = true;
    Z.addClass($('pPanel'), 'on');
    Z.removeClass($('pui'), 'off');
    var cur = box.querySelectorAll('.prow')[Z.pl.idx];
    if (cur) { box.scrollTop = Math.max(0, cur.offsetTop - 120); Z.focusEl(cur); }
  }
  function closePanel() {
    Z.pl.panel = false;
    Z.removeClass($('pPanel'), 'on');
    if (document.activeElement && document.activeElement.blur) { document.activeElement.blur(); }
    showUi();
  }

  Z.playerKey = function (e, k) {
    // k: nombre lógico de la tecla
    showUi();
    if (Z.pl.panel) {
      if (k === 'back') { closePanel(); return true; }
      if (k === 'up' || k === 'down') { Z.nav(k); return true; }
      if (k === 'ok') {
        var el = document.activeElement;
        if (el && el.getAttribute('data-act') === 'pswitch') {
          Z.pl.idx = parseInt(el.getAttribute('data-i'), 10);
          Z.pl.retried = false;
          closePanel();
          Z.pushRecent(Z.pl.list[Z.pl.idx]);
          load(Z.pl.list[Z.pl.idx]);
        }
        return true;
      }
      return true;
    }
    if (k === 'back' || k === 'stop' || k === 'red') { Z.closePlayer(); return true; }
    if (k === 'left' || k === 'green') { Z.cycleAspect(); return true; }
    if (k === 'chup' || k === 'up') { Z.zap(1); return true; }
    if (k === 'chdown' || k === 'down') { Z.zap(-1); return true; }
    if (k === 'ok' || k === 'right' || k === 'blue') { openPanel(); return true; }
    if (nat() && (k === 'toggle' || k === 'pause' || k === 'play')) { Z.pl.paused = (k === 'toggle') ? !Z.pl.paused : (k === 'pause'); nat().pause({ pause: Z.pl.paused }); return true; }
    if (k === 'toggle') { if (video().paused) { video().play(); } else { video().pause(); } return true; }
    if (k === 'pause') { video().pause(); return true; }
    if (k === 'play') { video().play(); return true; }
    if (k === 'yellow') {
      var added = Z.toggleFav(Z.pl.list[Z.pl.idx].url);
      message(added ? 'Agregado a favoritos' : 'Quitado de favoritos', false);
      window.setTimeout(function () { message(''); }, 1500);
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

  Z.initPlayer = function () { Z.pl.aspect = Z.store.get('aspect', 0); applyAspect(false); bindVideo(); };
})();
