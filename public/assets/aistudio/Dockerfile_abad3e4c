# Dockerfile  -  Microservicio FastAPI + DWSIM bridge para HDT-2500
#
# Construir:   docker build -t hdt2500-sim-api:latest .
# Ejecutar:    docker run -p 8000:8000 \
#                -e DWSIM_PATH=/app/flowsheets/HDT2500.dwxml \
#                -e MQTT_BROKER=mosquitto \
#                -e MQTT_USER=$MQTT_USER \
#                -e MQTT_PWD=$MQTT_PWD \
#                -e REGISTRY_PATH=/app/registry/hdt2500_registry.json \
#                -v $(pwd)/HDT2500.dwxml:/app/flowsheets/HDT2500.dwxml:ro \
#                -v $(pwd)/hdt2500_registry.json:/app/registry/hdt2500_registry.json:ro \
#                hdt2500-sim-api:latest
#
# Notas:
#   * En Linux DWSIM requiere Mono (runtime .NET). Este Dockerfile instala
#     Mono desde los repos oficiales de Debian. Los binarios de DWSIM se
#     montan como volume en /opt/dwsim (no se distribuyen por licencia).
#   * En Windows puede usarse una imagen python:3.11-windowsservercore con
#     .NET Framework nativo (sin Mono). Ver comentarios al final.
#   * pythonnet 3.0.3 funciona tanto con Mono (Linux) como con .NET Framework
#     (Windows). En Linux requiere la variable PYTHONNET_RUNTIME=mono.

FROM python:3.11-slim AS base

# Metadatos
LABEL org.opencontainers.image.title="HDT-2500 DWSIM Sim API"
LABEL org.opencontainers.image.description="FastAPI + pythonnet bridge sobre DWSIM"
LABEL org.opencontainers.image.version="1.0.0"
LABEL org.opencontainers.image.authors="Gemelo Digital HDT-2500"

# ---------------------------------------------------------------------------
# 1) Instalar Mono (runtime .NET para Linux) + dependencias del SO
# ---------------------------------------------------------------------------
# Mono es requerido por DWSIM en Linux. pythonnet lo detecta via PYTHONNET_RUNTIME.
RUN apt-get update && apt-get install -y --no-install-recommends \
        ca-certificates \
        gnupg \
        curl \
        && \
    # Importar llave del repo oficial de Mono
    apt-key adv --keyserver hkp://keyserver.ubuntu.com:80 \
        --recv-keys 3FA7E0328081BFF6A14DA29AA6A19B38D3D831EF && \
    echo "deb https://download.mono-project.com/repo/debian stable-buster main" \
        > /etc/apt/sources.list.d/mono-official-stable.list && \
    apt-get update && apt-get install -y --no-install-recommends \
        mono-devel \
        mono-xsp4 \
        libgdiplus \
        libc6-dev \
        libssl-dev \
        && \
    rm -rf /var/lib/apt/lists/*

# Variables de entorno para pythonnet + Mono
ENV PYTHONNET_RUNTIME=mono \
    PYTHONNET_MONO_RUNTIME=1 \
    DWSIM_INSTALL_PATH=/opt/dwsim \
    DWSIM_PATH=/app/flowsheets/HDT2500.dwxml \
    REGISTRY_PATH=/app/registry/hdt2500_registry.json \
    MQTT_BROKER=mosquitto \
    MQTT_PORT=1883 \
    LOG_LEVEL=INFO \
    PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

# ---------------------------------------------------------------------------
# 2) Crear estructura de directorios
# ---------------------------------------------------------------------------
WORKDIR /app
RUN mkdir -p /app/simulation/api /app/flowsheets /app/registry /opt/dwsim

# ---------------------------------------------------------------------------
# 3) Copiar codigo del microservicio
# ---------------------------------------------------------------------------
COPY requirements.txt /app/requirements.txt
COPY __init__.py /app/simulation/api/__init__.py
COPY main.py /app/simulation/api/main.py
COPY dwsim_bridge.py /app/simulation/api/dwsim_bridge.py
# __init__.py del paquete padre para que "simulation.api" resuelva
RUN touch /app/simulation/__init__.py

# ---------------------------------------------------------------------------
# 4) Instalar dependencias Python
# ---------------------------------------------------------------------------
RUN pip install --no-cache-dir --upgrade pip && \
    pip install --no-cache-dir -r /app/requirements.txt

# ---------------------------------------------------------------------------
# 5) DWSIM (NO se distribuye en la imagen: licencia propietaria)
# ---------------------------------------------------------------------------
# El usuario debe montar los binarios de DWSIM en /opt/dwsim:
#   -v /ruta/local/dwsim:/opt/dwsim:ro
# Y el modelo HDT2500.dwxml en /app/flowsheets:
#   -v ./HDT2500.dwxml:/app/flowsheets/HDT2500.dwxml:ro
# Y el registry en /app/registry:
#   -v ./hdt2500_registry.json:/app/registry/hdt2500_registry.json:ro
VOLUME ["/opt/dwsim", "/app/flowsheets", "/app/registry"]

# ---------------------------------------------------------------------------
# 6) Healthcheck (curl al endpoint /health)
# ---------------------------------------------------------------------------
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD curl -fsS http://localhost:8000/health || exit 1

EXPOSE 8000

# ---------------------------------------------------------------------------
# 7) Comando de arranque
# ---------------------------------------------------------------------------
# WORKDIR /app para que el paquete "simulation.api" sea importable
CMD ["uvicorn", "simulation.api.main:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1"]

# ===========================================================================
# Alternativa para WINDOWS (sin Mono, .NET Framework nativo)
# ===========================================================================
# FROM python:3.11-windowsservercore AS win
# WORKDIR /app
# COPY . /app/simulation/api/
# RUN pip install -r /app/simulation/api/requirements.txt
# # En Windows DWSIM se instala via installer oficial (C:\\Program Files\\DWSIM)
# ENV DWSIM_INSTALL_PATH="C:\\Program Files\\DWSIM"
# ENV PYTHONNET_RUNTIME=netfx
# EXPOSE 8000
# CMD ["uvicorn", "simulation.api.main:app", "--host", "0.0.0.0", "--port", "8000"]
