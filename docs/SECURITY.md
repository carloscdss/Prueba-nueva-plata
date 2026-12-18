# Seguridad OT — DTI Twin 3D (Alineado a IEC 62443-3-3)

> **Política escrita de operación:**
> *Este gemelo digital es un sistema de **VISUALIZACIÓN de solo lectura**. Ninguna funcionalidad escribe en sistemas de control. Toda conexión a datos de planta debe realizarse a través de un broker MQTT en DMZ con usuario de solo lectura y TLS.*

---

## 1. Modelo de Amenazas Resumido

| Amenaza | Vector de ataque | Control implementado en DTI Twin 3D | Nivel objetivo |
|---|---|---|---|
| **Modificación no autorizada en campo** | Envío de setpoints o comandos desde app móvil/web al PLC | Clientes Android y PWA sin llamadas `publish()`; ACL estricta en Mosquitto (`user app_read` → `topic read refineria/#`). | IEC 62443 SL-2 |
| **Robo o filtración de credenciales MQTT** | Lectura del almacenamiento local (`DataStore`/`localStorage`) o sniffing en red | La contraseña vive **exclusivamente en memoria RAM** durante la sesión y se descarta al desconectar. Preferencia `wss://` TLS con alerta visible al usar `ws://`. | IEC 62443 SL-2 |
| **Suplantación de broker / MITM** | Proxy o certificado falso en red corporativa/planta | Soporte opcional de **Certificate Pinning SHA-256** (`SecurityValidator.normalizeSha256Pin` + `CertificatePinner` OkHttp) para conexiones HTTPS/REST y verificación TLS. | IEC 62443 SL-2 |
| **Abuso no autorizado de la API Gemini** | Extracción del binario APK para invocar Firebase AI Logic | Integración con **Firebase App Check** (Play Integrity / reCAPTCHA / Debug en compilación dev) adjuntando tokens de atestación en cada solicitud. | Protección API |
| **Fuga documental de planos DTI** | Subida accidental de láminas PDF a servicios externos | Diálogo explícito de consentimiento previo antes de habilitar el selector PDF y registro de auditoría por cada lámina adjuntada. | Gobierno de datos |
| **Falta de trazabilidad** | Conexiones fallidas o consultas sin registro | Bitácora local **append-only** (300 eventos) exportable a CSV desde la pantalla *Seguridad / Acerca de*. | Auditoría SL-1 |

---

## 2. Arquitectura de Zonas y Conductos Recomendada

```text
+-----------------------------------------------------------------------+
| ZONA 0 (Campo OT)                                                     |
|   Sensores, transmisores, válvulas, PLCs reales                       |
|   Conexión: únicamente HMI certificado del fabricante en sala control |
+-----------------------------------+-----------------------------------+
                                    | (Firewall unidireccional / Diodo)
                                    v
+-----------------------------------------------------------------------+
| ZONA 1 (Control SCADA Sala de Control)                                |
|   SCADA certificado, OpenPLC / DCS                                    |
+-----------------------------------+-----------------------------------+
                                    | (Replicación unidireccional OPC-UA)
                                    v
+-----------------------------------------------------------------------+
| ZONA 2 (DMZ Industrial)                                               |
|   Servidor OPC-UA espejo solo lectura + Nginx Reverse Proxy HTTPS/WSS  |
+-----------------------------------+-----------------------------------+
                                    | (Puerto 443 WSS / HTTPS únicamente)
                                    v
+-----------------------------------------------------------------------+
| ZONA 3 (Red Gemelo Digital — Solo Lectura)                            |
|   Mosquitto (ACL read-only para app_read) · FastAPI · TimescaleDB     |
|   Clientes: App Android (Poco X3 Pro) · PWA Web                       |
|   SIN RUTA DE ESCRITURA HACIA ZONA 2 NI ZONA 0                        |
+-----------------------------------------------------------------------+
```

---

## 3. Cómo activar Firebase App Check Enforcement

La aplicación ya inicializa `FirebaseAppCheck` (`PlayIntegrityAppCheckProviderFactory` en release y `DebugAppCheckProviderFactory` en debug). Para exigir verificación estricta en el servidor:

1. Entra a [Firebase Console](https://console.firebase.google.com/) y selecciona tu proyecto.
2. En el menú lateral ve a **Build → App Check**.
3. En la pestaña **Apps**, registra la huella **SHA-256** de tu keystore de lanzamiento/debug bajo **Play Integrity** (Android).
4. Ve a la pestaña **APIs**, busca **Firebase AI Logic** (o Vertex AI / Gemini Developer API) y pulsa **Enforce (Aplicar)**.
5. A partir de ese momento, Firebase rechazará cualquier petición al modelo que no provenga de un APK legítimo con token App Check válido.

---

## 4. Checklist de Despliegue Seguro

- [ ] Cambiar todas las contraseñas por defecto en `backend/.env` antes de levantar Docker.
- [ ] Generar `backend/mosquitto/passwd` separando `simulator` (escritura) y `app_read` (solo lectura).
- [ ] Habilitar certificados TLS reales en Nginx/Mosquitto y conectar clientes usando `wss://` y `https://`.
- [ ] Fijar la huella SHA-256 del certificado en la pantalla **Seguridad** de la app si se despliega en red cerrada.
- [ ] Activar **App Check Enforcement** en Firebase Console y configurar el secreto `GOOGLE_SERVICES_JSON_B64` en GitHub Actions.

---

## 5. Qué NO hacer jamás

1. **NUNCA** exponer el puerto `1883` o `9001` sin TLS ni `allow_anonymous false` a Internet pública.
2. **NUNCA** entregar credenciales con permisos `readwrite` a la app Android ni a la PWA Web.
3. **NUNCA** conectar la app móvil o el simulador directamente contra la IP de un PLC real en Zona 0/1.
4. **NUNCA** persistir contraseñas MQTT en el código fuente, JSONs o preferencias del dispositivo.
5. **NUNCA** commitear `.env`, `app/google-services.json` ni `mosquitto/passwd` al repositorio Git.
