# LR AI: motor térmico y de rendimiento adaptativo

Parte de LR Gaming desde la 2.0. Mira cómo se comporta **este** juego en **este** teléfono, cambia una cosa por vez, comprueba si sirvió y
la deshace si no. No usa la red ni manda nada afuera.

Prioridades, en este orden: salud térmica del teléfono; FPS estables con cuadros parejos; el máximo que se pueda sostener.

## 1. Qué es y qué no es

- **Es** un modelo del calor, un diagnóstico con varias pistas y un método de prueba (antes, cambio, después), con memoria por
  juego. «Aprende» porque los números de cada sesión cambian lo que hace en la siguiente.
- **No es** una red neuronal ni un modelo de lenguaje. Con una muestra por segundo y pocas sesiones por juego, un modelo que se
  pueda explicar y comprobar es mejor: cada decisión dice por qué se tomó y con qué confianza.
- **Los 43 °C son un deseo.** Se pueden elegir entre 38 y 45. No reemplazan los límites de Android, que no se tocan nunca.

## 2. Qué deja hacer Android 15

| Capacidad | ¿Sirve para otro juego? | Qué se hace |
|---|---|---|
| Thermal API: estado y margen (*headroom*) | Sí, sin permisos | Se leen los dos; el margen, una vez cada 5 s como máximo |
| `dumpsys thermalservice` | Con ADB | Cada sensor publicado, con su tipo y sus límites |
| Zonas térmicas del núcleo | En Android puro, ni con ADB | Se intenta en cada teléfono y se dice qué contestó |
| Performance Hint API (ADPF) | **No**: Android rechaza hilos de otra app | No se usa: sería una función placebo |
| Game State API | No: la informa el propio juego | No se usa |
| Game Mode API | Solo el modo propio | Se usa el camino por ADB |
| `cmd game set --fps` | Con ADB, en apps declaradas como juego | **Palanca principal.** Se aplica con el juego abierto, sin reiniciarlo |
| `cmd game set --downscale` | Con ADB; al abrir el juego | Optativa, se compara entre sesiones enteras |
| Frecuencia de pantalla | Con permiso de superposición | Segunda palanca; la única sin el enlace avanzado |
| Hilos del juego (`/proc/<pid>/task`) | Con ADB | Encuentra el hilo que frena, que la carga por núcleo no muestra |
| Imagen real del juego (compositor) | Con ADB | Resolución a la que dibuja y si la mezcla la pantalla o la GPU |
| Frecuencias, gobernadores, voltajes, límites térmicos | No, y no corresponde | No existe en la app |

Lo que se preguntó a un Android 15 real (emulador) está en el apartado 8.

**El límite de FPS no es seguro en todos los teléfonos.** El fabricante puede apagarlo (`ro.surface_flinger.enable_frame_rate_override`);
entonces Android acepta la orden y no pasa nada. Por eso LR AI pregunta antes, y la primera vez **mide si el juego lo cumple**: si no,
lo anota, lo saca y usa la frecuencia de pantalla. Además Android solo sostiene divisores exactos de la frecuencia (120: 120, 60, 40,
30; 90: 90, 45, 30).

## 3. Qué temperatura se sigue

| Fuente | Qué mide | ¿Se compara con el objetivo? |
|---|---|---|
| Carcasa (*skin*) | Cálculo del fabricante con termistores internos. No es la superficie | Sí, si existe y se mueve |
| Batería | La batería. Atrasa minutos; sube al cargar | Sí, si no hay carcasa |
| CPU, GPU | El interior del chip | No: 70 u 80 °C son normales |
| Margen de Android | Distancia a un recorte severo (0,10 ≈ 3 °C de carcasa) | No; es una segunda opinión |
| Superficie | — | Ningún teléfono la mide |

La pantalla dice siempre cuál se está usando. Si el sensor de carcasa no se mueve mientras la batería sube 1,5 °C, se da por roto y se
pasa a la batería.

## 4. Cómo piensa (`ai/`)

| Archivo | Qué hace |
|---|---|
| `Beat.kt` | Un segundo de juego. Estadísticas de los cuadros: ritmo que se sostuvo el 95 % del tiempo («FPS estables»), 1 % más lento, microtirones por minuto, irregularidad |
| `Heat.kt` | Pronóstico: T(t) = equilibrio − distancia · e^(−t/τ), probando 15 valores de τ y pesando cada uno por lo que explica. Da un valor **y un margen** |
| `Doctor.kt` | Cuello de botella: GPU, CPU, límite, calor, memoria o nada, con confianza y con lo que falta medir |
| `Pilot.kt` | Las decisiones. Una por vez |
| `Judge.kt` | Antes contra después, por bloques de 5 s (Mann–Whitney), para no confundir suerte con mejora |
| `Memory.kt` | Lo que queda: sesiones, qué pasó con cada límite, patrones, decisiones |
| `Captain.kt` | El puente con Android: ejecuta, verifica y vigila que nadie más mueva lo mismo |
| `Survey.kt` | Qué deja medir este teléfono, y el informe exportable |

### Cuándo actúa

- **Calor:** por hacia dónde va, no por el número. Si en 5 minutos pasaría el objetivo, si se estabilizaría por encima, si sube tan
  rápido que llegaría en 2, si ya está ahí y no baja, o si Android ya declaró estado moderado. Con tiempo, el paso más chico (y con la
  pantalla rápida, donde un cuadro tarde se nota menos). Con apuro, el más chico que alcance.
- **Cuadros disparejos:** solo desde la segunda sesión, si lo que se sostiene es menos del 82 % del promedio, y con un límite que el
  juego habría cumplido el 93 % del tiempo. También si hay más de 12 microtirones por minuto.
- **Recuperar:** a los 4 minutos, si está frío, si el pronóstico al ritmo mayor da y si el juego puede llegar. Si falla, espera el doble
  la próxima vez (hasta 32 min). Si subió y hubo que volver a bajar, también.
- **Pausas:** si el juego estuvo fuera de la pantalla, la prueba en curso empieza de nuevo.
- **Emergencia:** con estado severo, 48 °C de carcasa o 46 °C de batería, baja a lo mínimo sin probar nada y lo dice.

### Cuándo deshace

Enfriar no alcanza. Si el 1 % más lento cae más de un 18 % respecto de lo que permite el límite, o aparecen tirones, la prueba da
**«Empeoró»** y se deshace. Si no se nota diferencia, también se deshace: no se deja un límite que no hace falta. Si ya está sobre el objetivo no vuelve a lo que calienta: prueba lo siguiente desde ahí. Y si todo lo que
enfría tuvo un costo, deja lo menos malo y lo dice, porque el calor va primero.

### Qué recuerda

1. **Primera sesión:** solo mira (y cuida el calor).
2. **Segunda:** ya puede probar.
3. **Tercera:** compara con las anteriores.
4. **Después:** arranca con lo que sirvió. Cada quinta sesión arranca sin nada, para ver si todavía hace falta.

Si un juego perdió cuadros con calor en dos sesiones, el objetivo baja a 0,7 °C antes de esa temperatura. Si el juego se actualiza, lo
aprendido pesa la cuarta parte.

## 5. Control

- **Auto / Sugiere / Apagado**, en general o por juego. En un juego: **Manual** en el panel deshace todo y no toca nada más.
- El perfil es el techo: LR AI nunca pide más de lo que el perfil permite.
- Cada palanca se puede apagar. Bajar la resolución y el brillo vienen apagados.
- Si otra app cambia el límite que puso, se aparta por esa sesión. Avisa si Void ADB está instalado.

### Desde la 3.0: el modo pone la prioridad

| Modo | Qué hace LR AI con el calor |
|---|---|
| Balanced, Stable FPS, Ahorro y propios (*Cuida la temperatura*) | Todo lo de arriba, con tu objetivo |
| Max FPS (*Aguanta más*) | Recién actúa desde los 45 °C, y no baja el ritmo para emparejar |
| Extreme (*Solo emergencias*) | No baja nada hasta una emergencia: estado severo de Android, 48 °C de carcasa o 46 °C de batería |

La emergencia vale en todos los modos. En «Manejo todo yo», LR AI solo sugiere; en una pasada de la comparativa «Sin LR Gaming», está apagado.

## 6. Seguridad

No hay código para desactivar o engañar protecciones térmicas (`override-status`, `inject-temperature`), ni para frecuencias,
gobernadores o voltajes. El proceso con permisos de ADB tiene una lista cerrada de programas. Todo cambio se anota en disco antes de
hacerlo y vuelve al terminar, aunque el teléfono se apague en el medio.

## 7. Simulación (NO es una medición del teléfono)

`FakePhone.kt` es un teléfono inventado: calor del chip al cuerpo y al aire, recorte del fabricante desde 41 °C, pantalla con
refrescos discretos, juegos con escenas y tirones. Sirve para jugar miles de minutos y ver **si las decisiones son buenas**. No dice
cuánto gana un Xiaomi. Segunda mitad de sesiones de 30 min; con motor, la tercera sesión.

| Juego simulado | Ambiente | FPS estables | 1 % más lento | Microtirones/min | Máxima °C | Segundos sobre 43 °C | Consumo W |
|---|---|---|---|---|---|---|---|
| GPU pesado | 22 °C | 59 → 59 | 56 → 53 | 2,2 → 2,1 | 41,8 → 35,7 | 0 → 0 | 7,1 → 4,5 |
| CPU pesado | 22 °C | 59 → 59 | 52 → 52 | 3,6 → 2,7 | 40,6 → 35,3 | 0 → 0 | 6,7 → 4,6 |
| Liviano | 22 °C | 116 → 116 | 107 → 107 | 1,9 → 1,9 | 32,7 → 32,7 | 0 → 0 | 3,8 → 3,8 |
| Irregular | 22 °C | 59 → 59 | 51 → 50 | 3,9 → 4,9 | 42,2 → 40,0 | 0 → 0 | 7,2 → 4,0 |
| Extremo | 22 °C | 30 → 40 | 28 → 30 | 2,0 → 1,6 | 42,2 → 41,4 | 0 → 0 | 7,3 → 6,5 |
| 90 justos | 22 °C | 60 → 59 | 57 → 54 | 3,3 → 2,1 | 41,6 → 34,9 | 0 → 0 | 7,1 → 4,0 |
| GPU pesado | 28 °C | 59 → 59 | 45 → 54 | 1,0 → 2,1 | 43,3 → 41,6 | 1400 → 0 | 5,5 → 4,7 |
| CPU pesado | 28 °C | 40 → 59 | 36 → 52 | 2,9 → 2,7 | 43,0 → 41,2 | 1 → 0 | 5,4 → 4,6 |
| Liviano | 28 °C | 116 → 116 | 107 → 107 | 1,9 → 1,9 | 38,7 → 38,7 | 0 → 0 | 3,8 → 3,8 |
| Irregular | 28 °C | 59 → 40 | 38 → 32 | 4,9 → 3,1 | 43,7 → 40,6 | 1477 → 0 | 5,6 → 4,2 |
| Extremo | 28 °C | 30 → 30 | 23 → 28 | 1,1 → 0,6 | 43,7 → 43,5 | 1514 → 152 | 5,6 → 4,2 |
| 90 justos | 28 °C | 59 → 59 | 57 → 54 | 2,7 → 2,8 | 43,4 → 41,5 | 1384 → 0 | 5,5 → 4,0 |
| GPU pesado | 34 °C | 40 → 44 | 39 → 39 | 1,3 → 1,9 | 45,2 → 41,8 | 1598 → 0 | 4,0 → 2,7 |
| CPU pesado | 34 °C | 40 → 44 | 34 → 41 | 2,7 → 1,3 | 44,9 → 42,5 | 1570 → 0 | 3,9 → 3,0 |
| Liviano | 34 °C | 116 → 88 | 107 → 77 | 1,9 → 2,5 | 44,6 → 41,3 | 1114 → 0 | 3,8 → 2,6 |
| Irregular | 34 °C | 40 → 40 | 33 → 28 | 14,6 → 1,5 | 45,4 → 42,4 | 1595 → 0 | 4,1 → 2,6 |
| Extremo | 34 °C | 24 → 20 | 19 → 19 | 1,3 → 1,0 | 45,4 → 44,9 | 1627 → 1388 | 4,1 → 3,8 |
| 90 justos | 34 °C | 59 → 59 | 53 → 54 | 1,5 → 2,2 | 45,2 → 42,2 | 1590 → 0 | 4,0 → 2,9 |

- En los 18 casos no hay más de 2,5 microtirones por minuto extra (la prueba falla si pasa).
- Cuando el teléfono iba a pasar el objetivo, el tiempo por encima baja a menos de la mitad, salvo «Extremo» a 34 °C: ahí ni 30 FPS
  alcanzan, y el motor lo dice.
- **Costos:** a 34 °C de ambiente cambia cuadros por temperatura (116 → 88 estables en «Liviano»). En el juego irregular
  a 28 °C sostiene menos (59 → 40): cada prueba dura minutos y algunas salen mal. El 1 % más lento también puede bajar, porque con un
  límite el procesador trabaja a menos frecuencia y cada tirón dura más.
- **Tres horas seguidas** a 28 °C: a lo sumo 4 cambios en la última hora. No sube y baja para siempre.
- **Pronóstico a 5 min:** con carga pareja, error mediano de 0,16 °C. Jugando, 1,1 °C, y 9 de cada 10 bajo 2,9 °C; el margen que dibuja la
  pantalla contiene el valor real el 75 % de las veces.

## 8. Lo que contestó un Android 15 real (emulador)

Sin GPU y con temperaturas inventadas: comprueba que las piezas funcionan, no cuánto rinde un teléfono.

| Pregunta | Respuesta medida |
|---|---|
| ¿El límite de FPS se aplica con el juego abierto? | **Sí.** Un juego que dibujaba 43 por segundo pasó a 30, 20 y 15 al pedirlo, y volvió al sacarlo |
| ¿Reinicia el juego? | No: mismo proceso antes y después |
| ¿Hasta dónde baja? | 15 sí; 10, no |
| ¿Qué dice el compositor? | `frameRateOverrideConfig=Enabled`, aunque la propiedad no esté escrita |
| ¿Se ven los hilos del juego por ADB? | Sí, todos |
| ¿Y las zonas térmicas del núcleo, o la presión de memoria? | No: permiso denegado |
| ¿Cómo calcula Android el margen? | 1 − (límite severo − carcasa) ÷ 30, comprobado con el sensor de prueba |

### El motor de punta a punta (`tools/emulator/motor.py`)

Temperatura de batería inventada, que sube 2,4 °C por minuto, con objetivo de 40 °C. Todo lo demás es real. Se repitió con la 3.0, sin problemas.

| Qué | Resultado |
|---|---|
| Juego solo, y con la sesión y LR AI midiendo | 56 y 57 cuadros por segundo: el costo no se nota |
| Limitó | A 30 FPS, 99 s después de empezar a subir; en la 3.0, a los 36 s y 37 °C, subiendo más rápido. El juego pasó de 61 a 31, sin reiniciarse |
| Lo juzgó | «Sirvió, con un costo»: de 50 a 27 FPS estables |
| Recuperó | A 60 cuando se enfrió, y sin límite cuatro minutos después. Volvió a 61 |
| Estado térmico severo (simulado) | Límite de 30 FPS en 1 s |
| Otra app cambia el límite | Se aparta, no lo vuelve a poner y lo deja escrito |
| Al terminar | Modo de juego estándar, ningún servicio vivo |
| Consumo de la app y del enlace | 1,2 % y 0,7 % de un núcleo de esa máquina; 18 MB |

## 9. Qué falta comprobar en el Xiaomi 12T Pro

Nada de esto se probó en el teléfono. En orden de importancia:

1. **LR AI → Sensores:** ¿publica sensor de carcasa?, ¿deja leer la GPU?, ¿qué dice «Límite de FPS en vivo»?
2. **Una sesión de 15 min** sin tocar nada, y otra igual después. En la segunda debería probar un cambio.
3. **Decisiones:** si dice «El teléfono lo ignoró», HyperOS no aplica el límite y queda la frecuencia de pantalla.
4. **Crear informe** y mandarlo: con eso se ajustan los umbrales a datos reales.

Para comparar con y sin motor: mismo juego y mapa, misma habitación, sin cargador, batería parecida, 20 min cada una, y dejar enfriar
entre las dos. Con una sola partida de cada una la diferencia puede ser casualidad.
