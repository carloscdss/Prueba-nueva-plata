/**
 * settings.js  -  Configuracion de Node-RED para el Gemelo Digital HDT-2500
 * -----------------------------------------------------------------------
 * Ruta de montaje (segun docker-compose.yml del stack HDT-2500):
 *     ./nodered/settings.js  ->  /data/settings.js
 *
 * Editor HMI:     http://localhost:1880/
 * Endpoints API:  http://localhost:1880/api/<endpoint>
 *
 * Nodos adicionales requeridos (instalados via package.json):
 *   - node-red-contrib-opcua     (cliente OPC-UA contra OpenPLC opc.tcp://openplc:4840)
 *   - node-red-contrib-postgres  (inserciones en TimescaleDB hipertabla tags_ts)
 *   - MQTT core (mqtt-in / mqtt-out / mqtt-broker) viene incluido con Node-RED.
 *
 * Variables de entorno esperadas (definir en .env del stack):
 *   NR_SECRET      - secret para encriptar credentials (flows_cred.json)
 *   NR_ADMIN_PWD   - password del usuario admin del editor Node-RED
 *   MQTT_USER      - usuario del broker Mosquitto
 *   MQTT_PWD       - password del broker Mosquitto
 *   PG_PWD         - password del rol hdt en TimescaleDB
 *   OPCUA_URL      - endpoint OPC-UA (opc.tcp://openplc:4840)
 *   TIMESCALE_URL  - cadena JDBC/PG del historian (postgres://hdt:${PG_PWD}@timescaledb:5432/hdt2500)
 */

module.exports = {

    // ====================================================================
    // 1. SECRET DE CREDENCIALES
    // ====================================================================
    // credentialSecret se usa para encriptar flows_cred.json (passwords de
    // broker MQTT, BD, etc.). Se carga desde la variable de entorno NR_SECRET
    // para que no quede quemada en la imagen. Si no esta definida, se usa un
    // fallback de desarrollo (NO usar en produccion).
    credentialSecret: process.env.NR_SECRET || "hdt2500-dev-secret-change-me",

    // ====================================================================
    // 2. RAICES HTTP
    // ====================================================================
    // Editor Node-RED accesible en http://host:1880/  (HMI principal)
    httpAdminRoot: '/',

    // Endpoints HTTP expuestos por los flows (http-in / http-out) bajo /api
    // Ej: GET http://host:1880/api/health
    httpNodeRoot: '/api',

    // Servir estaticos del directorio /data/http (opcional, para assets)
    // httpStatic: '/data/http',

    // ====================================================================
    // 3. BIND Y PUERTO
    // ====================================================================
    uiHost: '0.0.0.0',   // escuchar en todas las interfaces (accesible desde fuera del container)
    uiPort: 1880,

    // ====================================================================
    // 4. AUTENTICACION DEL EDITOR (admin simple)
    // ====================================================================
    // Solo un usuario "admin" con password tomado de NR_ADMIN_PWD.
    // Si la variable no esta definida, el editor queda abierto (solo dev).
    adminAuth: (function () {
        var pwd = process.env.NR_ADMIN_PWD;
        if (!pwd) {
            // Modo desarrollo: sin auth (NO usar en produccion)
            return undefined;
        }
        return {
            type: "credentials",
            users: [{
                username: "admin",
                password: pwd,
                permissions: "*"   // admin total: leer/editar flows, settings, credentials
            }],
            default: {
                permissions: "read"  // usuarios anonimos solo leen (modo dashboard)
            }
        };
    })(),

    // ====================================================================
    // 5. CONTEXTO DE FLOW / NODE / GLOBAL
    // ====================================================================
    // Dos stores:
    //   - memory : rapido, volatil (se pierde al reiniciar) -> default
    //   - file   : persistente en /data/context (sobrevive restarts)
    // Los nodos pueden elegir store con context.set('key', val, 'file')
    contextStorage: {
        memory: {
            module: "memory",
            config: {
                // opciones del modulo memory (sin cache extra)
            }
        },
        file: {
            module: "localfilesystem",
            config: {
                base: "/data/context",   // directorio de persistencia
                cache: false,            // siempre leer de disco (mas lento pero seguro)
                flushInterval: 30        // flush a disco cada 30s
            }
        }
    },

    // ====================================================================
    // 6. FLUJOS
    // ====================================================================
    // Cargar el flow desde /data/flows.json (montado como volumen desde
    // ./nodered/flows/flows.json en el host). Un solo archivo para simplicidad.
    flowFile: 'flows.json',
    flowFilePretty: true,        // JSON indentado (mas facil de leer en git)

    // Auto-flush del flow al disco cuando se edita desde el UI
    functionGlobalContext: {
        // Modulos de Node.js expuestos en context.global dentro de function nodes:
        os: require('os'),
        // path: require('path'),
        // moment: require('moment'),  // descomentar si se instala moment
    },

    // ====================================================================
    // 7. SEGURIDAD Y TUNING
    // ====================================================================
    // Permitir $env(VAR) en propiedades tipo typedInput y credenciales
    // de nodos que lo soportan (mqtt-broker, postgre, etc.)
    envVar: true,

    // Tamaño maximo de payload HTTP (10 MB - suficiente para batches de tags)
    apiMaxLength: '10mb',

    // Deshabilitar el editor en runtime? false = editor activo
    disableEditor: false,

    // Logger: usar la consola de Docker (visible con `docker logs hdt2500_nodered`)
    logging: {
        console: {
            level: "info",      // trace | debug | info | warn | error
            metrics: false,
            audit: false
        },
        // Log de auditoria de accesos al editor (solo si adminAuth esta activo)
        audit: {
            level: "off"        // cambiar a "info" para auditar logins
        }
    },

    // ====================================================================
    // 8. PALETAS DE NODOS EXTERNAS
    // ====================================================================
    // node-red-contrib-opcua y node-red-contrib-postgres se instalan via
    // /data/package.json (ver ./nodered/package.json). No hace falta
    // declararlos aqui; Node-RED los descubre automaticamente en node_modules.
    nodesDir: undefined,

    // ====================================================================
    // 9. BUILD (no tocar - defaults de Node-RED 3.x)
    // ====================================================================
    // Acepta el flow sin forzar migrate de versiones anteriores
    flowEncryption: true   // encriptar credentials del flow con credentialSecret
};
