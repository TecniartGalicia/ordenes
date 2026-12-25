# 0003 — Los recorridos del agente se guardan por rótulos, no por coordenadas

Fecha: 2026-12-16 · Estado: aceptada

Un recorrido guardado es la lista de pasos con el texto o la descripción del elemento tocado y la pantalla en que estaba. Al repetirlo, cada paso se busca por su rótulo en la pantalla actual; si no aparece, vuelve el modelo. Con coordenadas, cualquier cambio de tamaño de letra, orientación o versión de la app tocaría en el sitio equivocado.
