#!/bin/bash
# Lo que no va en el repositorio por tamaño y hay que bajar una vez.
#   bash herramientas/descargas.sh                  todo lo necesario para compilar y usar la app
#   bash herramientas/descargas.sh --solo-compilar  solo lo que hace falta para compilar y pasar las pruebas
set -e
cd "$(dirname "$0")/.."
mkdir -p app/app/libs app/app/src/main/assets
# baja <fichero> <dirección> <sha256>: lo baja si falta y comprueba siempre que es el que debe
baja() {
  [ -s "$1" ] || { echo "Bajando $1"; curl -fL --retry 3 -o "$1.parte" "$2" && mv "$1.parte" "$1"; }
  echo "$3 *$1" | sha256sum -c --quiet - || { echo "El fichero $1 no es el esperado: bórralo y repite"; exit 1; }
}
baja app/app/libs/sherpa-onnx-static-2.0.4.aar https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-static-link-onnxruntime-2.0.4.aar 0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087
if [ "$1" != "--solo-compilar" ]; then
  # Huella de voz (CAM++, Apache 2.0) y modelo de órdenes (derivado de FunctionGemma, ver docs/MODELOS.md)
  baja app/app/src/main/assets/huella.onnx https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx 98daf9bcf1c8abf3db374fec4c27a5eda7c58705bb3f180d057b085a72a88bb5
  baja app/app/src/main/assets/modelo.litertlm https://github.com/TecniartGalicia/ordenes/releases/download/modelo-v6a/modelo.litertlm e4bbaca63aab0fb7b59ffb92756f2036297d529ff72b473f894cac6793dd35db
fi
ls -la app/app/libs app/app/src/main/assets
