# Backend OT/IT Docker — DTI Twin 3D (ALK-6800 y HDT-2500)

Stack completo de 7 contenedores en red aislada para alimentar en tiempo real la aplicación **Android (Poco X3 Pro)** y la **PWA Web** siguiendo los lineamientos **IEC 62443 (solo lectura para clientes)**.

---

## Tabla de Puertos y Servicios

| Servicio | Puerto(s) | Rol en el gemelo digital |
|---|---|---|
| **nginx** | `80` (y `443` con TLS) | Punto único de exposición: sirve PWA (`/`), proxy REST (`/api/`), WebSocket MQTT (`/mqtt`) y Grafana (`/grafana/`). |
| **mosquitto** | `1883` (TCP), `9001` (WS) | Broker MQTT con ACL por usuario (`app_read` solo lectura, `simulator` read-write). |
| **simulator** | `8000` | FastAPI que publica las 2 unidades cada 2 s + API histórica/modos (`SIM_ENGINE=mock\|dwsim`). |
| **timescaledb** | `5432` | PostgreSQL + TimescaleDB: hipertabla `telemetry` (compresión 7 d, retención 30 d) y 85 equipos sembrados. |
| **nodered** | `1880` | Orquestador de flujos: valida payloads MQTT, inserta en TimescaleDB y difunde por WebSocket `/ws/telemetry`. |
| **grafana** | `3000` | Dashboards pre-aprovisionados (tendencias HDT-2500, ALK-6800, alarmas por zona y calidad de datos). |
| **openplc** | `8080` (HMI), `4840` (OPC-UA) | PLC virtual IEC 61131-3 con el bloque `PIC_283_split.st` listo para pruebas OT. |

---

## Arranque paso a paso (10 pasos)

1. **Entra a la carpeta del backend:**
   ```bash
   cd backend
   ```
2. **Sincroniza los archivos 3D y registros hacia la PWA (`public/assets`):**
   ```bash
   make sync-pwa
   ```
3. **Crea tu archivo de variables `.env` (nunca se sube a GitHub):**
   ```bash
   cp .env.example .env
   nano .env   # Cambia todas las contraseñas
   ```
4. **Genera el archivo de contraseñas de Mosquitto (`mosquitto/passwd`) con `app_read` y `simulator`:**
   ```bash
   make passwd
   ```
   *(O manualmente con Docker:)*
   ```bash
   docker run --rm eclipse-mosquitto:2.0 sh -c \
     "touch /tmp/pw && mosquitto_passwd -b /tmp/pw simulator TU_CLAVE_SIM && mosquitto_passwd -b /tmp/pw app_read TU_CLAVE_APP && cat /tmp/pw" \
     > mosquitto/passwd
   ```
5. **Levanta los 7 contenedores:**
   ```bash
   make up
   ```
6. **Verifica que todos los healthchecks pasen a `healthy` (~60 s):**
   ```bash
   docker compose ps
   ```
7. **Comprueba la API del simulador:**
   ```bash
   curl http://localhost/api/telemetry/latest | head -c 300
   curl http://localhost:8000/health
   ```
8. **Abre la PWA Web desde Nginx:**
   Navega a `http://localhost/` (o `http://<IP_DE_TU_PC>/`).
9. **Conecta la app Android (Poco X3 Pro) o la PWA Web vía MQTT:**
   - **En red de laboratorio local:** URL `ws://<IP_DE_TU_PC>:9001` (o `ws://<IP_DE_TU_PC>/mqtt`), usuario `app_read`, contraseña configurada en el paso 4. La app mostrará el aviso informativo de conexión sin cifrar.
   - **En producción con TLS (recomendado IEC 62443):** coloca Nginx o Mosquitto detrás de un certificado válido y usa `wss://tu-dominio/mqtt` + el mismo usuario `app_read` (solo lectura).
10. **Prueba el cambio al modo Regeneración (rampa suave de 60 s en HDT-2500):**
    ```bash
    curl -X POST http://localhost/api/sim/mode \
      -H "Content-Type: application/json" \
      -d '{"unit":"HDT_2500","mode":"REGENERACION"}'
    ```

---

## Cómo probar la PWA localmente sin Docker

Si solo deseas probar la PWA en el navegador (Modo Demo offline o con Gemini proxy):

```bash
./scripts/sync_web_assets.sh
# Opción 1 (solo demo offline):
python3 -m http.server 8088 --directory public
# Opción 2 (con Asistente IA Gemini usando tu clave en el servidor):
GEMINI_API_KEY="tu_clave" node scripts/web_dev_server.mjs
```

---

## Verificación por servicio

| Servicio | Qué comprobar | Resultado esperado |
|---|---|---|
| `mosquitto` | `docker compose logs mosquitto` | Sin errores de `acl.conf` ni `passwd`; escucha en `1883` y `9001`. |
| `timescaledb` | `docker exec dti_timescaledb psql -U dti -d dti_twin -c "SELECT unit, COUNT(*) FROM equipments GROUP BY unit;"` | `HDT_2500: 35` y `ALK_6800: 50`. |
| `simulator` | `curl http://localhost:8000/health` | `"status": "ok"`, `"mqtt_connected": true`, `"tags_count": ...`. |
| `nodered` | Abrir `http://localhost:1880` | Flujo `DTI Twin 3D` activo conectando `mosquitto` → `timescaledb`. |
| `grafana` | Abrir `http://localhost/grafana/` (`admin` / `$GRAFANA_PWD`) | Dashboard `DTI Twin 3D` mostrando curvas en vivo. |
| `openplc` | Abrir `http://localhost:8080` | HMI OpenPLC accesible; archivo `PIC_283_split.st` en `/config/openplc`. |
| `nginx` | Abrir `http://localhost/` | Carga la PWA y conecta `/api/` y `/mqtt` sin CORS. |
