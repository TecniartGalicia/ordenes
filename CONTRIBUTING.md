# Cómo colaborar

Gracias por querer echar una mano. *English speakers: issues and pull requests in English are welcome; the code and documents are in Spanish.*

## Sin programar

**Probarla y contarlo.** Compílala (ver el [léeme](README.md)), úsala un rato y abre una incidencia con lo que pasó: qué teléfono, qué versión de Android, qué fue bien y qué no. Un «en mi teléfono no arranca el agente» vale tanto como un arreglo.

**Órdenes que fallan.** Qué dijiste, qué hizo y qué esperabas. Con eso se entrena la siguiente versión del modelo. La app lo apunta sola: pulsa «No era esto» cuando falle y, cuando quieras, entra en «Lo que he aprendido» y comparte el paquete de mejora. Verás antes el texto exacto, sin nombres ni números; pégalo en una incidencia.

**Cuidado con los datos personales.** Antes de pegar una frase, cambia los nombres de personas, teléfonos y direcciones por otros inventados. No subas capturas con conversaciones, contactos o datos de otras personas.

## Con código

1. Abre antes una incidencia si el cambio es grande, para no trabajar en balde.
2. Haz un cambio pequeño y con un solo propósito.
3. Escribe primero la prueba que falla y luego el arreglo.
4. Pasa las pruebas antes de enviar: `cd app && ./gradlew testDebugUnitTest`.
5. Envía la petición de cambio contra `main`. Las pruebas se ejecutan solas.

### Reglas que no se negocian

- **Sin permiso de internet.** Ni directo ni por una biblioteca. Hay una comprobación automática y el motivo está en [docs/adr/0001-sin-internet.md](docs/adr/0001-sin-internet.md).
- **Lo delicado se confirma.** Pagar, enviar, borrar y llamar tienen que pasar por la confirmación. La regla vive en `Guardia` (`nucleo/Pasos.kt`); hoy tiene huecos y cerrarlos es de lo más útil que se puede aportar. Ningún cambio puede abrir uno nuevo.
- **Nada de lo leído en apps reservadas se apunta** (banco, pagos, contraseñas).
- **Sin datos personales** en el código, las pruebas ni los ejemplos. Nombres y teléfonos, inventados.
- **Licencias.** Tu aportación entra bajo Apache 2.0, igual que el resto. Solo se puede copiar código de proyectos con licencia Apache 2.0, MIT o BSD, y hay que decirlo en la petición. Nada de GPL ni AGPL.

### Costumbres del proyecto

- El código, los comentarios y las pruebas están en castellano. Los nombres salen del [glosario](GLOSSARY.md): si aparece un concepto nuevo, se añade allí en el mismo cambio.
- Casi toda la lógica vive en `nucleo/` y no sabe de Android; así se prueba sin teléfono. Android entra por unas pocas costuras (`Pantalla`, `Entorno`) que tienen un adaptador real y otro de guion para las pruebas.
- Una regla, un sitio. Si la misma condición aparece en dos ficheros, falta un dueño.
- Las decisiones difíciles de deshacer se apuntan en `docs/adr/`.

### Probar con órdenes por cable

La versión de depuración acepta órdenes por `adb` para las pruebas, pero solo con la llave puesta, que se borra al reiniciar el teléfono:

```bash
adb shell setprop debug.ordenes.pruebas 1
adb shell am start -n com.argalla.ordenes/.MainActivity --es orden "pon una alarma a las siete"
```

Con la llave puesta, además, el registro de pruebas viene encendido.

### Por dónde empezar

- Cerrar uno de los huecos de seguridad conocidos (ver [docs/ESTADO.md](docs/ESTADO.md)).

- Probar en un teléfono distinto y arreglar lo que salga.
- Añadir una acción nueva.
- Mejorar cómo se lee la pantalla de una app concreta.
- Traducir los textos de la app a otro idioma.

Mira también la [hoja de ruta](docs/HOJA-DE-RUTA.md).

## Qué pasa con tu petición

Cada cambio lo revisa una persona antes de entrar. Esta app puede manejar el teléfono entero, así que revisamos despacio; no te lo tomes a mal si tardamos o pedimos cambios.
