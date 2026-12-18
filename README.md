# DTI Twin 3D — Gemelo Digital de Refinería

[![Android CI](https://github.com/carloscdss/Prueba-nueva-plata/actions/workflows/build-apk.yml/badge.svg)](https://github.com/carloscdss/Prueba-nueva-plata/actions/workflows/build-apk.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
![Version](https://img.shields.io/badge/Versi%C3%B3n-0.9.0-teal.svg)
![IEC 62443](https://img.shields.io/badge/IEC%2062443-Solo%20Lectura-00897B.svg)

Gemelo digital industrial **3D + 2D** en tiempo real para las unidades de proceso **Alquilación (ALK-6800)** e **Hidrotratamiento de Nafta (HDT-2500)** del **Complejo Refinador El Palito (PDVSA)**. Disponible como aplicación nativa **Android (Kotlin + Jetpack Compose + Three.js)**, **PWA Web instalable offline** y **stack backend Docker** con Mosquitto, TimescaleDB, Node-RED, FastAPI, OpenPLC y Grafana.

---

## Unidades modeladas y trazabilidad DTI

| Unidad | Equipos auditados | Láminas DTI | Zonas Plot Plan | Tuberías | Tags críticos auditados |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **ALK-6800** | 50 | 23 (`6800-1-50-0001`..`0034`) | 8 (`Z1`..`Z8`) | 20 | `D-6801`, `D-6807/6808`, `T-6801..6804`, `P-6801A/B` |
| **HDT-2500** | 35 | 15 (`2500-1-50-0001`..`0015`) | 6 (`Z1`..`Z6`) | 17 | `D-2501` (`R-2501`), `B-2502` (rehervidor), `M-2500`, `PIC-283A/B` |

> **Fuente única de verdad:** Toda la geometría 3D, el sinóptico 2D, las alarmas, los lazos y los tópicos MQTT se generan directamente desde `app/src/main/assets/data/alk6800_registry.json` y `app/src/main/assets/data/hdt2500_registry.json`.

---

## Galería de pantallas

| Visor 3D (Vertical) | Inspector de Equipo + Sparkline | Catálogo DTI (Equipos) |
| :---: | :---: | :---: |
| ![Visor 3D Vertical](docs/screenshots/01_visor_3d_portrait.jpg) | ![Inspector de Equipo](docs/screenshots/02_visor_3d_inspector.jpg) | ![Catálogo de Equipos](docs/screenshots/03_catalogo_equipos.jpg) |

| Visor 3D Panorámico (Horizontal) | Catálogo DTI (Láminas) | Asistente IA DTI |
| :---: | :---: | :---: |
| ![Visor 3D Horizontal](docs/screenshots/05_visor_3d_landscape.jpg) | ![Catálogo de Láminas](docs/screenshots/06_catalogo_laminas.jpg) | ![Asistente IA](docs/screenshots/04_asistente_ia_landscape.jpg) |

---

## Capacidades principales (F1–F9)

- **F1 · Visor 3D industrial optimizado móvil:** Three.js local (`< 150.000` triángulos, `InstancedMesh` para bridas ASME RF con pernos y crucetas de pipe rack), válvulas de compuerta/PSV/actuadas, silletas, quemadores, escaleras con jaula, plataformas, iluminación industrial y joystick táctico para operación con una mano.
- **F2 · Centro de alarmas ISA-18.2:** Evaluación continua de prioridades `ALTA` / `MEDIA`, estados `ACTIVA` / `RECONOCIDA` / `RTN`, historial persistente (`DataStore` / `localStorage`), silencio temporal de 5 minutos, tono audible opcional y parpadeo en el visor 3D.
- **F3 · Tendencias históricas y exportación CSV:** Buffer circular de 300 muestras por tag, sparklines en vivo dentro del inspector, comparador multitag (hasta 4 variables simultáneas), ventanas de `5m` a `1h`, límites de alarma y conmutación transparente `Local / Servidor (TimescaleDB)`.
- **F4 · Sinóptico 2D interactivo:** Diagrama de flujo mímico generado dinámicamente desde los registros JSON con valores en vivo, flujo animado y resaltado de la línea de purga a mechurrio `24" HP-31X` en modo **Regeneración** (lazo split-range `PIC-283A/B`).
- **F5 · PWA Web instalable offline:** Misma experiencia en escritorio y navegador móvil en `public/`, con `manifest.json`, Service Worker offline y atajos de teclado (`1`–`7`, `F`, `L`, `P`, `R`, `G`, `Esc`).
- **F6 · Backend Docker OT/IT (`backend/`):** 7 servicios listos (`mosquitto`, `timescaledb`, `simulator` FastAPI + puente `dwsim_bridge.py`, `nodered`, `grafana`, `openplc`, `nginx`).
- **F7 · Asistente IA con contexto DTI e inyección de PDF:** Basado en Firebase AI Logic (`gemini-4-hydrogen` / `gemini-3.5-flash-lite` + App Check) con formato `Hallazgo / Evidencia / Acción`, modo pensamiento profundo, estado vivo de la planta y adjunto opcional de láminas PDF previa confirmación del operador.
- **F8 · Calidad e higiene de repositorio:** Pruebas unitarias y Robolectric en CI antes de compilar el APK, licencia MIT, registro de cambios y plantillas de incidencias.
- **F9 · Endurecimiento IEC 62443:** Política estricta de **solo lectura**, TLS `wss://` por defecto, advertencia visible en conexiones `ws://`, contraseña MQTT exclusivamente en memoria RAM, pinning SHA-256 opcional y bitácora de auditoría exportable a CSV (`docs/SECURITY.md`).

---

## Arquitectura de cinco capas (IEC 62443 Solo Lectura)

```text
+-------------------------------------------------------------------------+
| CAPA 4 · IA (Nube aislada)                                              |
|  Firebase AI Logic (gemini-4-hydrogen / flash-lite + App Check)         |
|  Contexto: Registros ALK-6800/HDT-2500 + Alarmas + Láminas PDF          |
+------------------------------------^------------------------------------+
                                     | HTTPS (sin claves API en cliente)
+------------------------------------v------------------------------------+
| CAPA 3 · CLIENTES DE VISUALIZACIÓN (Solo Lectura)                       |
|  [APK Android Kotlin/Compose + WebView]  [PWA Web public/ + ServiceWkr] |
|  Visor 3D | Sinóptico 2D | Catálogo DTI | Alarmas | Tendencias | IA/Seg |
+------------------------------------^------------------------------------+
                                     | MQTT WebSocket wss:// (app_read ACL)
+------------------------------------v------------------------------------+
| CAPA 2 · DMZ INDUSTRIAL (Frontera de Seguridad)                         |
|  [Nginx Reverse Proxy :80/:443] <--> [Mosquitto MQTT :1883 / :9001 WS]  |
|  ACL estricta: app_read = read refineria/# | PROHIBIDO publicar al PLC  |
+------------------------------------^------------------------------------+
                                     | MQTT TCP interno / OPC-UA Read-Only
+------------------------------------v------------------------------------+
| CAPA 1 · BACKEND OT/SIMULACIÓN (Docker backend/)                        |
|  [FastAPI Sim + dwsim_bridge.py] -> [Node-RED] <-> [OpenPLC PIC-283]    |
+------------------------------------^------------------------------------+
                                     | INSERT series de tiempo
+------------------------------------v------------------------------------+
| CAPA 0 · HISTORIADOR Y KPIs                                             |
|  [TimescaleDB: equipments + telemetry hypertable + alarms_log]          |
|  [Grafana :3000 — Dashboards pre-aprovisionados]                        |
+-------------------------------------------------------------------------+
```

---

## Contrato de datos MQTT

Patrón único e inmutable para todos los tópicos:

```text
refineria/elpalito/<unidad>/<zona>/<equipo>/<tag>
```

Ejemplos reales:
- `refineria/elpalito/hdt2500/Z3_HORNO_REACTOR/D-2501/PT-2501A`
- `refineria/elpalito/hdt2500/Z4_CONDENSACION_FLASH/D-2502/PIC-283B`
- `refineria/elpalito/alk6800/Z2_REACCION_A/D-6807/LT-6807`

Payload JSON estándar en cada mensaje:

```json
{
  "val": 2510.0,
  "unit": "psig",
  "quality": "good",
  "alarm": false,
  "ts": "2026-12-18T14:03:00Z"
}
```

---

## Estructura del repositorio

```text
.
├── app/
│   ├── src/main/
│   │   ├── assets/
│   │   │   ├── plant_viewer_3d.html      # Visor 3D Three.js compartido (Android + PWA)
│   │   │   ├── data/                     # Fuente única de verdad (alk6800 / hdt2500 JSON)
│   │   │   └── js/                       # Three.js, OrbitControls y mqtt.min.js locales
│   │   ├── java/com/example/             # App Android MVVM (ai/, data/, ui/)
│   │   └── res/                          # Recursos Material 3, fuentes e ícono adaptativo
│   └── src/test/java/com/example/        # Suite JUnit + Robolectric (repositorios, alarmas, seguridad)
├── public/                               # Versión Web PWA (offline + desktop/mobile responsive)
├── backend/                              # Stack Docker completo (7 servicios) + backend/README.md
│   ├── mosquitto/                        # Configuración + ACL solo lectura (app_read)
│   ├── timescaledb/init/                 # Esquema hypertable + seed de 85 equipos
│   ├── simulator/                        # FastAPI + generador calibrado + dwsim_bridge.py
│   ├── nodered/                          # Flujos MQTT -> TimescaleDB + WebSocket
│   ├── grafana/                          # Datasource y dashboard aprovisionados
│   ├── openplc/st_files/                 # Lógica IEC 61131-3 split-range PIC-283A/B
│   ├── nginx/                            # Proxy inverso unificado
│   └── legacy/                           # Referencias históricas originales consolidadas
├── scripts/
│   ├── sync_web_assets.sh                # Sincroniza visor 3D, JS y JSON hacia public/assets/
│   └── web_dev_server.mjs                # Servidor web local + proxy Gemini opcional (/api/ai/chat)
├── docs/
│   ├── SECURITY.md                       # Modelo de amenazas IEC 62443 y lista de despliegue
│   ├── manuals/                          # Guías de arquitectura, pulido 3D y prompts
│   └── screenshots/                      # Capturas verificadas en dispositivo Android
├── .github/workflows/build-apk.yml       # CI: Tests JVM/Robolectric + Build APK + Release
├── CHANGELOG.md
└── LICENSE
```

---

## Compilación e instalación (Android)

### En GitHub Actions (APK automático para Poco X3 Pro u otros Android)
1. En tu repositorio ve a **Settings → Secrets and variables → Actions** y crea el secreto `GOOGLE_SERVICES_JSON_B64` con el contenido de tu `app/google-services.json` codificado en Base64 (necesario para que Firebase AI Logic inicialice en el APK compilado).
2. Cada `push` a `main` ejecuta automáticamente el job `test` (`./gradlew :app:testDebugUnitTest`) y, si pasa, genera y publica el APK en **GitHub Releases (`latest-apk`)**.

### Localmente en Android Studio / Gradle
```bash
# Ejecutar suite de pruebas unitarias y Robolectric
./gradlew :app:testDebugUnitTest

# Compilar APK Debug
./gradlew :app:assembleDebug
```

---

## Cómo probar y desplegar la versión Web PWA

1. Sincroniza los assets compartidos (si modificaste el visor 3D o los JSON):
   ```bash
   ./scripts/sync_web_assets.sh
   ```
2. **Modo estático offline (sin IA server-side):**
   ```bash
   python3 -m http.server 8088 --directory public
   ```
3. **Modo completo con proxy Gemini (`GEMINI_API_KEY` en entorno):**
   ```bash
   GEMINI_API_KEY="tu_clave" node scripts/web_dev_server.mjs
   ```
4. **Despliegue en producción:** Sirve la carpeta `public/` sobre **HTTPS** mediante **Nginx** (incluido en `backend/nginx/nginx.conf`), **Google Cloud Run** o **GitHub Pages**. El Service Worker (`public/sw.js`) cachea automáticamente el shell y los activos 3D para operar offline en modo Demo.

---

## Cómo levantar el backend Docker y conectar el broker MQTT

Consulta la guía completa paso a paso en **[backend/README.md](backend/README.md)**:

```bash
cd backend
cp .env.example .env
# Define las contraseñas y crea los usuarios Mosquitto (app_read solo lectura)
make init-passwords
make up
```

Luego, tanto en la **app Android** como en la **PWA Web**, pulsa **Conectar MQTT** e ingresa:
- **Broker WebSocket:** `wss://<ip-servidor>:9001/mqtt` (o `ws://<ip-local>:9001` en red de laboratorio aislada).
- **Usuario:** `app_read` (permiso estricto `topic read refineria/#`).
- **Contraseña:** ingresada únicamente en memoria RAM en tiempo de ejecución.

---

## Hoja de ruta (Estado F1–F9)

- [x] **F1:** Realismo industrial 3D (bridas ASME instanciadas, válvulas, escaleras, plataformas, rack, joystick).
- [x] **F2:** Centro de alarmas ISA-18.2 persistente y reconocimiento individual/masivo.
- [x] **F3:** Tendencias históricas (300 muestras, multitag, sparklines, exportación CSV, origen Local/Servidor).
- [x] **F4:** Sinóptico 2D interactivo generado desde los registros con flujo de purga en Regeneración.
- [x] **F5:** Versión Web PWA instalable offline en `public/`.
- [x] **F6:** Backend Docker completo (`backend/`) con Mosquitto, TimescaleDB, FastAPI/DWSIM, Node-RED, Grafana, OpenPLC y Nginx.
- [x] **F7:** Asistente IA DTI con estado vivo de planta y adjunto opcional de láminas PDF.
- [x] **F8:** Higiene del repositorio, documentación, licencia MIT, `CHANGELOG.md`, plantillas de issues y pruebas en CI.
- [x] **F9:** Endurecimiento IEC 62443 (TLS por defecto, sin persistencia de claves, bitácora exportable y `docs/SECURITY.md`).

---

## Seguridad OT y cumplimiento IEC 62443

Este proyecto implementa una arquitectura de **observación pasiva (solo lectura)**. Ni la aplicación Android, ni la PWA, ni el usuario `app_read` del broker tienen capacidad de publicar comandos de escritura hacia controladores o PLC. Revisa el modelo de amenazas, zonas/conductos y lista de verificación antes de cualquier prueba industrial en **[docs/SECURITY.md](docs/SECURITY.md)**.

---

## Créditos de ingeniería y licencia

- **Documentación base DTI:** Planos oficiales del Complejo Refinador El Palito (PDVSA) — Unidad de Alquilación `6800-S` (M.W. Kellogg / VEPICA) y Unidad de Hidrotratamiento `HDT-2500`.
- **Licencia:** Distribuido bajo licencia **[MIT](LICENSE)** para fines educativos, simulación y entrenamiento de ingeniería de automatización.

---

## English Summary

**DTI Twin 3D** is an open-source 3D & 2D industrial Digital Twin for the **ALK-6800 Alkylation** (50 assets, 23 P&ID sheets) and **HDT-2500 Naphtha Hydrotreating** (35 assets, 15 P&ID sheets) units at PDVSA El Palito Refinery. Built from two audited JSON registries as a single source of truth, it ships as a native **Android Kotlin/Compose app** with embedded Three.js, an offline-ready **Web PWA** (`public/`), and a 7-container **Docker OT/IT stack** (`backend/`) featuring FastAPI, Mosquitto MQTT, Node-RED, TimescaleDB, OpenPLC, Grafana, and Nginx. Designed strictly under **IEC 62443 read-only** principles, it pairs real-time ISA-18.2 alarm management, multi-tag trends, interactive 2D/3D views, and a Gemini-powered DTI engineering assistant via Firebase AI Logic with App Check.
