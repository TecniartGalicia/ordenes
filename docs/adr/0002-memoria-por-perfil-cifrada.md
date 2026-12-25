# 0002 — La memoria se guarda por perfil y cifrada

Fecha: 2026-12-16 · Estado: aceptada

Lo aprendido (palabras propias, correcciones, preferencias, recorridos, rutinas) vive en un fichero cifrado por perfil de voz (`files/memoria/<perfil>.bin`, AES-256-GCM). Se eligió fichero y no SQLite porque son cientos o pocos miles de recuerdos que caben en memoria, y así no hace falta SQLCipher. Se cifra con una clave del Android Keystore y no entra en las copias de Android (`allowBackup=false`). Un perfil no ve lo de otro. Cambiar esto después obligaría a migrar los datos de cada usuario.
