# Paquete Python: simulation.api
# Microservicio FastAPI + DWSIM bridge para el gemelo digital HDT-2500.
#
# Modulos:
#   - main.py          : aplicacion FastAPI (endpoints REST).
#   - dwsim_bridge.py  : puente Python <-> DWSIM via pythonnet (clr).
#
# Importar desde la raiz del proyecto con:
#     uvicorn simulation.api.main:app --host 0.0.0.0 --port 8000
