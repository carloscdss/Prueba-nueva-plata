# Changelog

Todos los cambios notables en **DTI Twin 3D** se documentan en este archivo siguiendo el formato [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/).

## [0.9.0] - 2026-12-18 (Fases F1–F9 completadas)
### Añadido
- **F1 Realismo Industrial 3D**: iluminación HDRI Industrial Sunset (PMREM), tone mapping ACES Filmic, bridas ASME con pernos `InstancedMesh`, codos de radio largo, válvulas (`gate`, `globe`, `check`, `psv`, `control` con candado `CSO`), escaleras con jaula, plataformas, zapatas, ventiladores rotatorios (`E-2502`/`E-6808`), LOD > 80 m y HUD FPS/Triángulos.
- **F2 Centro de Alarmas ISA-18.2**: motor determinístico con prioridades `ALTA`/`MEDIA`, estados `ACTIVA`/`RECONOCIDA`/`RTN`, historial persistente en DataStore, reconocimiento masivo, silencio temporal de 5 minutos, badge de navegación, banner resumen y parpadeo rojo en 3D.
- **F3 Tendencias Históricas**: buffer circular de 300 muestras por tag, sparklines en tarjetas e inspector, gráfico multi-tag (hasta 4 tags) con zoom/pan, límites de alarma, interruptor Local/Servidor REST y exportación CSV.
- **F4 Sinóptico 2D Interactivo**: mímico P&ID en Canvas generado desde los registros JSON, símbolos ISA-5.1, flujo animado, zoom/pan y resaltado de purga `HP-31X`/`PIC-283B` en modo Regeneración.
- **F5 Versión Web PWA**: aplicación web completa en `public/` con `manifest.json`, Service Worker offline para modo demo, atajos de teclado, modal MQTT WebSocket y proxy `/api/ai/chat`.
- **F6 Backend Docker Completo**: stack de 7 contenedores en `backend/` (`mosquitto`, `timescaledb`, `simulator`, `nodered`, `grafana`, `nginx`, `openplc`) con transición suave de 60 s a Regeneración y 85 equipos sembrados.
- **F7 Asistente IA con Láminas DTI**: system prompt estructurado en 5 secciones, contexto en vivo de alarmas/telemetría, adjunto de láminas PDF (`application/pdf`) con consentimiento previo, chips rápidos y Pensamiento Profundo.
- **F8 Higiene del Repositorio**: `README.md`, `LICENSE`, limpieza de duplicados en `public/assets/aistudio/`, plantillas de Issues, pruebas unitarias Robolectric/JUnit y job de tests obligatorio en CI.
- **F9 Endurecimiento OT IEC 62443**: preferencia `wss://` con aviso en `ws://`, contraseña MQTT solo en memoria RAM, pinning SHA-256 opcional, bitácora de auditoría append-only exportable en CSV, prueba de `/health` y `docs/SECURITY.md`.

## [0.1.0] - 2026-12-15 (Base inicial)
### Añadido
- Visor 3D base con Three.js local, Catálogo DTI (ALK-6800 50 equipos / HDT-2500 35 equipos), Asistente IA inicial con Firebase AI Logic, Telemetría demo calibrada y workflow `build-apk.yml`.
