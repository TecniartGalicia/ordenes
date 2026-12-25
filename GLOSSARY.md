# Glosario

Las palabras del proyecto, tal como se usan en el código y en los documentos.

| Término | Qué es | Notas |
|---|---|---|
| **Orden** | Lo que el usuario dice o escribe: «pon una alarma a las siete». | Una orden puede tener varias acciones («y luego…»). |
| **Acción** | Lo que la app hace con su propio código: poner una alarma, encender la linterna. Hay 45. | En el código, `Accion` y el `catalogo`. |
| **Modelo pequeño** | FunctionGemma 270M: convierte una orden en acciones. | 293 MB. |
| **Agente (de pantalla)** | Gemma 4 E4B: maneja otras apps paso a paso tocando la pantalla. | Lo usa la acción `screen_task`. |
| **Paso** | Un movimiento del agente: abrir, tocar, escribir, desplazar, preguntar, terminar. | `Paso` en `nucleo/Pasos.kt`. |
| **Burbuja** | El círculo que flota sobre otras apps: se toca para hablar y enseña la respuesta en una tarjeta. | `Flotante`. Se dibuja con el permiso de accesibilidad. |
| **Búsqueda en pantalla** | Encontrar un texto o una cantidad en la app de delante, leyendo y bajando, sin modelo. | `Buscador` y `Busqueda`. Solo lee y desplaza. |
| **Conversación** | Lo que se habla con el teléfono: órdenes, lo que pregunta, lo que confirma y lo que aprende. | `Conversacion`, sin Android; todo lo de fuera por `Entorno`. |
| **Entorno** | Todo lo que la conversación necesita del resto del teléfono: entender, hacer, contactos, avisos, pantalla. | Costura con adaptador real (`Sesion`) y de prueba. |
| **Pantalla (costura)** | La app de delante vista desde la lógica: leerla y tocar en ella sin saber de Android. | `nucleo/Pantalla`; adaptador real `ServicioPantalla`. |
| **App reservada** | Banco, pagos, contraseñas, códigos: lo que se lee de ella se enseña, pero no se apunta en ningún sitio. | La decide `Guardia.esReservada`; la aplica `Registro`. |
| **Confirmación** | La pregunta antes de lo delicado: pagar, enviar, borrar, llamar. | Su único dueño es `Guardia`. |
| **Examen** | Las 5.555 órdenes fijas con las que se mide cada versión del modelo. | No se entrena nunca con ellas. |
| **Batería (de tareas)** | Las tareas del agente que se comprueban en el emulador mirando el estado real del teléfono. | Hay que distinguir las tareas nuevas de las ya usadas para ajustar. |
| **Memoria** | Lo que la app aprende de cada usuario dentro del teléfono. | Cifrada, una por perfil. |
| **Palabra propia** | «Mamá», «el gimnasio»: un nombre del usuario que apunta a un contacto, sitio o lista. | Parte de la memoria. |
| **Corrección** | Una orden mal entendida, guardada con la acción buena. | Parte de la memoria. |
| **Recorrido** | Los pasos guardados de una tarea del agente, por el rótulo de cada botón. | Parte de la memoria. |
| **Costumbre** | Una preferencia aprendida: la app con la que se suele hacer algo con alguien, cuando se ha dicho igual dos veces seguidas. | En el código, `Clase.PREFERENCIA`. |
| **Hilo** | Lo hablado en los últimos minutos: lo que dijo el dueño, lo que hizo la app y lo que contestó. Caduca a los 5 minutos sin hablar. | `nucleo/Hilo`. Solo en memoria. |
| **Continuación** | Una frase que sigue a lo anterior y no se entiende sola: «apágalo», «ábrelas», «sí», «el contacto es Jime». | `nucleo/Continuacion`. |
| **Reformulador** | El modelo grande, sin mirar la pantalla, reescribe una continuación como orden completa usando el hilo. | `nucleo/Reformula`; la orden que sale sigue el camino de siempre. |
| **Atajo** | Una frase fija que se resuelve sin modelo: «apaga el internet», «¿qué versión de Android tengo?». | `nucleo/Atajos`; pasa por Guardia como todo. |
| **Lectura larga** | Juntar el texto de lo que hay delante (bajando si hace falta) y contestar sobre él, sin tocar nada. | `nucleo/LecturaLarga`; «resume esto», «¿qué ves?». |
| **Seguimiento** | Seguir escuchando unos segundos tras contestar, sin repetir el gesto. | `nucleo/Seguimiento`; se apaga en «La burbuja». |
| **Fallo apuntado** | Una orden que salió mal: lo dicho, lo que hizo la app y lo que se quería. Se apunta al pulsar «No era esto» o al corregir de palabra. | `nucleo/Fallo`; parte de la memoria. Nunca de una app reservada. |
| **Paquete de mejora** | Los fallos apuntados, sin nombres ni números, en un texto que el dueño revisa y comparte él con la app que quiera. | `nucleo/Paquete`. La app no lo envía. |
| **Llave de pruebas** | La propiedad del sistema que abre las puertas de prueba; solo se pone por cable y se borra al reiniciar. | `nucleo/Pruebas`. |
| **Rutina** | Varias acciones con un nombre («buenas noches»). | Parte de la memoria. |
| **Pantalla de voz** | La pantalla oscura con el espectro (opción B, ondas). | |
| **Espectro** | El dibujo que se mueve con las frecuencias de la voz. | |
| **Huella de voz** | Lo que identifica a una persona por su voz. Se guarda solo en el teléfono. | Dato biométrico (RGPD). |
| **Perfil** | Cada persona reconocida, con su memoria y sus preferencias. | Solo si hay varias personas. |

## Ambigüedades

- «Usuario» puede ser el titular o cualquier persona que hable al teléfono. Se separan como **dueño** (quien instaló la app y da permisos) y **perfil** (cada voz reconocida).
- «Aprender» no es entrenar. En este proyecto significa guardar en la memoria; entrenar es cosa de Kaggle.
- «Sesión» es la conversación en curso con el teléfono (órdenes, preguntas pendientes, confirmaciones). Hay una por app y la comparten la pantalla principal y la burbuja; no es una sesión de usuario ni de inicio.
