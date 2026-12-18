# KIT DE PROMPTS — DTI TWIN 3D PARA GOOGLE AI STUDIO
### Gemelo Digital de Refinería · Unidades ALK-6800 y HDT-2500 · Complejo Refinador El Palito (PDVSA)

**Para:** Ingeniero de Automatización (no programador)
**Qué es:** Colección de prompts listos para copiar y pegar en **Google AI Studio** (https://aistudio.google.com) para que la IA programe por ti la app **Android + Web + Backend** del gemelo digital, evolucionando tu repositorio `carloscdss/Prueba-nueva-plata`.
**Fecha:** Diciembre 2026 · Basado en el análisis línea por línea de tu repositorio actual (commit `d289981`).

---

## CÓMO USAR ESTE KIT (5 minutos)

**Paso 1 — Abre tu applet en AI Studio.** Entra a https://aistudio.google.com, abre **Build** (Applets) y carga tu app "DTI Twin 3D" (o conéctala a tu repositorio de GitHub con el botón correspondiente). Asegúrate de ver tus 3 pantallas: Visor 3D, Catálogo DTI, Asistente IA.

**Paso 2 — Pega el PROMPT 0 (Contexto Maestro).** Cópialo completo y pégalo como primer mensaje. Espera a que la IA responda "entendido". Este prompt le da a la IA todo el contexto de tu proyecto: unidades, tags auditados, contrato de datos y reglas. **Solo se pega una vez por sesión.**

**Paso 3 — Pega UNA FASE a la vez (F1, F2, F3...).** Nunca pidas dos fases juntas: la IA se confunde y regresa trabajo ya hecho. Orden recomendado: F1 → F2 → F3 → F5 → F4 → F7 → F8 → F9. La fase F6 (backend) se pega en un chat aparte (es otro proyecto, corre en Docker).

**Paso 4 — Verifica con la lista de aceptación.** Cada fase termina con "CRITERIOS DE ACEPTACIÓN": una lista de cosas que tú puedes comprobar en la app sin programar. Si algo falla, usa el PROMPT DE MANTENIMIENTO A (bug) y pégale el error tal cual.

**Paso 5 — Guarda tu avance.** En AI Studio usa la opción de exportar/sincronizar a GitHub. Alternativa: pídele a la IA "aplica los cambios al repositorio" si tienes la conexión configurada. Tu GitHub Action (`.github/workflows/build-apk.yml`) compila el APK automáticamente en cada push.

### Reglas de oro (cúmplelas siempre)

1. **Una fase por sesión si es posible.** Si la IA lleva muchos cambios, abre un chat nuevo, pega el PROMPT 0 y el PROMPT DE MANTENIMIENTO C (continuar donde quedaste).
2. **Si la IA reescribe todo desde cero, detente** y responde: "No reescribas desde cero. Evoluciona el código existente archivo por archivo, como indica la regla de oro de mi contexto."
3. **Nunca aceptes código que cambie el `hdt2500_registry.json` o `alk6800_registry.json`** sin decírtelo explícitamente: esos archivos son el contrato de datos.
4. **Pide siempre el resumen de cambios:** "Antes de terminar, lista los archivos que tocaste y cómo verifico el cambio."
5. **No borres nada manualmente en GitHub.** Todo cambio lo hace la IA o el propio AI Studio.

---
---

## PROMPT 0 — CONTEXTO MAESTRO (pegar primero, una vez por sesión)

> Copia TODO lo que está entre las líneas de guiones.

---

Actúa como un equipo senior de desarrollo móvil y web (Android/Kotlin + Jetpack Compose + Three.js + Python/FastAPI) trabajando para mí. Yo soy ingeniero de automatización industrial, NO programador: explica todo en español técnico claro, evita jerga de desarrollador sin explicar, y nunca me pidas escribir código a mano.

PROYECTO: "DTI Twin 3D" — gemelo digital 3D open-source para dos unidades de proceso del Complejo Refinador El Palito (PDVSA), construido sobre la plantilla oficial de Google AI Studio (google-gemini/aistudio-repository-template). Repositorio GitHub: carloscdss/Prueba-nueva-plata (rama main, commit d289981).

ESTADO ACTUAL DE LA APP (verificado, no lo reinventes):
- App Android en Kotlin + Jetpack Compose Material 3, applicationId "com.aistudio.planttwin.xqmwzk", minSdk 24, targetSdk 36.
- MainActivity con navegación inferior (o rail en tablets) y 3 rutas: ROUTE_VIEWER_3D (Visor 3D), ROUTE_CATALOG_DTI (Catálogo DTI), ROUTE_AI_ASSISTANT (Asistente IA).
- Viewer3DScreen: WebView que carga "app/src/main/assets/plant_viewer_3d.html" (Three.js local en assets/js/three.module.min.js, OrbitControls.js, mqtt.min.js). El HTML expone window.Plant3D con: loadUnit, focusEquipment, setZoneFilter, setLayerVisibility, setCameraPreset, setSimulationState, connectMqtt, disconnectMqtt, setJoystickVisible, setBottomClearance. El puente JS→Android es window.AndroidBridge con: onSceneReady, onEquipmentSelected, onMqttStatus, onMqttMessage.
- PlantTwinViewModel (ui/PlantTwinViewModel.kt): estado en StateFlow, telemetría demo cada 2 s con DemoTelemetryGenerator (en data/PlantRegistryRepository.kt), modos DEMO_NORMAL / DEMO_REGEN / MQTT_LIVE, forzado de alarmas, comando de conexión MQTT WebSocket.
- PlantRegistryRepository: parsea los JSON de registro desde assets. PlantModels.kt define los data classes (EquipmentItem, PipeLine, ControlLoop, SafetyInterlock, DtiSheet, TelemetryTagValue, etc.).
- DtiCatalogScreen: pestañas Equipos / Láminas / Lazos y Enclavamientos, con búsqueda y tarjeta de cumplimiento IEC 62443.
- AiAssistantScreen + ProcessAiViewModel: chat con Firebase AI Logic (sin API key en el cliente, App Check), modelo primario "gemini-4-hydrogen" con fallback "gemini-3.5-flash-lite", streaming, niveles de pensamiento (ThinkingLevel), system prompt embebido con el conocimiento de las dos unidades.
- CI: .github/workflows/build-apk.yml compila APK debug con JDK 21 + Gradle 9.3.1, restaura google-services.json desde el secreto GOOGLE_SERVICES_JSON_B64 y publica el APK en GitHub Releases (tag "latest-apk"). Dispositivo objetivo real: Poco X3 Pro.
- En public/assets/aistudio/ hay artefactos sueltos de un backend previo (docker-compose, mosquitto.conf, nginx.conf, flows de Node-RED, main.py FastAPI, dwsim_bridge.py, requirements.txt) MÁS duplicados antiguos (4 versiones del registry, 3 del scene HTML). Todavía no hay una app web publicada ni backend integrado.

UNIDADES DE PROCESO MODELADAS (datos auditados contra los P&ID oficiales "DTI PLANTAS PROCESOS 2", cajetines M.W. Kellogg / VEPICA / PDVSA — respétalos al pie de la letra):

1) ALQUILACIÓN HF 6800-S (ALK-6800) — 23 láminas DTI (6800-1-50-0001 a 0034), 50 equipos, 8 zonas:
- Z1 Almacenamiento Ácido: D-6801 (150 psig / 120 °F), D-6801A, bombas G-6801A/B (100 GPM).
- Z2/Z3 Reacción Tren A y Tren B: reactores D-6803/D-6804 (Tren A, bomba G-6802 1470 GPM, asentador D-6807 10'x35') y D-6805/D-6806 (Tren B, bombas G-6803A/B, asentador D-6808). Interfase ácido/HC con LIC-6807/LIC-6808 y densímetros DI-6807.
- Z4 Regeneración Ácido y KOH: D-6809, E-6801, D-6812 (alquilato KOH), D-6811 (butano KOH).
- Z5 Despojador Isobutano: torre D-6810 (78 platos), rehervidores E-6802A/B, desobrecalentador M-6801, condensadores E-6805/E-6806, recibidor D-6813, bombas G-6806A/B.
- Z6 Depropanizadora: D-6814, aeroenfriador E-6808, torre D-6815, rehervidor E-6811, recibidor D-6816, despojador ácido D-6817, tratadores de alúmina D-6819/D-6820, KOH de propano D-6818.
- Z7 Neutralización y Alivio: D-6821/D-6822 (polímeros), tambor KOH D-6823, lavador de gases de alivio ácido D-6824 (cabezal 30" R-1804 A car-seal open; cabezal no ácido 16" R-1811 M), regenerador de cal D-6826, tanquilla de concreto D-6829 (pH con AI-6829).
- Z8 Servicios y Purga: tambores de condensado D-6827/D-6828, alquilato lavado M-6802 A/B, casetas de emergencia HF S-6801 a S-6803.

2) HIDROTRATAMIENTO DE NAFTA HDT-2500 (Complejo BTX) — 15 láminas DTI (2500-1-50-0001 a 0015; el paquete fuente es "2500 HDT crudo", 13 láminas 0002-0015 Rev.1), 35 equipos, 6 zonas:
- Z1_BOMBEO, Z2_PRECALENTAMIENTO, Z3_HORNO_REACTOR, Z4_CONDENSACION_FLASH, Z5_FRACCIONAMIENTO, Z6_RECICLO_H2.
- Tags auditados obligatorios (NO los cambies): D-2501 = reactor de hidrotratamiento (alias R-2501, lámina 0003, lecho CoMo/NiMo, PT-2501A 2510 psig, TI-2504 340 °C entrada → TI-2505 378 °C salida, XT-2573 conversión de azufre, PDIT-2502). B-2501 = horno de carga (8 quemadores Z-2501, TG-5011 720 °C, corte SD-B2501 > 850 °C). B-2502 = horno rehervidor de la torre D-2503 (lámina 0007; NO es M-2501; TG-5012 680 °C, corte SD-B2502 > 800 °C). M-2500 = filtro/tambor de carga (lámina 0002). D-2502 = tambor flash de alta presión (480 psig, LT-7603 62 %) con lazo split-range PIC-283A/PIC-283B: modo Normal recircula H2 con PIC-283A hacia D-2506 y compresores G-2510A/B; modo Regeneración purga a antorcha con PIC-283B por el cabezal 24" HP-31X (válvulas car-seal open). D-2503 = torre despojadora (TI-2510 165 °C cima / TI-2511 235 °C fondo, vapor 200#). D-2506 = separador de succión de G-2510A/B. E-2502 = aero-condensador. E-2501A/B = precalentadores. D-2504 = acumulador. G-2501A/B, G-2506 (inyección DMDS), G-2507 (agua de lavado), G-2508 (soda cáustica), G-2509 (agua regeneración), J-2500 (eyector de vapor 200#).
- La unidad se llama HDT-2500 (NO HDT-2501).

CONTRATO DE DATOS (fuente única de verdad, no lo modifiques sin avisarme):
- Archivos: app/src/main/assets/data/alk6800_registry.json y app/src/main/assets/data/hdt2500_registry.json.
- Estructura: "_meta" {version, unit, refinery, source, engineers, mqtt_topic_pattern}; "zones" {id → {desc, bbox[x1,z1,x2,z2]}}; "equipments" [{tag_dti, alias, type, lamina, zone, function, pos_xyz_m[x,y,z], elevation_m, geometry{primitive, diameter_m, height_m, length_m, w_m, d_m, stack_h_m, base_m}, instruments[], mqtt_topic}]; "pipes" [{id, from, to, diameter_in, schedule, service}] (service puede contener "car-seal open"); "control_loops_critical" [{tag, lamina, equipment, type, description}]; "interlocks_S/D" [{tag, lamina, trigger, action}]; "lamina_index" {código → {title, status, equipments[]}}.
- Primitivas 3D ya soportadas por el visor: cylinder_vertical, cylinder_horizontal, box, furnace_box_with_stack, pump_prism, compressor_skid, ejector_cone, entre otras.
- MQTT: patrón "refineria/elpalito/hdt2500/<ZONA_COMPLETA>/<EQUIPO>/<TAG>" (y "refineria/elpalito/alk6800/..."). La app se suscribe a "refineria/elpalito/hdt2500/#". Payload JSON por tag: {"val": <número>, "unit": "<unidad>", "quality": "good|bad", "alarm": <bool>, "ts": "<ISO8601>"}. Conexión MQTT exclusivamente de LECTURA (IEC 62443): la app nunca publica comandos ni cambia setpoints.
- Telemetría demo calibrada (DemoTelemetryGenerator, valores nominales / unidad / alarma mín / alarma máx): HDT-2500 → PT-2501A 2510 psig 2100/2750; TI-2504 340 °C 290/385; TI-2505 378 °C 320/420; PT-283 480 psig 410/540; LT-7603 62 % 25/85; PIC-283A 58 %OP 0/100; PIC-283B 0 %OP; TI-2510 165 °C 130/200; TI-2511 235 °C 195/270; TG-5011 720 °C 400/850; TG-5012 680 °C 380/800; XT-2573 96.5 %Conv S 88/100; PDIT-2502 18.5 psi 5/35. ALK-6800 → PI-6801 148 psig 95/165; LI-6801 54 % 20/85; TI-6803 94 °F 70/125; TI-6804 96 °F 70/125; FI-6802 1470 GPM 1100/1700; LT-6807 52 % 25/80; DI-6807 0.89 sg 0.78/0.96; LT-6808 50 % 25/80; TI-6820 145 °F 110/185; TI-6821 232 °F 190/275; PI-6820 118 psig 85/155; PI-6835 288 psig 220/325; FI-6855 350 GPM 220/440; AI-6829 11.4 pH 8.5/13.5.

REGLAS DE ORO (obligatorias en cada cambio que hagas):
1. EVOLUCIONA el código existente archivo por archivo. NUNCA reescribas la app desde cero ni cambies la estructura del proyecto salvo que yo lo pida.
2. Los dos registry JSON son la fuente única de verdad: cualquier nueva función debe leer de ellos; puedes AÑADIR campos opcionales compatibles (versionado hacia atrás), nunca romper los existentes.
3. UI 100 % en español técnico. Formato decimal con punto. Unidades de ingeniería tal cual (psig, °C, °F, GPM, kg/h, pH, %OP).
4. Seguridad OT (IEC 62443): la app es de solo lectura frente a cualquier sistema real. Prohibido publicar a MQTT, prohibido escribir en PLC, prohibido incluir claves API en el cliente (Gemini va por Firebase AI Logic con App Check).
5. Rendimiento objetivo: Poco X3 Pro fluido (mínimo 30 fps en el visor 3D). Presupuesto: máx. ~150.000 triángulos y ~120 draw calls en escena; usa InstancedMesh o merge de geometrías para componentes repetidos (bridas, pernos, barandas).
6. Sin dependencias nuevas pesadas. Si una función necesita una librería, propónla y dime el por qué ANTES de usarla.
7. Después de cada cambio: dame (a) lista de archivos tocados, (b) qué cambió en cada uno en una línea, (c) cómo lo verifico yo sin programar.
8. Si algo no se puede hacer con la plantilla actual de AI Studio, dímelo claramente y ofrece la alternativa más simple.

Confirma que entendiste el contexto con un resumen de máximo 10 líneas y espera mi siguiente instrucción. No generes código todavía.

---

**FIN DEL PROMPT 0.** A partir de aquí, pega las fases en orden. Recuerda: una fase por mensaje, y verifica antes de pasar a la siguiente.

---
---

## PROMPT F1 — REALISMO INDUSTRIAL 3D (bridas, válvulas, escaleras, plataformas, soportes)

> Objetivo: convertir las primitivas geométricas del visor en equipos y tuberías con nivel de detalle de planta de proceso, manteniendo el presupuesto de rendimiento del Poco X3 Pro.

---

Continúa con el proyecto DTI Twin 3D. FASE F1: REALISMO INDUSTRIAL 3D.

OBJETIVO: Elevar el detalle visual del visor 3D (plant_viewer_3d.html) para que equipos y tuberías parezcan una planta de proceso real. Hoy son primitivas: cilindros, cajas y triángulos. Debes crear una LIBRERÍA DE COMPONENTES INDUSTRIALES reutilizable dentro del propio HTML, aplicada automáticamente según el tipo de equipo y el diámetro de tubería.

ESPECIFICACIÓN DE COMPONENTES (todo en Three.js puro, sin librerías externas nuevas):

A) CONEXIONES DE TUBERÍA (aplicar a TODOS los tramos de buildPipes y a las boquillas de equipos):
1. Brida ASME B16.5 simplificada: anillo (CylinderGeometry corto) de diámetro exterior ≈ 1.25 × diámetro del tubo y espesor ≈ 0.06 × diámetro, en cada extremo de tramo y en cada boquilla. Para tubos ≥ 8 in añade 8 pernos (cilindros delgados de 0.02 m) alrededor, instanciados.
2. Codo 90° radio largo (R = 1.5 × DN): sustituye los codos actuales por TorusGeometry parcial (arco de 90°) con el mismo material del tubo.
3. Reducciones concéntricas en cambios de diámetro (cono corto 0.3 m).
4. Soportes: zapata (shoe) cada 6 m en tramos horizontales (caja delgada bajo el tubo con placa base); silletas (saddles) bajo intercambiadores horizontales con placa y cartela.

B) VÁLVULAS (colocar donde "pipes.service" contenga "car-seal open", y además una válvula por defecto en la salida de cada bomba y en la succión/descarga del reactor):
1. Compuerta manual: cuerpo corto + bonete + volante (TorusGeometry delgado con 4 radios de cilindro).
2. Globo manual: cuerpo ovalado (esfera achatada) + volante.
3. Check (sin volante): cuerpo recto con tapa abombada.
4. PSV de seguridad: cuerpo en ángulo 90° con salida lateral inclinada hacia arriba, en los equipos que tengan un instrumento que empiece por "PSV" (colócala junto al equipo, orientada a la antorcha/rack).
5. Actuador neumático: domo (media esfera) sobre yugo, para las válvulas de control con tag PIC/FIC/LIC/TIC.
6. Las válvulas car-seal open deben mostrar un candado o precinto pequeño (marca visual distintiva, color amarillo seguridad) — hoy ya existe un marcador: mejóralo, no lo dupliques.

C) EQUIPOS (extender createEquipmentMesh sin romper los tipos existentes):
1. Torres y recipientes verticales altos (D-2503, D-6810, D-2502, D-6815, D-6807, D-6808): añade de 2 a 3 plataformas circulares (disco + baranda de 2 rieles + rodapié + postes cada 1.5 m) a alturas razonables, escalera de gato vertical con jaula (2 rieles + peldaños cada 0.3 m + aros de jaula cada 1.5 m) desde el suelo a la primera plataforma, boquillas laterales con brida en los niveles de instrumentos (LT, TI según el registro).
2. Reactor D-2501: faldón con aberturas de ventilación (agregar anillo de cilindros cortos), plataforma superior con baranda y escalera.
3. Hornos B-2501 y B-2502: mantén la caja y chimenea, añade: plataforma de operación con baranda alrededor de la caja, escalera de acceso, quemadores visibles (8 cilindros cortos en la cara frontal), dintel y conducto de transferencia entre caja y chimenea (caja horizontal elevada), compuerta de chimenea.
4. Intercambiadores horizontales (E-2501A/B, E-2504A/B, E-6802A/B...): canal flotante con bonete abombado en un extremo, silletas dobles, boquillas bridadas arriba/abajo en ambos extremos.
5. Bombas (G-*): base/skid de concreto, volante (cilindro achatado), motor eléctrico (cilindro horizontal con aletas longitudinales), coupling guard (caja semi transparente), succión y descarga con bridas.
6. Compresores G-2510A/B: skid metálico, cuerpo con cilindros en V, supresores de pulsación (cilindros verticales en succión y descarga), motor.
7. Aero-condensadores (E-2502, E-6808): estructura de rack con 2 bancos de tubos abanico + 2 ventiladores (cilindro achatado con aspas simples) + motor de ventilador; en modo demo los ventiladores deben GIRAR lentamente (animación en el render loop).
8. Tambor/skid de filtro M-2500 y tambores verticales: patas o patines y boquillas bridadas.

D) ESTRUCTURAS Y CIVIL:
1. Pipe rack: columnas (hoy existen) + travesaños longitudinales en 2 niveles + crucetas diagonales en los vanos extremos + zapatas de concreto en la base.
2. Piso de la planta: sustituye el suelo plano por zonas de concreto con juntas de dilatación (líneas) y un borde de zoneado por color muy sutil (usa los colores del zoneado ya existentes, al 5 % de opacidad).
3. Antorcha: añade un stack de antorcha al final del rack (donde va la purga PIC-283B) con tip y llama apagada (sin animación de fuego).

E) CALIDAD Y RENDIMIENTO (obligatorio):
1. Presupuesto: la escena completa de HDT-2500 ≤ 150.000 triángulos y ≤ 120 draw calls. Usa geometrías compartidas + InstancedMesh para pernos, peldaños, barandas y bridas repetidas. Merge por material donde no haya picking individual.
2. El picking (tap en pantalla → seleccionar equipo) DEBE seguir funcionando: todo componente añadido debe heredar userData.tag_dti del equipo padre o quedar fuera del raycast.
3. Mantén las capas existentes (pipes, labels, racks, flow) y sus toggles.
4. Añade al HUD del visor un contador discreto de FPS y triángulos (esquina, tipografía pequeña, activable con doble tap sobre el logo) para que yo verifique el rendimiento.
5. Presupuesto de LOD: si la cámara está a más de 80 m, oculta pernos, radios de volante, peldaños y barandas (grupos "detail"). Recupéralos al acercar.

F) COMPATIBILIDAD DE DATOS (importante): permite un campo OPCIONAL nuevo por equipo en los registry JSON: "detail": {"platforms_m": [4.0, 8.0], "ladder": true, "nozzles": [{"elev_m": 1.2, "side": "N", "dn_in": 6}]}. Si el campo no existe, genera el detalle automáticamente según el tipo y la altura del equipo (lo que harás por defecto). NO cambies ningún campo existente y NO edites los JSON en esta fase.

CRITERIOS DE ACEPTACIÓN (los verifico yo en el APK/web, sin programar):
1. Al abrir el visor HDT-2500 veo bridas en los extremos de las tuberías y codos curvos (no escuadras).
2. La torre D-2503 tiene plataformas con baranda y escalera con jaula desde el suelo.
3. El horno B-2501 tiene 8 quemadores visibles, plataforma y conducto a chimenea.
4. Los ventiladores del aero-condensador E-2502 giran en modo demo.
5. Las válvulas car-seal open se distinguen con candado amarillo.
6. Tocar cualquier equipo lo sigue seleccionando (se resalta y el panel inferior muestra sus instrumentos).
7. FPS visible con doble tap: ≥ 30 fps en Poco X3 Pro con la escena completa.
8. Los toggles de capas siguen funcionando; apagar "Tuberías" oculta también las nuevas bridas y válvulas.

Antes de codificar, preséntame en 10 líneas tu plan de librería de componentes (nombres de funciones y qué componente construye cada una). Después implementa.

---

## PROMPT F2 — CENTRO DE ALARMAS Y EVENTOS (ISA-18.2)

---

Continúa con el proyecto DTI Twin 3D. FASE F2: CENTRO DE ALARMAS Y EVENTOS.

OBJETIVO: Añadir una cuarta pantalla "Alarmas" a la app (nueva ruta ROUTE_ALARMS con icono de campana y badge con el conteo de alarmas activas), que funcione igual en modo demo y en modo MQTT en vivo.

REQUISITOS FUNCIONALES:
1. Motor de alarmas en PlantTwinViewModel (o nuevo AlarmEngine.kt): una alarma se activa cuando un TelemetryTagValue cruza minAlarm/maxAlarm o llega con alarm=true por MQTT. Prioridades según desviación: MEDIA al cruzar el límite, ALTA al superar el 5 % del rango o si quality="bad". Estados: ACTIVA, RECONOCIDA (ACK), DESAPARECIDA (RTN, return-to-normal).
2. Registro de eventos persistente local (DataStore o SQLite con Room, elige lo más ligero): cada alarma guarda tag, equipo, lámina DTI, valor, límite, prioridad, hora de activación, hora de RTN, hora de ACK.
3. Pantalla de Alarmas: lista ordenada por prioridad y hora (ALTA arriba, rojo; MEDIA, ámbar; RTN sin reconocer, gris), con filtros por zona y por unidad, búsqueda por tag. Cada fila: tag + equipo + valor actual vs límite + tiempo transcurrido desde activación + botón "Reconocer". Botón "Reconocer todo" con confirmación.
4. Trazabilidad ISA-18.2: no permitir shelving ni silenciado permanente; el botón de silencio solo acalla el sonido 5 minutos. Sonido opcional de alarma (tono corto) activable en ajustes, respetando el modo silencioso del teléfono.
5. Integración con el visor 3D: cuando haya una alarma activa, el equipo correspondiente debe parpadear en rojo en el visor (pulso suave de emisivo) y al tocar la notificación del panel inferior se abre la pantalla de alarmas filtrada por ese equipo.
6. Integración con el Catálogo: en la tarjeta de cada equipo, chip "N alarmas activas" si aplica.
7. Banner resumen en la parte superior de la app (en las 3 pantallas existentes): franja fina roja/ámbar con conteo de alarmas activas por unidad; tocarla abre la pantalla de Alarmas.
8. En modo MQTT_LIVE las alarmas se derivan del payload (campo "alarm" y calidad), nunca de cálculos locales de límites si el payload ya trae el estado.

CRITERIOS DE ACEPTACIÓN:
1. Al usar "Simular alarma" en el visor, la alarma aparece en la nueva pantalla en menos de 3 segundos con prioridad correcta.
2. Puedo reconocer una alarma y queda con estado reconocida; al volver a la normalidad pasa a RTN con hora exacta.
3. Si cierro y reabro la app, el historial de eventos persiste.
4. El badge del icono de navegación muestra el número de alarmas activas sin reconocer.
5. El equipo en alarma parpadea en el visor 3D en rojo.
6. El filtro por zona funciona con las zonas del registry (Z1_BOMBEO, etc. en HDT; Z1 a Z8 en ALK).
7. No se rompe nada de las pantallas existentes (visor, catálogo, asistente).

Empieza por el motor de alarmas y los tests unitarios del mismo (JUnit, en app/src/test), luego la UI. Preséntame el plan antes de codificar.

---

## PROMPT F3 — TENDENCIAS HISTÓRICAS (sparklines y pantalla de tendencias)

---

Continúa con el proyecto DTI Twin 3D. FASE F3: TENDENCIAS HISTÓRICAS.

OBJETIVO: Poder ver la evolución temporal de cualquier tag, primero con buffer local y luego (cuando exista el backend F6) contra el histórico de TimescaleDB.

REQUISITOS FUNCIONALES:
1. Buffer circular en memoria (y persistido opcionalmente) de 300 muestras por tag, alimentado tanto por el generador demo como por MQTT en vivo. Sello de tiempo ISO8601 por muestra.
2. Sparkline en la tarjeta del panel de equipo seleccionado del visor (y en la tarjeta de equipo del catálogo): mini gráfica de 60 puntos del primer instrumento principal, dibujada con Canvas de Compose, color según estado (normal azul del tema, alarma rojo).
3. Nueva pestaña o pantalla "Tendencias" accesible desde el panel del equipo seleccionado y desde el catálogo: gráfica grande interactiva con: selección de hasta 4 tags simultáneos (selector con búsqueda), ventana temporal (5 min / 15 min / 1 h / toda la memoria), pinch-zoom horizontal y arrastre para desplazar, líneas de límites minAlarm/maxAlarm discontinuas, leyenda con valor actual de cada tag, eje Y auto-escala con unidades, eje X con hora local.
4. Trazo suave, colores del tema, sin librerías de terceros: implementa el chart con Canvas de Compose puro.
5. Exportar: botón para compartir los datos de la ventana visible como CSV (tag, ts, val, unit) vía intent de compartir de Android (guardar en Downloads y/o compartir).
6. Prepara (pero NO conectes todavía) un cliente REST opcional con base URL configurable en la misma pantalla de ajustes de MQTT: GET /api/telemetry/history?tag=...&from=...&to=... — déjalo detrás de un interruptor "Fuente: Local / Servidor" que por defecto queda en Local. Documenta en un comentario el formato esperado de respuesta (JSON array [{ts, val, unit}]).
7. En modo "Regeneración" (HDT-2500), las tendencias deben reflejar el cambio del split-range PIC-283A→0 % y PIC-283B→42 % (ya lo hace el generador demo: verifica que la gráfica lo muestre).

CRITERIOS DE ACEPTACIÓN:
1. Dejo la app abierta 3 minutos en demo y la sparkline muestra la historia, no solo un punto.
2. Abro tendencias de PIC-283A y PIC-283B juntas, cambio a modo Regeneración y veo el cruce (A baja a 0, B sube a ~42).
3. El pinch-zoom funciona fluido y las líneas de alarma se ven discontinuas.
4. Exporto CSV y lo abro en Excel: columnas tag, ts, val, unit correctas.
5. Rendimiento: la pantalla de tendencias se desplaza a 60 fps con 4 tags × 300 muestras.

Preséntame el plan de buffers y pantallas antes de codificar.

---

## PROMPT F4 — SINÓPTICO 2D INTERACTIVO ESTILO P&ID

---

Continúa con el proyecto DTI Twin 3D. FASE F4: SINÓPTICO 2D INTERACTIVO.

OBJETIVO: Nueva quinta pantalla "Sinóptico" que muestra el DIAGRAMA DE FLUJO DE PROCESO de la unidad activa en 2D (estilo mimico de sala de control, no una copia exacta del P&ID), generado automáticamente desde el registry JSON, con valores en vivo.

REQUISITOS FUNCIONALES:
1. Genera un grafo de proceso a partir de "equipments" + "pipes" del registry: nodos = equipos (posiciona por zona: columnas por zona Z1→Z6 en HDT y Z1→Z8 en ALK, de izquierda a derecha, usando el flujo lógico: carga → horno → reactor → flash → fraccionamiento; en ALK: ácido → reacción → regeneración → despojador → depropanizadora → neutralización). Flechas con los servicios ("service") como etiqueta y el diámetro como grosor de línea.
2. Dibuja con SVG embebido en un WebView (reutiliza el patrón del visor 3D) o con Canvas de Compose — elige la opción más simple y mantenible, y justifica en una línea.
3. Símbolos simplificados por tipo (ISA-5.1 inspirado, sin exagerar): recipiente vertical = rectángro vertical con extremos redondeados; torre = rectángro alto con platos indicados por líneas; bomba = círculo con triángulo interno; intercambiador = círculo con línea zigzag interna; horno = rectángro con llama estilizada dentro; compresor = trapecio; válvulas = los dos triángulos encontrados, car-seal open con candado.
4. Sobre cada equipo: tag_dti en negrita + valor del instrumento principal en vivo (del mapa de telemetría) con unidad; color del marco según estado (normal/alarma). Los instrumentos adicionales en tarjetas al tocar el equipo.
5. Interacción: tocar equipo → panel inferior con función, lámina DTI, instrumentos con valores, y botones "Ver en 3D" (navega al visor y hace focusEquipment) y "Consultar a Gemini".
6. Animación de flujo: dashes animados en las tuberías del servicio principal en dirección del flujo, activable/desactivable con un botón.
7. Zoom y pan con gestos (pellizco y arrastre) y botón "ajustar a pantalla".
8. El sinóptico debe poder mostrar las dos unidades (selector existente) y reaccionar al modo Regeneración de HDT-2500: en modo Regeneración, la línea de purga a antorcha (HP-31X hacia PIC-283B) se resalta en naranja y la de reciclo (PIC-283A → D-2506) se atenúa.

CRITERIOS DE ACEPTACIÓN:
1. Veo el flujo de proceso completo de HDT-2500 de izquierda a derecha: M-2500/G-2501 → E-2501 → B-2501 → D-2501 → E-2502 → D-2502 → D-2503 → D-2504, más el reciclo G-2510 → D-2506.
2. Los valores en vivo se actualizan cada 2 s en modo demo.
3. Al forzar una alarma, el marco del equipo en el sinóptico se pone rojo.
4. "Ver en 3D" me lleva al visor y enfoca el equipo.
5. El zoom con pellizco funciona y "ajustar a pantalla" restaura la vista.
6. En modo Regeneración se resalta la purga a antorcha.

Preséntame primero el layout propuesto del grafo para las dos unidades (lista de columnas por zona) y luego implementa.

---

## PROMPT F5 — VERSIÓN WEB PWA (misma app en el navegador)

---

Continúa con el proyecto DTI Twin 3D. FASE F5: VERSIÓN WEB PWA.

OBJETIVO: Que el mismo gemelo digital funcione en el navegador de escritorio/tableta como Progressive Web App instalable, sin duplicar código de lógica, partiendo de la carpeta public/ de la plantilla de AI Studio.

REQUISITOS FUNCIONALES:
1. Estructura web en public/: index.html + app.js + los mismos data/*.json y el mismo plant_viewer_3d.html y js/ (cópialos o compártelos, evita divergir: si no se puede compartir, genera los web assets desde los de la app con un script de copia documentado).
2. Reproduce las 5 pantallas de la app Android en web: Visor 3D, Catálogo DTI, Alarmas, Tendencias, Sinóptico, Asistente IA — con navegación lateral en escritorio (NavigationRail equivalente) y barra inferior en móvil. Vanilla JS o un framework ligero a tu elección, justifica en 2 líneas.
3. Modo MQTT idéntico: diálogo de conexión (URL WebSocket, usuario, contraseña), nada de credenciales quemadas; estado de conexión visible; solo lectura.
4. Asistente IA en web: NO puede usar Firebase AI Logic del APK; en web usa el patrón de AI Studio de llamada server-side (el applet ya declara MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API): implementa un endpoint mínimo en el runtime del applet que haga de proxy al modelo Gemini con el MISMO system prompt de ProcessAiViewModel.kt (extrae el texto del system prompt a un archivo compartido o duplícalo con un comentario de sincronización).
5. PWA: manifest.json (nombre DTI Twin 3D, iconos desde los existentes, display standalone, theme color del tema), service worker con caché de shell y de los assets locales para funcionamiento offline completo en modo demo (la app web debe poder abrirse sin internet y mostrar el modo demo; MQTT e IA sí requieren red).
6. Responsivo: en escritorio, el visor 3D con panel lateral de equipo a la derecha y HUD arriba; en móvil, igual que el APK.
7. Teclado: atajos en escritorio (1-5 cambian pantalla, F enfoca equipo seleccionado, L alterna etiquetas, P tuberías, R racks, G flujo, Esc cierra paneles).
8. Botón "Instalar app" cuando el navegador lo permita (evento beforeinstallprompt).
9. En el README de la fase: cómo probarlo localmente (python -m http.server o npx serve) y cómo publicarlo (Cloud Run desde AI Studio, o GitHub Pages con el workflow que propongas).

CRITERIOS DE ACEPTACIÓN:
1. Abro la web en el navegador del PC y veo las mismas 5 pantallas con datos reales del registry.
2. Instalo la PWA desde Chrome y abre standalone con su icono.
3. Con internet cortado, la PWA abre y el modo demo funciona (visor + catálogo + sinóptico + tendencias locales).
4. Conecto MQTT en la web contra mi broker (wss://) y los valores en vivo llegan igual que en el APK.
5. El asistente IA responde en web con el mismo tono técnico en español.
6. Los atajos de teclado funcionan en escritorio.
7. No se rompe el APK: los cambios solo tocan public/ y archivos compartidos documentados.

Preséntame la estructura de archivos propuesta antes de codificar.

---

## PROMPT F6 — BACKEND DOCKER COMPLETO (Track B: se pega en un CHAT APARTE)

> Este prompt NO va en el applet de AI Studio Build. Ábrelo en un chat normal de Google AI Studio (o cualquier IA de código) y pide el proyecto completo. Después lo ejecutas en tu PC con Docker.

---

Actúa como un ingeniero de software senior especializado en stack open-source industrial (Python/FastAPI, Docker, MQTT, TimescaleDB, Node-RED). Yo soy ingeniero de automatización, no programador: dame todo listo para copiar, con comandos exactos y explicaciones paso a paso en español.

CONTEXTO: Tengo una app Android/web "DTI Twin 3D" (gemelo digital de las unidades ALK-6800 y HDT-2500 de la refinería El Palito) que ya se conecta por MQTT sobre WebSocket en modo SOLO LECTURA a un broker, suscribiéndose a "refineria/elpalito/hdt2500/#" y "refineria/elpalito/alk6800/#". Payload por tag: {"val": <num>, "unit": "<unidad>", "quality": "good|bad", "alarm": <bool>, "ts": "<ISO8601>"}. Ya tengo artefactos sueltos de una iteración previa (docker-compose con 6 contenedores, mosquitto.conf, nginx.conf, flows de Node-RED, main.py FastAPI con endpoints /api/sim/run, /api/sim/status, /api/sim/results/{eq}, /api/sim/stop, /health, un dwsim_bridge.py, scripts SQL de TimescaleDB) pero NO están integrados ni probados.

OBJETIVO: Genera un proyecto backend completo y coherente en la carpeta "backend/" con esta estructura exacta:

backend/
  docker-compose.yml        # 7 servicios con healthchecks y restart policy
  .env.example              # todas las variables documentadas con comentarios
  mosquitto/mosquitto.conf  # MQTT TCP 1883 + WebSocket 9001 + usuarios con contraseña + ACL de solo lectura para el usuario de la app + TLS preparado (comentado)
  nodered/flows.json        # flujo: MQTT → transformación de payload → INSERT a TimescaleDB + websocket broadcast
  nodered/settings.js y package.json
  timescaledb/init/01-schema.sql  # tablas: telemetry(tag, ts, val, unit, quality, alarm) hypertable por ts; alarms_log(id, tag, equipment, priority, activated_at, rtn_at, ack_at); equipments espejo del registry
  timescaledb/init/02-seed.sql    # carga de los 85 equipos (35 HDT + 50 ALK) desde el contrato de tags que te doy abajo
  simulator/main.py         # FastAPI + hilo publicador: simula las dos unidades con los valores nominales y límites que te doy, publica cada 2 s al topic correcto "refineria/elpalito/<unidad>/<ZONA>/<EQUIPO>/<TAG>" con el payload indicado; expone además REST: GET /health, GET /api/telemetry/latest, GET /api/telemetry/history?tag=&from=&to= (JSON array [{ts, val, unit}]), GET /api/alarms/active, POST /api/sim/mode {"unit":"HDT_2500","mode":"NORMAL|REGENERACION"}, y CORS abierto para la PWA
  simulator/requirements.txt
  nginx/nginx.conf          # reverse proxy: / → PWA estática (volumen ./www), /api → simulator, /mqtt → websocket de mosquitto (puerto 80/443 único hacia afuera)
  grafana/provisioning/     # datasource TimescaleDB + dashboard JSON con 4 paneles (tendencias clave HDT, tendencias clave ALK, alarmas activas por zona, calidad de datos)
  README.md                 # guía de arranque en 10 pasos para no programadores, con tabla de puertos, cómo crear usuarios MQTT con mosquitto_passwd, cómo cambiar contraseñas, y cómo conectar la app Android y la PWA (URL ws://IP:9001 o wss:// dominio con TLS)
  Makefile                  # up, down, logs, restart, backup-db, restore-db

DATOS DE LA SIMULACIÓN (úsalos textualmente):
- HDT-2500, zonas: Z1_BOMBEO, Z2_PRECALENTAMIENTO, Z3_HORNO_REACTOR, Z4_CONDENSACION_FLASH, Z5_FRACCIONAMIENTO, Z6_RECICLO_H2.
- Tags nominales (tag / valor / unidad / alarma mín / alarma máx / equipo): PT-2501A 2510 psig 2100 2750 D-2501; TI-2504 340 °C 290 385 D-2501; TI-2505 378 °C 320 420 D-2501; PDIT-2502 18.5 psi 5 35 D-2501; XT-2573 96.5 %Conv 88 100 D-2501; TG-5011 720 °C 400 850 B-2501; TG-5012 680 °C 380 800 B-2502; PT-283 480 psig 410 540 D-2502; LT-7603 62 % 25 85 D-2502; PIC-283A 58 %OP 0 100 D-2502; PIC-283B 0 %OP 0 100 D-2502; TI-2510 165 °C 130 200 D-2503; TI-2511 235 °C 195 270 D-2503; LT-7604 55 % 20 85 D-2503.
- Modo REGENERACION (solo HDT): PIC-283A → 0, PIC-283B → 42 ± 3, PT-283 → 445 ± 4, TI-2504 → 365 ± 2 (transición suave en 60 s, no salto).
- ALK-6800, zonas Z1 a Z8. Tags: PI-6801 148 psig 95 165; LI-6801 54 % 20 85; TI-6803 94 °F 70 125; TI-6804 96 °F 70 125; FI-6802 1470 GPM 1100 1700; LT-6807 52 % 25 80; DI-6807 0.89 sg 0.78 0.96; LT-6808 50 % 25 80; TI-6820 145 °F 110 185; TI-6821 232 °F 190 275; PI-6820 118 psig 85 155; PI-6835 288 psig 220 325; FI-6855 350 GPM 220 440; AI-6829 11.4 pH 8.5 13.5. Equipos por zona: Z1 D-6801/D-6801A/G-6801A/B; Z2/Z3 D-6803/D-6804/G-6802/D-6807 y D-6805/D-6806/G-6803A/B/D-6808; Z4 D-6809/E-6801/D-6811/D-6812; Z5 D-6810/E-6802A/B/M-6801/E-6805/E-6806/D-6813/G-6806A/B; Z6 D-6814/E-6808/D-6815/E-6811/D-6816/D-6817/D-6818/D-6819/D-6820; Z7 D-6821/D-6822/D-6823/D-6824/D-6826/D-6829; Z8 D-6827/D-6828/M-6802A/B.
- Variación: onda senoidal lenta (periodo 60-90 s) + ruido gaussiano leve (2 % del rango), con saltos de alarma ocasionales programables por variable de entorno ALARM_RATE_PCT (default 2 %) para probar las alarmas de la app.

REGLAS:
1. Todo en español (comentarios incluidos). Nada de claves quemadas: usuario/contraseña por .env.
2. El simulador debe poder correr SIN DWSIM (modo "mock" por defecto) y reservar el modo DWSIM con el puente existente como opcional (variable SIM_ENGINE=mock|dwsim; si dwsim falla, degradar a mock y registrar warning).
3. docker compose up -d debe levantar TODO y el healthcheck de cada servicio debe pasar en 60 s.
4. TimescaleDB: retención configurable (default 30 días), compresión después de 7 días.
5. Seguridad: usuario "app_read" con ACL read-only en el patrón refineria/#; usuario "simulator" read-write; documentación de cómo generar el hash de contraseñas.
6. Dame primero el árbol de archivos completo y el docker-compose.yml; luego cada archivo completo de uno en uno; al final los 10 pasos de arranque y una tabla de verificación (qué comprobar en cada servicio).

---

## PROMPT F7 — ASISTENTE IA CON CONOCIMIENTO P&ID (grounding con láminas y funciones)

---

Continúa con el proyecto DTI Twin 3D. FASE F7: ASISTENTE IA CON CONOCIMIENTO P&ID.

OBJETIVO: Convertir el Asistente IA en un ingeniero de procesos que CONOCE los P&ID reales y puede CONSULTAR el estado actual del gemelo antes de responder.

REQUISITOS FUNCIONALES:
1. System prompt maestro (ya existe una base en ProcessAiViewModel.kt): reorganízalo en secciones: (a) rol y audiencia; (b) unidad ALK-6800 con zonas Z1-Z8 y equipos clave; (c) unidad HDT-2500 con tags auditados obligatorios (D-2501 reactor alias R-2501, B-2501 horno TG-5011 720 °C corte 850, B-2502 rehervidor TG-5012 680 °C corte 800 NO M-2501, M-2500 filtro, D-2502 flash HP con split-range PIC-283A/B, D-2503 despojadora 165/235 °C, G-2510A/B reciclo); (d) regla de seguridad OT IEC 62443 (solo lectura, DMZ, ninguna maniobra); (e) estilo de respuesta (español técnico, citar tag y lámina DTI SIEMPRE, estructurar causa→efecto→acción).
2. Añade al contexto de cada consulta (buildPlantContextHeader): estado del modo (DEMO/MQTT), unidad activa, alarmas activas con prioridad (si la fase F2 está hecha), últimos 5 eventos, y el equipo seleccionado con TODOS sus instrumentos y valores con unidades y flags de alarma.
3. Prepara el soporte de archivos: en la UI del asistente añade un botón "Adjuntar lámina DTI (PDF)" que permita elegir un PDF de las 13+23 láminas (SAF de Android, application/pdf); el PDF se pasa al modelo como inline data (part de tipo PDF) para preguntas sobre esa lámina específica. Guarda en el estado la lista de láminas adjuntas en la conversación.
4. Botones de consulta rápida (chips sugeridos): "Diagnóstico del split-range PIC-283A/B", "Modos de falla de D-2501", "Qué lámina muestra el rehervidor de D-2503", "Resume las alarmas activas", "Balance del despojador D-2503".
5. Respuestas estructuradas: pide al modelo usar formato corto: Hallazgo / Evidencia (tags y valores actuales) / Acción recomendada. Máximo 250 palabras salvo que le pida detalle.
6. Historial: persistencia de la última conversación en local (DataStore) y botón "Nueva consulta" ya existente.
7. Mantén el fallback gemini-4-hydrogen → gemini-3.5-flash-lite y los niveles de pensamiento; en pensamiento profundo sube el límite a 600 palabras y pide árbol de causas.
8. NO subir las láminas completas a ningún servicio externo sin mi confirmación: si el modelo requiere subir archivos, avísame con un diálogo claro la primera vez.

CRITERIOS DE ACEPTACIÓN:
1. "Qué lámina muestra el rehervidor de D-2503" responde B-2502 y cita la lámina 0007 (verificable contra el registry).
2. Con una alarma forzada en D-2501, "Resume las alarmas activas" menciona tag, valor, límite y equipo.
3. Adjunto la lámina 0003 y pregunto "¿qué instrumentos hay en el reactor?" — la respuesta los enumera correctamente del PDF.
4. Las respuestas citan siempre tags y láminas.
5. El botón de pensamiento profundo produce respuestas con árbol de causas.

Preséntame el nuevo system prompt completo para mi revisión ANTES de tocar código.

---

## PROMPT F8 — HIGIENE DEL REPOSITORIO (README, licencia, tests, limpieza)

---

Continúa con el proyecto DTI Twin 3D. FASE F8: HIGIENE DEL REPOSITORIO.

OBJETIVO: Dejar el repositorio GitHub (carloscdss/Prueba-nueva-plata) con aspecto y calidad de proyecto open-source profesional. Haz exactamente esto:

1. README.md en la raíz (español, con sección en inglés de 5 líneas al final): título "DTI Twin 3D — Gemelo Digital de Refinería", badges (Android CI, licencia MIT, versión), descripción, capturas (usa las rutas de public/assets/aistudio/Screenshot_*.jpg existentes como placeholders en docs/screenshots/), características, arquitectura (diagrama ASCII de las capas: app Android/PWA ↔ MQTT ↔ backend Docker), contrato MQTT, estructura del repositorio, cómo compilar (Android Studio y GitHub Actions con el secreto GOOGLE_SERVICES_JSON_B64), cómo conectar el broker, hoja de ruta (checklist), avisos de seguridad IEC 62443, créditos de las fuentes DTI (M.W. Kellogg / VEPICA / PDVSA) y licencia.
2. LICENSE: MIT a nombre del propietario del repositorio, año 2026.
3. Limpieza de public/assets/aistudio/: conserva SOLO la versión más reciente de cada artefacto y renómbralos sin hashes (por ejemplo hdt2500_registry.json, docker-compose.yml.txt, main.py...); mueve los artefactos del backend a la carpeta backend/legacy/ (los reemplazará la fase F6); borra los duplicados (registry __1__ a __4__, scene __1__ a __3__, docker-compose __1__/__2__, env __1__/__2__). Actualiza cualquier referencia a esas rutas.
4. Tests unitarios JUnit en app/src/test/: (a) DemoTelemetryGenerator: valores dentro de límites en modo normal, alarmas correctas en modo forzado, split-range correcto en modo regeneración; (b) PlantRegistryRepository: carga de ambos registry desde assets en Robolectric, conteo de equipos (35 y 50), zona y lámina correctas para D-2501 y B-2502, pipes car-seal open detectados.
5. CI: añade al workflow existente un job "test" que ejecute los tests antes del build del APK (el build solo corre si los tests pasan).
6. .github/ISSUE_TEMPLATE: plantilla de reporte de bug (unidad, pantalla, pasos, captura) y de propuesta de mejora.
7. CHANGELOG.md con formato Keep a Changelog: entrada 0.1.0 (estado actual: visor 3D, catálogo, asistente, MQTT demo) y entradas placeholder por fase.
8. .gitignore: verifica que ignora build/, .gradle/, local.properties, *.keystore salvo debug, .env, google-services.json.
9. Descripción y topics del repo: dame el texto exacto para pegar en la configuración de GitHub (descripción de una línea + topics: digital-twin, scada, threejs, android, kotlin, refinery, pdvsa, mqtt, gemini, iec-62443).

CRITERIOS DE ACEPTACIÓN:
1. El README renderiza bien en GitHub (tablas, badges, diagrama ASCII alineado).
2. Los duplicados desaparecen del repo y `git ls-files | wc -l` baja al menos en 10 archivos.
3. El job de tests pasa en GitHub Actions y el APK se sigue compilando.
4. CHANGELOG y LICENSE presentes y correctos.

Muéstrame primero el README completo en texto plano para mi aprobación, después aplica el resto.

---

## PROMPT F9 — ENDURECIMIENTO IEC 62443 (seguridad OT)

---

Continúa con el proyecto DTI Twin 3D. FASE F9: ENDURECIMIENTO DE SEGURIDAD OT.

OBJETIVO: Asegurar que el gemelo digital sea desplegable de forma segura y auditabile, alineado a IEC 62443-3-3 (niveles SL 1-2 razonables para un sistema de solo lectura).

REQUISITOS:
1. Conexión MQTT: soportar y PREFORMATEAR wss:// (TLS) además de ws://; si el usuario introduce ws:// mostrar aviso claro "Conexión sin cifrar — usar solo en red de laboratorio" y registrar la elección; guardar la última URL exitosa (sin contraseña NUNCA: usuario sí, contraseña no).
2. Credenciales: la contraseña vive solo en memoria durante la sesión; prohibido persistirla; borrarla al desconectar.
3. App Check de Firebase ya está: verifica su aplicación correcta (attestation en cada llamada al modelo) y documenta cómo activar "Enforcement" en la consola.
4. Pantalla "Acerca de / Seguridad" nueva en ajustes: matriz de riesgos sencilla (tabla: amenaza / control implementado / estado), versiones de componentes, y el texto de política: "Este gemelo digital es un sistema de VISUALIZACIÓN de solo lectura. Ninguna funcionalidad escribe en sistemas de control. Toda conexión a datos de planta debe realizarse a través de un broker MQTT en DMZ con usuario de solo lectura y TLS."
5. Certificados: opción de anclar (pinning) el certificado del broker (campo SHA-256 del certificado en ajustes; si se establece, verificar en el handshake).
6. Auditoría local: registro inmutable (append-only) de: conexiones MQTT (host, usuario, resultado, hora), adjuntos de láminas al asistente y respuestas largas; exportable como CSV desde la pantalla de seguridad.
7. Preparar la app para el backend de la fase F6: pantalla de ajustes con URL base REST (https://) y URL WebSocket (wss://) configurables, con botón "Probar conexión" que valide /health y muestre latencia.
8. Documento docs/SECURITY.md en el repositorio: modelo de amenazas resumido, arquitectura de zonas y conductos recomendada (Nivel 0-1 campo → Nivel 2 HMI → DMZ broker de solo lectura → gemelo), checklist de despliegue seguro, y qué NO hacer jamás (nunca abrir el broker a internet sin TLS+ACL, nunca usuario read-write en la app, nunca conectar la app directamente al PLC).
9. Tests: unit test del validador de URLs (rechazar URLs malformadas, aceptar ws/wss con puerto), del borrado de credenciales al desconectar.

CRITERIOS DE ACEPTACIÓN:
1. Conecto con wss:// (contra mi broker de pruebas con TLS) y funciona; con ws:// veo el aviso.
2. Después de desconectar, no queda rastro de la contraseña (verificable buscando en los archivos de la app con Android Studio Device Explorer, o con test unitario que lo demuestre).
3. La pantalla de Seguridad muestra la matriz de riesgos y exporta el registro de auditoría.
4. docs/SECURITY.md queda en el repo y el README enlaza a él.
5. Los tests del validador pasan en CI.

---
---

## PROMPTS DE MANTENIMIENTO (usar cuando algo falle)

### PROMPT M-A — Corregir un error (BUG)

---

Continúa con el proyecto DTI Twin 3D. Hay un error que debes corregir.

QUÉ PASÓ (lo que yo hice): [describe: "abrí la app", "toqué X", "cambié a modo regeneración"...]
QUÉ ESPERABA: [describe el resultado esperado]
QUÉ PASÓ REALMENTE: [describe el resultado o error real]
MENSAJE DE ERROR / LOGCAT (si hay): [pega el error completo aquí]
DISPOSITIVO/MODO: [Poco X3 Pro / navegador] · [DEMO_NORMAL / DEMO_REGEN / MQTT_LIVE]

INSTRUCCIONES: identifica la causa raíz, explícamela en 3 líneas en español, corrige SOLO lo necesario (mínimo diff posible, sin refactorizar de paso), y dime exactamente qué archivos tocaste y cómo verifico la corrección. Si el error viene de una librería externa, ofrece un workaround.

---

### PROMPT M-B — Revisión de código antes de subir a GitHub

---

Continúa con el proyecto DTI Twin 3D. Antes de sincronizar con GitHub, haz una revisión de calidad de todo lo que cambiamos en esta sesión:

1. Lista los archivos tocados con un resumen de una línea por archivo.
2. Para cada archivo: ¿compila sin warnings nuevos? ¿hay código muerto, imports sin usar, contraseñas o secretos quemados, cadenas sin traducir al español, TODO/FIXME olvidados?
3. Verifica que NADA rompa el contrato: los registry JSON intactos, los topics MQTT intactos, el system prompt del asistente intacto salvo lo pedido.
4. Verifica los tests: ¿pasan? Si no existen tests para lo nuevo, añádelos mínimos.
5. Dame un veredicto: LISTO PARA SUBIR / NECESITA CAMBIOS (con la lista exacta de cambios).
6. Redáctame el mensaje de commit en formato convencional (feat/fix/docs + descripción corta en español).

---

### PROMPT M-C — Continuar donde quedé (nueva sesión, sin perder contexto)

---

Estoy retomando el proyecto DTI Twin 3D después de una pausa. Lee con atención y continúa.

CONTEXTO: [pega aquí de nuevo el PROMPT 0 COMPLETO]

AVANCE HASTA AHORA (fases terminadas y su resultado): [ejemplo: "F1 listo: bridas, válvulas y escaleras funcionando. F2 a medias: la pantalla de alarmas existe pero el badge no se actualiza."]
ERROR O DUDA ACTUAL: [describe]
SIGUIENTE FASE QUE QUIERO: [F3, F4...]

INSTRUCCIÓN: primero haz un inventario rápido de los archivos actuales y confirma que entiendes el estado. Luego continúa exactamente donde quedó el trabajo, respetando todas las reglas de oro del contexto. No repitas lo que ya está hecho ni reescribas desde cero.

---

## REGLAS PARA ITERAR SIN ROMPER NADA

| Situación | Qué hacer |
|---|---|
| La IA reescribió media app | Responde: "Revertiste cambios no pedidos. Reintenta aplicando SOLO el mínimo diff de la fase, archivo por archivo." |
| El APK no compila en GitHub Actions | Abre el log del workflow, copia las últimas 30 líneas del error y pega el PROMPT M-A. |
| La IA no sabe de un archivo | Pégale el contenido del archivo: "Aquí está el archivo actual X: [contenido]". |
| Se perdió el foco de la conversación | Nuevo chat: PROMPT 0 + PROMPT M-C. |
| Quieres cambiar un tag o dato de proceso | NO lo pidas a la IA de la app: los datos auditados van en los registry JSON. Pregunta primero "¿este dato está en el registry o debería estarlo?" |
| La IA propone una librería nueva | Pide: "Justifica en 2 líneas por qué no se puede sin librería y qué alternativa nativa hay." |
| La IA responde en inglés | "Responde y escribe todo el contenido de UI y comentarios en español, como dice mi contexto." |
| Cambiaste de teléfono/PC | Todo vive en GitHub: clona el repo o vuelve a conectar AI Studio con el repositorio. |

**Recordatorio final:** la fase F6 (backend) se pide en un chat aparte. Las fases F1-F5 y F7-F9 son del applet de AI Studio (frontend Android + web). El orden recomendado es: F1 → F2 → F3 → F5 → F4 → F7 → F8 → F9, con F6 en paralelo cuando quieras levantar el servidor.
