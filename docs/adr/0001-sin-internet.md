# 0001 — La app no tiene permiso de internet

Fecha: 2026-12-16 · Estado: aceptada

Todo lo que el usuario dice, lo que el agente ve en otras apps y lo que la app aprende se queda en el teléfono. La forma más sencilla de garantizarlo, y de explicarlo en una línea, es que el manifiesto no pida `android.permission.INTERNET`. Consecuencia: los modelos llegan dentro de la APK (el pequeño) o copiados a mano (el agente), y no hay telemetría ni informes de errores remotos. Revisar solo si el titular decide la pregunta 9 (descarga de modelos y actualizaciones); en ese caso, internet solo para descargar y nada de envío.
