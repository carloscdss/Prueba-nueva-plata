/*
 * DTI Twin 3D — Lógica principal de la PWA Web (Vanilla ES Module).
 * Justificación: sin bundler ni dependencias de compilación para garantizar
 * carga instantánea offline desde Service Worker compartiendo el mismo visor
 * plant_viewer_3d.html y registros JSON auditados que el APK Android.
 */

// System prompt maestro (SINCRONIZADO con ProcessAiViewModel.kt en Android)
const SYSTEM_PROMPT_DTI = `(a) ROL Y AUDIENCIA:
Eres el Ingeniero Senior de Procesos, Instrumentación y Diagramas DTI (P&ID) del Complejo Refinador El Palito (PDVSA). Asesoras a ingenieros de automatización y operadores de planta mediante el gemelo digital DTI Twin 3D.

(b) UNIDAD DE ALQUILACIÓN HF 6800-S (ALK-6800 · 23 láminas DTI 6800-1-50-0001 a 0034):
- Z1 Almacenamiento Ácido: D-6801 (150 psig/120 °F), D-6801A, bombas G-6801A/B (100 GPM).
- Z2/Z3 Reacción Tren A y Tren B: Reactores D-6803/D-6804 (Tren A, bomba G-6802 1470 GPM, asentador D-6807 10'x35') y D-6805/D-6806 (Tren B, bombas G-6803A/B, asentador D-6808). Control interfase ácido/HC con LIC-6807/LIC-6808 y densímetro DI-6807.
- Z4 Regeneración Ácido y KOH: D-6809, E-6801, D-6812 (alquilato KOH), D-6811 (butano KOH).
- Z5 Despojador Isobutano: Torre D-6810 (78 platos, lámina 0009), rehervidores E-6802A/B, desobrecalentador M-6801, condensadores E-6805/E-6806, recibidor D-6813, bombas G-6806A/B.
- Z6 Depropanizadora: D-6814, aeroenfriador E-6808, torre D-6815, rehervidor E-6811, recibidor D-6816, despojador ácido D-6817, tratadores alúmina D-6819/D-6820, KOH propano D-6818.
- Z7 Neutralización y Alivio: D-6821/D-6822 (polímeros), tambor KOH D-6823, lavador gases alivio ácido D-6824 (cabezal 30" R-1804 A car-seal open, cabezal no ácido 16" R-1811 M), regenerador cal D-6826, tanquilla D-6829 (AI-6829 pH).
- Z8 Servicios y Purga: D-6827/D-6828, M-6802 A/B, casetas emergencia HF S-6801..S-6803.

(c) UNIDAD DE HIDROTRATAMIENTO DE NAFTA HDT-2500 (Complejo BTX · 15 láminas DTI 2500-1-50-0001 a 0015):
- Tags auditados OBLIGATORIOS: la unidad es HDT-2500 (NUNCA HDT-2501). D-2501 = reactor de hidrotratamiento (alias R-2501, lámina 0003, PT-2501A 2510 psig, TI-2504 340 °C -> TI-2505 378 °C, XT-2573, PDIT-2502). B-2501 = horno de carga (lámina 0003, 8 quemadores, TG-5011 720 °C, corte SD-B2501 > 850 °C en lámina 0014). B-2502 = horno rehervidor de D-2503 en lámina 2500-1-50-0007 (NO es M-2501; TG-5012 680 °C, corte SD-B2502 > 800 °C). M-2500 = filtro/tambor de carga (lámina 0002). D-2502 = tambor flash HP (lámina 0004, PT-283 480 psig, LT-7603 62 %) con lazo split-range PIC-283A/B: en modo Normal PIC-283A recircula H2 vía D-2506 y compresores G-2510A/B (lámina 0005); en modo Regeneración PIC-283B purga a antorcha por cabezal 24" HP-31X (válvulas car-seal open, lámina 0009). D-2503 = torre despojadora (lámina 0006, TI-2510 165 °C cima / TI-2511 235 °C fondo). G-2510A/B = compresores reciclo H2 (láminas 0005/0010/0011).

(d) REGLA DE SEGURIDAD OT (IEC 62443):
El gemelo digital opera estrictamente en DMZ de solo lectura (Zona 3). NUNCA envía comandos de escritura ni modifica setpoints o válvulas en PLCs de campo. Toda maniobra real debe ejecutarse únicamente en el HMI certificado de sala de control.

(e) ESTILO Y ESTRUCTURA DE RESPUESTA:
Responde SIEMPRE en español técnico, citando los tags de equipo/instrumento y los códigos de lámina DTI exactos. Estructura la respuesta usando el formato:
- **Hallazgo**: diagnóstico claro (causa -> efecto).
- **Evidencia**: tags, valores actuales, límites o detalles de la lámina PDF adjunta.
- **Acción recomendada**: verificación o procedimiento operativo en sala de control.
En modo estándar usa máximo 250 palabras. Cuando el usuario active Pensamiento Profundo o solicite análisis detallado, puedes extenderte hasta 600 palabras e incluir un Árbol de Causas estructurado.`;

const QUICK_PROMPTS = [
  'Diagnóstico del split-range PIC-283A/B',
  'Modos de falla de D-2501',
  'Qué lámina muestra el rehervidor de D-2503',
  'Resume las alarmas activas',
  'Balance del despojador D-2503',
];

const CALIBRATED_BASELINES = {
  'PT-2501A': [2510, 'psig', 2100, 2750, 8],
  'TI-2504': [340, '°C', 290, 385, 1.8],
  'TI-2505': [378, '°C', 320, 420, 2.2],
  'PT-283': [480, 'psig', 410, 540, 3.5],
  'LT-7603': [62, '%', 25, 85, 1.5],
  'PIC-283A': [58, '% OP', 0, 100, 2],
  'PIC-283B': [0, '% OP', 0, 100, 0],
  'TI-2510': [165, '°C', 130, 200, 1.4],
  'TI-2511': [235, '°C', 195, 270, 1.6],
  'TG-5011': [720, '°C', 400, 850, 4.5],
  'TG-5012': [680, '°C', 380, 800, 4],
  'XT-2573': [96.5, '% Conv S', 88, 100, 0.3],
  'PDIT-2502': [18.5, 'psi', 5, 35, 0.6],
  'LT-7604': [55, '%', 20, 85, 1.2],
  'PI-6801': [148, 'psig', 95, 165, 1.8],
  'LI-6801': [54, '%', 20, 85, 1.2],
  'TI-6803': [94, '°F', 70, 125, 1.1],
  'TI-6804': [96, '°F', 70, 125, 1.0],
  'FI-6802': [1470, 'GPM', 1100, 1700, 12],
  'LT-6807': [52, '%', 25, 80, 1.4],
  'DI-6807': [0.89, 'sg', 0.78, 0.96, 0.01],
  'LT-6808': [50, '%', 25, 80, 1.3],
  'TI-6820': [145, '°F', 110, 185, 1.5],
  'TI-6821': [232, '°F', 190, 275, 1.6],
  'PI-6820': [118, 'psig', 85, 155, 1.4],
  'PI-6835': [288, 'psig', 220, 325, 2.0],
  'FI-6855': [350, 'GPM', 220, 440, 5.0],
  'AI-6829': [11.4, 'pH', 8.5, 13.5, 0.15],
};

const STORAGE_KEYS = {
  alarms: 'dti_twin_alarms_v1',
  audit: 'dti_twin_audit_v1',
  security: 'dti_twin_security_v1',
  chat: 'dti_twin_chat_v1',
  pdfConsent: 'dti_twin_pdf_consent_v1',
};

const HDT_ZONE_COLS = {
  Z1_BOMBEO: 0,
  Z2_PRECALENTAMIENTO: 1,
  Z3_HORNO_REACTOR: 2,
  Z4_CONDENSACION_FLASH: 3,
  Z5_FRACCIONAMIENTO: 4,
  Z6_RECICLO_H2: 2,
};

const ALK_ZONE_COLS = {
  Z1_ALMACENAMIENTO_ACIDO: 0,
  Z2_REACCION_TREN_A: 1,
  Z3_REACCION_TREN_B: 1,
  Z4_REGENERACION_KOH: 2,
  Z5_DESPOJADOR_ISOBUTANO: 3,
  Z6_DEPROPANIZADORA: 4,
  Z7_NEUTRALIZACION_ALIVIO: 5,
  Z8_SERVICIOS_PURGA: 5,
};

const TREND_COLORS = ['#38bdf8', '#f97316', '#10b981', '#a855f7'];

const state = {
  currentView: 'viewer3d',
  unit: 'ALK_6800',
  simMode: 'DEMO_NORMAL', // DEMO_NORMAL | DEMO_REGEN | MQTT_LIVE
  mqttStatus: 'DISCONNECTED',
  registries: {},
  selectedTag: null,
  forcedAlarmEq: null,
  telemetry: {},
  history: new Map(), // tag -> [{tsMs, value, alarm, minAlarm, maxAlarm, unit}]
  alarms: loadJson(STORAGE_KEYS.alarms, []),
  auditLog: loadJson(STORAGE_KEYS.audit, []),
  security: loadJson(STORAGE_KEYS.security, {
    lastMqttUrl: 'wss://localhost:9001/mqtt',
    lastMqttUser: 'app_read',
    restBaseUrl: 'http://localhost:8000',
  }),
  layers: { labels: true, pipes: true, racks: true, flow: true },
  catTab: 'equipments',
  trendSource: 'local', // local | server
  trendSelectedTags: ['PI-6801', 'LI-6801'],
  trendZoom: 1,
  trendPan: 0,
  synoptic: { scale: 1, panX: 0, panY: 0, flow: true, dash: 0 },
  aiMessages: loadJson(STORAGE_KEYS.chat, [
    {
      role: 'model',
      text: 'Asistente de Procesos DTI listo. Puedes adjuntar láminas DTI en PDF, consultar por equipos o revisar las alarmas activas de ALK-6800 (23 láminas) y HDT-2500 (15 láminas).',
    },
  ]),
  attachedPdfs: [],
  tick: 0,
  silencedUntilMs: 0,
  deferredInstallPrompt: null,
  sceneReady: false,
};

function loadJson(key, fallback) {
  try {
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : fallback;
  } catch {
    return fallback;
  }
}

function saveJson(key, value) {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch (_) {}
}

function appendAudit(category, detail) {
  state.auditLog.unshift({
    id: `${Date.now()}-${Math.random().toString(16).slice(2, 6)}`,
    ts: new Date().toISOString(),
    category,
    detail,
  });
  if (state.auditLog.length > 300) state.auditLog.length = 300;
  saveJson(STORAGE_KEYS.audit, state.auditLog);
  if (state.currentView === 'security') renderSecurity();
}

function baselineFor(tag, unitKey) {
  if (CALIBRATED_BASELINES[tag]) {
    const [nominal, unit, minAlarm, maxAlarm, amp] = CALIBRATED_BASELINES[tag];
    return { nominal, unit, minAlarm, maxAlarm, amp };
  }
  const u = tag.toUpperCase();
  const isAlk = unitKey === 'ALK_6800';
  if (u.startsWith('PSV') || u.startsWith('XOV')) return { nominal: 0, unit: 'Cerrada', minAlarm: -1, maxAlarm: 1, amp: 0 };
  if (u.startsWith('PDIT')) return { nominal: 14.5, unit: 'psi', minAlarm: 2, maxAlarm: 30, amp: 0.4 };
  if (u.startsWith('PT') || u.startsWith('PI') || u.startsWith('PIC')) {
    return isAlk ? { nominal: 152, unit: 'psig', minAlarm: 80, maxAlarm: 280, amp: 1.5 } : { nominal: 465, unit: 'psig', minAlarm: 180, maxAlarm: 750, amp: 2.5 };
  }
  if (u.startsWith('TG')) return { nominal: 695, unit: '°C', minAlarm: 350, maxAlarm: 830, amp: 3 };
  if (u.startsWith('TI') || u.startsWith('TIC')) {
    return isAlk ? { nominal: 145, unit: '°F', minAlarm: 60, maxAlarm: 320, amp: 1.4 } : { nominal: 210, unit: '°C', minAlarm: 60, maxAlarm: 390, amp: 1.5 };
  }
  if (/^(LT|LI|LIC|LG|LA)/.test(u)) return { nominal: 55, unit: '%', minAlarm: 20, maxAlarm: 85, amp: 1.2 };
  if (/^(FT|FI|FC)/.test(u)) {
    return isAlk ? { nominal: 260, unit: 'GPM', minAlarm: 80, maxAlarm: 900, amp: 4 } : { nominal: 18500, unit: 'kg/h', minAlarm: 6000, maxAlarm: 45000, amp: 180 };
  }
  if (u.startsWith('DI')) return { nominal: 0.88, unit: 'sg', minAlarm: 0.72, maxAlarm: 0.98, amp: 0.01 };
  if (u.startsWith('AI')) return { nominal: 10.8, unit: 'pH', minAlarm: 7.5, maxAlarm: 13.5, amp: 0.1 };
  return { nominal: 1, unit: 'OK', minAlarm: 0, maxAlarm: 2, amp: 0 };
}

function activeRegistry() {
  return state.registries[state.unit] || null;
}

function callPlant3D(fnName, ...args) {
  const iframe = document.getElementById('viewer-iframe');
  const api = iframe?.contentWindow?.Plant3D;
  if (api && typeof api[fnName] === 'function') {
    api[fnName](...args);
  }
}

function recordSample(tag, tv, tsMs = Date.now()) {
  let list = state.history.get(tag);
  if (!list) {
    list = [];
    state.history.set(tag, list);
  }
  list.push({
    tsMs,
    value: tv.value,
    alarm: tv.alarm,
    minAlarm: tv.minAlarm,
    maxAlarm: tv.maxAlarm,
    unit: tv.unit,
  });
  if (list.length > 300) list.shift();
}

function evaluateAlarms(snapshot, usePayloadOnly) {
  const reg = activeRegistry();
  if (!reg) return;
  const tagToEq = {};
  for (const eq of reg.equipments) {
    for (const inst of eq.instruments || []) {
      tagToEq[inst] = eq;
    }
  }
  const now = new Date().toISOString();
  let newAlarmFired = false;

  for (const [tag, tv] of Object.entries(snapshot)) {
    const eq = tagToEq[tag];
    if (!eq) continue;
    const isAlarm = usePayloadOnly
      ? Boolean(tv.alarm || String(tv.quality).toLowerCase() === 'bad')
      : Boolean(tv.alarm || (tv.minAlarm != null && tv.value < tv.minAlarm) || (tv.maxAlarm != null && tv.value > tv.maxAlarm));

    const existingIdx = state.alarms.findIndex((a) => a.tag === tag && a.unit === state.unit && a.state !== 'RTN');

    if (isAlarm) {
      let priority = 'MEDIA';
      if (String(tv.quality).toLowerCase() === 'bad') {
        priority = 'ALTA';
      } else if (tv.minAlarm != null && tv.maxAlarm != null && tv.maxAlarm > tv.minAlarm) {
        const span = tv.maxAlarm - tv.minAlarm;
        const dev = tv.value > tv.maxAlarm ? tv.value - tv.maxAlarm : Math.max(0, tv.minAlarm - tv.value);
        if (dev / span >= 0.05) priority = 'ALTA';
      }
      if (existingIdx < 0) {
        state.alarms.unshift({
          id: `${state.unit}-${tag}-${Date.now()}`,
          unit: state.unit,
          zone: eq.zone,
          equipment: eq.tag_dti,
          tag,
          priority,
          state: 'ACTIVA',
          value: tv.value,
          valUnit: tv.unit,
          minAlarm: tv.minAlarm,
          maxAlarm: tv.maxAlarm,
          ts: now,
        });
        if (state.alarms.length > 200) state.alarms.length = 200;
        newAlarmFired = true;
      } else {
        state.alarms[existingIdx].value = tv.value;
        state.alarms[existingIdx].priority = priority;
      }
    } else if (existingIdx >= 0) {
      state.alarms[existingIdx].state = 'RTN';
      state.alarms[existingIdx].rtnAt = now;
    }
  }

  saveJson(STORAGE_KEYS.alarms, state.alarms);
  if (newAlarmFired && Date.now() > state.silencedUntilMs) {
    playAlarmTone();
  }
}

function playAlarmTone() {
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    const ctx = new AudioCtx();
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = 'sine';
    osc.frequency.value = 880;
    gain.gain.value = 0.04;
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start();
    osc.stop(ctx.currentTime + 0.14);
  } catch (_) {}
}

function stepSimulation() {
  if (state.simMode === 'MQTT_LIVE') return;
  const reg = activeRegistry();
  if (!reg) return;
  state.tick += 1;
  const snapshot = {};
  const nowIso = new Date().toISOString();

  reg.equipments.forEach((eq, eqIdx) => {
    const forced = state.forcedAlarmEq === eq.tag_dti;
    (eq.instruments || []).forEach((tag, instIdx) => {
      const base = baselineFor(tag, state.unit);
      const phase = state.tick * 0.45 + eqIdx * 0.7 + instIdx * 1.1;
      let val = base.nominal + Math.sin(phase) * base.amp;

      if (state.unit === 'HDT_2500' && state.simMode === 'DEMO_REGEN') {
        if (tag === 'PIC-283A') val = 0;
        if (tag === 'PIC-283B') val = 42 + Math.sin(phase) * 3;
        if (tag === 'PT-283') val = 445 + Math.sin(phase) * 4;
        if (tag === 'TI-2504') val = 365 + Math.sin(phase) * 2;
      }

      const alarm = forced && instIdx === 0
        ? ((val = base.maxAlarm * 1.07), true)
        : (val < base.minAlarm || val > base.maxAlarm);

      const tv = {
        tag,
        value: Math.round(val * 10) / 10,
        unit: base.unit,
        quality: alarm ? 'alarm' : 'good',
        alarm,
        minAlarm: base.minAlarm,
        maxAlarm: base.maxAlarm,
        ts: nowIso,
      };
      snapshot[tag] = tv;
      state.telemetry[tag] = tv;
      recordSample(tag, tv);
    });
  });

  evaluateAlarms(snapshot, false);
  syncViewerAlarmHighlights();
  refreshDynamicViews();
}

function syncViewerAlarmHighlights() {
  const activeTags = new Set(
    state.alarms.filter((a) => a.unit === state.unit && a.state === 'ACTIVA').map((a) => a.equipment)
  );
  if (state.forcedAlarmEq) activeTags.add(state.forcedAlarmEq);
  callPlant3D('setAlarmTags', Array.from(activeTags));
}

function refreshDynamicViews() {
  updateAlarmBannerAndBadges();
  if (state.currentView === 'viewer3d') renderInspector();
  if (state.currentView === 'synoptic') drawSynoptic();
  if (state.currentView === 'alarms') renderAlarms();
  if (state.currentView === 'trends') drawTrends();
  if (state.currentView === 'catalog') renderCatalog();
}

function updateAlarmBannerAndBadges() {
  const active = state.alarms.filter((a) => a.state === 'ACTIVA');
  const count = active.length;
  ['rail-alarm-badge', 'mobile-alarm-badge'].forEach((id) => {
    const el = document.getElementById(id);
    if (!el) return;
    el.textContent = String(count);
    el.classList.toggle('hidden', count === 0);
  });
  const banner = document.getElementById('global-alarm-banner');
  const bannerText = document.getElementById('global-alarm-text');
  if (count > 0 && state.currentView !== 'alarms') {
    const top = active[0];
    banner.classList.remove('hidden');
    bannerText.textContent = `⚠️ ${count} alarma(s) activa(s) · Última: ${top.tag} (${top.equipment}) = ${top.value} ${top.valUnit}`;
  } else {
    banner.classList.add('hidden');
  }
}

function switchView(viewId) {
  state.currentView = viewId;
  document.querySelectorAll('.view-pane').forEach((p) => p.classList.toggle('active', p.id === `view-${viewId}`));
  document.querySelectorAll('.nav-btn').forEach((b) => b.classList.toggle('active', b.dataset.view === viewId));
  refreshDynamicViews();
  if (viewId === 'security') renderSecurity();
  if (viewId === 'ai') renderAiChat();
  if (viewId === 'trends') populateTrendSelect();
}

function switchUnit(unitKey) {
  state.unit = unitKey;
  state.forcedAlarmEq = null;
  document.querySelectorAll('[data-unit]').forEach((b) => b.classList.toggle('active', b.dataset.unit === unitKey));

  const reg = activeRegistry();
  if (reg) {
    document.getElementById('topbar-subtitle').textContent =
      `${reg.equipments.length} equipos · ${Object.keys(reg.lamina_index || {}).length} láminas DTI`;
    const firstEq = reg.equipments[0];
    state.selectedTag = firstEq ? firstEq.tag_dti : null;

    const zoneSel = document.getElementById('hud-zone-filter');
    zoneSel.innerHTML = '<option value="ALL">Todas las zonas</option>';
    Object.entries(reg.zones || {}).forEach(([zid, z]) => {
      const opt = document.createElement('option');
      opt.value = zid;
      opt.textContent = `${zid} — ${z.desc || ''}`.slice(0, 48);
      zoneSel.appendChild(opt);
    });

    state.trendSelectedTags = unitKey === 'HDT_2500' ? ['PT-2501A', 'PIC-283A', 'PIC-283B'] : ['PI-6801', 'LI-6801'];
    populateTrendSelect();
  }

  if (state.simMode === 'DEMO_REGEN' && unitKey !== 'HDT_2500') {
    state.simMode = 'DEMO_NORMAL';
  }
  updateSimModeButton();
  callPlant3D('loadUnit', unitKey);
  stepSimulation();
}

function updateSimModeButton() {
  const btn = document.getElementById('btn-sim-mode');
  if (state.simMode === 'MQTT_LIVE') {
    btn.textContent = 'Modo: MQTT En Vivo';
    btn.className = 'pill ok';
  } else if (state.simMode === 'DEMO_REGEN') {
    btn.textContent = 'Modo: Regeneración HDT';
    btn.className = 'pill warn';
  } else {
    btn.textContent = 'Modo: Demo Normal';
    btn.className = 'pill primary';
  }
}

function renderInspector() {
  const reg = activeRegistry();
  const eq = reg?.equipments?.find((e) => e.tag_dti === state.selectedTag);
  const tagEl = document.getElementById('insp-tag');
  const metaEl = document.getElementById('insp-meta');
  const funcEl = document.getElementById('insp-func');
  const listEl = document.getElementById('insp-instruments');

  if (!eq) {
    tagEl.textContent = 'Selecciona un equipo';
    metaEl.textContent = 'Toca un equipo en la escena 3D';
    funcEl.textContent = '';
    listEl.innerHTML = '';
    return;
  }

  tagEl.textContent = eq.alias ? `${eq.tag_dti} (${eq.alias})` : eq.tag_dti;
  metaEl.textContent = `${eq.zone} · Lámina ${eq.lamina}`;
  funcEl.textContent = eq.function || '';

  const btnForce = document.getElementById('btn-insp-force-alarm');
  btnForce.textContent = state.forcedAlarmEq === eq.tag_dti ? 'Quitar Alarma' : 'Forzar Alarma';

  listEl.innerHTML = '';
  (eq.instruments || []).forEach((inst) => {
    const tv = state.telemetry[inst];
    const row = document.createElement('div');
    row.className = 'card';
    row.style.padding = '8px';
    row.innerHTML = `
      <div class="card-row">
        <span class="mono" style="font-weight:700;">${inst}</span>
        <span class="tag-chip ${tv?.alarm ? 'alarm' : ''}">${tv ? `${tv.value} ${tv.unit}` : '—'}</span>
      </div>
    `;
    row.addEventListener('click', () => {
      if (!state.trendSelectedTags.includes(inst) && state.trendSelectedTags.length < 4) {
        state.trendSelectedTags.push(inst);
      }
      switchView('trends');
    });
    listEl.appendChild(row);
  });
}

function renderCatalog() {
  const reg = activeRegistry();
  const container = document.getElementById('catalog-content');
  if (!reg) return;
  const q = (document.getElementById('catalog-search').value || '').trim().toLowerCase();
  container.innerHTML = '';

  if (state.catTab === 'equipments') {
    reg.equipments
      .filter((eq) => !q || `${eq.tag_dti} ${eq.alias || ''} ${eq.lamina} ${eq.zone} ${(eq.instruments || []).join(' ')}`.toLowerCase().includes(q))
      .forEach((eq) => {
        const primary = (eq.instruments || [])[0];
        const tv = primary ? state.telemetry[primary] : null;
        const card = document.createElement('div');
        card.className = 'card';
        card.innerHTML = `
          <div class="card-row">
            <strong class="mono">${eq.tag_dti} ${eq.alias ? `(${eq.alias})` : ''}</strong>
            <span class="tag-chip ${tv?.alarm ? 'alarm' : ''}">${eq.lamina}</span>
          </div>
          <div class="subtitle-muted" style="margin:4px 0;">${eq.zone} · ${eq.type}</div>
          <div style="font-size:12px;margin-bottom:8px;">${eq.function || ''}</div>
          <div class="card-row">
            <span class="mono" style="font-size:12px;color:${tv?.alarm ? '#fca5a5' : '#7dd3fc'};">
              ${primary ? `${primary}: ${tv ? `${tv.value} ${tv.unit}` : '—'}` : 'Sin instrumento'}
            </span>
            <button class="btn primary" style="min-height:34px;padding:4px 10px;">Ver en 3D</button>
          </div>
        `;
        card.querySelector('button').addEventListener('click', () => {
          state.selectedTag = eq.tag_dti;
          switchView('viewer3d');
          callPlant3D('focusEquipment', eq.tag_dti);
        });
        container.appendChild(card);
      });
  } else if (state.catTab === 'laminas') {
    Object.entries(reg.lamina_index || {})
      .filter(([code, l]) => !q || `${code} ${l.title || ''} ${(l.equipments || []).join(' ')}`.toLowerCase().includes(q))
      .forEach(([code, l]) => {
        const card = document.createElement('div');
        card.className = 'card';
        card.innerHTML = `
          <div class="card-row">
            <strong class="mono">${code}</strong>
            <span class="tag-chip ${l.status === 'missing' ? 'alarm' : ''}">${l.status || 'ok'}</span>
          </div>
          <div style="font-size:13px;margin:6px 0;">${l.title || ''}</div>
          <div class="subtitle-muted mono">${(l.equipments || []).join(', ') || 'Referencia general'}</div>
        `;
        container.appendChild(card);
      });
  } else {
    (reg.control_loops_critical || []).forEach((loop) => {
      const card = document.createElement('div');
      card.className = 'card';
      card.innerHTML = `
        <div class="card-row">
          <strong class="mono" style="color:var(--cyan);">${loop.tag}</strong>
          <span class="tag-chip">${loop.lamina}</span>
        </div>
        <div class="subtitle-muted" style="margin:4px 0;">Equipo: ${loop.equipment} · ${loop.type}</div>
        <div style="font-size:12px;">${loop.description}</div>
      `;
      container.appendChild(card);
    });
    (reg.interlocks_S_D || reg['interlocks_S/D'] || []).forEach((sd) => {
      const card = document.createElement('div');
      card.className = 'card';
      card.style.borderColor = 'rgba(239,68,68,0.45)';
      card.innerHTML = `
        <div class="card-row">
          <strong class="mono" style="color:#fca5a5;">${sd.tag}</strong>
          <span class="tag-chip alarm">${sd.lamina}</span>
        </div>
        <div style="font-size:12px;margin-top:4px;"><strong>Disparo:</strong> ${sd.trigger}</div>
        <div style="font-size:12px;"><strong>Acción:</strong> ${sd.action}</div>
      `;
      container.appendChild(card);
    });
  }
}

function renderAlarms() {
  const listEl = document.getElementById('alarms-list');
  const q = (document.getElementById('alarms-search').value || '').trim().toLowerCase();
  const stFilter = document.getElementById('alarms-state-filter').value;
  const activeCount = state.alarms.filter((a) => a.state === 'ACTIVA').length;
  document.getElementById('alarms-summary-line').textContent =
    `${activeCount} activa(s) · ${state.alarms.length} evento(s) en historial`;

  const items = state.alarms.filter((a) => {
    if (stFilter !== 'ALL' && a.state !== stFilter) return false;
    if (q && !`${a.tag} ${a.equipment} ${a.zone} ${a.unit}`.toLowerCase().includes(q)) return false;
    return true;
  });

  listEl.innerHTML = items.length ? '' : '<div class="card subtitle-muted">Sin alarmas registradas para este filtro.</div>';
  items.forEach((a) => {
    const card = document.createElement('div');
    card.className = 'card';
    if (a.state === 'ACTIVA') card.style.borderColor = 'rgba(239,68,68,0.65)';
    card.innerHTML = `
      <div class="card-row">
        <div>
          <strong class="mono">${a.tag}</strong> · <span class="mono">${a.equipment}</span>
          <span class="tag-chip ${a.priority === 'ALTA' ? 'alarm' : ''}">${a.priority}</span>
          <span class="tag-chip">${a.state}</span>
        </div>
        <span class="mono" style="font-weight:700;">${a.value} ${a.valUnit}</span>
      </div>
      <div class="subtitle-muted" style="margin:4px 0;">${a.unit} · ${a.zone} · Límites [${a.minAlarm}..${a.maxAlarm}] · ${a.ts.slice(11, 19)} UTC</div>
      <div class="card-row" style="justify-content:flex-end;">
        ${a.state === 'ACTIVA' ? '<button class="btn warn ack-btn">Reconocer</button>' : ''}
        <button class="btn primary view3d-btn">Ver en 3D</button>
      </div>
    `;
    card.querySelector('.ack-btn')?.addEventListener('click', () => {
      a.state = 'RECONOCIDA';
      saveJson(STORAGE_KEYS.alarms, state.alarms);
      renderAlarms();
      updateAlarmBannerAndBadges();
    });
    card.querySelector('.view3d-btn').addEventListener('click', () => {
      if (state.unit !== a.unit) switchUnit(a.unit);
      state.selectedTag = a.equipment;
      switchView('viewer3d');
      callPlant3D('focusEquipment', a.equipment);
    });
    listEl.appendChild(card);
  });
}

function populateTrendSelect() {
  const reg = activeRegistry();
  const sel = document.getElementById('trends-add-tag');
  if (!reg || !sel) return;
  sel.innerHTML = '';
  reg.equipments.forEach((eq) => {
    (eq.instruments || []).forEach((inst) => {
      const opt = document.createElement('option');
      opt.value = inst;
      opt.textContent = `${inst} (${eq.tag_dti})`;
      sel.appendChild(opt);
    });
  });
  renderTrendChips();
}

function renderTrendChips() {
  const box = document.getElementById('trends-selected-chips');
  box.innerHTML = '';
  state.trendSelectedTags.forEach((tag, idx) => {
    const chip = document.createElement('span');
    chip.className = 'tag-chip';
    chip.style.borderColor = TREND_COLORS[idx % TREND_COLORS.length];
    chip.style.color = TREND_COLORS[idx % TREND_COLORS.length];
    chip.innerHTML = `${tag} <button style="background:none;border:none;color:inherit;cursor:pointer;font-weight:700;">×</button>`;
    chip.querySelector('button').addEventListener('click', () => {
      state.trendSelectedTags = state.trendSelectedTags.filter((t) => t !== tag);
      renderTrendChips();
      drawTrends();
    });
    box.appendChild(chip);
  });
}

function drawTrends() {
  const canvas = document.getElementById('trends-canvas');
  if (!canvas) return;
  const rect = canvas.parentElement.getBoundingClientRect();
  canvas.width = Math.max(300, rect.width * devicePixelRatio);
  canvas.height = Math.max(240, rect.height * devicePixelRatio);
  const ctx = canvas.getContext('2d');
  ctx.scale(devicePixelRatio, devicePixelRatio);
  const w = rect.width;
  const h = rect.height;

  ctx.fillStyle = '#060b12';
  ctx.fillRect(0, 0, w, h);

  const pad = { l: 54, r: 16, t: 18, b: 28 };
  const plotW = Math.max(40, w - pad.l - pad.r);
  const plotH = Math.max(40, h - pad.t - pad.b);

  ctx.strokeStyle = 'rgba(148,163,184,0.18)';
  for (let i = 0; i <= 4; i++) {
    const y = pad.t + (plotH * i) / 4;
    ctx.beginPath(); ctx.moveTo(pad.l, y); ctx.lineTo(pad.l + plotW, y); ctx.stroke();
  }

  const winSec = Number(document.getElementById('trends-window').value || 0);
  const cutoff = winSec > 0 ? Date.now() - winSec * 1000 : 0;

  state.trendSelectedTags.forEach((tag, idx) => {
    const raw = (state.history.get(tag) || []).filter((s) => s.tsMs >= cutoff);
    if (raw.length < 2) return;
    const count = Math.max(2, Math.floor(raw.length / state.trendZoom));
    const maxStart = Math.max(0, raw.length - count);
    const startIdx = Math.min(maxStart, Math.max(0, Math.round(state.trendPan * maxStart)));
    const pts = raw.slice(startIdx, startIdx + count);

    const vals = pts.map((p) => p.value);
    const minL = pts[0].minAlarm;
    const maxL = pts[0].maxAlarm;
    let yMin = Math.min(...vals, minL ?? vals[0]);
    let yMax = Math.max(...vals, maxL ?? vals[0]);
    if (yMax - yMin < 1e-4) { yMin -= 1; yMax += 1; }

    const color = TREND_COLORS[idx % TREND_COLORS.length];
    if (idx === 0 && maxL != null && minL != null) {
      ctx.save();
      ctx.setLineDash([5, 4]);
      ctx.strokeStyle = 'rgba(239,68,68,0.6)';
      [maxL, minL].forEach((lim) => {
        const y = pad.t + plotH * (1 - (lim - yMin) / (yMax - yMin));
        ctx.beginPath(); ctx.moveTo(pad.l, y); ctx.lineTo(pad.l + plotW, y); ctx.stroke();
        ctx.fillStyle = '#fca5a5';
        ctx.font = '10px monospace';
        ctx.fillText(String(lim), 4, y + 3);
      });
      ctx.restore();
    }

    ctx.strokeStyle = color;
    ctx.lineWidth = 2;
    ctx.beginPath();
    pts.forEach((p, i) => {
      const x = pad.l + (plotW * i) / (pts.length - 1);
      const y = pad.t + plotH * (1 - (p.value - yMin) / (yMax - yMin));
      if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    });
    ctx.stroke();

    const last = pts[pts.length - 1];
    ctx.fillStyle = color;
    ctx.font = 'bold 11px monospace';
    ctx.fillText(`${tag}: ${last.value} ${last.unit}`, pad.l + 8 + idx * 145, 14);
  });
}

function drawSynoptic() {
  const canvas = document.getElementById('synoptic-canvas');
  const reg = activeRegistry();
  if (!canvas || !reg) return;
  const rect = canvas.parentElement.getBoundingClientRect();
  canvas.width = Math.max(300, rect.width * devicePixelRatio);
  canvas.height = Math.max(260, rect.height * devicePixelRatio);
  const ctx = canvas.getContext('2d');
  ctx.scale(devicePixelRatio, devicePixelRatio);
  const w = rect.width;
  const h = rect.height;

  ctx.fillStyle = '#060b12';
  ctx.fillRect(0, 0, w, h);

  const colMap = state.unit === 'HDT_2500' ? HDT_ZONE_COLS : ALK_ZONE_COLS;
  const buckets = {};
  reg.equipments.forEach((eq) => {
    const col = colMap[eq.zone] ?? 0;
    const key = eq.zone === 'Z6_RECICLO_H2' ? `R_${col}` : `M_${col}`;
    (buckets[key] = buckets[key] || []).push(eq);
  });

  const nodes = [];
  const nodeByTag = {};
  Object.entries(buckets).forEach(([key, list]) => {
    const isReciclo = key.startsWith('R_');
    const col = Number(key.split('_')[1]);
    list.forEach((eq, idx) => {
      const x = 110 + col * 210;
      const y = isReciclo ? 540 + idx * 95 : 95 + idx * 95;
      const node = { eq, x, y, w: 120, h: 60 };
      nodes.push(node);
      nodeByTag[eq.tag_dti] = node;
    });
  });

  ctx.save();
  ctx.translate(w * 0.5 + state.synoptic.panX, h * 0.5 + state.synoptic.panY);
  ctx.scale(state.synoptic.scale, state.synoptic.scale);
  ctx.translate(-520, -290);

  const isRegen = state.unit === 'HDT_2500' && state.simMode === 'DEMO_REGEN';

  (reg.pipes || []).forEach((p) => {
    const a = nodeByTag[p.from];
    const b = nodeByTag[p.to];
    if (!a || !b) return;
    const isPurge = /car-seal open|hp-31x/i.test(`${p.id} ${p.service}`);
    const isRecycle = a.eq.zone === 'Z6_RECICLO_H2' || b.eq.zone === 'Z6_RECICLO_H2';
    ctx.strokeStyle = isRegen && isPurge ? '#f97316' : isRegen && isRecycle ? 'rgba(148,163,184,0.28)' : isPurge ? '#ef4444' : '#38bdf8';
    ctx.lineWidth = isRegen && isPurge ? 4 : 2.2;
    ctx.setLineDash(state.synoptic.flow ? [10, 8] : []);
    ctx.lineDashOffset = -state.synoptic.dash;
    ctx.beginPath();
    ctx.moveTo(a.x + a.w / 2, a.y);
    ctx.lineTo((a.x + b.x) / 2, a.y);
    ctx.lineTo((a.x + b.x) / 2, b.y);
    ctx.lineTo(b.x - b.w / 2, b.y);
    ctx.stroke();
  });
  ctx.setLineDash([]);

  nodes.forEach((n) => {
    const eq = n.eq;
    const inst = (eq.instruments || [])[0];
    const tv = inst ? state.telemetry[inst] : null;
    const inAlarm = Boolean(tv?.alarm || state.forcedAlarmEq === eq.tag_dti);
    const isSel = state.selectedTag === eq.tag_dti;
    ctx.fillStyle = inAlarm ? 'rgba(239,68,68,0.22)' : isSel ? 'rgba(56,189,248,0.2)' : '#0f1c2b';
    ctx.strokeStyle = inAlarm ? '#ef4444' : isSel ? '#38bdf8' : '#64748b';
    ctx.lineWidth = inAlarm || isSel ? 2.5 : 1.3;
    ctx.beginPath();
    ctx.roundRect(n.x - n.w / 2, n.y - n.h / 2, n.w, n.h, 8);
    ctx.fill();
    ctx.stroke();

    ctx.fillStyle = '#f8fafc';
    ctx.font = 'bold 12px monospace';
    ctx.textAlign = 'center';
    ctx.fillText(eq.tag_dti, n.x, n.y - 6);
    ctx.fillStyle = inAlarm ? '#fca5a5' : '#7dd3fc';
    ctx.font = '11px monospace';
    ctx.fillText(tv ? `${inst}: ${tv.value} ${tv.unit}` : eq.lamina, n.x, n.y + 14);
  });

  ctx.restore();
  canvas._synNodes = nodes;
}

function renderAiChat() {
  const msgsEl = document.getElementById('ai-messages');
  msgsEl.innerHTML = '';
  state.aiMessages.forEach((m) => {
    const div = document.createElement('div');
    div.className = `msg-bubble ${m.role === 'error' ? 'error' : m.role === 'user' ? 'user' : 'model'}`;
    div.textContent = m.text;
    msgsEl.appendChild(div);
  });
  msgsEl.scrollTop = msgsEl.scrollHeight;

  const chipsEl = document.getElementById('ai-pdf-chips');
  chipsEl.innerHTML = '';
  state.attachedPdfs.forEach((p, idx) => {
    const chip = document.createElement('span');
    chip.className = 'tag-chip';
    chip.innerHTML = `📄 ${p.name} (${p.sizeKb} KB) <button style="background:none;border:none;color:inherit;cursor:pointer;">×</button>`;
    chip.querySelector('button').addEventListener('click', () => {
      state.attachedPdfs.splice(idx, 1);
      renderAiChat();
    });
    chipsEl.appendChild(chip);
  });
}

async function sendAiPrompt(promptText) {
  const text = (promptText || '').trim();
  if (!text) return;
  state.aiMessages.push({ role: 'user', text });
  saveJson(STORAGE_KEYS.chat, state.aiMessages);
  renderAiChat();

  const reg = activeRegistry();
  const eq = reg?.equipments?.find((e) => e.tag_dti === state.selectedTag);
  const instLines = (eq?.instruments || []).map((t) => {
    const tv = state.telemetry[t];
    return tv ? `${t}=${tv.value} ${tv.unit}${tv.alarm ? ' [ALARMA]' : ''}` : t;
  }).join(', ');
  const activeAlarms = state.alarms.filter((a) => a.state === 'ACTIVA').slice(0, 6)
    .map((a) => `${a.tag} (${a.equipment})=${a.value} ${a.valUnit} [${a.priority}]`).join('; ') || 'Ninguna';

  const contextHeader = `[ESTADO EN VIVO]\nUnidad: ${state.unit}\nModo: ${state.simMode}\nEquipo activo: ${eq ? `${eq.tag_dti} (lámina ${eq.lamina})` : 'Ninguno'}\nInstrumentos equipo: ${instLines || 'N/A'}\nAlarmas activas: ${activeAlarms}`;
  const deepThinking = document.getElementById('ai-deep-toggle').checked;
  appendAudit('IA_CONSULTA', `Consulta web (${deepThinking ? 'Profundo' : 'Estándar'}) sobre ${state.selectedTag || state.unit}`);

  try {
    const resp = await fetch('/api/ai/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        systemPrompt: SYSTEM_PROMPT_DTI,
        contextHeader,
        prompt: text,
        deepThinking,
        pdfs: state.attachedPdfs.map((p) => ({ name: p.name, base64: p.base64 })),
        history: state.aiMessages.filter((m) => m.role !== 'error').slice(-8),
      }),
    });
    const data = await resp.json();
    if (!resp.ok) throw new Error(data.error || `HTTP ${resp.status}`);
    state.aiMessages.push({ role: 'model', text: data.text });
  } catch (err) {
    state.aiMessages.push({
      role: 'error',
      text: `No se pudo contactar /api/ai/chat (${err.message}). En modo estático offline el Asistente IA requiere el proxy server-side (ejecuta node scripts/web_dev_server.mjs con GEMINI_API_KEY o usa el APK Android con Firebase AI Logic).`,
    });
  }
  saveJson(STORAGE_KEYS.chat, state.aiMessages);
  renderAiChat();
}

function renderSecurity() {
  document.getElementById('sec-rest-url').value = state.security.restBaseUrl || '';
  const listEl = document.getElementById('sec-audit-list');
  listEl.innerHTML = state.auditLog.length
    ? state.auditLog.map((e) => `<div class="card" style="padding:8px;"><span class="tag-chip">${e.category}</span> <span class="mono" style="font-size:11px;">${e.ts.slice(11, 19)}</span><div style="font-size:12px;margin-top:4px;">${e.detail}</div></div>`).join('')
    : '<div class="subtitle-muted">Sin eventos registrados.</div>';
}

function wireEvents() {
  document.querySelectorAll('.nav-btn').forEach((b) =>
    b.addEventListener('click', () => switchView(b.dataset.view))
  );
  document.querySelectorAll('[data-unit]').forEach((b) =>
    b.addEventListener('click', () => switchUnit(b.dataset.unit))
  );
  document.getElementById('btn-banner-alarms').addEventListener('click', () => switchView('alarms'));

  document.getElementById('btn-sim-mode').addEventListener('click', () => {
    if (state.simMode === 'MQTT_LIVE') {
      callPlant3D('disconnectMqtt');
      state.simMode = 'DEMO_NORMAL';
    } else if (state.unit === 'HDT_2500') {
      state.simMode = state.simMode === 'DEMO_REGEN' ? 'DEMO_NORMAL' : 'DEMO_REGEN';
    } else {
      state.simMode = 'DEMO_NORMAL';
    }
    updateSimModeButton();
    callPlant3D('setSimulationState', state.simMode, state.forcedAlarmEq);
    stepSimulation();
  });

  // Viewer HUD
  document.getElementById('hud-zone-filter').addEventListener('change', (e) => {
    callPlant3D('setZoneFilter', e.target.value);
  });
  document.querySelectorAll('[data-cam]').forEach((b) =>
    b.addEventListener('click', () => callPlant3D('setCameraPreset', b.dataset.cam))
  );
  const toggleLayer = (key, btnId) => {
    state.layers[key] = !state.layers[key];
    document.getElementById(btnId).classList.toggle('primary', state.layers[key]);
    callPlant3D('setLayerVisibility', state.layers);
  };
  document.getElementById('btn-layer-labels').addEventListener('click', () => toggleLayer('labels', 'btn-layer-labels'));
  document.getElementById('btn-layer-pipes').addEventListener('click', () => toggleLayer('pipes', 'btn-layer-pipes'));
  document.getElementById('btn-layer-racks').addEventListener('click', () => toggleLayer('racks', 'btn-layer-racks'));
  document.getElementById('btn-layer-flow').addEventListener('click', () => toggleLayer('flow', 'btn-layer-flow'));

  // Inspector
  document.getElementById('btn-close-inspector').addEventListener('click', () => {
    document.getElementById('inspector-panel').classList.add('hidden');
  });
  document.getElementById('btn-insp-focus').addEventListener('click', () => {
    if (state.selectedTag) callPlant3D('focusEquipment', state.selectedTag);
  });
  document.getElementById('btn-insp-force-alarm').addEventListener('click', () => {
    if (!state.selectedTag) return;
    state.forcedAlarmEq = state.forcedAlarmEq === state.selectedTag ? null : state.selectedTag;
    callPlant3D('setSimulationState', state.simMode, state.forcedAlarmEq);
    stepSimulation();
  });
  document.getElementById('btn-insp-ask-ai').addEventListener('click', () => {
    switchView('ai');
    if (state.selectedTag) {
      document.getElementById('ai-input').value = `Analiza el estado operativo e instrumentación del equipo ${state.selectedTag}`;
    }
  });

  // Catalogo
  document.getElementById('catalog-search').addEventListener('input', renderCatalog);
  document.querySelectorAll('[data-cat-tab]').forEach((b) =>
    b.addEventListener('click', () => {
      state.catTab = b.dataset.catTab;
      document.querySelectorAll('[data-cat-tab]').forEach((x) => x.classList.toggle('active', x === b));
      renderCatalog();
    })
  );

  // Alarmas
  document.getElementById('alarms-search').addEventListener('input', renderAlarms);
  document.getElementById('alarms-state-filter').addEventListener('change', renderAlarms);
  document.getElementById('btn-silence-alarms').addEventListener('click', () => {
    state.silencedUntilMs = Date.now() + 5 * 60 * 1000;
    appendAudit('ALARMAS_SILENCIO', 'Silencio temporal de 5 minutos en PWA');
  });
  document.getElementById('btn-ack-all').addEventListener('click', () => {
    if (!confirm('¿Confirmas reconocer todas las alarmas activas?')) return;
    state.alarms.forEach((a) => { if (a.state === 'ACTIVA') a.state = 'RECONOCIDA'; });
    saveJson(STORAGE_KEYS.alarms, state.alarms);
    renderAlarms();
    updateAlarmBannerAndBadges();
  });

  // Tendencias
  document.getElementById('btn-trends-add').addEventListener('click', () => {
    const tag = document.getElementById('trends-add-tag').value;
    if (tag && !state.trendSelectedTags.includes(tag) && state.trendSelectedTags.length < 4) {
      state.trendSelectedTags.push(tag);
      renderTrendChips();
      drawTrends();
    }
  });
  document.getElementById('trends-window').addEventListener('change', drawTrends);
  document.getElementById('btn-trends-reset').addEventListener('click', () => {
    state.trendZoom = 1;
    state.trendPan = 0;
    drawTrends();
  });
  document.getElementById('btn-trends-source').addEventListener('click', async () => {
    state.trendSource = state.trendSource === 'local' ? 'server' : 'local';
    const btn = document.getElementById('btn-trends-source');
    btn.textContent = state.trendSource === 'local' ? 'Fuente: Local' : 'Fuente: Servidor REST';
    if (state.trendSource === 'server' && state.trendSelectedTags[0]) {
      try {
        const base = (state.security.restBaseUrl || '').replace(/\/+$/, '');
        const resp = await fetch(`${base}/api/telemetry/history?tag=${encodeURIComponent(state.trendSelectedTags[0])}`);
        const arr = await resp.json();
        if (Array.isArray(arr)) {
          arr.forEach((r) => recordSample(state.trendSelectedTags[0], { value: r.val, unit: r.unit, alarm: Boolean(r.alarm) }, Date.parse(r.ts) || Date.now()));
          document.getElementById('trends-source-info').textContent = `Histórico servidor cargado (${arr.length} pts)`;
        }
      } catch (e) {
        document.getElementById('trends-source-info').textContent = `Error servidor REST (${e.message})`;
      }
    }
    drawTrends();
  });
  document.getElementById('btn-trends-csv').addEventListener('click', () => {
    const rows = ['ts_iso,tag,val,unit,alarm'];
    state.trendSelectedTags.forEach((t) => {
      (state.history.get(t) || []).forEach((s) => {
        rows.push(`${new Date(s.tsMs).toISOString()},${t},${s.value},${s.unit},${s.alarm}`);
      });
    });
    const blob = new Blob([rows.join('\n')], { type: 'text/csv;charset=utf-8' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = `tendencias_${state.unit}.csv`;
    a.click();
  });
  const trCanvas = document.getElementById('trends-canvas');
  trCanvas.addEventListener('wheel', (e) => {
    e.preventDefault();
    state.trendZoom = Math.min(8, Math.max(1, state.trendZoom * (e.deltaY < 0 ? 1.15 : 0.87)));
    drawTrends();
  }, { passive: false });

  // Sinóptico 2D
  document.getElementById('btn-synoptic-flow').addEventListener('click', () => {
    state.synoptic.flow = !state.synoptic.flow;
    drawSynoptic();
  });
  document.getElementById('btn-synoptic-fit').addEventListener('click', () => {
    state.synoptic.scale = 1; state.synoptic.panX = 0; state.synoptic.panY = 0;
    drawSynoptic();
  });
  const synCanvas = document.getElementById('synoptic-canvas');
  let synDrag = false, synLx = 0, synLy = 0, synMoved = 0;
  synCanvas.addEventListener('pointerdown', (e) => { synDrag = true; synLx = e.clientX; synLy = e.clientY; synMoved = 0; });
  window.addEventListener('pointermove', (e) => {
    if (!synDrag) return;
    const dx = e.clientX - synLx, dy = e.clientY - synLy;
    synMoved += Math.hypot(dx, dy);
    state.synoptic.panX += dx; state.synoptic.panY += dy;
    synLx = e.clientX; synLy = e.clientY;
    drawSynoptic();
  });
  window.addEventListener('pointerup', () => { synDrag = false; });
  synCanvas.addEventListener('wheel', (e) => {
    e.preventDefault();
    state.synoptic.scale = Math.min(3, Math.max(0.45, state.synoptic.scale * (e.deltaY < 0 ? 1.1 : 0.9)));
    drawSynoptic();
  }, { passive: false });

  // MQTT modal
  const modal = document.getElementById('mqtt-modal');
  const urlInput = document.getElementById('mqtt-url');
  urlInput.addEventListener('input', () => {
    document.getElementById('mqtt-ws-warning').classList.toggle('hidden', !/^ws:\/\//i.test(urlInput.value.trim()));
  });
  document.getElementById('btn-mqtt').addEventListener('click', () => {
    if (state.simMode === 'MQTT_LIVE') {
      callPlant3D('disconnectMqtt');
      state.simMode = 'DEMO_NORMAL';
      updateSimModeButton();
      return;
    }
    urlInput.value = state.security.lastMqttUrl || 'wss://localhost:9001/mqtt';
    document.getElementById('mqtt-user').value = state.security.lastMqttUser || 'app_read';
    document.getElementById('mqtt-pass').value = '';
    document.getElementById('mqtt-ws-warning').classList.toggle('hidden', !/^ws:\/\//i.test(urlInput.value.trim()));
    modal.classList.remove('hidden');
  });
  document.getElementById('btn-mqtt-cancel').addEventListener('click', () => modal.classList.add('hidden'));
  document.getElementById('mqtt-form').addEventListener('submit', (e) => {
    e.preventDefault();
    const url = urlInput.value.trim();
    const user = document.getElementById('mqtt-user').value.trim();
    const pass = document.getElementById('mqtt-pass').value;
    if (!/^wss?:\/\/\S+$/i.test(url)) {
      alert('URL WebSocket inválida. Usa wss://host:puerto/ruta o ws://host:puerto/ruta');
      return;
    }
    state.security.lastMqttUrl = url;
    state.security.lastMqttUser = user;
    saveJson(STORAGE_KEYS.security, state.security);
    appendAudit('MQTT_CONEXION', `Intento WebSocket a ${url} (usuario=${user || 'anon'})`);
    callPlant3D('connectMqtt', url, user, pass);
    document.getElementById('mqtt-pass').value = '';
    modal.classList.add('hidden');
  });

  // AI
  const qpBox = document.getElementById('ai-quick-prompts');
  QUICK_PROMPTS.forEach((p) => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'pill';
    b.textContent = p;
    b.addEventListener('click', () => sendAiPrompt(p));
    qpBox.appendChild(b);
  });
  document.getElementById('ai-form').addEventListener('submit', (e) => {
    e.preventDefault();
    const inp = document.getElementById('ai-input');
    const v = inp.value;
    inp.value = '';
    sendAiPrompt(v);
  });
  document.getElementById('btn-ai-clear').addEventListener('click', () => {
    state.aiMessages = [state.aiMessages[0]];
    state.attachedPdfs = [];
    saveJson(STORAGE_KEYS.chat, state.aiMessages);
    renderAiChat();
  });
  document.getElementById('ai-pdf-input').addEventListener('change', (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    if (!localStorage.getItem(STORAGE_KEYS.pdfConsent)) {
      const ok = confirm('Aviso de privacidad: esta lámina DTI en PDF se enviará al endpoint Gemini configurado únicamente para responder tu consulta. ¿Deseas continuar?');
      if (!ok) return;
      localStorage.setItem(STORAGE_KEYS.pdfConsent, '1');
    }
    const reader = new FileReader();
    reader.onload = () => {
      const b64 = String(reader.result || '').split(',')[1] || '';
      state.attachedPdfs.push({ name: file.name, sizeKb: Math.max(1, Math.round(file.size / 1024)), base64: b64 });
      appendAudit('IA_PDF_ADJUNTO', `Lámina PDF adjuntada en PWA: ${file.name}`);
      renderAiChat();
    };
    reader.readAsDataURL(file);
  });

  // Seguridad
  document.getElementById('btn-sec-save-rest').addEventListener('click', () => {
    state.security.restBaseUrl = document.getElementById('sec-rest-url').value.trim();
    saveJson(STORAGE_KEYS.security, state.security);
    appendAudit('CONFIG_REST', `URL REST guardada: ${state.security.restBaseUrl}`);
  });
  document.getElementById('btn-sec-test-health').addEventListener('click', async () => {
    const out = document.getElementById('sec-health-result');
    const url = document.getElementById('sec-rest-url').value.trim().replace(/\/+$/, '');
    const t0 = performance.now();
    try {
      const r = await fetch(`${url}/health`);
      const ms = Math.round(performance.now() - t0);
      out.textContent = r.ok ? `✅ /health OK (${ms} ms)` : `⚠️ HTTP ${r.status} (${ms} ms)`;
    } catch (err) {
      out.textContent = `❌ Sin respuesta (${err.message})`;
    }
  });
  document.getElementById('btn-sec-export-audit').addEventListener('click', () => {
    const rows = ['ts_iso,categoria,detalle', ...state.auditLog.map((e) => `${e.ts},${e.category},"${e.detail.replace(/"/g, '""')}"`)];
    const blob = new Blob([rows.join('\n')], { type: 'text/csv;charset=utf-8' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = 'auditoria_iec62443.csv';
    a.click();
  });

  // Atajos teclado escritorio
  window.addEventListener('keydown', (e) => {
    if (['INPUT', 'TEXTAREA', 'SELECT'].includes(document.activeElement?.tagName)) {
      if (e.key === 'Escape') document.activeElement.blur();
      return;
    }
    const views = { '1': 'viewer3d', '2': 'synoptic', '3': 'catalog', '4': 'alarms', '5': 'trends', '6': 'ai', '7': 'security' };
    if (views[e.key]) return switchView(views[e.key]);
    const k = e.key.toLowerCase();
    if (k === 'f' && state.selectedTag) callPlant3D('focusEquipment', state.selectedTag);
    if (k === 'l') document.getElementById('btn-layer-labels').click();
    if (k === 'p') document.getElementById('btn-layer-pipes').click();
    if (k === 'r') document.getElementById('btn-layer-racks').click();
    if (k === 'g') {
      if (state.currentView === 'synoptic') document.getElementById('btn-synoptic-flow').click();
      else document.getElementById('btn-layer-flow').click();
    }
    if (e.key === 'Escape') {
      document.getElementById('mqtt-modal').classList.add('hidden');
      document.getElementById('inspector-panel').classList.add('hidden');
    }
  });

  // Mensajes desde iframe plant_viewer_3d.html
  window.addEventListener('message', (ev) => {
    const d = ev.data;
    if (!d || d.source !== 'plant3d') return;
    if (d.method === 'onSceneReady') {
      state.sceneReady = true;
      syncViewerAlarmHighlights();
    } else if (d.method === 'onEquipmentSelected') {
      state.selectedTag = d.arg;
      document.getElementById('inspector-panel').classList.remove('hidden');
      renderInspector();
    } else if (d.method === 'onMqttStatus') {
      state.mqttStatus = d.arg;
      const btn = document.getElementById('btn-mqtt');
      if (d.arg === 'CONNECTED') {
        state.simMode = 'MQTT_LIVE';
        btn.textContent = 'MQTT: Conectado';
        btn.className = 'pill ok';
        appendAudit('MQTT_CONECTADO', `Suscrito en modo solo lectura (${state.unit})`);
      } else {
        if (state.simMode === 'MQTT_LIVE') state.simMode = 'DEMO_NORMAL';
        btn.textContent = d.arg.startsWith('ERROR:') ? 'MQTT: Error' : 'MQTT: Desconectado';
        btn.className = d.arg.startsWith('ERROR:') ? 'pill danger' : 'pill';
      }
      updateSimModeButton();
    } else if (d.method === 'onMqttMessage') {
      try {
        const msg = JSON.parse(d.arg);
        const parts = String(msg.topic || '').split('/');
        const tag = parts[parts.length - 1];
        const p = JSON.parse(msg.payload);
        const tv = {
          tag,
          value: Number(p.val),
          unit: p.unit || '',
          quality: p.quality || 'good',
          alarm: Boolean(p.alarm),
          minAlarm: CALIBRATED_BASELINES[tag]?.[2] ?? null,
          maxAlarm: CALIBRATED_BASELINES[tag]?.[3] ?? null,
          ts: p.ts || new Date().toISOString(),
        };
        state.telemetry[tag] = tv;
        recordSample(tag, tv, Date.parse(tv.ts) || Date.now());
        evaluateAlarms({ [tag]: tv }, true);
        syncViewerAlarmHighlights();
        refreshDynamicViews();
      } catch (_) {}
    }
  });

  // PWA install prompt
  window.addEventListener('beforeinstallprompt', (e) => {
    e.preventDefault();
    state.deferredInstallPrompt = e;
    document.getElementById('btn-install-pwa').classList.remove('hidden');
  });
  document.getElementById('btn-install-pwa').addEventListener('click', async () => {
    if (!state.deferredInstallPrompt) return;
    state.deferredInstallPrompt.prompt();
    await state.deferredInstallPrompt.userChoice;
    state.deferredInstallPrompt = null;
    document.getElementById('btn-install-pwa').classList.add('hidden');
  });
}

async function init() {
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('./sw.js').catch(() => {});
  }
  const [alk, hdt] = await Promise.all([
    fetch('./assets/data/alk6800_registry.json').then((r) => r.json()),
    fetch('./assets/data/hdt2500_registry.json').then((r) => r.json()),
  ]);
  state.registries = { ALK_6800: alk, HDT_2500: hdt };
  wireEvents();
  switchUnit('ALK_6800');
  setInterval(stepSimulation, 2000);
  setInterval(() => {
    if (state.currentView === 'synoptic' && state.synoptic.flow) {
      state.synoptic.dash = (state.synoptic.dash + 2) % 36;
      drawSynoptic();
    }
  }, 70);
}

init();
