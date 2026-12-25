# Seguridad

Órdenes puede leer la pantalla y tocar en otras apps. Un fallo aquí importa más que en una app corriente.

## Avisar de un fallo

Usa **«Report a vulnerability»** en la pestaña *Security* de este repositorio. Llega solo a quienes mantenemos el proyecto. No abras una incidencia pública para esto.

Cuenta qué has encontrado, cómo se reproduce y en qué teléfono. Contestamos en cuanto podemos; es un proyecto pequeño y sin guardias.

*In English: please use "Report a vulnerability" under the Security tab. Do not open a public issue.*

## Qué nos preocupa especialmente

- Cualquier forma de que la app, o una biblioteca suya, saque datos del teléfono.
- Que otra app instalada pueda darle órdenes o leer lo que guarda.
- Que haga algo delicado (pagar, enviar, borrar, llamar) sin confirmación.
- Que guarde algo leído en una app de banco, pagos o contraseñas.
- Texto en una pantalla o en una página web que consiga cambiar lo que hace el agente.

## Lo que ya sabemos

- Hay una lista de huecos conocidos y sin arreglar en [docs/ESTADO.md](docs/ESTADO.md#seguridad-lo-que-sabemos-que-no-está-bien). No hace falta avisar de esos en privado; una propuesta de arreglo sí es bienvenida.
- No hay versiones firmadas todavía. Cuando las haya, solo serán oficiales las publicadas en este repositorio.
