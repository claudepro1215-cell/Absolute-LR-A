# Pedido de auditoría de LR Gaming

> Para pegarle a la IA de Void ADB (o a cualquier otra que pueda abrir un APK), junto con el APK de LR Gaming y, si se puede,
> el informe que crea la app en **LR AI → Control → Crear informe**.

---

Sos auditor técnico de Android. Te doy `LR-Gaming.apk` (paquete `dev.absolutelr.gaming`). **Solo tenés que analizarlo.** No lo
modifiques, no lo vuelvas a firmar, no escribas código para reemplazar el suyo y no cambies ningún ajuste del teléfono.

Investigá, en este orden:

1. **Arquitectura:** componentes declarados, procesos y cómo se relacionan.
2. **Funciones:** qué hace cada una y con qué API o comando está hecha. Cita la clase o la cadena de texto que lo prueba.
3. **Permisos:** cuáles pide, para qué se usa cada uno, y si alguno sobra.
4. **Servicios y procesos:** cuándo nacen, cuándo mueren, qué queda vivo después de una sesión.
5. **Temperatura:** qué sensores lee, por qué camino, y si confunde uno con otro.
6. **CPU y GPU:** de dónde salen los números y si pueden estar mal calculados.
7. **Cuadros:** cómo mide FPS, tiempo por cuadro, 1 % más lento, microtirones y caídas.
8. **Motor adaptativo (LR AI):** cómo decide, cómo comprueba un cambio y cómo lo deshace. Buscá casos en los que decida mal.
9. **Consumo:** qué hace cada segundo durante un juego y qué se podría ahorrar.
10. **Sin uso:** código, permisos o funciones que estén y no se usen.
11. **Oportunidades:** qué permite Android 15, con ADB y sin root, que LR Gaming todavía no aprovecha.

## Reglas

- Cada hallazgo tiene que tener **una prueba que otra persona pueda repetir**: una cadena que está en el APK, un permiso, un
  componente, la salida exacta de un comando o una medición con su método.
- Separá lo que **mediste**, lo que **leíste** en el APK y lo que **suponés**. Una suposición es válida si dice que lo es.
- Si algo no lo pudiste averiguar, escribilo. Vale más que inventarlo.
- No propongas: desactivar o engañar protecciones térmicas (`cmd thermalservice override-status`, `inject-temperature`,
  detener el servicio térmico), forzar frecuencias, gobernadores o voltajes, ni comandos sin documentar sobre `SurfaceFlinger`.
- No pegues código de otras apps. Las ideas se describen con palabras.

## Cómo entregarlo

Un archivo `hallazgos.json` con esta forma (hay un ejemplo en `hallazgos.ejemplo.json`):

```json
{
  "auditor": "nombre y versión de la herramienta",
  "apk_sha256": "el SHA-256 del APK que analizaste",
  "hallazgos": [
    {
      "id": "V-01",
      "area": "arquitectura | funciones | permisos | servicios | temperatura | procesadores | cuadros | motor | consumo | sin_uso | oportunidad",
      "afirmacion": "una sola idea, en una frase",
      "origen": "medido | leido | supuesto",
      "prueba": { "tipo": "apk_contiene | apk_no_contiene | permiso | componente | comando | medicion", "dato": "…", "esperado": "…" },
      "gravedad": "alta | media | baja | informativa",
      "propuesta": "qué harías, con palabras",
      "riesgo": "qué se podría romper",
      "como_verificar": "pasos para comprobar que la propuesta sirvió"
    }
  ],
  "no_pude_averiguar": ["…"]
}
```
