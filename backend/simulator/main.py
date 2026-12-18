"""
main.py — Microservicio simulador FastAPI para DTI Twin 3D (ALK-6800 y HDT-2500).

Características principales:
- Publica cada 2 s la telemetría calibrada de ALK-6800 y HDT-2500 en MQTT:
    refineria/elpalito/<unidad>/<ZONA>/<EQUIPO>/<TAG>
  Payload estándar:
    {"val": <num>, "unit": "<unidad>", "quality": "good|bad", "alarm": <bool>, "ts": "<ISO8601>"}
- Soporta modo NORMAL y REGENERACION para HDT-2500 con transición suave en 60 s.
- Soporta SIM_ENGINE=mock (por defecto) o SIM_ENGINE=dwsim (con degradación segura a mock).
- Expone endpoints REST con CORS abierto para la PWA y la app Android:
    GET  /health
    GET  /api/telemetry/latest
    GET  /api/telemetry/history?tag=&from=&to=
    GET  /api/alarms/active
    POST /api/sim/mode
    POST /api/sim/run
    GET  /api/sim/status
    GET  /api/sim/results/{equipment}
    POST /api/sim/stop
"""
from __future__ import annotations

import json
import logging
import math
import os
import random
import sys
import threading
import time
from collections import deque
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Deque, Dict, List, Literal, Optional, Tuple

from fastapi import FastAPI, HTTPException, Query, status
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

import dwsim_bridge as bridge

logging.basicConfig(
    level=os.environ.get("LOG_LEVEL", "INFO"),
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
    stream=sys.stdout,
)
logger = logging.getLogger("dti.simulator")

try:
    import paho.mqtt.client as mqtt  # type: ignore
    PAHO_AVAILABLE = True
except ImportError:
    mqtt = None
    PAHO_AVAILABLE = False
    logger.warning("paho-mqtt no disponible; publicación MQTT deshabilitada.")

try:
    import psycopg2  # type: ignore
    PG_AVAILABLE = True
except ImportError:
    psycopg2 = None
    PG_AVAILABLE = False


class Settings:
    SIM_ENGINE: str = os.environ.get("SIM_ENGINE", "mock").lower()
    ALARM_RATE_PCT: float = float(os.environ.get("ALARM_RATE_PCT", "2.0"))
    DWSIM_PATH: str = os.environ.get("DWSIM_PATH", "/app/flowsheets/HDT2500.dwxml")
    REGISTRY_HDT_PATH: str = os.environ.get("REGISTRY_HDT_PATH", "/app/data/hdt2500_registry.json")
    REGISTRY_ALK_PATH: str = os.environ.get("REGISTRY_ALK_PATH", "/app/data/alk6800_registry.json")
    MQTT_BROKER: str = os.environ.get("MQTT_BROKER", "mosquitto")
    MQTT_PORT: int = int(os.environ.get("MQTT_PORT", "1883"))
    MQTT_USER: Optional[str] = os.environ.get("MQTT_USER")
    MQTT_PWD: Optional[str] = os.environ.get("MQTT_PWD")
    PG_HOST: str = os.environ.get("PG_HOST", "timescaledb")
    PG_PORT: int = int(os.environ.get("PG_PORT", "5432"))
    PG_DB: str = os.environ.get("PG_DB", "dti_twin")
    PG_USER: str = os.environ.get("PG_USER", "dti")
    PG_PWD: Optional[str] = os.environ.get("PG_PWD")


settings = Settings()

# ---------------------------------------------------------------------------
# Contrato exacto de tags calibrados (ALK-6800 + HDT-2500)
# (nominal, unit, min_alarm, max_alarm, period_s, equipment_override)
# ---------------------------------------------------------------------------
CALIBRATED_TAGS: Dict[str, Tuple[float, str, float, float, float, Optional[str]]] = {
    # HDT-2500 (14 tags principales)
    "PT-2501A": (2510.0, "psig", 2100.0, 2750.0, 72.0, "D-2501"),
    "TI-2504": (340.0, "°C", 290.0, 385.0, 68.0, "D-2501"),
    "TI-2505": (378.0, "°C", 320.0, 420.0, 76.0, "D-2501"),
    "PDIT-2502": (18.5, "psi", 5.0, 35.0, 64.0, "D-2501"),
    "XT-2573": (96.5, "% Conv S", 88.0, 100.0, 84.0, "D-2501"),
    "TG-5011": (720.0, "°C", 400.0, 850.0, 70.0, "B-2501"),
    "TG-5012": (680.0, "°C", 380.0, 800.0, 78.0, "B-2502"),
    "PT-283": (480.0, "psig", 410.0, 540.0, 66.0, "D-2502"),
    "LT-7603": (62.0, "%", 25.0, 85.0, 74.0, "D-2502"),
    "PIC-283A": (58.0, "% OP", 0.0, 100.0, 62.0, "D-2502"),
    "PIC-283B": (0.0, "% OP", 0.0, 100.0, 62.0, "D-2502"),
    "TI-2510": (165.0, "°C", 130.0, 200.0, 80.0, "D-2503"),
    "TI-2511": (235.0, "°C", 195.0, 270.0, 82.0, "D-2503"),
    "LT-7604": (55.0, "%", 20.0, 85.0, 65.0, "D-2503"),
    # ALK-6800 (14 tags principales)
    "PI-6801": (148.0, "psig", 95.0, 165.0, 68.0, None),
    "LI-6801": (54.0, "%", 20.0, 85.0, 74.0, None),
    "TI-6803": (94.0, "°F", 70.0, 125.0, 64.0, None),
    "TI-6804": (96.0, "°F", 70.0, 125.0, 66.0, None),
    "FI-6802": (1470.0, "GPM", 1100.0, 1700.0, 72.0, None),
    "LT-6807": (52.0, "%", 25.0, 80.0, 78.0, None),
    "DI-6807": (0.89, "sg", 0.78, 0.96, 86.0, None),
    "LT-6808": (50.0, "%", 25.0, 80.0, 75.0, None),
    "TI-6820": (145.0, "°F", 110.0, 185.0, 80.0, None),
    "TI-6821": (232.0, "°F", 190.0, 275.0, 82.0, None),
    "PI-6820": (118.0, "psig", 85.0, 155.0, 70.0, None),
    "PI-6835": (288.0, "psig", 220.0, 325.0, 76.0, None),
    "FI-6855": (350.0, "GPM", 220.0, 440.0, 62.0, None),
    "AI-6829": (11.4, "pH", 8.5, 13.5, 88.0, None),
}

# Metas en modo REGENERACION para HDT-2500 (transición suave en 60 s)
HDT_REGEN_TARGETS: Dict[str, float] = {
    "PIC-283A": 0.0,
    "PIC-283B": 42.0,
    "PT-283": 445.0,
    "TI-2504": 365.0,
}


def _baseline_for(tag: str, unit_key: str) -> Tuple[float, str, float, float, float]:
    if tag in CALIBRATED_TAGS:
        nom, unit, lo, hi, per, _ = CALIBRATED_TAGS[tag]
        return nom, unit, lo, hi, per
    u = tag.upper()
    is_alk = unit_key == "ALK_6800"
    if u.startswith(("PSV", "XOV")):
        return 0.0, "Cerrada", -1.0, 1.0, 75.0
    if u.startswith("PDIT"):
        return 14.5, "psi", 2.0, 30.0, 68.0
    if u.startswith(("PT", "PI", "PIC")):
        return (152.0, "psig", 80.0, 280.0, 70.0) if is_alk else (465.0, "psig", 180.0, 750.0, 70.0)
    if u.startswith("TG"):
        return 695.0, "°C", 350.0, 830.0, 74.0
    if u.startswith(("TI", "TIC")):
        return (145.0, "°F", 60.0, 320.0, 72.0) if is_alk else (210.0, "°C", 60.0, 390.0, 72.0)
    if u.startswith(("LT", "LI", "LIC", "LG", "LA")):
        return 55.0, "%", 20.0, 85.0, 76.0
    if u.startswith(("FT", "FI", "FC")):
        return (260.0, "GPM", 80.0, 900.0, 66.0) if is_alk else (18500.0, "kg/h", 6000.0, 45000.0, 66.0)
    if u.startswith("DI"):
        return 0.88, "sg", 0.72, 0.98, 82.0
    if u.startswith("AI"):
        return 10.8, "pH", 7.5, 13.5, 84.0
    return 1.0, "OK", 0.0, 2.0, 60.0


class SimModeRequest(BaseModel):
    unit: Literal["HDT_2500", "ALK_6800"] = "HDT_2500"
    mode: Literal["NORMAL", "REGENERACION"]


class SimulationSetpoints(BaseModel):
    feed_naphtha_kg_h: Optional[float] = Field(default=None, ge=0.0)
    h2_makeup_kg_h: Optional[float] = Field(default=None, ge=0.0)
    reactor_inlet_T_C: Optional[float] = Field(default=None, ge=0.0, le=600.0)
    reactor_P_barg: Optional[float] = Field(default=None, ge=0.0, le=100.0)
    furnace_duty_MW: Optional[float] = Field(default=None, ge=0.0, le=200.0)


class SimulatorState:
    def __init__(self) -> None:
        self.lock = threading.RLock()
        self.stop_event = threading.Event()
        self.engine_active: str = "mock"
        self.dwsim_warning: Optional[str] = None
        self.hdt_mode: str = "NORMAL"
        self.hdt_regen_factor: float = 0.0  # 0.0 = NORMAL, 1.0 = REGENERACION (rampa 60 s)
        self.last_transition_ts: float = time.monotonic()
        self.registries: Dict[str, Dict[str, Any]] = {}
        self.tag_catalog: List[Dict[str, Any]] = []
        self.latest: Dict[str, Dict[str, Any]] = {}
        self.history: Dict[str, Deque[Dict[str, Any]]] = {}
        self.active_alarms: Dict[str, Dict[str, Any]] = {}
        self.mqtt_client: Any = None
        self.mqtt_connected: bool = False
        self.dwsim_results: Dict[str, Dict[str, Any]] = {}
        self.dwsim_last_run: Optional[str] = None


sim_state = SimulatorState()

app = FastAPI(
    title="DTI Twin 3D — Simulador & API Histórica",
    description="Microservicio simulador (ALK-6800 y HDT-2500) con publicación MQTT 2s y API REST para la PWA y Android.",
    version="2.0.0",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)


def _get_pg_conn():
    if not PG_AVAILABLE or not settings.PG_PWD:
        return None
    try:
        return psycopg2.connect(
            host=settings.PG_HOST,
            port=settings.PG_PORT,
            dbname=settings.PG_DB,
            user=settings.PG_USER,
            password=settings.PG_PWD,
            connect_timeout=3,
        )
    except Exception as exc:  # noqa: BLE001
        logger.debug("TimescaleDB no accesible aún: %s", exc)
        return None


def _load_registries() -> None:
    loaded: Dict[str, Dict[str, Any]] = {}
    for unit_key, path_str in (("HDT_2500", settings.REGISTRY_HDT_PATH), ("ALK_6800", settings.REGISTRY_ALK_PATH)):
        p = Path(path_str)
        if not p.is_file():
            fallback = Path(__file__).resolve().parents[2] / "app/src/main/assets/data" / p.name
            if fallback.is_file():
                p = fallback
        if p.is_file():
            loaded[unit_key] = json.loads(p.read_text(encoding="utf-8"))
        else:
            logger.warning("Registry no encontrado para %s (%s)", unit_key, path_str)

    catalog: List[Dict[str, Any]] = []
    seen = set()
    for unit_key, reg in loaded.items():
        unit_topic = "hdt2500" if unit_key == "HDT_2500" else "alk6800"
        for idx, eq in enumerate(reg.get("equipments", [])):
            eq_tag = eq.get("tag_dti", "")
            zone = eq.get("zone", "Z1")
            base_topic = eq.get("mqtt_topic", f"refineria/elpalito/{unit_topic}/{zone}/{eq_tag}").rstrip("/")
            for inst_idx, tag in enumerate(eq.get("instruments", [])):
                if tag in seen:
                    continue
                seen.add(tag)
                nom, unit_lbl, lo, hi, period_s = _baseline_for(tag, unit_key)
                catalog.append({
                    "unit_key": unit_key,
                    "equipment": eq_tag,
                    "zone": zone,
                    "tag": tag,
                    "topic": f"{base_topic}/{tag}",
                    "nominal": nom,
                    "unit_label": unit_lbl,
                    "min_alarm": lo,
                    "max_alarm": hi,
                    "period_s": period_s,
                    "phase_offset": idx * 0.65 + inst_idx * 1.15,
                })

    with sim_state.lock:
        sim_state.registries = loaded
        sim_state.tag_catalog = catalog
        for entry in catalog:
            sim_state.history.setdefault(entry["tag"], deque(maxlen=1800))
    logger.info("Cargados %d tags desde los registros (%s)", len(catalog), list(loaded.keys()))


def _connect_mqtt() -> None:
    if not PAHO_AVAILABLE:
        return
    try:
        client = mqtt.Client(client_id="dti-twin-simulator", clean_session=True)
        if settings.MQTT_USER and settings.MQTT_PWD:
            client.username_pw_set(settings.MQTT_USER, settings.MQTT_PWD)
        client.connect(settings.MQTT_BROKER, settings.MQTT_PORT, keepalive=60)
        client.loop_start()
        sim_state.mqtt_client = client
        sim_state.mqtt_connected = True
        logger.info("MQTT conectado a %s:%s", settings.MQTT_BROKER, settings.MQTT_PORT)
    except Exception as exc:  # noqa: BLE001
        sim_state.mqtt_connected = False
        logger.warning("No se pudo conectar MQTT (%s:%s): %s", settings.MQTT_BROKER, settings.MQTT_PORT, exc)


def _publisher_loop() -> None:
    pg_conn = None
    start_t = time.monotonic()
    last_step_t = start_t

    while not sim_state.stop_event.is_set():
        now_t = time.monotonic()
        dt = max(0.1, now_t - last_step_t)
        last_step_t = now_t
        elapsed = now_t - start_t
        now_iso = datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")

        with sim_state.lock:
            target_regen = 1.0 if sim_state.hdt_mode == "REGENERACION" else 0.0
            if abs(sim_state.hdt_regen_factor - target_regen) > 1e-4:
                step = dt / 60.0  # transición suave completa en 60 segundos
                if sim_state.hdt_regen_factor < target_regen:
                    sim_state.hdt_regen_factor = min(1.0, sim_state.hdt_regen_factor + step)
                else:
                    sim_state.hdt_regen_factor = max(0.0, sim_state.hdt_regen_factor - step)
            regen_f = sim_state.hdt_regen_factor
            catalog = list(sim_state.tag_catalog)

        db_rows = []
        alarm_prob = max(0.0, min(100.0, settings.ALARM_RATE_PCT)) / 100.0

        for entry in catalog:
            tag = entry["tag"]
            nom = entry["nominal"]
            lo = entry["min_alarm"]
            hi = entry["max_alarm"]
            span = max(1e-3, hi - lo)

            if entry["unit_key"] == "HDT_2500" and tag in HDT_REGEN_TARGETS:
                nom = nom * (1.0 - regen_f) + HDT_REGEN_TARGETS[tag] * regen_f

            wave = math.sin(2.0 * math.pi * elapsed / entry["period_s"] + entry["phase_offset"])
            sine_amp = span * 0.04
            noise = random.gauss(0.0, span * 0.02) if nom != 0.0 or regen_f > 0.05 else 0.0
            val = nom + wave * sine_amp + noise

            # Pico ocasional de alarma configurable vía ALARM_RATE_PCT
            if alarm_prob > 0.0 and random.random() < (alarm_prob / max(1, len(catalog) // 6)):
                val = hi + span * 0.06

            if tag in ("PIC-283A", "PIC-283B"):
                val = max(0.0, min(100.0, val))

            val = round(val, 2 if abs(val) < 10 else 1)
            is_alarm = bool(val < lo or val > hi)
            payload = {
                "val": val,
                "unit": entry["unit_label"],
                "quality": "good",
                "alarm": is_alarm,
                "ts": now_iso,
            }

            with sim_state.lock:
                sim_state.latest[tag] = {
                    **payload,
                    "tag": tag,
                    "equipment": entry["equipment"],
                    "zone": entry["zone"],
                    "unit_key": entry["unit_key"],
                    "min_alarm": lo,
                    "max_alarm": hi,
                }
                sim_state.history[tag].append({"ts": now_iso, "val": val, "unit": entry["unit_label"], "alarm": is_alarm})
                if is_alarm:
                    sim_state.active_alarms[tag] = {
                        "tag": tag,
                        "equipment": entry["equipment"],
                        "zone": entry["zone"],
                        "unit_key": entry["unit_key"],
                        "priority": "ALTA",
                        "val": val,
                        "unit": entry["unit_label"],
                        "activated_at": sim_state.active_alarms.get(tag, {}).get("activated_at", now_iso),
                    }
                else:
                    sim_state.active_alarms.pop(tag, None)

            if sim_state.mqtt_client is not None and sim_state.mqtt_connected:
                try:
                    sim_state.mqtt_client.publish(entry["topic"], json.dumps(payload), qos=0, retain=False)
                except Exception:  # noqa: BLE001
                    pass

            db_rows.append((tag, now_iso, val, entry["unit_label"], "good", is_alarm))

        if PG_AVAILABLE and settings.PG_PWD and db_rows:
            try:
                if pg_conn is None or pg_conn.closed:
                    pg_conn = _get_pg_conn()
                if pg_conn is not None:
                    with pg_conn.cursor() as cur:
                        cur.executemany(
                            "INSERT INTO telemetry (tag, ts, val, unit, quality, alarm) VALUES (%s, %s, %s, %s, %s, %s)",
                            db_rows,
                        )
                    pg_conn.commit()
            except Exception as exc:  # noqa: BLE001
                logger.debug("Error insertando batch en TimescaleDB: %s", exc)
                try:
                    pg_conn.close()
                except Exception:
                    pass
                pg_conn = None

        sim_state.stop_event.wait(2.0)


@app.on_event("startup")
async def on_startup() -> None:
    _load_registries()
    if settings.SIM_ENGINE == "dwsim":
        if bridge.DWSIM_AVAILABLE and Path(settings.DWSIM_PATH).is_file():
            sim_state.engine_active = "dwsim"
            logger.info("SIM_ENGINE=dwsim inicializado correctamente.")
        else:
            sim_state.engine_active = "mock"
            sim_state.dwsim_warning = bridge.DWSIM_LOAD_ERROR or f"Flowsheet no encontrado: {settings.DWSIM_PATH}"
            logger.warning("SIM_ENGINE=dwsim no disponible (%s). Degradando automáticamente a SIM_ENGINE=mock.", sim_state.dwsim_warning)
    else:
        sim_state.engine_active = "mock"

    _connect_mqtt()
    t = threading.Thread(target=_publisher_loop, daemon=True, name="telemetry-publisher")
    t.start()


@app.on_event("shutdown")
async def on_shutdown() -> None:
    sim_state.stop_event.set()
    if sim_state.mqtt_client is not None:
        try:
            sim_state.mqtt_client.loop_stop()
            sim_state.mqtt_client.disconnect()
        except Exception:
            pass


@app.get("/health")
def health() -> Dict[str, Any]:
    return {
        "status": "ok",
        "engine": sim_state.engine_active,
        "dwsim_warning": sim_state.dwsim_warning,
        "mqtt_connected": sim_state.mqtt_connected,
        "tags_count": len(sim_state.tag_catalog),
        "hdt_mode": sim_state.hdt_mode,
        "hdt_regen_progress": round(sim_state.hdt_regen_factor, 3),
        "ts": datetime.now(timezone.utc).isoformat(),
    }


@app.get("/api/telemetry/latest")
def get_latest(unit: Optional[str] = Query(default=None)) -> Dict[str, Any]:
    with sim_state.lock:
        if unit:
            return {k: v for k, v in sim_state.latest.items() if v.get("unit_key") == unit}
        return dict(sim_state.latest)


@app.get("/api/telemetry/history")
def get_history(
    tag: str = Query(..., description="Tag de instrumento, ej. PT-2501A"),
    from_ts: Optional[str] = Query(default=None, alias="from"),
    to_ts: Optional[str] = Query(default=None, alias="to"),
) -> List[Dict[str, Any]]:
    # Intentar consultar TimescaleDB primero si está accesible; fallback a buffer en memoria
    conn = _get_pg_conn()
    if conn is not None:
        try:
            with conn.cursor() as cur:
                clauses = ["tag = %s"]
                params: List[Any] = [tag]
                if from_ts:
                    clauses.append("ts >= %s")
                    params.append(from_ts)
                if to_ts:
                    clauses.append("ts <= %s")
                    params.append(to_ts)
                sql = (
                    f"SELECT ts, val, unit, alarm FROM telemetry "
                    f"WHERE {' AND '.join(clauses)} ORDER BY ts ASC LIMIT 1000"
                )
                cur.execute(sql, params)
                rows = cur.fetchall()
            conn.close()
            if rows:
                return [
                    {"ts": r[0].isoformat(), "val": float(r[1]), "unit": r[2], "alarm": bool(r[3])}
                    for r in rows
                ]
        except Exception:
            try:
                conn.close()
            except Exception:
                pass

    with sim_state.lock:
        items = list(sim_state.history.get(tag, []))
    if from_ts:
        items = [x for x in items if x["ts"] >= from_ts]
    if to_ts:
        items = [x for x in items if x["ts"] <= to_ts]
    return items


@app.get("/api/alarms/active")
def get_active_alarms() -> List[Dict[str, Any]]:
    with sim_state.lock:
        return list(sim_state.active_alarms.values())


@app.post("/api/sim/mode")
def set_sim_mode(req: SimModeRequest) -> Dict[str, Any]:
    if req.unit != "HDT_2500":
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="El modo REGENERACION solo aplica a la unidad HDT_2500.",
        )
    with sim_state.lock:
        sim_state.hdt_mode = req.mode
    logger.info("Modo HDT_2500 actualizado a %s (rampa suave de 60 s)", req.mode)
    return {
        "unit": req.unit,
        "mode": req.mode,
        "transition_seconds": 60,
        "ts": datetime.now(timezone.utc).isoformat(),
    }


@app.post("/api/sim/run")
def run_dwsim(sp: SimulationSetpoints) -> Dict[str, Any]:
    sp_dict = {k: v for k, v in sp.model_dump().items() if v is not None}
    if sim_state.engine_active == "dwsim":
        try:
            out = bridge.run_simulation(
                settings.DWSIM_PATH,
                sp_dict,
                mqtt_client=sim_state.mqtt_client,
                registry=sim_state.registries.get("HDT_2500"),
            )
            with sim_state.lock:
                sim_state.dwsim_results = out["results"]
                sim_state.dwsim_last_run = out["ts"]
            return out
        except Exception as exc:  # noqa: BLE001
            logger.warning("Fallo ejecutando DWSIM (%s); respondiendo con estado mock calibrado.", exc)

    # Modo mock coherente para mantener contrato de API /api/sim/run
    with sim_state.lock:
        mock_res = {
            "B-2501": {"TG-5011": sim_state.latest.get("TG-5011", {"val": 720.0, "unit": "°C"})},
            "D-2501": {"TI-2504": sim_state.latest.get("TI-2504", {"val": 340.0, "unit": "°C"})},
            "D-2502": {"PT-283": sim_state.latest.get("PT-283", {"val": 480.0, "unit": "psig"})},
            "D-2503": {"TI-2510": sim_state.latest.get("TI-2510", {"val": 165.0, "unit": "°C"})},
            "B-2502": {"TG-5012": sim_state.latest.get("TG-5012", {"val": 680.0, "unit": "°C"})},
        }
        sim_state.dwsim_results = mock_res
        ts = datetime.now(timezone.utc).isoformat()
        sim_state.dwsim_last_run = ts
    return {"converged": True, "engine": "mock", "results": mock_res, "published": len(sim_state.tag_catalog), "ts": ts}


@app.get("/api/sim/status")
def get_sim_status() -> Dict[str, Any]:
    return {
        "state": "running",
        "engine": sim_state.engine_active,
        "dwsim_available": bridge.DWSIM_AVAILABLE,
        "hdt_mode": sim_state.hdt_mode,
        "last_run": sim_state.dwsim_last_run,
        "last_error": sim_state.dwsim_warning,
    }


@app.get("/api/sim/results/{equipment}")
def get_sim_results(equipment: str) -> Dict[str, Any]:
    if equipment not in bridge.TARGET_EQUIPMENTS:
        raise HTTPException(status_code=404, detail=f"Equipo no válido: {equipment}")
    with sim_state.lock:
        res = sim_state.dwsim_results.get(equipment)
    if not res:
        raise HTTPException(status_code=404, detail=f"Sin resultados aún para {equipment}. Llama POST /api/sim/run.")
    return res


@app.post("/api/sim/stop")
def stop_sim() -> Dict[str, str]:
    return {"status": "stopped", "engine": sim_state.engine_active, "ts": datetime.now(timezone.utc).isoformat()}
