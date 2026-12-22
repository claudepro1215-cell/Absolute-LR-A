# LR sobre Xiaomi Camera: viabilidad, modos y estado

Versión 1.3.1-exp, rama `tweak-1`. Complementa a [XIAOMI-AUDIT.md](XIAOMI-AUDIT.md).

## 1. ¿Se puede modificar Xiaomi Camera?

| Camino | ¿Viable? | Por qué |
|---|---|---|
| Editar el APK y reinstalarlo | No | Está firmado por Xiaomi. Con otra firma Android no lo instala encima y pierde los 12 permisos reservados al sistema y los 14 de MIUI que declara. Además obligaría a redistribuir código de Xiaomi |
| Copiar su procesamiento a LR | No | No está en el APK: pide al sistema `libcamera_algoup_jni.xiaomi`, `libmialgo_*`, `libSNPE`, `libcdsprpc`. Un APK común no puede cargarlas, y son propietarias |
| Módulo que se inyecta en su proceso (LSPosed) | Solo con root | Hay que desbloquear el arranque y modificar su partición. Los nombres internos están ofuscados y cambian con cada versión. Es la única forma de sumar un motor **dentro** de su proceso. No está hecho |
| **Extensión por fuera, sin root** | **Sí, es lo que hay** | Xiaomi Camera corre entera y sin cambios. LR dibuja una barra encima (permiso «Mostrar sobre otras apps») y trabaja con cada foto nueva |

## 2. Qué hace la extensión

El ícono **Cámara + LR** abre Xiaomi Camera con la barra. El visor, el disparador, los 200 MP, el zoom, el video, las Live y la galería son los de Xiaomi.

1. Se elige un modo en la barra. Con **Original**, LR no hace nada.
2. Se dispara con el botón de Xiaomi. Su foto se guarda en `DCIM/Camera`, como siempre.
3. Con otro modo, LR detecta la foto nueva, **espera a que su archivo esté completo** (6 s como máximo; si sigue cambiando, no interviene), pasa al frente, toma una ráfaga RAW con la misma lente y zoom, y vuelve a Xiaomi Camera.
4. Revela en segundo plano. El anillo de la barra muestra el avance real.
5. La versión de LR queda en `DCIM/LR Camera`. La original nunca se abre para escritura.

Límites, por cómo está hecho Android:

- La cámara la usa una app por vez. La ráfaga de LR llega **después** de la foto original, no en el mismo instante, y hay que mantener quieto el teléfono. Con un sujeto que se mueve conviene la app de LR.
- Solo la lente principal entrega RAW a LR. Con el ultra gran angular u otra lente queda la original y la barra lo dice.
- De una foto de 200 MP se guarda una versión de LR del tamaño RAW (12,5 MP). La de 200 MP queda intacta.
- De una Live se guarda una versión fija. La Live original no se toca. Para Live Realista o Live Fusión: modo LIVE de LR Camera, donde la foto y el video salen de la misma sesión.
- En MIUI/HyperOS hace falta permitir además «Abrir ventanas nuevas mientras se ejecuta en segundo plano».

## 3. Los modos

Todos se eligen también en LR Camera (tocar la cápsula de arriba) y valen para Foto, Noche, HDR, Detalle y Live. **Libre** conserva los perfiles y controles que ya existían.

### Original
En la barra: Xiaomi Camera, sin intervención. En LR Camera: el JPEG que el sistema entrega a otras apps, que puede no ser el mismo que obtiene Xiaomi Camera.

### Realista
`RAW → fusión → color medido → curva casi recta → JPEG`. Perfil `kReal`: sin saturación agregada, sin reglas por zonas, sin contraste local, nitidez 85 %, HDR 30 %, brillo igual al del visor también de noche.

### Máxima
Hasta 16 cuadros (Live: 9). De noche hasta 0,5 s por cuadro y 6 s o más en total, con 1/8 s como máximo si hay personas. Tomas cortas si hay luces quemadas. Suma la foto del teléfono con el mismo método que Fusión.

La superresolución ×2 no es automática. La ráfaga se parte en dos mitades sin cuadros en común, cada una arma su imagen a ×2 y se comparan solo en las frecuencias que un cuadro no puede contener. Si no coinciden (menos de 8 %) se guarda al tamaño nativo. El historial muestra el número.

### Fusión
`fusion/blend.cpp`. No es una mezcla de opacidades:

1. **Alineación** de la foto del teléfono con la de LR: desplazamiento global, transformación afín y corrimientos locales.
2. **Control**: si no es la misma escena, queda LR sola.
3. **Por banda de detalle y por zona**, cada motor es una medición del mismo detalle: LR = detalle + ruido, teléfono = g · detalle + todo lo demás. La parte del teléfono que sigue a LR da `g` (cuánto exagera la nitidez); el resto (ruido, textura inventada, halos, algo que se movió) cuenta como error suyo.
4. Cada uno pesa según su error. La nitidez del teléfono se **divide**, no se suma. Donde LR ya está limpio no cambia nada.
5. Exposición, color y formas grandes son de LR.

Consecuencia buscada: un detalle que solo aparece en la foto del teléfono **no entra**. Es prudente: si Xiaomi ve algo real que LR no ve, también queda afuera.

### Live
La sesión pide cuatro flujos a la vez: visor, RAW, JPEG del teléfono y video. Si la cámara no los acepta, se conserva el movimiento y se resigna el JPEG: Live Fusión pasa a ser LR sola y el historial no muestra foto del teléfono. El archivo usa el mismo formato que ya reconoce WhatsApp.

## 4. Mediciones de laboratorio

**Simuladas**: escenas fotográficas con ruido y movimiento de mano agregados y una foto de teléfono imitada. Sirven para elegir algoritmos, no para decir cómo salen las fotos del 12T Pro.

| Escena | LR sola (PSNR / SSIM) | Fusión |
|---|---|---|
| Ciudad, día | 35,54 / 0,977 | 35,54 / 0,977 |
| Musgo, día | 39,42 / 0,980 | 39,42 / 0,980 |
| Flores, interior | 38,29 / 0,972 | 38,55 / 0,975 |
| Calle, noche | 27,98 / 0,747 | 28,52 / 0,780 |
| Puerta, noche | 28,05 / 0,777 | 28,31 / 0,784 |

- De día no aporta; de noche suma entre 0,3 y 0,5 dB. Es una mejora chica.
- Textura inventada: queda 4 % de la agregada a propósito.
- Fusión de 12,5 MP: 187 MB extra de memoria.
- Error de color en la carta de día (ΔE): Realista 0,65, Pro 0,84, Natural 2,20, Vivid 14,6.
- Superresolución con coincidencia de 8 %: +1,1 dB contra ampliar. Con coincidencia nula: entre 0 y +0,2 dB.

## 5. Estado

| Función | Implementado | Probado automáticamente | Emulador | 12T Pro real | Validado en fotos |
|---|---|---|---|---|---|
| Realista | Sí | Sí | Pendiente (§6) | No | No |
| Máxima | Sí | Sí (planificación y ×2) | Pendiente (§6) | No | No |
| Fusión | Sí | Sí (motor, simulado) | Pendiente (§6) | No | No |
| Live Realista / Fusión | Sí | Parcial | Pendiente (§6) | No | No |
| Barra sobre la cámara | Sí | Parcial | Pendiente (§6) | No | No |
| Motor dentro de Xiaomi Camera | No: requiere root | – | – | – | – |

## 6. Emulador

Corrida `51193795388` (commit `0ebb893`, Android 15, `PART=engines`): consultada una vez el 22/12 a las 20:30: **seguía corriendo**, sin resultado. Es del código 1.3.0-exp. Prueba los cuatro motores, Live Fusión y la barra sobre la cámara del emulador, y controla que la foto original no cambie. Hasta leerla, nada de esta versión cuenta como probado en emulador.

## 7. Revisión del código (1.3.1-exp)

Encontrado leyendo, sin prueba que lo confirme todavía. Corregido:

- LR podía pedir la cámara mientras Xiaomi todavía guardaba su foto. Ahora espera al archivo completo.
- Una foto tomada con «Original», o mientras LR trabajaba, podía dispararle una versión más tarde. Ahora no cuenta como nueva.
- Si el JPEG del teléfono no llegaba, Fusión y Máxima trababan el disparador 8 s (20 de noche). Ahora 4 (9 de noche), y tras dos faltas seguidas se deja de pedir.
- Un JPEG atrasado podía usarse con la foto siguiente. Ahora se descarta.
- El servicio de la barra podía quedar abierto si había un revelado al cumplirse su plazo.

Sin resolver, solo se sabe en el 12T Pro:

- Si la cámara acepta visor + RAW + JPEG + video a la vez (Live Fusión), y si el JPEG deja un salto en el clip.
- Si HyperOS deja que la barra traiga LR al frente, y cuánto tarda todo el recorrido.
- Si Xiaomi Camera vuelve bien después de ceder la cámara.
- Memoria con las dos cámaras abiertas.
- Selfies: si Xiaomi las guarda en espejo, no van a coincidir y queda LR sola.

## 8. Prueba en el 12T Pro

1. Barra en **Original**: una foto, una de 200 MP, una Live y un video. Tienen que salir como siempre.
2. **Fusión** desde la barra: una foto de día y una de noche, con el teléfono quieto. ¿Vuelve solo a Xiaomi Camera? ¿Se abre bien la original?
3. **Realista** y **Máxima** desde la barra: una de cada una, misma escena.
4. LR Camera, modo LIVE: una con Realista y otra con Fusión. Abrirlas en la galería y mandarlas por WhatsApp.
5. LR Camera → Ajustes → Diagnóstico → compartir el informe. Incluye el registro de la barra con tiempos, parecido, aporte y memoria.

## 9. Volver atrás

`main` y «Último build» siguen en LR Camera 1.1.0. Xiaomi Camera no se modifica: alcanza con quitar la barra o desinstalar LR.
