#!/bin/bash
# Falla si la app, ya mezclada con sus bibliotecas, pide permiso de red. Uso: bash herramientas/sin_internet.sh
set -e
cd "$(dirname "$0")/../app"
bash gradlew :app:processDebugMainManifest -q
M=$(find app/build/intermediates/merged_manifest/debug -name AndroidManifest.xml | head -1)
[ -f "$M" ] || { echo "No encuentro el manifiesto mezclado"; exit 2; }
if grep -nE 'android\.permission\.(INTERNET|ACCESS_NETWORK_STATE|ACCESS_WIFI_STATE|CHANGE_NETWORK_STATE)"' "$M"; then
  echo "La app pide permiso de red. Órdenes no puede tenerlo: ver docs/adr/0001-sin-internet.md"; exit 1
fi
echo "Sin permisos de red: bien"
