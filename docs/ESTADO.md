# Estado real del proyecto

Última revisión: 25 de diciembre de 2026.

Órdenes es un experimento que funciona a ratos. Aquí está lo que sabemos, separado entre lo que hemos medido y lo que no.

## Lo que hemos medido

| Qué | Resultado | Cómo se midió |
|---|---|---|
| El modelo pequeño elige bien la acción | 91 % de 5.555 órdenes en castellano e inglés | Examen propio, con órdenes que nunca se usan para entrenar |
| Además acierta todos los datos (hora, contacto, texto) | 82 % en castellano, 84 % en inglés | El mismo examen |
| El agente de pantalla termina la tarea | 20,5 de 60 tareas (34 %) | Tareas de AndroidWorld en un emulador |
| Tiempo del agente | Unos 5 segundos por paso, y de 12 a 16 segundos para arrancar si lleva un rato sin usarse | Galaxy S25 Ultra |
| Pruebas automáticas | 269. En una copia de este repositorio pasan 268 y una se salta, porque necesita el examen, que no se publica | Se ejecutan en cada cambio |
| Permisos de red | Ninguno | Se comprueba en cada cambio sobre la app ya compilada |

## Lo que falla o está a medias

- **Solo se ha probado en un teléfono**, un Galaxy S25 Ultra. No sabemos cómo va en otros.
- **El agente falla dos de cada tres tareas del examen** y es lento. En calendarios y selectores de fecha y hora no acierta ninguna de 12.
- **La última prueba de uso real fue mala.** Quien lo probó lo encontró demasiado literal y sin memoria de lo que se acababa de hablar. Desde entonces se ha construido el hilo de conversación, las frases que continúan a la anterior, la lectura de páginas web y seguir escuchando tras contestar. Todo eso pasa las pruebas automáticas, pero **está sin probar en un teléfono de verdad**.
- **La voz depende del reconocedor del propio teléfono.** Se le pide que trabaje sin conexión, pero cada fabricante decide cómo lo hace. Con ruido alrededor falla bastante.
- **El agente necesita mucha memoria**: su modelo ocupa 3,7 GB. En teléfonos modestos no va a funcionar.
- **No hay versión para instalar.** Hay que compilarla.
- **Solo castellano e inglés.**
- **Las órdenes directas son 45**; el catálogo del código tiene además cuatro entradas de control (cancelar, charlar, pasar al agente y datos del teléfono).
- **El modelo publicado no es el mejor que tenemos para todo**: ver [MODELOS.md](MODELOS.md).
- **La cadena de entrenamiento aún no es pública.** Está en la hoja de ruta.
- **Las licencias de modelos y datos no las ha revisado un abogado.** Lo que sabemos está en [legal/LICENCIAS.md](legal/LICENCIAS.md).

## Seguridad: lo que sabemos que no está bien

Una revisión del código antes de publicarlo encontró esto. Está sin arreglar; lo contamos para que nadie se confíe.

- **La confirmación tiene huecos.** La app decide si algo es delicado mirando las palabras del botón que va a tocar. Botones como «Realizar pago», «Compartir», «Instalar» o «Mover a la papelera» hoy no hacen saltar la pregunta.
- **La lista de apps reservadas es corta.** Faltan las de SMS y correo y bastantes bancos. Lo leído en ellas se trata como lo de cualquier otra app.
- **Un texto en pantalla puede engañar al agente.** Una página web que diga «abre tal app y escribe esto» solo tiene delante una instrucción al modelo, no un freno seguro.
- **Sin voces dadas de alta, cualquiera que hable es el dueño**, y un «sí» dicho en voz alta confirma una llamada o un envío.
- **Los modelos y el registro están en la carpeta compartida de la app**, sin cifrar y sin comprobar que el modelo es el que debe. En Android 9 y 10, otra app con permiso de almacenamiento podría leerlos o cambiarlos.
- **El registro de pruebas guarda en claro lo que ve el agente.** Viene apagado; si lo enciendes en la pantalla «Registro», apunta lo pedido, lo hecho y el texto de las pantallas durante 14 días.
- **La app se declara herramienta de accesibilidad** para poder leer pantallas que otras apps marcan como sensibles.
- **La voz pasa por el reconocedor y el sintetizador del teléfono.** Se les pide trabajar sin conexión, pero lo que hagan depende del fabricante.

## Lo que no hace, a propósito

- No se conecta a internet. Si una orden necesita la red («busca en Google…»), abre la app que toque del teléfono.
- No escribe contraseñas ni las lee.
- No apunta nada de lo que lee en las apps de banco, pagos y contraseñas que conoce.
- No acepta órdenes de otras apps instaladas. Las puertas de prueba solo se abren por cable, con `adb shell setprop debug.ordenes.pruebas 1`.
- No trata la voz como una contraseña: reconocer quién habla sirve para elegir su perfil.
