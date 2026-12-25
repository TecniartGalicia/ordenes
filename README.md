# Órdenes

**Un asistente para Android que funciona entero dentro del teléfono.** Le hablas o le escribes, en castellano o en inglés, y hace lo que pides: pone una alarma, llama a alguien, te lee los avisos o maneja otra app tocando la pantalla por ti.

La app **no tiene permiso de internet**: por sí misma no puede enviar nada fuera del teléfono, tampoco a quienes la hacemos. La voz la transcribe el reconocedor del propio teléfono, al que se le pide que trabaje sin conexión.

[English version](README.en.md)

> **Estado: experimental.** Funciona, pero falla a menudo y solo se ha probado en un teléfono. La publicamos pronto y a medio hacer a propósito, porque queremos construirla con más gente. Qué funciona y qué no, sin adornos: [docs/ESTADO.md](docs/ESTADO.md).

## Qué queremos

Un asistente completo que no dependa de ningún servidor: que entienda una conversación, sepa usar cualquier app y aprenda de quien lo usa, con modelos que caben en un teléfono. Todavía estamos lejos. Este repositorio es el camino.

## Cómo funciona

Dentro de la app trabajan dos modelos:

- **El modelo pequeño** (FunctionGemma 270M ajustado por nosotros, 293 MB) convierte una orden en una de las 45 acciones que la app sabe hacer con su propio código: alarmas, temporizadores, llamadas, mensajes, ajustes, música, notas.
- **El agente de pantalla** (Gemma 4 E4B, 3,7 GB) se ocupa de todo lo demás. Lee la pantalla por el servicio de accesibilidad y maneja otras apps paso a paso: abre, toca, escribe, baja, lee y contesta.

Alrededor hay código normal que decide quién atiende cada orden, sigue el hilo de la conversación, intenta reconocer lo delicado (pagar, enviar, borrar, llamar) para preguntar antes, y guarda, cifrado en el teléfono, lo que aprende de cada persona. Las palabras del proyecto están en el [glosario](GLOSSARY.md) y las decisiones de fondo en [docs/adr](docs/adr).

## Probarla

Todavía no hay una versión lista para instalar: hay que compilarla. Necesitas Android Studio (o el JDK 21 y el SDK de Android), `bash`, `curl` y un teléfono con Android 9 o posterior. El agente de pantalla pide un teléfono con mucha memoria; solo lo hemos probado en uno de 12 GB.

```bash
git clone https://github.com/TecniartGalicia/ordenes.git
cd ordenes
bash herramientas/descargas.sh        # biblioteca de voz y modelos (unos 370 MB)
cd app
./gradlew testDebugUnitTest           # las pruebas
./gradlew assembleDebug               # la app, en app/build/outputs/apk/debug/
```

Con eso funcionan las 45 acciones. Para el agente de pantalla hay que copiar además su modelo al teléfono: está explicado en [docs/MODELOS.md](docs/MODELOS.md).

Al abrirla, la app pide los permisos que necesita. Para manejar otras apps hay que activar su servicio de accesibilidad en los ajustes del teléfono.

## Colaborar

No hace falta programar. Lo que más ayuda ahora mismo:

1. **Probarla en tu teléfono** y contarnos qué pasó, vaya bien o mal.
2. **Decirnos qué órdenes fallan**: qué dijiste, qué hizo y qué esperabas.
3. **Código**: acciones nuevas, arreglos, otros idiomas, otros teléfonos.

Cómo hacerlo: [CONTRIBUTING.md](CONTRIBUTING.md). Hacia dónde vamos: [docs/HOJA-DE-RUTA.md](docs/HOJA-DE-RUTA.md).

## Seguridad

Una app que puede manejar el teléfono entero tiene que poder revisarse; es una de las razones por las que el código es público. Sus protecciones tienen huecos que ya conocemos y están escritos en [docs/ESTADO.md](docs/ESTADO.md#seguridad-lo-que-sabemos-que-no-está-bien): léelos antes de usarla con tus cuentas de verdad. Si encuentras un fallo de seguridad, cuéntalo en privado: [SECURITY.md](SECURITY.md).

## Licencia

El código es [Apache 2.0](LICENSE). Los modelos tienen condiciones propias: [docs/MODELOS.md](docs/MODELOS.md) y [docs/legal/LICENCIAS.md](docs/legal/LICENCIAS.md).

Hecho con ayuda de IA.
