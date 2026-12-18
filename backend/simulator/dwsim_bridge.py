"""
dwsim_bridge.py
================
Puente opcional Python <-> DWSIM para el gemelo digital HDT-2500.
Si SIM_ENGINE=dwsim y pythonnet/.dwxml no están disponibles, las excepciones
son capturadas por main.py para degradar de forma segura al modo mock calibrado.
"""
from __future__ import annotations

import json
import logging
import os
import threading
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

logger = logging.getLogger("dti.dwsim_bridge")


class DWSIMNotAvailableError(RuntimeError):
    """pythonnet/DWSIM no instalado en el contenedor o host."""


class FlowsheetNotFoundError(FileNotFoundError):
    """El archivo .dwxml no existe en DWSIM_PATH."""


class FlowsheetNotLoadedException(RuntimeError):
    """Se intentó operar el flowsheet antes de cargarlo."""


class DWSIMConvergenceError(RuntimeError):
    """DWSIM no convergió para los setpoints dados."""


class DWSIMObjectNotFoundError(KeyError):
    """Un objeto (equipo / stream) esperado no existe en el flowsheet."""


DWSIM_AVAILABLE: bool = False
DWSIM_LOAD_ERROR: Optional[str] = None

try:
    import clr  # type: ignore

    _dwsim_install = os.environ.get("DWSIM_INSTALL_PATH", "/opt/dwsim")
    if Path(_dwsim_install).is_dir():
        for _dll in (
            "DWSIM.UnitOperations",
            "DWSIM.SimulationObjects",
            "DWSIM.Thermodynamics",
            "DWSIM.SharedClasses",
        ):
            try:
                clr.AddReference(_dll)
            except Exception as _e:  # noqa: BLE001
                logger.debug("No se pudo cargar DLL %s: %s", _dll, _e)
        DWSIM_AVAILABLE = True
    else:
        DWSIM_LOAD_ERROR = f"DWSIM_INSTALL_PATH no existe: {_dwsim_install}"
except ImportError as _e:
    DWSIM_LOAD_ERROR = f"pythonnet no instalado (modo mock activo por defecto): {_e}"
except Exception as _e:  # noqa: BLE001
    DWSIM_LOAD_ERROR = f"Error inicializando pythonnet/DWSIM: {_e}"


TARGET_EQUIPMENTS: List[str] = ["B-2501", "D-2501", "D-2502", "D-2503", "B-2502"]

EQUIPMENT_TAGS: Dict[str, List[Dict[str, str]]] = {
    "B-2501": [
        {"tag": "TG-5011", "desc": "Temp. piel radiante", "unit": "°C"},
        {"tag": "TG-5015", "desc": "Temp. piel convectiva", "unit": "°C"},
        {"tag": "FC-5001", "desc": "Flujo gas combustible", "unit": "kg/h"},
    ],
    "D-2501": [
        {"tag": "PT-2501A", "desc": "Presión entrada reactor", "unit": "psig"},
        {"tag": "TI-2504", "desc": "Temp. entrada reactor", "unit": "°C"},
        {"tag": "TI-2505", "desc": "Temp. salida reactor", "unit": "°C"},
        {"tag": "PDIT-2502", "desc": "Caída de presión lecho", "unit": "psi"},
        {"tag": "XT-2573", "desc": "Conversión azufre HDS", "unit": "% Conv S"},
    ],
    "D-2502": [
        {"tag": "PT-283", "desc": "Presión tambor flash HP", "unit": "psig"},
        {"tag": "LT-7603", "desc": "Nivel tambor flash", "unit": "%"},
        {"tag": "PIC-283A", "desc": "Apertura reciclo H2", "unit": "% OP"},
        {"tag": "PIC-283B", "desc": "Apertura purga antorcha", "unit": "% OP"},
    ],
    "D-2503": [
        {"tag": "TI-2510", "desc": "Temp. cima torre", "unit": "°C"},
        {"tag": "TI-2511", "desc": "Temp. fondo torre", "unit": "°C"},
        {"tag": "LT-7604", "desc": "Nivel fondos torre", "unit": "%"},
    ],
    "B-2502": [
        {"tag": "TG-5012", "desc": "Temp. piel rehervidor", "unit": "°C"},
    ],
}

EQUIPMENT_ZONE_DEFAULT: Dict[str, str] = {
    "B-2501": "Z3_HORNO_REACTOR",
    "D-2501": "Z3_HORNO_REACTOR",
    "D-2502": "Z4_CONDENSACION_FLASH",
    "D-2503": "Z5_FRACCIONAMIENTO",
    "B-2502": "Z5_FRACCIONAMIENTO",
}

_FLOWSHEET_CACHE: Dict[str, Any] = {
    "sim": None,
    "path": None,
    "last_load": None,
    "lock": threading.RLock(),
}

_SETPOINT_MAP: Dict[str, Tuple[str, str]] = {
    "feed_naphtha_kg_h": ("M-2500_feed", "MassFlow"),
    "h2_makeup_kg_h": ("H2_makeup", "MassFlow"),
    "reactor_inlet_T_C": ("TIC-B2501", "SetPoint"),
    "reactor_P_barg": ("PIC-283A", "SetPoint"),
    "furnace_duty_MW": ("B-2501", "Q"),
}


def load_registry(registry_path: str) -> Dict[str, Any]:
    p = Path(registry_path)
    if not p.is_file():
        raise FileNotFoundError(f"Registry no encontrado: {registry_path}")
    with p.open("r", encoding="utf-8") as fh:
        return json.load(fh)


def build_mqtt_topic(registry: Dict[str, Any], unit_topic: str, equipment: str, tag: str) -> str:
    for eq in registry.get("equipments", []):
        if eq.get("tag_dti") == equipment:
            base = eq.get("mqtt_topic", "").rstrip("/")
            if base:
                return f"{base}/{tag}"
    zone_name = EQUIPMENT_ZONE_DEFAULT.get(equipment, "Z3_HORNO_REACTOR")
    return f"refineria/elpalito/{unit_topic}/{zone_name}/{equipment}/{tag}"


def load_flowsheet(path: str) -> Any:
    if not DWSIM_AVAILABLE:
        raise DWSIMNotAvailableError(DWSIM_LOAD_ERROR or "DWSIM no inicializado")
    p = Path(path)
    if not p.is_file():
        raise FlowsheetNotFoundError(f"Flowsheet no encontrado: {path}")
    with _FLOWSHEET_CACHE["lock"]:
        if _FLOWSHEET_CACHE["sim"] is not None and _FLOWSHEET_CACHE["path"] == str(p.resolve()):
            return _FLOWSHEET_CACHE["sim"]
        from DWSIM.UnitOperations import Flowsheet  # type: ignore
        from DWSIM.UnitOperations.Auxiliary import SimulationLoader  # type: ignore

        sim = Flowsheet()
        SimulationLoader.LoadXML(p.read_text(encoding="utf-8"), sim)
        _FLOWSHEET_CACHE["sim"] = sim
        _FLOWSHEET_CACHE["path"] = str(p.resolve())
        _FLOWSHEET_CACHE["last_load"] = datetime.now(timezone.utc)
        return sim


def get_cached_flowsheet() -> Optional[Any]:
    return _FLOWSHEET_CACHE["sim"]


def reload_flowsheet(path: str) -> Any:
    with _FLOWSHEET_CACHE["lock"]:
        _FLOWSHEET_CACHE["sim"] = None
        _FLOWSHEET_CACHE["path"] = None
        _FLOWSHEET_CACHE["last_load"] = None
    return load_flowsheet(path)


def run_simulation(
    flowsheet_path: str,
    setpoints: Dict[str, float],
    mqtt_client: Any = None,
    registry: Optional[Dict[str, Any]] = None,
) -> Dict[str, Any]:
    sim = load_flowsheet(flowsheet_path)
    for key, val in setpoints.items():
        if key not in _SETPOINT_MAP:
            continue
        obj_name, prop = _SETPOINT_MAP[key]
        obj = sim.GetFlowsheetSimulationObject(obj_name)
        if hasattr(obj, "SetParameterValue"):
            obj.SetParameterValue(prop, float(val))
        else:
            setattr(obj, prop, float(val))
    converged = bool(sim.Solver.SolveFlowsheet2()) if hasattr(sim, "Solver") else True
    if not converged:
        raise DWSIMConvergenceError("DWSIM no convergió para los setpoints dados.")
    results: Dict[str, Dict[str, Any]] = {}
    for eq_tag, tag_defs in EQUIPMENT_TAGS.items():
        results[eq_tag] = {}
        obj = sim.GetFlowsheetSimulationObject(eq_tag)
        for tdef in tag_defs:
            tag = tdef["tag"]
            val = getattr(obj, tag, None)
            results[eq_tag][tag] = {
                "val": float(val) if val is not None else 0.0,
                "unit": tdef["unit"],
                "quality": "good" if val is not None else "bad",
            }
    return {
        "converged": converged,
        "results": results,
        "published": 0,
        "ts": datetime.now(timezone.utc).isoformat(),
    }
