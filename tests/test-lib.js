/* Pruebas de la lógica base: node tests/test-lib.js */
var fs = require('fs'), path = require('path'), assert = require('assert');
global.window = global;
global.localStorage = { getItem: function () { return null; }, setItem: function () {}, removeItem: function () {} };
eval(fs.readFileSync(path.join(__dirname, '../js/lib.js'), 'utf8'));
var txt = fs.readFileSync(path.join(__dirname, '../pruebas/lista-prueba.m3u'), 'utf8');
var chs = Z.parseM3U(txt, 'l1');
assert.strictEqual(chs.length, 4);
assert.strictEqual(chs[1].group, 'Deportes, Fútbol');
assert.strictEqual(chs[3].group, 'Infantil');
assert.strictEqual(chs[0].num, '1');
Z.data.channels = chs.map(Z.index);
function names(q, g) { return Z.search(q, g).items.map(function (i) { return i.ch.name; }); }
assert.deepStrictEqual(names('futbol'), ['ESPN Fútbol Colombia']);
assert.deepStrictEqual(names('colombia espn'), ['ESPN Fútbol Colombia']);
assert.deepStrictEqual(names('noticas'), ['Canal Uno Noticias']);
assert.deepStrictEqual(names('noticias uno'), ['Canal Uno Noticias']);
assert.deepStrictEqual(names('notcias'), ['Canal Uno Noticias']);
assert.deepStrictEqual(names('infantil'), ['Caricaturas Niños']);
assert.deepStrictEqual(names('ninos'), ['Caricaturas Niños']);
assert.deepStrictEqual(names('', 'Películas'), ['Cine Acción HD']);
assert.deepStrictEqual(names('2'), ['ESPN Fútbol Colombia']);

// Opciones de conexión por canal (estilo Kodi / VLC)
var m3u2 = [
  '#EXTM3U',
  '#EXTINF:-1 tvg-chno="7" group-title="Noticias",Canal A',
  '#EXTVLCOPT:http-user-agent=VLC/3.0',
  '#EXTVLCOPT:http-referrer=http://ref.example/',
  'http://srv.example/live/a.ts',
  '#EXTINF:-1 group-title="Noticias",Canal B',
  'http://srv.example/live/b.m3u8|User-Agent=Mi%20App&Referer=http://r.example/',
  '#EXTINF:-1 user-agent="UA-Atributo",Canal C',
  'http://srv.example/c',
  '#EXTINF:-1,Canal D',
  'http://srv.example/d'
].join(String.fromCharCode(10));
var c2 = Z.parseM3U(m3u2, 'l2');
assert.strictEqual(c2.length, 4);
assert.strictEqual(c2[0].num, '7');
assert.strictEqual(c2[0].ua, 'VLC/3.0');
assert.strictEqual(c2[0].ref, 'http://ref.example/');
assert.strictEqual(c2[1].url, 'http://srv.example/live/b.m3u8');
assert.strictEqual(c2[1].ua, 'Mi App');
assert.strictEqual(c2[1].ref, 'http://r.example/');
assert.strictEqual(c2[2].ua, 'UA-Atributo');
// las opciones de un canal no se pasan al siguiente
assert.strictEqual(c2[3].ua, undefined);
assert.strictEqual(c2[3].ref, undefined);

// Reconexión: pocos intentos si nunca arrancó, muchos si ya se veía; espera creciente con tope
assert.strictEqual(Z.retryMax(false), 4);
assert.strictEqual(Z.retryMax(true), 30);
assert.strictEqual(Z.retryDelay(1), 1000);
assert.strictEqual(Z.retryDelay(3), 4000);
assert.strictEqual(Z.retryDelay(50), 10000);

// Lista que no cabe en el almacenamiento: se queda en memoria y no se pierde
var saved = {};
global.localStorage = {
  getItem: function (k) { return saved.hasOwnProperty(k) ? saved[k] : null; },
  setItem: function (k, v) { if (k.indexOf('z.ch.') === 0) { throw new Error('QuotaExceeded'); } saved[k] = v; },
  removeItem: function (k) { delete saved[k]; }
};
global.XMLHttpRequest = function () {
  var x = this;
  x.open = function () {};
  x.send = function () { x.status = 200; x.responseText = m3u2; x.onload(); };
};
var res = null;
Z.addList('Grande', 'http://srv.example/lista.m3u', function (err, n, cached) { res = { err: err, n: n, cached: cached }; });
assert.strictEqual(res.err, null);
assert.strictEqual(res.n, 4);
assert.strictEqual(res.cached, false);
assert.strictEqual(Z.data.channels.length, 4);
assert.strictEqual(Z.data.channels[0].ua, 'VLC/3.0');
assert.strictEqual(Z.data.missing.length, 0);

console.log('OK: todas las pruebas pasaron');

// Listas guardadas por las versiones 0.3.2-0.3.4 (enlace#zh=agente%0Areferer) siguen funcionando
var viejo = { url: 'http://s.com/x.m3u8#zh=' + encodeURIComponent('Mozilla/5.0 X' + String.fromCharCode(10) + 'https://a.com/') };
Z.oldOpts(viejo);
assert.strictEqual(viejo.url, 'http://s.com/x.m3u8');
assert.strictEqual(viejo.ua, 'Mozilla/5.0 X');
assert.strictEqual(viejo.ref, 'https://a.com/');
console.log('OK: compatibilidad con listas guardadas por versiones anteriores');

// Ayudas del nuevo diseño: calidad en el nombre, "visto hace..." y reloj
assert.strictEqual(Z.qualityTag('Cine Acción HD'), 'HD');
assert.strictEqual(Z.qualityTag('Gol Max FHD'), 'FHD');
assert.strictEqual(Z.qualityTag('Estrenos UHD'), '4K');
assert.strictEqual(Z.qualityTag('HDTV Noticias'), '');
assert.strictEqual(Z.qualityTag('Shadow'), '');
var ahora = new Date(2026, 11, 6, 19, 5).getTime();
assert.strictEqual(Z.since(ahora - 8 * 60000, ahora), 'hace 8 min');
assert.strictEqual(Z.since(ahora - 3 * 3600000, ahora), 'hace 3 h');
assert.strictEqual(Z.since(ahora - 30 * 3600000, ahora), 'ayer');
var reloj = Z.clock(new Date(2026, 11, 6, 19, 5));
assert.strictEqual(reloj.time, '7:05');
assert.strictEqual(reloj.ampm, 'p. m.');
assert.strictEqual(reloj.date, 'dom, 6 dic');
assert.strictEqual(Z.clock(new Date(2026, 11, 7, 0, 30)).time, '12:30');
console.log('OK: ayudas del diseño (calidad, tiempo y reloj)');
