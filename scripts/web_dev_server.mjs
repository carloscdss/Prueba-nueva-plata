import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PUBLIC_DIR = path.resolve(__dirname, '../public');
const PORT = Number(process.env.PORT || 8088);
const GEMINI_API_KEY = process.env.GEMINI_API_KEY || '';
const GEMINI_MODEL = process.env.GEMINI_MODEL || 'gemini-2.5-flash';

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.woff2': 'font/woff2',
};

function sendJson(res, status, data) {
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
  });
  res.end(JSON.stringify(data));
}

async function handleAiChat(req, res) {
  let body = '';
  for await (const chunk of req) {
    body += chunk;
    if (body.length > 20 * 1024 * 1024) {
      return sendJson(res, 413, { error: 'La solicitud supera 20 MB.' });
    }
  }
  let payload;
  try {
    payload = JSON.parse(body || '{}');
  } catch {
    return sendJson(res, 400, { error: 'JSON inválido en /api/ai/chat.' });
  }

  if (!GEMINI_API_KEY) {
    return sendJson(res, 503, {
      error: 'GEMINI_API_KEY no configurada en el servidor proxy. Configura GEMINI_API_KEY en el entorno del servidor para usar Gemini en web.',
    });
  }

  const parts = [];
  if (payload.contextHeader) {
    parts.push({ text: String(payload.contextHeader) });
  }
  if (Array.isArray(payload.pdfs)) {
    for (const pdf of payload.pdfs) {
      if (pdf?.base64) {
        parts.push({
          inlineData: {
            mimeType: 'application/pdf',
            data: pdf.base64,
          },
        });
      }
    }
  }
  parts.push({ text: String(payload.prompt || '') });

  const contents = [];
  if (Array.isArray(payload.history)) {
    for (const item of payload.history.slice(-12)) {
      contents.push({
        role: item.role === 'model' ? 'model' : 'user',
        parts: [{ text: String(item.text || '') }],
      });
    }
  }
  contents.push({ role: 'user', parts });

  const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(GEMINI_MODEL)}:generateContent?key=${encodeURIComponent(GEMINI_API_KEY)}`;
  try {
    const resp = await fetch(endpoint, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: String(payload.systemPrompt || '') }] },
        contents,
        generationConfig: {
          maxOutputTokens: payload.deepThinking ? 1600 : 800,
          temperature: 0.25,
        },
      }),
    });
    const json = await resp.json();
    if (!resp.ok) {
      return sendJson(res, resp.status, {
        error: json?.error?.message || `Error HTTP ${resp.status} de Gemini`,
      });
    }
    const answer = (json?.candidates?.[0]?.content?.parts || [])
      .map((p) => p.text || '')
      .join('\n')
      .trim();
    return sendJson(res, 200, { text: answer || 'Sin respuesta del modelo.', model: GEMINI_MODEL });
  } catch (err) {
    return sendJson(res, 502, { error: `Error conectando con Gemini: ${err.message}` });
  }
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);

  if (req.method === 'POST' && url.pathname === '/api/ai/chat') {
    return handleAiChat(req, res);
  }
  if (req.method === 'GET' && url.pathname === '/health') {
    return sendJson(res, 200, { status: 'ok', mode: 'pwa-server', aiConfigured: Boolean(GEMINI_API_KEY) });
  }

  let relPath = decodeURIComponent(url.pathname);
  if (relPath === '/') relPath = '/index.html';
  const safePath = path.normalize(path.join(PUBLIC_DIR, relPath));
  if (!safePath.startsWith(PUBLIC_DIR)) {
    res.writeHead(403);
    return res.end('Acceso denegado');
  }

  fs.stat(safePath, (err, stats) => {
    if (err || !stats.isFile()) {
      res.writeHead(404);
      return res.end('No encontrado');
    }
    const ext = path.extname(safePath).toLowerCase();
    res.writeHead(200, {
      'Content-Type': MIME_TYPES[ext] || 'application/octet-stream',
    });
    fs.createReadStream(safePath).pipe(res);
  });
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`DTI Twin 3D PWA escuchando en http://localhost:${PORT}`);
});
