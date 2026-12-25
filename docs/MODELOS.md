# Los modelos

Ningún modelo va dentro de este repositorio. Se bajan aparte.

## Modelo de órdenes (el pequeño)

- **Qué es:** FunctionGemma 270M ajustado por nosotros para convertir órdenes en castellano e inglés en las 45 acciones de la app. Versión publicada: `v6a`, 293 MB.
- **Cómo se obtiene:** `bash herramientas/descargas.sh` lo baja de las [publicaciones](https://github.com/TecniartGalicia/ordenes/releases) de este repositorio y lo deja en `app/app/src/main/assets/modelo.litertlm`.
- **Condiciones:** es un derivado de FunctionGemma. *Gemma is provided under and subject to the Gemma Terms of Use found at gemma.ai/resources/terms.* Quien lo use o lo redistribuya queda sujeto a esas condiciones y a su política de usos prohibidos, y tiene que trasladarlas a quien se lo pase. El modelo original fue modificado por nosotros (ajuste con los datos de abajo).
- **Con qué se entrenó:** MASSIVE (Amazon, CC BY 4.0), PRESTO (Google, CC BY 4.0), Mobile Actions (Google, CC BY 4.0) y frases sintéticas generadas con Qwen3-8B y Gemma 4 12B (los dos Apache 2.0). Ningún dato personal.
- **Nota:** en nuestro examen acierta la acción en el 91 % de 5.555 órdenes.

Tenemos otra variante (`v6b`) entrenada además con MTOP, que es CC BY-SA 4.0. Rinde prácticamente igual en nuestro examen. No la publicamos porque no está claro si la cláusula de «compartir igual» alcanza a un modelo entrenado con esos datos. De aquí en adelante, los modelos publicados se entrenan sin datos de ese tipo.

## Agente de pantalla (el grande)

- **Qué es:** Gemma 4 E4B, sin modificar, en formato LiteRT-LM. 3,7 GB. Licencia Apache 2.0.
- **Cómo se obtiene:** se baja `gemma-4-E4B-it.litertlm` de [litert-community/gemma-4-E4B-it-litert-lm](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm) y se copia al teléfono con la app ya instalada y abierta una vez:

  ```bash
  adb push gemma-4-E4B-it.litertlm /sdcard/Android/data/com.argalla.ordenes/files/agente.litertlm
  ```

En Android 9 y 10 la app no usa los modelos de esa carpeta, porque allí otras apps pueden cambiarlos; para probar hace falta poner antes la llave de pruebas: `adb shell setprop debug.ordenes.pruebas 1`.

Sin este modelo la app funciona, pero solo con las 45 acciones.

## Huella de voz

- **Qué es:** CAM++ de 3D-Speaker (Apache 2.0), entrenado con VoxCeleb (CC BY 4.0). Sirve para saber quién habla cuando hay varias voces dadas de alta.
- **Cómo se obtiene:** lo baja `herramientas/descargas.sh` de las publicaciones de sherpa-onnx.
