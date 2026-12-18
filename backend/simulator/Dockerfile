FROM python:3.11-slim

WORKDIR /app

# Dependencias ligeras del simulador FastAPI + Mosquitto + TimescaleDB (sin exigir DWSIM en modo mock)
COPY requirements.txt /app/requirements.txt
RUN pip install --no-cache-dir -r /app/requirements.txt

COPY dwsim_bridge.py /app/dwsim_bridge.py
COPY main.py /app/main.py

EXPOSE 8000

CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8000"]
