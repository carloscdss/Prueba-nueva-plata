#!/usr/bin/env bash
# Sincroniza el visor 3D, librerias JS locales y registros JSON auditados
# desde app/src/main/assets/ hacia public/assets/ para evitar divergencia
# entre el APK Android y la aplicacion Web PWA.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC_ASSETS="$ROOT_DIR/app/src/main/assets"
DST_ASSETS="$ROOT_DIR/public/assets"

mkdir -p "$DST_ASSETS/data" "$DST_ASSETS/js"

cp "$SRC_ASSETS/plant_viewer_3d.html" "$DST_ASSETS/plant_viewer_3d.html"
cp "$SRC_ASSETS/data/alk6800_registry.json" "$DST_ASSETS/data/alk6800_registry.json"
cp "$SRC_ASSETS/data/hdt2500_registry.json" "$DST_ASSETS/data/hdt2500_registry.json"
cp "$SRC_ASSETS/js/three.module.min.js" "$DST_ASSETS/js/three.module.min.js"
cp "$SRC_ASSETS/js/OrbitControls.js" "$DST_ASSETS/js/OrbitControls.js"
cp "$SRC_ASSETS/js/mqtt.min.js" "$DST_ASSETS/js/mqtt.min.js"

echo "OK: assets sincronizados en $DST_ASSETS"
