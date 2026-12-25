# Licencias y atribuciones

Borrador: no lo ha revisado un abogado. Última comprobación de los textos: 25-12-2026.

| Componente | Licencia | Estado |
|---|---|---|
| FunctionGemma 270M (base del modelo de órdenes, ajustado por nosotros) | Gemma Terms of Use + Prohibited Use Policy | Leídas el 25-12-2026 (versión del 1 de abril de 2026). Permiten redistribuir un derivado si se trasladan las restricciones de uso, se da copia de las condiciones, se avisa de que está modificado y se acompaña el aviso «Gemma is provided under and subject to the Gemma Terms of Use found at gemma.ai/resources/terms». |
| Gemma 4 E4B (agente de pantalla, `.litertlm` de litert-community) | Apache 2.0 según la ficha del repositorio en Hugging Face (leída el 25-12-2026) | No lo redistribuimos: cada cual lo baja de su origen |
| LiteRT-LM (motor) | Apache 2.0 | Atribución en NOTICE (la app aún no tiene pantalla de créditos) |
| sherpa-onnx 2.0.4 (huella de voz) y onnxruntime | Apache 2.0 / MIT | Atribución en NOTICE (la app aún no tiene pantalla de créditos) |
| CAM++ VoxCeleb (3D-Speaker, modelo de huella) | Apache 2.0 | Atribución en NOTICE (la app aún no tiene pantalla de créditos) |
| VoxCeleb (datos con que se entrenó CAM++) | CC BY 4.0 | Atribución en NOTICE y en docs/MODELOS.md |
| MASSIVE (Amazon), datos de entrenamiento del modelo de órdenes | CC BY 4.0 | Atribución en NOTICE y en docs/MODELOS.md |
| PRESTO (Google), datos de entrenamiento | CC BY 4.0 | Atribución en NOTICE y en docs/MODELOS.md |
| Mobile Actions (Google, `google/mobile-actions`), datos de entrenamiento desde la v5 | CC BY 4.0 | Atribución en NOTICE y en docs/MODELOS.md |
| MTOP (Facebook), datos de entrenamiento solo en la variante b de la v6 | CC BY-SA 4.0 (texto de la licencia dentro de su zip oficial) | Permite uso comercial con atribución. **Comprobar antes de distribuir** si el «compartir igual» alcanza a un modelo entrenado con él; como la duda sigue, **el modelo publicado es la variante a, que no lo usa** |
| Frases sintéticas generadas con Qwen3-8B y Gemma 4 12B | Apache 2.0 los dos | Sin restricciones sobre lo generado |
| AndroidX, Kotlin, Jetpack Compose | Apache 2.0 | Atribución en NOTICE (la app aún no tiene pantalla de créditos) |

Descartado: **Leyzer** (corpus de asistentes en castellano e inglés). Su ficha en Hugging Face dice CC BY 4.0, pero el repositorio original (`cartesinus/leyzer`) es CC BY-NC-ND 4.0, no comercial y sin obras derivadas. No se usa.
