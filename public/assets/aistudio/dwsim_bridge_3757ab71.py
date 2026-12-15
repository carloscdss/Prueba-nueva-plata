"""
dwsim_bridge.py
================
Puente Python <-> DWSIM para el gemelo digital HDT-2500.

Responsabilidades:
    1. Cargar (una sola vez) el flowsheet ``HDT2500.dwxml`` en memoria.
    2. Asignar los setpoints recibidos por REST a los objetos del flowsheet.
    3. Ejecutar el solver de DWSIM y reportar convergencia.
    4. Extraer resultados de los equipos clave (B-2501, D-2501, D-2502, D-2503, B-2502).
    5. Publicar cada tag al topic MQTT correcto segun ``hdt2500_registry.json``.

Notas sobre DWSIM + pythonnet:
    * DWSIM es una aplicacion .NET. Desde Python se controla con ``pythonnet``
      (modulo ``clr``).
    * En Linux DWSIM corre bajo Mono; en Windows, nativo.
    * El namespace principal es ``DWSIM.UnitOperations`` y los objetos de
      simulacion viven en ``DWSIM.SimulationObjects``.
    * El solver se invoca con ``Flowsheet.Solver.SolveFlowsheet2()`` o
      ``Flowsheet.RequestCalculation()`` segun version de DWSIM.

Modo degradado (graceful degradation):
    Si pythonnet no esta disponible o el archivo ``HDT2500.dwxml`` no existe,
    las funciones lanzan excepciones tipadas que ``main.py`` convierte en
    respuestas HTTP 503 / 500 con mensajes claros.
"""
from __future__ import annotations

# ----------------------------------------------------------------------------
# Imports estandar (siempre disponibles)
# ----------------------------------------------------------------------------
import json
import logging
import os
import threading
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

# ----------------------------------------------------------------------------
# Configuracion de logging a stdout (Docker lo captura)
# ----------------------------------------------------------------------------
logger = logging.getLogger("dwsim_bridge")
logger.setLevel(logging.DEBUG)
if not logger.handlers:
    import sys

    _h = logging.StreamHandler(sys.stdout)
    _h.setFormatter(
        logging.Formatter(
            "%(asctime)s [%(levelname)s] %(name)s: %(message)s"
        )
    )
    logger.addHandler(_h)

# ----------------------------------------------------------------------------
# Excepciones tipadas del bridge
# ----------------------------------------------------------------------------
class DWSIMNotAvailableError(RuntimeError):
    """pythonnet/DWSIM no instalado en el host."""


class FlowsheetNotFoundError(FileNotFoundError):
    """El archivo .dwxml no existe en DWSIM_PATH."""


class FlowsheetNotLoadedException(RuntimeError):
    """Se intento usar el flowsheet antes de cargarlo."""


class DWSIMConvergenceError(RuntimeError):
    """DWSIM no convergio para los setpoints dados."""


class DWSIMObjectNotFoundError(KeyError):
    """Un objeto (equipo / stream) esperado no existe en el flowsheet."""


# ----------------------------------------------------------------------------
# Intento de import de pythonnet (clr) + DWSIM
# ----------------------------------------------------------------------------
DWSIM_AVAILABLE: bool = False
DWSIM_LOAD_ERROR: Optional[str] = None

try:
    import clr  # type: ignore

    # DWSIM_PATH apunta al directorio de instalacion (contiene DWSIM*.dll)
    _dwsim_install = os.environ.get("DWSIM_INSTALL_PATH", "/opt/dwsim")
    if Path(_dwsim_install).is_dir():
        # Cargar las DLLs principales de DWSIM en el CLR
        # (en Linux Mono las carga via ``clr.AddReference`` con path absoluto)
        for _dll in ("DWSIM.UnitOperations", "DWSIM.SimulationObjects",
                     "DWSIM.Thermodynamics", "DWSIM.SharedClasses"):
            try:
                clr.AddReference(_dll)
            except Exception as _e:  # noqa: BLE001
                logger.debug("No se pudo cargar DLL %s: %s", _dll, _e)
        DWSIM_AVAILABLE = True
        logger.info("pythonnet + DWSIM inicializados (install=%s)", _dwsim_install)
    else:
        DWSIM_LOAD_ERROR = f"DWSIM_INSTALL_PATH no existe: {_dwsim_install}"
        logger.warning(DWSIM_LOAD_ERROR)
except ImportError as _e:
    DWSIM_LOAD_ERROR = (
        "pythonnet no instalado (clr no importable). "
        "Instalar con: pip install pythonnet==3.0.3 . "
        f"Detalle: {_e}"
    )
    logger.warning(DWSIM_LOAD_ERROR)
except Exception as _e:  # noqa: BLE001
    DWSIM_LOAD_ERROR = f"Error inicializando pythonnet/DWSIM: {_e}"
    logger.warning(DWSIM_LOAD_ERROR)


# ----------------------------------------------------------------------------
# Tipos alias
# ----------------------------------------------------------------------------
SimulationFile = Any  # DWSIM.UnitOperations.Flowsheet (dinamico, .NET)


# ----------------------------------------------------------------------------
# Equipos objetivo del flowsheet HDT-2500
#   (tag_dti del registry -> nombre del objeto en DWSIM)
# En DWSIM el usuario nombra los objetos al armar el flowsheet; asumimos que
# los nombra con el mismo tag_dti. Si no coincide, set_setpoints lanzara
# DWSIMObjectNotFoundError.
# ----------------------------------------------------------------------------
TARGET_EQUIPMENTS: List[str] = ["B-2501", "D-2501", "D-2502", "D-2503", "B-2502"]

# Mapeo de tags MQTT publicados por DWSIM por equipo.
# Estos son los tags "calculados" por DWSIM a partir del flowsheet.
# (El reactor D-2501 ademas publica la conversion HDS como conversion_S_pct.)
EQUIPMENT_TAGS: Dict[str, List[Dict[str, str]]] = {
    "B-2501": [
        {"tag": "TG-5015", "desc": "Temp. piel convectiva", "unit": "degC"},
        {"tag": "TG-5016", "desc": "Temp. piel radiante",   "unit": "degC"},
        {"tag": "FC-5001", "desc": "Flujo gas combustible", "unit": "kg/h"},
        {"tag": "duty_MW", "desc": "Duty horno B-2501",      "unit": "MW"},
    ],
    "D-2501": [
        {"tag": "PT-2501A", "desc": "Presion entrada reactor", "unit": "barg"},
        {"tag": "PT-2503",  "desc": "Presion salida reactor",  "unit": "barg"},
        {"tag": "TI-2504",  "desc": "Temp. entrada reactor",   "unit": "degC"},
        {"tag": "TI-2505",  "desc": "Temp. salida reactor",    "unit": "degC"},
        {"tag": "PDIT-2502", "desc": "Caida de presion lecho", "unit": "bar"},
        {"tag": "conversion_S_pct", "desc": "Conversion HDS",  "unit": "%"},
        {"tag": "conversion_N_pct", "desc": "Conversion HDN",  "unit": "%"},
        {"tag": "dW_bed_bar", "desc": "Caida presion catalizador", "unit": "bar"},
    ],
    "D-2502": [
        {"tag": "PT-283",   "desc": "Presion tambor flash HP", "unit": "barg"},
        {"tag": "LT-7603",  "desc": "Nivel tambor flash",       "unit": "%"},
        {"tag": "T_flash_C", "desc": "Temp. tambor flash",      "unit": "degC"},
        {"tag": "vapor_frac", "desc": "Fraccion vapor salida",  "unit": "%"},
    ],
    "D-2503": [
        {"tag": "TI-2510", "desc": "Temp. cima torre",         "unit": "degC"},
        {"tag": "TI-2511", "desc": "Temp. medio torre",        "unit": "degC"},
        {"tag": "TI-2512", "desc": "Temp. fondos torre",       "unit": "degC"},
        {"tag": "PI-2515", "desc": "Presion cima torre",       "unit": "barg"},
        {"tag": "PI-2516", "desc": "Presion fondos torre",     "unit": "barg"},
        {"tag": "LT-7604", "desc": "Nivel fondos torre",       "unit": "%"},
        {"tag": "FC-5008", "desc": "Flujo stripping vapor",    "unit": "kg/h"},
    ],
    "B-2502": [
        {"tag": "TG-5012", "desc": "Temp. piel rehervidor",    "unit": "degC"},
        {"tag": "TG-5013", "desc": "Temp. chimenea rehervidor","unit": "degC"},
        {"tag": "FC-5010", "desc": "Flujo fondos a rehervidor","unit": "kg/h"},
        {"tag": "duty_MW", "desc": "Duty horno B-2502",         "unit": "MW"},
    ],
}

# Equipos objetivo -> zona MQTT (se lee del registry; fallback a estos defaults)
EQUIPMENT_ZONE_DEFAULT: Dict[str, str] = {
    "B-2501": "Z3_HORNO_REACTOR",
    "D-2501": "Z3_HORNO_REACTOR",
    "D-2502": "Z4_CONDENSACION_FLASH",
    "D-2503": "Z5_FRACCIONAMIENTO",
    "B-2502": "Z5_FRACCIONAMIENTO",
}


# ----------------------------------------------------------------------------
# Cache interno del flowsheet (singleton + lock)
# ----------------------------------------------------------------------------
_FLOWSHEET_CACHE: Dict[str, Any] = {
    "sim": None,        # objeto Flowsheet de DWSIM
    "path": None,       # ruta del dwxml cargado
    "last_load": None,  # datetime
    "lock": threading.RLock(),
}


# ----------------------------------------------------------------------------
# Utilidades de registry
# ----------------------------------------------------------------------------
def load_registry(registry_path: str) -> Dict[str, Any]:
    """Carga ``hdt2500_registry.json`` y devuelve el dict.

    Parameters
    ----------
    registry_path:
        Ruta absoluta al JSON del registry.

    Returns
    -------
    Dict[str, Any]
        Contenido parseado del registry.
    """
    p = Path(registry_path)
    if not p.is_file():
        raise FileNotFoundError(f"Registry no encontrado: {registry_path}")
    with p.open("r", encoding="utf-8") as fh:
        return json.load(fh)


def build_mqtt_topic(registry: Dict[str, Any], equipment: str, tag: str) -> str:
    """Construye el topic MQTT completo segun el patron del registry.

    Patron: ``refineria/elpalito/hdt2500/<ZONA_COMPLETA>/<EQUIPO>/<TAG>``

    Si el equipo no aparece en el registry, se usa el mapeo por defecto
    ``EQUIPMENT_ZONE_DEFAULT``.
    """
    # Buscar el equipo en el registry
    zone_name = EQUIPMENT_ZONE_DEFAULT.get(equipment, "UNKNOWN_ZONE")
    for eq in registry.get("equipments", []):
        if eq.get("tag_dti") == equipment:
            # El mqtt_topic del equipo ya incluye refineria/elpalito/hdt2500/<ZONA>/<EQUIPO>
            base = eq.get("mqtt_topic", "").rstrip("/")
            return f"{base}/{tag}"
    # Fallback
    return f"refineria/elpalito/hdt2500/{zone_name}/{equipment}/{tag}"


# ----------------------------------------------------------------------------
# Funcion 1: load_flowsheet
# ----------------------------------------------------------------------------
def load_flowsheet(path: str) -> SimulationFile:
    """Carga un flowsheet DWSIM desde un archivo ``.dwxml``.

    Usa cache interno: si el mismo ``path`` ya esta cargado, devuelve la
    instancia cacheada (evita releer y reparsear el XML en cada llamada).

    Parameters
    ----------
    path:
        Ruta absoluta al archivo ``HDT2500.dwxml``.

    Returns
    -------
    SimulationFile
        Objeto ``DWSIM.UnitOperations.Flowsheet`` inicializado.

    Raises
    ------
    DWSIMNotAvailableError
        Si pythonnet/DWSIM no estan disponibles.
    FlowsheetNotFoundError
        Si el archivo ``.dwxml`` no existe.
    """
    if not DWSIM_AVAILABLE:
        raise DWSIMNotAvailableError(DWSIM_LOAD_ERROR or "DWSIM no inicializado")

    p = Path(path)
    if not p.is_file():
        raise FlowsheetNotFoundError(
            f"Flowsheet no encontrado: {path}. "
            "Crea el modelo HDT2500.dwxml en DWSIM GUI con el tren: "
            "M-2500 -> G-2501 -> E-2501 -> B-2501 -> D-2501 -> E-2502 -> "
            "D-2502 -> D-2503 (rehervidor B-2502)."
        )

    with _FLOWSHEET_CACHE["lock"]:
        # Reutilizar si ya esta cargado y no cambio el archivo
        if (
            _FLOWSHEET_CACHE["sim"] is not None
            and _FLOWSHEET_CACHE["path"] == str(p.resolve())
        ):
            logger.debug("Reutilizando flowsheet cacheado: %s", p)
            return _FLOWSHEET_CACHE["sim"]

        logger.info("Cargando flowsheet DWSIM desde %s ...", p)
        try:
            # Import diferido de los tipos .NET (solo si DWSIM_AVAILABLE)
            from DWSIM.UnitOperations import Flowsheet  # type: ignore
            from DWSIM.UnitOperations.Auxiliary import (  # type: ignore
                SimulationLoader,
            )
        except Exception as e:  # noqa: BLE001
            raise DWSIMNotAvailableError(
                f"No se pudieron importar tipos de DWSIM: {e}. "
                "Verifica DWSIM_INSTALL_PATH y que las DLLs esten presentes."
            ) from e

        # Crear instancia del flowsheet vacio
        sim = Flowsheet()

        # Leer el XML y poblar el flowsheet
        xml_content = p.read_text(encoding="utf-8")
        try:
            SimulationLoader.LoadXML(xml_content, sim)
        except Exception as e:  # noqa: BLE001
            raise DWSIMNotAvailableError(
                f"Error parseando {p.name}: {e}"
            ) from e

        # Configurar paquete de propiedades y solver por defecto
        try:
            # DWSIM usa estos flags; se inicializan al cargar el XML
            sim.SetFlowsheetCalculationMode(0)  # 0 = equilibrium / steady-state
        except Exception:  # noqa: BLE001
            logger.debug("SetFlowsheetCalculationMode no disponible (ignorado)")

        # Guardar en cache
        _FLOWSHEET_CACHE["sim"] = sim
        _FLOWSHEET_CACHE["path"] = str(p.resolve())
        _FLOWSHEET_CACHE["last_load"] = datetime.now(timezone.utc)

        logger.info("Flowsheet cargado OK: %s", p.name)
        return sim


def get_cached_flowsheet() -> Optional[SimulationFile]:
    """Devuelve el flowsheet cacheado o ``None`` si no se ha cargado."""
    return _FLOWSHEET_CACHE["sim"]


def reload_flowsheet(path: str) -> SimulationFile:
    """Fuerza la recarga del flowsheet (descarta el cache)."""
    with _FLOWSHEET_CACHE["lock"]:
        _FLOWSHEET_CACHE["sim"] = None
        _FLOWSHEET_CACHE["path"] = None
        _FLOWSHEET_CACHE["last_load"] = None
    return load_flowsheet(path)


# ----------------------------------------------------------------------------
# Funcion 2: set_setpoints
# ----------------------------------------------------------------------------
# Mapeo setpoint (campo del payload REST) -> (nombre objeto DWSIM, propiedad)
# El usuario debe nombrar los objetos en DWSIM tal cual el tag_dti del registry.
_SETPOINT_MAP: Dict[str, Tuple[str, str]] = {
    # feed_naphtha_kg_h: caudal masico del stream de alimentacion M-2500 inlet
    "feed_naphtha_kg_h":  ("M-2500_feed",   "MassFlow"),
    # h2_makeup_kg_h: caudal masico del makeup de H2
    "h2_makeup_kg_h":     ("H2_makeup",     "MassFlow"),
    # reactor_inlet_T_C: setpoint del controlador TIC-B2501 (temp entrada D-2501)
    "reactor_inlet_T_C":  ("TIC-B2501",     "SetPoint"),
    # reactor_P_barg: presion de operacion del lazo PIC-283 (tambor flash HP)
    "reactor_P_barg":     ("PIC-283A",      "SetPoint"),
    # furnace_duty_MW: duty del horno B-2501 (setpoint energetico)
    "furnace_duty_MW":    ("B-2501",        "Q"),
}


def set_setpoints(sim: SimulationFile, setpoints: Dict[str, float]) -> None:
    """Asigna los setpoints recibidos por REST a los objetos del flowsheet.

    Parameters
    ----------
    sim:
        Objeto ``Flowsheet`` de DWSIM.
    setpoints:
        Dict con keys: ``feed_naphtha_kg_h``, ``h2_makeup_kg_h``,
        ``reactor_inlet_T_C``, ``reactor_P_barg``, ``furnace_duty_MW``.

    Raises
    ------
    DWSIMObjectNotFoundError
        Si alguno de los objetos esperados no existe en el flowsheet.
    """
    if sim is None:
        raise FlowsheetNotLoadedException("Flowsheet no cargado (sim is None)")

    for sp_key, value in setpoints.items():
        if sp_key not in _SETPOINT_MAP:
            logger.warning("Setpoint desconocido ignorado: %s", sp_key)
            continue

        obj_name, prop = _SETPOINT_MAP[sp_key]
        try:
            obj = sim.GetFlowsheetSimulationObject(obj_name)
        except Exception as e:  # noqa: BLE001
            raise DWSIMObjectNotFoundError(
                f"Objeto '{obj_name}' (setpoint '{sp_key}') no encontrado en "
                f"el flowsheet. Verifica nombres en DWSIM GUI. Detalle: {e}"
            ) from e

        # SetParameterValue es la API estandar de DWSIM para escribir parametros
        try:
            if hasattr(obj, "SetParameterValue"):
                obj.SetParameterValue(prop, float(value))
            else:
                setattr(obj, prop, float(value))
            logger.debug("Setpoint %s.%s = %s", obj_name, prop, value)
        except Exception as e:  # noqa: BLE001
            raise DWSIMObjectNotFoundError(
                f"No se pudo asignar {prop}={value} al objeto '{obj_name}': {e}"
            ) from e


# ----------------------------------------------------------------------------
# Funcion 3: solve
# ----------------------------------------------------------------------------
def solve(sim: SimulationFile, timeout_s: int = 60) -> bool:
    """Ejecuta el solver de DWSIM y reporta convergencia.

    Parameters
    ----------
    sim:
        Objeto ``Flowsheet`` de DWSIM.
    timeout_s:
        Timeout en segundos (no aplicable en la llamada bloqueante de .NET,
        pero se documenta para futuras implementaciones async).

    Returns
    -------
    bool
        ``True`` si DWSIM convergio, ``False`` en caso contrario.

    Raises
    ------
    DWSIMConvergenceError
        Si el solver lanza una excepcion critica (no solo no-convergencia).
    """
    if sim is None:
        raise FlowsheetNotLoadedException("Flowsheet no cargado (sim is None)")

    logger.info("Iniciando solver DWSIM (timeout=%ss)...", timeout_s)
    try:
        # API moderna: SolveFlowsheet2 devuelve bool de convergencia
        converged = False
        if hasattr(sim, "Solver") and hasattr(sim.Solver, "SolveFlowsheet2"):
            converged = bool(sim.Solver.SolveFlowsheet2())
        elif hasattr(sim, "RequestCalculation"):
            sim.RequestCalculation()
            converged = True
        else:
            logger.warning(
                "No se encontro Solver.SolveFlowsheet2 ni RequestCalculation; "
                "intentando metodo generico."
            )
            converged = bool(sim.Solve())

    except Exception as e:  # noqa: BLE001
        raise DWSIMConvergenceError(
            f"Excepcion durante solver DWSIM: {e}"
        ) from e

    if not converged:
        # Extraer mensajes de error del solver si estan disponibles
        msgs: List[str] = []
        try:
            if hasattr(sim, "GetFlowsheetLog"):
                log_text = sim.GetFlowsheetLog()
                if log_text:
                    msgs = log_text.splitlines()[-5:]
        except Exception:  # noqa: BLE001
            pass
        raise DWSIMConvergenceError(
            "DWSIM no convergio para los setpoints dados. "
            f"Ultimos mensajes del solver: {msgs}"
        )

    logger.info("Solver DWSIM convergio OK.")
    return True


# ----------------------------------------------------------------------------
# Funcion 4: extract_results
# ----------------------------------------------------------------------------
def _get_object_property(obj: Any, prop: str) -> Optional[float]:
    """Lee una propiedad numerica de un objeto DWSIM de forma defensiva."""
    try:
        if hasattr(obj, "GetParameterValue"):
            v = obj.GetParameterValue(prop)
            if v is not None:
                return float(v)
        val = getattr(obj, prop, None)
        return float(val) if val is not None else None
    except Exception:  # noqa: BLE001
        return None


def _calc_conversion(sim: SimulationFile, element: str) -> float:
    """Calcula conversion % para un elemento (S, N) a partir de los streams
    de entrada y salida del reactor D-2501.

    Formula: conversion = (in - out) / in * 100
    Se asume que el flowsheet tiene streams nombrados ``D-2501_in`` y
    ``D-2501_out`` con composicion molar/masica por especie.
    """
    try:
        sin = sim.GetFlowsheetSimulationObject("D-2501_in")
        sout = sim.GetFlowsheetSimulationObject("D-2501_out")
        # DWSIM: GetCompoundMassFlow / GetCompoundMolarFlow
        if hasattr(sin, "GetCompoundMassFlow"):
            in_flow = sin.GetCompoundMassFlow(element)
            out_flow = sout.GetCompoundMassFlow(element)
        else:
            in_flow = getattr(sin, f"MassFlow_{element}", 0.0)
            out_flow = getattr(sout, f"MassFlow_{element}", 0.0)
        if in_flow and in_flow > 0:
            return (in_flow - out_flow) / in_flow * 100.0
        return 0.0
    except Exception:  # noqa: BLE001
        return 0.0


def extract_results(sim: SimulationFile) -> Dict[str, Dict[str, Any]]:
    """Extrae los resultados de los equipos objetivo del flowsheet.

    Parameters
    ----------
    sim:
        Objeto ``Flowsheet`` de DWSIM ya resuelto.

    Returns
    -------
    Dict[str, Dict[str, Any]]
        Estructura: ``{ "<equipo>": { "<tag>": {"val": float, "unit": str}, ... } }``
        Ejemplo::

            {
              "D-2501": {
                "PT-2501A": {"val": 52.4, "unit": "barg"},
                "TI-2504":  {"val": 340.0, "unit": "degC"},
                ...
              },
              ...
            }
    """
    if sim is None:
        raise FlowsheetNotLoadedException("Flowsheet no cargado (sim is None)")

    results: Dict[str, Dict[str, Any]] = {}

    for eq_tag, tag_defs in EQUIPMENT_TAGS.items():
        results[eq_tag] = {}
        try:
            obj = sim.GetFlowsheetSimulationObject(eq_tag)
        except Exception as e:  # noqa: BLE001
            logger.warning(
                "Equipo '%s' no encontrado en flowsheet: %s. Se publicaran ceros.",
                eq_tag, e,
            )
            obj = None

        for tdef in tag_defs:
            tag = tdef["tag"]
            unit = tdef["unit"]
            val: Optional[float] = None

            # Tags especiales calculados (no son propiedades directas)
            if tag == "conversion_S_pct":
                val = _calc_conversion(sim, "S")
            elif tag == "conversion_N_pct":
                val = _calc_conversion(sim, "N")
            elif tag == "dW_bed_bar":
                # Caida de presion = PT-2501A - PT-2503 (entrada - salida)
                try:
                    pin = results[eq_tag].get("PT-2501A", {}).get("val")
                    pout = results[eq_tag].get("PT-2503", {}).get("val")
                    if pin is not None and pout is not None:
                        val = float(pin) - float(pout)
                except Exception:  # noqa: BLE001
                    val = None
            else:
                if obj is not None:
                    val = _get_object_property(obj, tag)

            # Fallback: si no se encontro, registrar como None (calidad bad)
            results[eq_tag][tag] = {
                "val": val if val is not None else 0.0,
                "unit": unit,
                "quality": "good" if val is not None else "bad",
            }

    return results


# ----------------------------------------------------------------------------
# Funcion 5: publish_to_mqtt
# ----------------------------------------------------------------------------
def publish_to_mqtt(
    results: Dict[str, Dict[str, Any]],
    mqtt_client: Any,
    registry: Optional[Dict[str, Any]] = None,
) -> int:
    """Publica cada tag del dict de resultados al topic MQTT correcto.

    Parameters
    ----------
    results:
        Estructura devuelta por :func:`extract_results`.
    mqtt_client:
        Cliente ``paho.mqtt.client.Client`` ya conectado.
    registry:
        Registry parseado (opcional). Si es ``None`` se usa el mapeo por
        defecto ``EQUIPMENT_ZONE_DEFAULT``.

    Returns
    -------
    int
        Numero de mensajes publicados.
    """
    if mqtt_client is None:
        logger.warning("mqtt_client es None; no se publica nada.")
        return 0

    count = 0
    now_iso = datetime.now(timezone.utc).isoformat()

    for equipment, tags in results.items():
        for tag, payload in tags.items():
            topic = build_mqtt_topic(registry or {}, equipment, tag)
            # Construccion del payload segun contrato del registry
            msg = {
                "val": payload["val"],
                "unit": payload.get("unit", ""),
                "quality": payload.get("quality", "good"),
                "alarm": False,
                "ts": now_iso,
            }
            try:
                info = mqtt_client.publish(
                    topic, json.dumps(msg), qos=1, retain=False
                )
                logger.debug("MQTT pub -> %s (mid=%s)", topic, info.mid)
                count += 1
            except Exception as e:  # noqa: BLE001
                logger.error("Error publicando %s: %s", topic, e)

    logger.info("Publicados %d tags MQTT.", count)
    return count


# ----------------------------------------------------------------------------
# Funcion utilitaria: run_simulation (orquesta todo el flujo)
# ----------------------------------------------------------------------------
def run_simulation(
    flowsheet_path: str,
    setpoints: Dict[str, float],
    mqtt_client: Any = None,
    registry: Optional[Dict[str, Any]] = None,
) -> Dict[str, Any]:
    """Orquesta: cargar -> setpoints -> solve -> extract -> publish.

    Devuelve un dict con ``converged``, ``results`` y ``published``.
    Es la funcion que ``main.py`` invoca desde el endpoint ``POST /api/sim/run``.
    """
    # 1) Cargar flowsheet (cacheado)
    sim = load_flowsheet(flowsheet_path)

    # 2) Setpoints
    set_setpoints(sim, setpoints)

    # 3) Solver
    converged = solve(sim)

    # 4) Extraer resultados
    results = extract_results(sim)

    # 5) Publicar MQTT
    published = 0
    if mqtt_client is not None:
        published = publish_to_mqtt(results, mqtt_client, registry)

    return {
        "converged": converged,
        "results": results,
        "published": published,
        "ts": datetime.now(timezone.utc).isoformat(),
    }
