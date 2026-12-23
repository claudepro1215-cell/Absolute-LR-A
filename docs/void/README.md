# Auditoría externa con Void ADB

Todo lo necesario para que otra herramienta revise LR Gaming y para que sus conclusiones se puedan **comprobar una por una**
antes de incorporar nada.

## Qué hay

| Archivo | Para qué |
|---|---|
| `PEDIDO.md` | El texto para darle a la IA, con el alcance, las reglas y el formato de respuesta |
| `EXPEDIENTE.md` | Lo que LR Gaming dice de sí mismo: procesos, permisos, comandos, cada cuánto. Sirve para contrastar |
| `hallazgos.ejemplo.json` | Una respuesta de ejemplo, con afirmaciones verdaderas y falsas a propósito |
| `../../tools/audit/check.py` | Comprueba un `hallazgos.json` contra el APK y separa lo verificado de lo que no |

## Pasos

1. En el teléfono: **LR AI → Control → Crear informe**. Guarda un JSON con lo que ese teléfono deja medir, lo aprendido y las
   decisiones. No lleva cuentas ni identificadores.
2. Darle a la herramienta el APK, `PEDIDO.md` y el informe.
3. Correr `python3 tools/audit/check.py LR-Gaming.apk hallazgos.json`. Cada hallazgo queda en uno de estos estados:

| Estado | Qué significa |
|---|---|
| **Comprobado** | La prueba está en el APK. No dice que la propuesta sea buena: dice que la afirmación es cierta |
| **Falso** | La prueba no está, o dice lo contrario |
| **Falta el teléfono** | Es un comando de lectura: hay que correrlo y comparar la salida |
| **Sin prueba** | No trae nada que se pueda repetir. No se toma en cuenta hasta que lo traiga |
| **Rechazado** | Toca protecciones térmicas, frecuencias o comandos peligrosos. No se prueba |

4. Lo comprobado se evalúa una propuesta a la vez, con el mismo criterio que usa LR AI: medir antes, cambiar, medir después, y
   dejarlo solo si mejora.

## Qué se sabe de Void ADB (información pública, diciembre de 2026)

- Es un optimizador de juegos por ADB (Shizuku), sin root: [Ryuta290/VOID_ADB](https://github.com/Ryuta290/VOID_ADB).
- Su IA, según su autor, aprende en el teléfono y predice caídas de FPS y subidas de temperatura.
- **Su página no menciona que analice APK.** Si la versión instalada no lo hace, el pedido sirve igual con otra IA que pueda
  abrir el archivo. Lo que Void ADB sí puede aportar es su registro de una partida, para compararlo con el de LR Gaming.
- El código no es público y tiene todos los derechos reservados: no se copia. Tampoco hace falta.

## No usar los dos a la vez

Void ADB y LR AI mueven las mismas cosas (modo de juego, límite de FPS, frecuencia de pantalla). Juntos se pisan, y ninguno puede
saber si un cambio sirvió. LR AI avisa si Void ADB está instalado y, si nota que otro cambió el límite que puso, deja de ajustar
por esa sesión. Para comparar: una partida con cada uno, mismo juego, mismo lugar, mismo ambiente.
