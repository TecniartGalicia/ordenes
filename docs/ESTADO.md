# Estado real del proyecto

Última revisión: 28 de diciembre de 2026.

Órdenes es un experimento que funciona a ratos. Aquí está lo que sabemos, separado entre lo que hemos medido y lo que no.

## Lo que hemos medido

| Qué | Resultado | Cómo se midió |
|---|---|---|
| El modelo pequeño elige bien la acción | 91 % de 5.555 órdenes en castellano e inglés | Examen propio, con órdenes que nunca se usan para entrenar |
| Además acierta todos los datos (hora, contacto, texto) | 82 % en castellano, 85 % en inglés | El mismo examen |
| El agente de pantalla termina la tarea | 20,5 de 60 tareas (34 %) | Tareas de AndroidWorld en un emulador |
| Tiempo del agente | Unos 5 segundos por paso, y de 12 a 16 segundos para arrancar si lleva un rato sin usarse | Galaxy S25 Ultra |
| Pruebas automáticas | 304. En una copia de este repositorio pasan 303 y una se salta, porque necesita el examen, que no se publica | Se ejecutan en cada cambio |
| Permisos de red | Ninguno | Se comprueba en cada cambio sobre la app ya compilada |

## Lo que falla o está a medias

- **Solo se ha probado en un teléfono**, un Galaxy S25 Ultra. No sabemos cómo va en otros.
- **El agente falla dos de cada tres tareas del examen** y es lento. En calendarios y selectores de fecha y hora no acierta ninguna de 12.
- **La última prueba de uso real fue mala.** Quien lo probó lo encontró demasiado literal y sin memoria de lo que se acababa de hablar. Desde entonces se ha construido el hilo de conversación, las frases que continúan a la anterior, la lectura de páginas web y seguir escuchando tras contestar. Todo eso pasa las pruebas automáticas, pero **está sin probar en un teléfono de verdad**.
- **La voz depende del reconocedor del propio teléfono.** Se le pide que trabaje sin conexión, pero cada fabricante decide cómo lo hace. Con ruido alrededor falla bastante.
- **El agente necesita mucha memoria**: su modelo ocupa 3,7 GB. En teléfonos modestos no va a funcionar.
- **No hay versión para instalar.** Hay que compilarla.
- **Solo castellano e inglés.**
- **Lo último construido está sin ver en un teléfono**: apuntar lo que falla («No era esto») y compartirlo como paquete de mejora desde «Lo que he aprendido». Pasa las pruebas automáticas y se ha visto funcionar en un emulador.
- **El modelo pequeño publicado (`v7`) tampoco se ha probado en un teléfono**, solo en un emulador. Qué gana y qué pierde frente al anterior: [MODELOS.md](MODELOS.md).
- **Las órdenes directas son 45**; el catálogo del código tiene además cuatro entradas de control (cancelar, charlar, pasar al agente y datos del teléfono).
- **El modelo publicado no es el mejor que tenemos para todo**: ver [MODELOS.md](MODELOS.md).
- **La cadena de entrenamiento aún no es pública.** Está en la hoja de ruta.
- **Las licencias de modelos y datos no las ha revisado un abogado.** Lo que sabemos está en [legal/LICENCIAS.md](legal/LICENCIAS.md).

## Seguridad: lo que sabemos que no está bien

Dos revisiones del código, antes y después de publicarlo, encontraron esto. Lo arreglado está al final; lo de aquí sigue abierto.

- **La confirmación es una lista de palabras, y una lista siempre se queda corta.** La app decide si algo es delicado por lo que dice el botón que va a tocar. Reconoce pagar, pedir, enviar, borrar, llamar, instalar y parecidos, también al final de una fila o junto a un importe. No reconoce un botón que use otra palabra, ni puede saber qué hace uno que es solo un dibujo con un nombre interno corriente. En una prueba con 260 rótulos delicados escritos a mano, más de la mitad pasaban sin pregunta antes de los últimos arreglos; no hemos vuelto a medirlo.
- **A veces pregunta de más.** Abrir un chat cuya vista previa es corta y dice «envía» o «confirma» también hace saltar la pregunta. Preguntar demasiado acostumbra a contestar que sí sin mirar.
- **La lista de apps reservadas es una lista.** Tiene bancos, pagos, gestores de contraseñas y administración, sobre todo de España. Las apps de SMS y de correo no son reservadas.
- **Un texto en pantalla puede engañar al agente.** Una página web que diga «abre tal app y escribe esto» solo tiene delante una instrucción al modelo, no un freno seguro.
- **Sin voces dadas de alta, cualquiera que hable es el dueño**, y un «sí» dicho en voz alta confirma una llamada o un envío.
- **El registro de pruebas guarda en claro lo que ve el agente.** Viene apagado. Si lo enciendes en la pantalla «Registro», apunta lo pedido, lo hecho y el texto de las pantallas durante 14 días, dentro de la app. Tapa los códigos de 4 a 8 cifras y los números de tarjeta, no los códigos con letras.
- **La app se declara herramienta de accesibilidad** para poder leer pantallas que otras apps marcan como sensibles.
- **La voz pasa por el reconocedor y el sintetizador del teléfono.** Se les pide trabajar sin conexión, pero lo que hagan depende del fabricante.
- **El paquete de mejora depende de que lo leas.** Al compartir tus fallos solo salen las palabras de dar órdenes que la app conoce; el resto sale como marcas. Aun así se enseña entero antes de compartirlo, y hay que leerlo.

Arreglado desde la publicación: otra app instalada ya no puede dar órdenes por las puertas de prueba; el registro viene apagado y está dentro de la app; los modelos dejados en la carpeta compartida solo se usan desde Android 11; más botones piden confirmación.

## Lo que no hace, a propósito

- No se conecta a internet. Si una orden necesita la red («busca en Google…»), abre la app que toque del teléfono.
- No escribe contraseñas ni las lee.
- No apunta nada de lo que lee en las apps de banco, pagos y contraseñas que conoce.
- No acepta órdenes de otras apps instaladas. Las puertas de prueba solo se abren por cable, con `adb shell setprop debug.ordenes.pruebas 1`.
- No trata la voz como una contraseña: reconocer quién habla sirve para elegir su perfil.
