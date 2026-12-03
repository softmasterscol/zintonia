/* Zintonia Android: copia la app web, genera el proyecto Android (si falta) y aplica los ajustes para TV.
   Uso (desde la carpeta android-tv):  node preparar.js            */
var fs = require('fs'), path = require('path'), cp = require('child_process');
var root = __dirname, app = path.resolve(root, '..'), www = path.join(root, 'www');
var isWin = process.platform === 'win32';

function rmrf(p) { if (fs.existsSync(p)) { fs.rmSync(p, { recursive: true, force: true }); } }
function copyDir(a, b) { fs.cpSync(a, b, { recursive: true, force: true }); }
function run(cmd, args) {
  var r = cp.spawnSync(cmd, args, { cwd: root, stdio: 'inherit', shell: isWin });
  if (r.status !== 0) { console.error('\n[ERROR] Falló: ' + cmd + ' ' + args.join(' ')); process.exit(1); }
}

// 1. Copiar SOLO lo que usa la app (sin pruebas, herramientas, dist...)
rmrf(www); fs.mkdirSync(www);
['index.html', 'icon80.png', 'icon130.png', 'css', 'js', 'fonts', 'img'].forEach(function (n) {
  var s = path.join(app, n);
  if (fs.statSync(s).isDirectory()) { copyDir(s, path.join(www, n)); } else { fs.copyFileSync(s, path.join(www, n)); }
});
// Lista de prueba precargada (solo APK de pruebas)
var seedSrc = path.join(root, 'seed', 'seed.js');
if (fs.existsSync(seedSrc)) { fs.copyFileSync(seedSrc, path.join(www, 'js', 'seed.js')); }
console.log('[OK] App web copiada a www/');

// 2. Dependencias
if (!fs.existsSync(path.join(root, 'node_modules', '@capacitor', 'cli'))) { run('npm', ['install']); }

// 3. Crear proyecto Android la primera vez
var res = path.join(root, 'android', 'app', 'src', 'main', 'res');
if (!fs.existsSync(path.join(root, 'android'))) { run('npx', ['cap', 'add', 'android']); }

// 4. Ajustes para TV: manifiesto, íconos, banner
fs.copyFileSync(path.join(root, 'overrides', 'AndroidManifest.xml'), path.join(root, 'android', 'app', 'src', 'main', 'AndroidManifest.xml'));
rmrf(path.join(res, 'mipmap-anydpi-v26'));
copyDir(path.join(root, 'overrides', 'res'), res);
console.log('[OK] Ajustes de Android TV aplicados');

// 4b. Reproductor nativo (ExoPlayer / Media3): código Java y dependencias
var javaDir = path.join(root, 'android', 'app', 'src', 'main', 'java', 'com', 'softmasterscol', 'zintonia');
fs.mkdirSync(javaDir, { recursive: true });
fs.readdirSync(path.join(root, 'overrides', 'java')).forEach(function (f) {
  fs.copyFileSync(path.join(root, 'overrides', 'java', f), path.join(javaDir, f));
});
var MEDIA3 = '1.8.0';
var gradleFile = path.join(root, 'android', 'app', 'build.gradle');
var gradle = fs.readFileSync(gradleFile, 'utf8');
gradle = gradle.replace(/\n\s*\/\/ zintonia-media3[\s\S]*?\/\/ fin-zintonia-media3\n/, '\n');
gradle = gradle.replace(/dependencies\s*\{/, 'dependencies {\n' +
  '    // zintonia-media3\n' +
  '    implementation "androidx.media3:media3-exoplayer:' + MEDIA3 + '"\n' +
  '    implementation "androidx.media3:media3-exoplayer-hls:' + MEDIA3 + '"\n' +
  '    implementation "androidx.media3:media3-extractor:' + MEDIA3 + '"\n' +
  '    implementation "androidx.media3:media3-ui:' + MEDIA3 + '"\n' +
  '    implementation "androidx.media3:media3-effect:' + MEDIA3 + '"\n' +
  '    // fin-zintonia-media3\n');
// Versión: el nombre sale de package.json; el código son los minutos desde 1970, así siempre sube
// (en GitHub y en el PC) y Android acepta instalar encima.
var ver = require('./package.json').version;
var vcode = Math.floor(Date.now() / 60000);
gradle = gradle.replace(/versionCode\s+\d+/, 'versionCode ' + vcode).replace(/versionName\s+"[^"]*"/, 'versionName "' + ver + '"');
// Firma: siempre la llave fija del repositorio (android-tv/firma), en GitHub y en el PC.
// Si cambia la llave, los equipos no dejan actualizar encima sin desinstalar.
gradle = gradle.replace(/\n\s*\/\/ zintonia-firma[\s\S]*?\/\/ fin-zintonia-firma\n/, '\n');
gradle = gradle.replace(/android\s*\{/, 'android {\n' +
  '    // zintonia-firma\n' +
  '    signingConfigs {\n' +
  '        debug {\n' +
  '            storeFile file("../../firma/debug.keystore")\n' +
  '            storePassword "android"\n' +
  '            keyAlias "androiddebugkey"\n' +
  '            keyPassword "android"\n' +
  '        }\n' +
  '    }\n' +
  '    // fin-zintonia-firma\n');
fs.writeFileSync(gradleFile, gradle);
console.log('[OK] Reproductor nativo agregado (Media3 ' + MEDIA3 + ', version ' + ver + ' / ' + vcode + ')');

// 5. Sincronizar la app web con el proyecto
run('npx', ['cap', 'sync', 'android']);
console.log('[OK] Proyecto Android listo');
