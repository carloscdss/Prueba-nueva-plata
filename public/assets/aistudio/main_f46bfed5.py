"""
main.py
========
Aplicacion FastAPI del microservicio simulador DWSIM para el gemelo digital
HDT-2500.

Endpoints
---------
* ``POST /api/sim/run``           - Ejecuta simulacion con setpoints dados.
* ``GET  /api/sim/status``        - Estado del simulador (idle/running/error).
* ``GET  /api/sim/results/{eq}``  - Ultimos resultados calculados por equipo.
* ``POST /api/sim/stop``          - Detiene la simulacion en curso.
* ``GET  /health``                - Healthcheck para Docker.

Variables de entorno
--------------------
* ``DWSIM_PATH``     - Ruta al archivo ``HDT2500.dwxml``.
* ``DWSIM_INSTALL_PATH`` - Directorio de instalacion de DWSIM (DLLs).
* ``MQTT_BROKER``    - Hostname del broker (default ``mosquitto``).
* ``MQTT_PORT``      - Puerto MQTT (default ``1883``).
* ``MQTT_USER``      - Usuario MQTT.
* ``MQTT_PWD``       - Password MQTT.
* ``REGISTRY_PATH``  - Ruta a ``hdt2500_registry.json``.

Levantamiento
-------------
.. code-block:: bash

    uvicorn simulation.api.main:app --host 0.0.0.0 --port 8000
"""
from __future__ import annotations

import json
import logging
import os
import sys
import threading
from datetime import datetime, timezone
from enum import Enum
from pathlib import Path
from typing import Any, Dict, Optional

# ---------------------------------------------------------------------------
# Logging a stdout (Docker lo captura)
# ---------------------------------------------------------------------------
logging.basicConfig(
    level=os.environ.get("LOG_LEVEL", "INFO"),
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
    stream=sys.stdout,
)
logger = logging.getLogger("hdt2500.sim.api")

# ---------------------------------------------------------------------------
# FastAPI + Pydantic v2
# ---------------------------------------------------------------------------
from fastapi import FastAPI, HTTPException, status
from pydantic import BaseModel, Field

# ---------------------------------------------------------------------------
# Modulo puente DWSIM (mismo paquete)
# ---------------------------------------------------------------------------
# Import relativo al paquete ``simulation.api``.
# Si se ejecuta con ``uvicorn simulation.api.main:app`` esto resuelve OK.
try:
    from . import dwsim_bridge as bridge
    from .dwsim_bridge import (
        DWSIMConvergenceError,
        DWSIMNotAvailableError,
        DWSIMObjectNotFoundError,
        FlowsheetNotFoundError,
        FlowsheetNotLoadedException,
        TARGET_EQUIPMENTS,
    )
except ImportError:  # pragma: no cover - ejecucion directa sin paquete
    import dwsim_bridge as bridge  # type: ignore
    from dwsim_bridge import (
        DWSIMConvergenceError,
        DWSIMNotAvailableError,
        DWSIMObjectNotFoundError,
        FlowsheetNotFoundError,
        FlowsheetNotLoadedException,
        TARGET_EQUIPMENTS,
    )

# ---------------------------------------------------------------------------
# paho-mqtt: import diferido para que la app arranque aun sin broker
# ---------------------------------------------------------------------------
try:
    import paho.mqtt.client as mqtt  # type: ignore
    PAHO_AVAILABLE = True
except ImportError:  # pragma: no cover
    mqtt = None  # type: ignore
    PAHO_AVAILABLE = False
    logger.warning("paho-mqtt no instalado; MQTT deshabilitado.")


# ===========================================================================
# Configuracion desde variables de entorno
# ===========================================================================
class Settings:
    """Configuracion cargada al arranque desde variables de entorno."""

    DWSIM_PATH: str = os.environ.get(
        "DWSIM_PATH",
        "/app/flowsheets/HDT2500.dwxml",
    )
    DWSIM_INSTALL_PATH: str = os.environ.get(
        "DWSIM_INSTALL_PATH", "/opt/dwsim"
    )
    REGISTRY_PATH: str = os.environ.get(
        "REGISTRY_PATH",
        "/app/registry/hdt2500_registry.json",
    )
    MQTT_BROKER: str = os.environ.get("MQTT_BROKER", "mosquitto")
    MQTT_PORT: int = int(os.environ.get("MQTT_PORT", "1883"))
    MQTT_USER: Optional[str] = os.environ.get("MQTT_USER")
    MQTT_PWD: Optional[str] = os.environ.get("MQTT_PWD")
    MQTT_CLIENT_ID: str = "hdt2500-sim-api"


settings = Settings()


# ===========================================================================
# Modelo Pydantic v2 de setpoints
# ===========================================================================
class SimulationSetpoints(BaseModel):
    """Setpoints aceptados por ``POST /api/sim/run``.

    Todos los campos son opcionales: si no se envian, se usan los valores
    actuales del flowsheet (cacheado).
    """

    feed_naphtha_kg_h: Optional[float] = Field(
        default=None, ge=0.0,
        description="Caudal masico de carga de nafta al M-2500 (kg/h)",
    )
    h2_makeup_kg_h: Optional[float] = Field(
        default=None, ge=0.0,
        description="Caudal masico de makeup H2 (kg/h)",
    )
    reactor_inlet_T_C: Optional[float] = Field(
        default=None, ge=0.0, le=600.0,
        description="Temperatura entrada reactor D-2501 (degC)",
    )
    reactor_P_barg: Optional[float] = Field(
        default=None, ge=0.0, le=100.0,
        description="Presion reactor D-2501 / tambor flash (barg)",
    )
    furnace_duty_MW: Optional[float] = Field(
        default=None, ge=0.0, le=200.0,
        description="Duty del horno B-2501 (MW)",
    )


class RunResponse(BaseModel):
    """Respuesta de ``POST /api/sim/run``."""

    converged: bool
    results: Dict[str, Dict[str, Any]]
    published: int
    elapsed_ms: int
    ts: str


class StatusResponse(BaseModel):
    """Respuesta de ``GET /api/sim/status``."""

    state: str            # idle | running | error | degraded
    dwsim_available: bool
    flowsheet_loaded: bool
    flowsheet_path: Optional[str]
    last_run: Optional[str]
    last_error: Optional[str]


class HealthResponse(BaseModel):
    status: str
    dwsim: bool
    mqtt: bool
    ts: str


# ===========================================================================
# Estado global del simulador
# ===========================================================================
class SimState(str, Enum):
    IDLE = "idle"
    RUNNING = "running"
    ERROR = "error"
    DEGRADED = "degraded"


class AppState:
    """Estado mutable del microservicio protegido por lock."""

    def __init__(self) -> None:
        self.state: SimState = SimState.IDLE
        self.last_run: Optional[str] = None
        self.last_error: Optional[str] = None
        self.last_results: Dict[str, Dict[str, Any]] = {}
        self.lock = threading.RLock()
        # Cliente MQTT singleton
        self.mqtt_client: Any = None
        self.mqtt_connected: bool = False
        # Registry cacheado
        self.registry: Dict[str, Any] = {}


app_state = AppState()


# ===========================================================================
# Aplicacion FastAPI (se define aqui para que los handlers de ciclo de vida
# puedan registrarse con @app.on_event mas abajo).
# ===========================================================================
app = FastAPI(
    title="HDT-2500 DWSIM Simulation API",
    description=(
        "Microservicio FastAPI + pythonnet que envuelve DWSIM para ejecutar "
        "el flowsheet HDT2500.dwxml del gemelo digital HDT-2500. "
        "Recibe setpoints via REST y publica resultados al broker Mosquitto."
    ),
    version="1.0.0",
    docs_url="/docs",
    redoc_url="/redoc",
)


# ===========================================================================
# Ciclo de vida: arranque y parada
# ===========================================================================
def _connect_mqtt() -> None:
    """Conecta (o reconecta) el cliente MQTT singleton."""
    if not PAHO_AVAILABLE:
        logger.warning("paho-mqtt no disponible; MQTT off.")
        return
    try:
        client = mqtt.Client(
            client_id=settings.MQTT_CLIENT_ID,
            clean_session=True,
        )
        if settings.MQTT_USER and settings.MQTT_PWD:
            client.username_pw_set(settings.MQTT_USER, settings.MQTT_PWD)
        client.connect(settings.MQTT_BROKER, settings.MQTT_PORT, keepalive=60)
        client.loop_start()
        app_state.mqtt_client = client
        app_state.mqtt_connected = True
        logger.info(
            "MQTT conectado a %s:%s como %s",
            settings.MQTT_BROKER, settings.MQTT_PORT, settings.MQTT_CLIENT_ID,
        )
    except Exception as e:  # noqa: BLE001
        logger.error("No se pudo conectar a MQTT (%s:%s): %s",
                     settings.MQTT_BROKER, settings.MQTT_PORT, e)
        app_state.mqtt_connected = False


def _load_registry() -> None:
    """Carga el registry en memoria al arranque (best-effort)."""
    try:
        app_state.registry = bridge.load_registry(settings.REGISTRY_PATH)
        logger.info(
            "Registry cargado: %s (%d equipos)",
            settings.REGISTRY_PATH,
            len(app_state.registry.get("equipments", [])),
        )
    except Exception as e:  # noqa: BLE001
        logger.error("No se pudo cargar registry (%s): %s",
                     settings.REGISTRY_PATH, e)
        app_state.registry = {}


@app.on_event("startup")
async def _on_startup() -> None:
    logger.info("Arrancando microservicio HDT-2500 Sim API ...")
    logger.info("  DWSIM_PATH       = %s", settings.DWSIM_PATH)
    logger.info("  REGISTRY_PATH    = %s", settings.REGISTRY_PATH)
    logger.info("  MQTT_BROKER      = %s:%s", settings.MQTT_BROKER, settings.MQTT_PORT)
    logger.info("  DWSIM_AVAILABLE  = %s", bridge.DWSIM_AVAILABLE)

    _load_registry()
    _connect_mqtt()

    # Probar carga del flowsheet (best-effort). Si falla, el servicio arranca
    # en estado "degraded" y los endpoints devuelven 503.
    if not bridge.DWSIM_AVAILABLE:
        app_state.state = SimState.DEGRADED
        app_state.last_error = bridge.DWSIM_LOAD_ERROR
        logger.warning("Servicio arrancando en modo DEGRADADO (DWSIM no disponible).")
        return

    try:
        bridge.load_flowsheet(settings.DWSIM_PATH)
        app_state.state = SimState.IDLE
        logger.info("Flowsheet precargado OK. Servicio listo.")
    except FlowsheetNotFoundError as e:
        app_state.state = SimState.DEGRADED
        app_state.last_error = str(e)
        logger.warning("Flowsheet no encontrado: %s", e)
    except Exception as e:  # noqa: BLE001
        app_state.state = SimState.DEGRADED
        app_state.last_error = str(e)
        logger.error("Error cargando flowsheet al arranque: %s", e)


@app.on_event("shutdown")
async def _on_shutdown() -> None:
    logger.info("Deteniendo microservicio ...")
    if app_state.mqtt_client is not None:
        try:
            app_state.mqtt_client.loop_stop()
            app_state.mqtt_client.disconnect()
        except Exception:  # noqa: BLE001
            pass


# ---------------------------------------------------------------------------
# Helper: ejecutar simulacion bloqueante con lock global
# ---------------------------------------------------------------------------
def _execute_simulation(setpoints: Dict[str, float]) -> Dict[str, Any]:
    """Ejecuta la simulacion de forma sincrona bajo lock.

    Devuelve la estructura de ``bridge.run_simulation``.
    Lanza excepciones tipadas que el endpoint convierte en HTTP.
    """
    start = datetime.now(timezone.utc)
    out = bridge.run_simulation(
        flowsheet_path=settings.DWSIM_PATH,
        setpoints=setpoints,
        mqtt_client=app_state.mqtt_client,
        registry=app_state.registry or None,
    )
    elapsed_ms = int(
        (datetime.now(timezone.utc) - start).total_seconds() * 1000
    )
    out["elapsed_ms"] = elapsed_ms
    return out


# ===========================================================================
# Endpoints
# ===========================================================================
@app.get("/health", response_model=HealthResponse, tags=["health"])
async def health() -> HealthResponse:
    """Healthcheck para Docker / Kubernetes."""
    return HealthResponse(
        status="ok" if app_state.state != SimState.ERROR else "error",
        dwsim=bridge.DWSIM_AVAILABLE,
        mqtt=app_state.mqtt_connected,
        ts=datetime.now(timezone.utc).isoformat(),
    )


@app.get("/api/sim/status", response_model=StatusResponse, tags=["sim"])
async def get_status() -> StatusResponse:
    """Estado actual del simulador."""
    with app_state.lock:
        return StatusResponse(
            state=app_state.state.value,
            dwsim_available=bridge.DWSIM_AVAILABLE,
            flowsheet_loaded=bridge.get_cached_flowsheet() is not None,
            flowsheet_path=settings.DWSIM_PATH,
            last_run=app_state.last_run,
            last_error=app_state.last_error,
        )


@app.post(
    "/api/sim/run",
    response_model=RunResponse,
    status_code=status.HTTP_200_OK,
    tags=["sim"],
)
async def run_sim(sp: SimulationSetpoints) -> RunResponse:
    """Ejecuta una simulacion DWSIM con los setpoints dados.

    Si otra simulacion esta en curso, devuelve ``409 Conflict``.
    Si DWSIM o el flowsheet no estan disponibles, devuelve ``503``.
    Si DWSIM no converge, devuelve ``502 Bad Gateway`` con detalle.
    """
    # 1) Verificar disponibilidad de DWSIM
    if not bridge.DWSIM_AVAILABLE:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=(
                "DWSIM no disponible. "
                + (bridge.DWSIM_LOAD_ERROR or "Instala pythonnet y DWSIM.")
            ),
        )

    # 2) Verificar que el flowsheet exista
    if not Path(settings.DWSIM_PATH).is_file():
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=(
                f"Flowsheet no encontrado: {settings.DWSIM_PATH}. "
                "Crea el modelo HDT2500.dwxml en DWSIM GUI con el tren "
                "M-2500 -> G-2501 -> E-2501 -> B-2501 -> D-2501 -> E-2502 -> "
                "D-2502 -> D-2503 (rehervidor B-2502)."
            ),
        )

    # 3) Concurrencia: una sola simulacion a la vez
    with app_state.lock:
        if app_state.state == SimState.RUNNING:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=(
                    "Ya hay una simulacion en curso. "
                    "Espera a que termine o llama POST /api/sim/stop."
                ),
            )
        app_state.state = SimState.RUNNING
        app_state.last_error = None

    # 4) Filtrar solo los setpoints enviados (omitir None)
    sp_dict: Dict[str, float] = {
        k: v for k, v in sp.model_dump().items() if v is not None
    }
    logger.info("POST /api/sim/run setpoints=%s", sp_dict)

    try:
        out = _execute_simulation(sp_dict)
    except FlowsheetNotLoadedException as e:
        app_state.state = SimState.ERROR
        app_state.last_error = str(e)
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=f"Flowsheet no cargado: {e}",
        )
    except FlowsheetNotFoundError as e:
        app_state.state = SimState.ERROR
        app_state.last_error = str(e)
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=str(e),
        )
    except DWSIMObjectNotFoundError as e:
        app_state.state = SimState.ERROR
        app_state.last_error = str(e)
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=f"Objeto DWSIM no encontrado: {e}",
        )
    except DWSIMConvergenceError as e:
        app_state.state = SimState.ERROR
        app_state.last_error = str(e)
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail=f"DWSIM no convergio: {e}",
        )
    except DWSIMNotAvailableError as e:
        app_state.state = SimState.DEGRADED
        app_state.last_error = str(e)
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=str(e),
        )
    except Exception as e:  # noqa: BLE001
        app_state.state = SimState.ERROR
        app_state.last_error = str(e)
        logger.exception("Error inesperado en /api/sim/run")
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=f"Error interno: {e}",
        )

    # 5) Guardar resultados y devolver
    with app_state.lock:
        app_state.state = SimState.IDLE
        app_state.last_run = out["ts"]
        app_state.last_results = out["results"]

    return RunResponse(
        converged=out["converged"],
        results=out["results"],
        published=out["published"],
        elapsed_ms=out["elapsed_ms"],
        ts=out["ts"],
    )


@app.get(
    "/api/sim/results/{equipment}",
    response_model=Dict[str, Dict[str, Any]],
    tags=["sim"],
)
async def get_results(equipment: str) -> Dict[str, Dict[str, Any]]:
    """Devuelve los ultimos resultados calculados para ``equipment``.

    Equipos validos: ``B-2501``, ``D-2501``, ``D-2502``, ``D-2503``, ``B-2502``.
    """
    if equipment not in TARGET_EQUIPMENTS:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=(
                f"Equipo '{equipment}' no valido. "
                f"Equipos soportados: {TARGET_EQUIPMENTS}"
            ),
        )
    with app_state.lock:
        results = app_state.last_results.get(equipment)
    if not results:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=(
                f"No hay resultados aun para '{equipment}'. "
                "Ejecuta POST /api/sim/run primero."
            ),
        )
    return results


@app.post("/api/sim/stop", tags=["sim"])
async def stop_sim() -> Dict[str, str]:
    """Detiene la simulacion en curso (si la hay).

    Nota: DWSIM ejecuta su solver en el CLR de .NET, que es bloqueante y no
    interrumpible desde Python. Este endpoint:
      * Marca el estado del servicio como ``idle`` (libera el lock).
      * Recarga el flowsheet desde disco (descarta el estado interno).
    La llamada en curso (si la hay) terminara naturalmente; nuevas llamadas
    quedaran encoladas tras la liberacion del lock.
    """
    with app_state.lock:
        prev = app_state.state
        app_state.state = SimState.IDLE
        app_state.last_error = None
    # Forzar recarga del flowsheet en la proxima llamada
    try:
        bridge.reload_flowsheet(settings.DWSIM_PATH)
    except Exception as e:  # noqa: BLE001
        logger.warning("stop: no se pudo recargar flowsheet: %s", e)
    return {
        "status": "stopped",
        "previous_state": prev.value,
        "ts": datetime.now(timezone.utc).isoformat(),
    }


# ---------------------------------------------------------------------------
# Endpoint raiz informativo
# ---------------------------------------------------------------------------
@app.get("/", tags=["info"])
async def root() -> Dict[str, Any]:
    """Informacion basica del servicio."""
    return {
        "service": "HDT-2500 DWSIM Simulation API",
        "version": "1.0.0",
        "dwsim_available": bridge.DWSIM_AVAILABLE,
        "mqtt_connected": app_state.mqtt_connected,
        "endpoints": [
            "POST /api/sim/run",
            "GET  /api/sim/status",
            "GET  /api/sim/results/{equipment}",
            "POST /api/sim/stop",
            "GET  /health",
            "GET  /docs",
        ],
    }
