// Ejecuta código en la página del juego dentro del celular simulado: node pagina.js "código"
const { execSync } = require('child_process'), sh = c => execSync(c, { timeout: 30000 }).toString().trim();
(async () => {
  const pid = sh('adb shell pidof ar.yoel.warlordsfall'); sh(`adb forward tcp:9333 localabstract:webview_devtools_remote_${pid}`);
  const t = (await (await fetch('http://127.0.0.1:9333/json')).json()).find(x => x.type === 'page'); console.log('url', t.url);
  const w = new WebSocket(t.webSocketDebuggerUrl); setTimeout(() => { console.log('sin respuesta'); process.exit(1); }, 20000);
  w.onopen = () => w.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: { expression: process.argv[2], awaitPromise: true, returnByValue: true } }));
  w.onmessage = m => { const r = JSON.parse(m.data); if (r.id === 1) { console.log(JSON.stringify(r.result.result.value ?? r.result)); process.exit(0); } };
})().catch(e => { console.log('ERROR', e.message); process.exit(1); });
