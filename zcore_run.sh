#!/bin/sh
# Z-CORE Audio Sync Hub - Zero-Trust Standalone Launcher (Zero Dependency)

set -e

PORT=8080
HTML_FILE="zcore_hub.html"

echo "[Z-CORE] Génération de l'interface HTML5 autonome..."

cat << 'HTML_EOF' > "$HTML_FILE"
<!DOCTYPE html>
<html lang="fr">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Z-CORE // Audio Sync Hub (Zero-Trust)</title>
<style>
  :root {
    --bg: #0b0e14;
    --surface: #151a23;
    --primary: #00e5ff;
    --accent: #ff2a6d;
    --text: #e2e8f0;
    --muted: #64748b;
    --border: #232b3a;
  }
  * { box-sizing: border-box; font-family: system-ui, -apple-system, sans-serif; }
  body { background: var(--bg); color: var(--text); margin: 0; padding: 20px; display: flex; flex-direction: column; align-items: center; }
  .container { width: 100%; max-width: 800px; display: flex; flex-direction: column; gap: 16px; }
  header { display: flex; justify-content: space-between; align-items: center; border-bottom: 1px solid var(--border); padding-bottom: 12px; }
  h1 { margin: 0; font-size: 1.4rem; color: var(--primary); letter-spacing: 1px; }
  .badge { background: rgba(0, 229, 255, 0.1); border: 1px solid var(--primary); color: var(--primary); padding: 4px 10px; border-radius: 12px; font-size: 0.75rem; font-weight: bold; }
  .card { background: var(--surface); border: 1px solid var(--border); border-radius: 12px; padding: 16px; }
  .card h2 { margin-top: 0; font-size: 1rem; color: var(--muted); text-transform: uppercase; letter-spacing: 0.5px; }
  canvas { width: 100%; height: 100px; background: #07090d; border-radius: 8px; border: 1px solid var(--border); display: block; margin-bottom: 12px; }
  .controls { display: flex; gap: 10px; flex-wrap: wrap; }
  button { background: var(--border); color: var(--text); border: 1px solid #334155; padding: 10px 16px; border-radius: 8px; cursor: pointer; font-weight: 600; transition: 0.2s; }
  button:hover:not(:disabled) { border-color: var(--primary); color: var(--primary); }
  button.rec { background: rgba(255, 42, 109, 0.15); border-color: var(--accent); color: var(--accent); }
  button:disabled { opacity: 0.4; cursor: not-allowed; }
  .log-list { list-style: none; padding: 0; margin: 0; display: flex; flex-direction: column; gap: 8px; }
  .log-item { background: #0d1117; border: 1px solid var(--border); padding: 10px; border-radius: 8px; display: flex; justify-content: space-between; align-items: center; font-size: 0.85rem; }
  .hash { font-family: monospace; color: var(--muted); font-size: 0.75rem; }
  a.dl { color: var(--primary); text-decoration: none; font-weight: bold; margin-left: 10px; }
  textarea { width: 100%; background: #07090d; color: #10b981; border: 1px solid var(--border); border-radius: 8px; padding: 10px; font-family: monospace; font-size: 0.85rem; resize: vertical; }
</style>
</head>
<body>
<div class="container">
  <header>
    <h1>Z-CORE // AUDIO SYNC HUB</h1>
    <span class="badge">ZERO-TRUST • 100% LOCAL</span>
  </header>

  <div class="card">
    <h2>1. Capture Audio & Visualiseur Temps Réel</h2>
    <canvas id="visualizer" width="760" height="100"></canvas>
    <div class="controls">
      <button id="btnStart" class="rec">● Démarrer Capture</button>
      <button id="btnStop" disabled>■ Arrêter & Auditer (SHA-256)</button>
    </div>
  </div>

  <div class="card">
    <h2>2. Coffre Local & Vérification d'Intégrité (WebCrypto)</h2>
    <ul id="recordingsList" class="log-list">
      <li class="log-item" style="color: var(--muted);">Aucune capture en mémoire. Démarrez un enregistrement.</li>
    </ul>
  </div>

  <div class="card">
    <h2>3. Générateur de Macro Shell / Termux</h2>
    <textarea id="macroBox" rows="3" readonly># Sélectionnez ou enregistrez un fichier pour générer la commande d'audit FFmpeg / SHA-256...</textarea>
  </div>
</div>

<script>
let mediaRecorder, audioCtx, analyser, dataArray, animId;
let chunks = [];
const canvas = document.getElementById('visualizer');
const ctx = canvas.getContext('2d');
const btnStart = document.getElementById('btnStart');
const btnStop = document.getElementById('btnStop');
const list = document.getElementById('recordingsList');
const macroBox = document.getElementById('macroBox');

function drawIdle() {
  ctx.fillStyle = '#07090d';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.strokeStyle = '#1e293b';
  ctx.beginPath();
  ctx.moveTo(0, canvas.height / 2);
  ctx.lineTo(canvas.width, canvas.height / 2);
  ctx.stroke();
}
drawIdle();

function drawWave() {
  animId = requestAnimationFrame(drawWave);
  analyser.getByteTimeDomainData(dataArray);
  ctx.fillStyle = '#07090d';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.lineWidth = 2;
  ctx.strokeStyle = '#00e5ff';
  ctx.beginPath();
  const sliceWidth = canvas.width / dataArray.length;
  let x = 0;
  for (let i = 0; i < dataArray.length; i++) {
    const v = dataArray[i] / 128.0;
    const y = (v * canvas.height) / 2;
    if (i === 0) ctx.moveTo(x, y);
    else ctx.lineTo(x, y);
    x += sliceWidth;
  }
  ctx.lineTo(canvas.width, canvas.height / 2);
  ctx.stroke();
}

async function computeSHA256(blob) {
  const buffer = await blob.arrayBuffer();
  const hashBuffer = await crypto.subtle.digest('SHA-256', buffer);
  return Array.from(new Uint8Array(hashBuffer)).map(b => b.toString(16).padStart(2, '0')).join('');
}

btnStart.onclick = async () => {
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    audioCtx = new (window.AudioContext || window.webkitAudioContext)();
    const source = audioCtx.createMediaStreamSource(stream);
    analyser = audioCtx.createAnalyser();
    analyser.fftSize = 1024;
    dataArray = new Uint8Array(analyser.frequencyBinCount);
    source.connect(analyser);

    mediaRecorder = new MediaRecorder(stream);
    chunks = [];
    mediaRecorder.ondataavailable = e => chunks.push(e.data);
    mediaRecorder.onstop = async () => {
      cancelAnimationFrame(animId);
      drawIdle();
      stream.getTracks().forEach(t => t.stop());
      const blob = new Blob(chunks, { type: 'audio/webm' });
      const url = URL.createObjectURL(blob);
      const hash = await computeSHA256(blob);
      const filename = `ZCORE_${Date.now()}.webm`;

      if (list.children[0]?.textContent.includes('Aucune capture')) list.innerHTML = '';
      const li = document.createElement('li');
      li.className = 'log-item';
      li.innerHTML = `
        <div>
          <strong>${filename}</strong> (${(blob.size / 1024).toFixed(1)} KB)<br>
          <span class="hash">SHA-256: ${hash}</span>
        </div>
        <div>
          <audio controls src="${url}" style="height:28px; vertical-align:middle;"></audio>
          <a class="dl" href="${url}" download="${filename}">↓ Sauver</a>
        </div>
      `;
      list.prepend(li);
      macroBox.value = `# Macro Termux / Shell Zero-Trust\nsha256sum "${filename}" | grep "${hash}" && ffmpeg -i "${filename}" -af loudnorm=I=-16:TP=-1.5:LRA=11 "${filename}.wav"`;
    };

    mediaRecorder.start();
    drawWave();
    btnStart.disabled = true;
    btnStop.disabled = false;
  } catch (err) {
    alert("Accès micro refusé ou indisponible (HTTPS/localhost requis) : " + err.message);
  }
};

btnStop.onclick = () => {
  mediaRecorder.stop();
  btnStart.disabled = false;
  btnStop.disabled = true;
};
</script>
</body>
</html>
HTML_EOF

echo "[Z-CORE] Fichier $HTML_FILE prêt."

# Détection automatique de l'exécutable Python standard (zéro dépendance)
PY_BIN=""
if command -v python3 >/dev/null 2>&1; then
  PY_BIN="python3"
elif command -v python >/dev/null 2>&1; then
  PY_BIN="python"
else
  echo "[ERREUR] Aucun binaire Python trouvé. Ouverture directe du fichier..."
  command -v termux-open-url >/dev/null 2>&1 && termux-open-url "$HTML_FILE" || xdg-open "$HTML_FILE" 2>/dev/null || open "$HTML_FILE" 2>/dev/null
  exit 1
fi

URL="http://127.0.0.1:$PORT/$HTML_FILE"
echo "[Z-CORE] Démarrage du serveur local isolé sur $URL (Ctrl+C pour arrêter)"

# Ouverture automatique dans le navigateur selon l'OS / Termux
(
  sleep 1
  if command -v termux-open-url >/dev/null 2>&1; then
    termux-open-url "$URL"
  elif command -v xdg-open >/dev/null 2>&1; then
    xdg-open "$URL" >/dev/null 2>&1
  elif command -v open >/dev/null 2>&1; then
    open "$URL"
  fi
) &

# Lancement du serveur HTTP natif lié strictement à 127.0.0.1 (Zero-Trust réseau)
exec "$PY_BIN" -m http.server "$PORT" --bind 127.0.0.1
