/home/runner/work/Absolute-LR-A/Absolute-LR-A/tools/absolute/sombras.py:86: DeprecationWarning: Image.Image.getdata is deprecated and will be removed in Pillow 14 (2027-10-15). Use get_flattened_data instead.
  worst = [max(p) for p in ImageChops.difference(a, b).getdata()]

Prueba de un toque, Super-Duper-Vanilla:
starling.shadow.result
starling.shadow.line
starling.shadow.line
starling.shadow.line
starling.shadow.line
starling.shadow.share
/home/runner/work/Absolute-LR-A/Absolute-LR-A/tools/absolute/sombras.py:86: DeprecationWarning: Image.Image.getdata is deprecated and will be removed in Pillow 14 (2027-10-15). Use get_flattened_data instead.
  worst = [max(p) for p in ImageChops.difference(a, b).getdata()]

Prueba de un toque, MakeUpUltraFast:
starling.shadow.result
starling.shadow.line
starling.shadow.line
starling.shadow.line
starling.shadow.line
starling.shadow.share
# Sombras en el juego · corrida 5 · 480x270 · GPU por software

| Pack y modo | Escena | Cuadros | Medio ms | p50 | p90 | p99 | Máx | 1 % bajo FPS | CPU ms | GPU ms | GPU p50/p90 | Salto entre cuadros |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Super-Duper-Vanilla MEDIUM antes | sombra | 86 | 141.1 | 223.4 | 246.5 | 309.7 | 309.7 | 3.2 | 70.9 | 134.8 | 216.1/239.5 | 138 % |
| Super-Duper-Vanilla MEDIUM antes | suelo | 138 | 87.7 | 126.6 | 142.7 | 160.8 | 185.0 | 5.4 | 42.9 | 83.2 | 121.2/139.2 | 110 % |
| Super-Duper-Vanilla MEDIUM antes | horizonte | 151 | 79.7 | 85.2 | 103.5 | 130.6 | 134.3 | 7.4 | 53.1 | 74.6 | 94.2/98.6 | 62 % |
| Super-Duper-Vanilla MEDIUM antes | giro | 115 | 106.5 | 76.2 | 226.1 | 279.9 | 306.3 | 3.3 | 32.9 | 102.1 | 122.2/217.8 | 120 % |
| Super-Duper-Vanilla MEDIUM antes | caminar | 41 | 143.6 | 68.1 | 270.3 | 294.0 | 294.0 | 3.4 | 79.7 | 136.4 | 43.5/263.3 | 141 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | sombra | 50 | 240.6 | 233.1 | 282.0 | 297.0 | 297.0 | 3.4 | 146.0 | 231.2 | 223.1/272.9 | 8 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | suelo | 88 | 136.4 | 132.9 | 152.8 | 179.1 | 179.1 | 5.6 | 73.4 | 129.0 | 126.2/145.6 | 8 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | horizonte | 114 | 105.6 | 104.4 | 111.9 | 124.7 | 137.9 | 7.2 | 55.0 | 99.8 | 98.5/103.6 | 6 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | giro | 70 | 174.1 | 150.8 | 234.8 | 283.6 | 283.6 | 3.5 | 102.1 | 165.7 | 141.2/226.2 | 7 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | caminar | 25 | 246.8 | 236.5 | 290.6 | 312.2 | 312.2 | 3.2 | 147.2 | 236.2 | 227.2/281.4 | 10 % |
| Super-Duper-Vanilla MEDIUM repartida | sombra | 115 | 105.1 | 103.3 | 117.1 | 125.8 | 181.6 | 5.5 | 58.7 | 99.3 | 97.8/111.0 | 8 % |
| Super-Duper-Vanilla MEDIUM repartida | suelo | 165 | 73.0 | 71.5 | 78.1 | 102.8 | 104.3 | 9.6 | 40.1 | 67.9 | 66.9/70.2 | 8 % |
| Super-Duper-Vanilla MEDIUM repartida | horizonte | 150 | 80.0 | 78.3 | 89.8 | 108.7 | 112.8 | 8.9 | 40.9 | 74.9 | 73.6/78.3 | 9 % |
| Super-Duper-Vanilla MEDIUM repartida | giro | 126 | 96.3 | 96.8 | 107.6 | 137.0 | 138.4 | 7.2 | 52.1 | 89.9 | 91.1/101.1 | 11 % |
| Super-Duper-Vanilla MEDIUM repartida | caminar | 59 | 102.4 | 101.4 | 115.6 | 121.0 | 121.0 | 8.3 | 58.3 | 96.3 | 95.5/105.2 | 6 % |
| MakeUpUltraFast medium antes | sombra | 105 | 116.0 | 175.7 | 186.2 | 228.5 | 231.3 | 4.3 | 65.1 | 108.7 | 169.8/178.0 | 121 % |
| MakeUpUltraFast medium antes | suelo | 161 | 75.0 | 102.8 | 117.7 | 131.5 | 132.0 | 7.6 | 35.3 | 70.2 | 98.5/110.9 | 96 % |
| MakeUpUltraFast medium antes | horizonte | 143 | 83.7 | 93.6 | 106.7 | 136.2 | 157.8 | 6.3 | 45.1 | 78.6 | 95.0/100.6 | 51 % |
| MakeUpUltraFast medium antes | giro | 130 | 94.9 | 103.5 | 189.2 | 213.9 | 215.5 | 4.6 | 46.4 | 88.4 | 54.2/179.7 | 109 % |
| MakeUpUltraFast medium antes | caminar | 51 | 115.9 | 51.2 | 198.3 | 213.9 | 213.9 | 4.7 | 65.9 | 111.4 | 170.2/188.6 | 126 % |
| MakeUpUltraFast medium cada_cuadro | sombra | 62 | 195.9 | 193.2 | 207.7 | 220.6 | 220.6 | 4.5 | 111.7 | 187.0 | 184.4/193.6 | 5 % |
| MakeUpUltraFast medium cada_cuadro | suelo | 106 | 114.0 | 111.1 | 130.5 | 138.9 | 146.7 | 6.8 | 58.6 | 107.7 | 105.0/122.6 | 7 % |
| MakeUpUltraFast medium cada_cuadro | horizonte | 112 | 107.7 | 106.1 | 111.6 | 136.7 | 139.0 | 7.2 | 56.0 | 101.6 | 100.8/104.9 | 5 % |
| MakeUpUltraFast medium cada_cuadro | giro | 74 | 164.2 | 191.6 | 224.0 | 257.2 | 257.2 | 3.9 | 87.7 | 155.1 | 183.4/211.7 | 9 % |
| MakeUpUltraFast medium cada_cuadro | caminar | 30 | 200.0 | 198.0 | 208.5 | 249.4 | 249.4 | 4.0 | 134.4 | 190.4 | 190.0/197.2 | 4 % |
| MakeUpUltraFast medium repartida | sombra | 126 | 95.7 | 94.5 | 102.3 | 117.3 | 120.2 | 8.3 | 54.5 | 89.8 | 88.8/95.4 | 5 % |
| MakeUpUltraFast medium repartida | suelo | 179 | 67.2 | 65.9 | 70.0 | 100.7 | 101.7 | 9.8 | 36.5 | 62.4 | 62.0/64.9 | 7 % |
| MakeUpUltraFast medium repartida | horizonte | 141 | 85.6 | 83.9 | 89.5 | 117.5 | 117.7 | 8.5 | 43.4 | 79.7 | 79.1/83.0 | 8 % |
| MakeUpUltraFast medium repartida | giro | 130 | 93.3 | 98.9 | 112.4 | 128.4 | 128.9 | 7.8 | 52.2 | 86.9 | 92.5/104.1 | 8 % |
| MakeUpUltraFast medium repartida | caminar | 64 | 94.0 | 92.4 | 106.1 | 119.0 | 119.0 | 8.4 | 55.7 | 87.9 | 86.8/93.7 | 7 % |

Memoria del proceso (MiB): Super-Duper-Vanilla-MEDIUM-antes 1646, Super-Duper-Vanilla-MEDIUM-cada_cuadro 1616, Super-Duper-Vanilla-MEDIUM-repartida 1646, MakeUpUltraFast-medium-antes 1621, MakeUpUltraFast-medium-cada_cuadro 1572, MakeUpUltraFast-medium-repartida 1610

Píxeles distintos en Super-Duper-Vanilla (más de 24/255), forma nueva contra mapa entero / mapa entero contra sí mismo: sombra 11.37 % / 11.90 %, suelo 10.70 % / 8.60 %, horizonte oeste 7.27 % / 10.11 %, horizonte este 6.28 % / 8.44 %, abajo 6.46 % / 7.14 %

Píxeles distintos en MakeUpUltraFast (más de 24/255), forma nueva contra mapa entero / mapa entero contra sí mismo: sombra 7.09 % / 6.15 %, suelo 6.79 % / 5.83 %, horizonte oeste 6.56 % / 9.50 %, horizonte este 6.29 % / 9.12 %, abajo 3.29 % / 5.94 %

Listas de sombra de Super-Duper-Vanilla MEDIUM antes: sombra 1144 secciones, 467676 caras, suelo 609 secciones, 243334 caras, horizonte 284 secciones, 119268 caras

Listas de sombra de Super-Duper-Vanilla MEDIUM cada_cuadro: sombra 1142 secciones, 466816 caras, suelo 605 secciones, 242802 caras, horizonte 284 secciones, 119253 caras

Listas de sombra de Super-Duper-Vanilla MEDIUM repartida: sombra 273 secciones, 85257 caras, suelo 161 secciones, 48897 caras, horizonte 135 secciones, 42679 caras

Listas de sombra de MakeUpUltraFast medium antes: sombra 0 secciones, 0 caras, suelo 0 secciones, 0 caras, horizonte 275 secciones, 115493 caras

Listas de sombra de MakeUpUltraFast medium cada_cuadro: sombra 938 secciones, 392316 caras, suelo 507 secciones, 202468 caras, horizonte 275 secciones, 115496 caras

Listas de sombra de MakeUpUltraFast medium repartida: sombra 278 secciones, 93644 caras, suelo 169 secciones, 50785 caras, horizonte 129 secciones, 42471 caras

Prueba de un toque en Super-Duper-Vanilla:

- starling.shadow.result
- starling.shadow.line
- starling.shadow.line
- starling.shadow.line
- starling.shadow.line
- starling.shadow.share

Prueba de un toque en MakeUpUltraFast:

- starling.shadow.result
- starling.shadow.line
- starling.shadow.line
- starling.shadow.line
- starling.shadow.line
- starling.shadow.share

Super-Duper-Vanilla MEDIUM antes · sombra: shadow 157.21, shadow_water (translucent) 24.50, gbuffers_terrain 6.78, gbuffers_water 6.45, composite 6.44, Flatten 3.90, deferred1 2.98, composite11 2.15, composite4 2.02, deferred 1.80, composite3 1.26, composite1 1.16, world 0.87, composite12 0.76, Animated sprites 0.67, composite14 0.59

Super-Duper-Vanilla MEDIUM antes · suelo: shadow 76.73, shadow_water (translucent) 10.59, composite 6.19, gbuffers_water 5.42, gbuffers_terrain 4.83, deferred1 3.15, composite11 2.45, Flatten 2.27, composite4 2.02, deferred 1.82, composite3 1.25, composite1 1.12, world 0.84, composite12 0.73, composite14 0.61, composite2 0.57

Super-Duper-Vanilla MEDIUM antes · horizonte: shadow 42.42, gbuffers_terrain 18.14, shadow_water (translucent) 7.07, composite 5.66, gbuffers_water 5.21, deferred1 2.66, composite11 2.11, composite4 2.03, deferred 1.43, composite1 1.38, composite3 1.27, world 0.82, composite12 0.70, composite2 0.67, composite14 0.60, Flatten 0.54

Super-Duper-Vanilla MEDIUM antes · giro: shadow 122.52, shadow_water (translucent) 10.97, composite 6.75, gbuffers_water 5.01, gbuffers_terrain 4.48, deferred1 2.99, Flatten 2.78, composite11 2.07, deferred 1.95, composite4 1.85, composite3 1.26, composite1 1.16, world 0.83, composite12 0.77, Animated sprites 0.62, composite14 0.61

Super-Duper-Vanilla MEDIUM antes · caminar: shadow 162.75, shadow_water (translucent) 24.41, gbuffers_terrain 6.68, composite 6.36, gbuffers_water 6.31, deferred1 2.88, Flatten 2.26, composite11 2.03, composite4 2.02, deferred 1.87, composite3 1.25, composite1 1.09, world 0.90, composite12 0.74, composite2 0.63, Animated sprites 0.61

Super-Duper-Vanilla MEDIUM cada_cuadro · sombra: shadow 159.97, shadow_water (translucent) 23.71, gbuffers_terrain 6.76, composite 6.38, gbuffers_water 6.17, Flatten 4.81, deferred1 2.88, composite4 2.19, composite11 2.10, deferred 1.73, composite3 1.29, composite1 1.11, world 0.84, composite12 0.75, Animated sprites 0.64, composite2 0.63

Super-Duper-Vanilla MEDIUM cada_cuadro · suelo: shadow 78.12, shadow_water (translucent) 10.44, composite 6.16, gbuffers_water 5.59, gbuffers_terrain 4.78, deferred1 2.94, Flatten 2.52, composite4 2.19, composite11 2.19, deferred 1.88, composite3 1.27, composite1 1.10, world 0.81, composite12 0.77, composite2 0.66, composite14 0.59

Super-Duper-Vanilla MEDIUM cada_cuadro · horizonte: shadow 42.65, gbuffers_terrain 17.83, shadow_water (translucent) 7.42, composite 5.85, gbuffers_water 5.29, deferred1 2.59, composite4 2.24, composite11 2.16, Flatten 1.70, deferred 1.46, composite1 1.38, composite3 1.20, world 0.83, composite12 0.77, composite2 0.66, composite14 0.60

Super-Duper-Vanilla MEDIUM cada_cuadro · giro: shadow 91.80, shadow_water (translucent) 15.20, composite 6.35, gbuffers_water 5.18, gbuffers_terrain 4.52, Flatten 3.48, deferred1 2.98, composite11 2.16, composite4 1.89, deferred 1.78, composite3 1.15, composite1 1.07, world 0.84, composite12 0.76, Animated sprites 0.66, composite14 0.59

Super-Duper-Vanilla MEDIUM cada_cuadro · caminar: shadow 162.60, shadow_water (translucent) 24.50, gbuffers_terrain 6.61, composite 6.35, gbuffers_water 5.86, Flatten 4.96, deferred1 3.12, composite11 2.03, deferred 1.99, composite4 1.87, composite3 1.23, composite1 1.06, world 0.85, composite12 0.76, Animated sprites 0.64, composite14 0.59

Super-Duper-Vanilla MEDIUM repartida · sombra: shadow 35.77, shadow_water (translucent) 22.08, gbuffers_terrain 6.95, composite 6.17, gbuffers_water 6.09, deferred1 3.04, composite4 2.12, composite11 2.07, deferred 1.90, Flatten 1.72, composite3 1.24, composite1 1.08, world 0.81, composite12 0.71, Animated sprites 0.63, composite2 0.62

Super-Duper-Vanilla MEDIUM repartida · suelo: shadow 20.70, shadow_water (translucent) 9.48, composite 6.35, gbuffers_water 5.44, gbuffers_terrain 5.17, deferred1 3.20, composite11 2.07, composite4 1.94, deferred 1.88, composite3 1.17, composite1 1.08, Flatten 0.92, world 0.80, composite12 0.69, composite2 0.63, composite14 0.58

Super-Duper-Vanilla MEDIUM repartida · horizonte: shadow 18.61, gbuffers_terrain 17.25, shadow_water (translucent) 6.76, composite 5.57, gbuffers_water 4.82, deferred1 2.75, composite11 2.21, composite4 2.16, deferred 1.54, composite1 1.37, composite3 1.25, Flatten 0.95, world 0.80, composite12 0.76, composite2 0.65, composite14 0.60

Super-Duper-Vanilla MEDIUM repartida · giro: shadow 28.85, shadow_water (translucent) 21.64, gbuffers_terrain 9.26, gbuffers_water 7.25, composite 6.28, deferred1 2.98, composite11 2.11, composite4 1.96, deferred 1.79, Flatten 1.65, composite3 1.28, composite1 1.08, world 0.83, composite12 0.77, Animated sprites 0.61, composite14 0.60

Super-Duper-Vanilla MEDIUM repartida · caminar: shadow 37.50, shadow_water (translucent) 21.19, gbuffers_terrain 6.92, composite 6.32, gbuffers_water 5.80, deferred1 2.87, composite11 2.03, composite4 1.89, deferred 1.88, Flatten 1.70, composite3 1.25, composite1 1.13, world 0.81, composite12 0.77, Animated sprites 0.62, composite14 0.60

MakeUpUltraFast medium antes · sombra: shadow 114.88, shadow (translucent) 18.09, gbuffers_water 9.34, gbuffers_terrain 7.37, composite1 6.74, composite2 3.58, deferred 2.33, composite 1.74, prepare 0.98, final 0.85, world 0.76, gbuffers_skybasic 0.72, gbuffers_hand 0.68, Animated sprites 0.59, Flatten 0.45, gbuffers_textured 0.39

MakeUpUltraFast medium antes · suelo: shadow 58.61, gbuffers_water 8.21, composite1 6.72, shadow (translucent) 5.60, gbuffers_terrain 4.52, composite2 3.46, deferred 2.18, composite 1.75, prepare 0.99, world 0.87, final 0.85, gbuffers_skybasic 0.61, gbuffers_hand 0.58, Animated sprites 0.47, mipmaps colortex1 0.36, mipmaps colortex0 0.35

MakeUpUltraFast medium antes · horizonte: shadow 36.87, gbuffers_terrain 23.56, gbuffers_water 8.23, composite1 6.81, shadow (translucent) 4.80, composite2 4.16, deferred 3.29, composite 1.71, Flatten 1.41, prepare 1.05, gbuffers_skybasic 0.91, final 0.85, world 0.76, Animated sprites 0.61, gbuffers_hand 0.61, gbuffers_entities 0.51

MakeUpUltraFast medium antes · giro: shadow 65.01, gbuffers_water 7.42, composite1 6.75, shadow (translucent) 4.22, gbuffers_terrain 3.54, composite2 3.53, deferred 2.28, composite 1.70, prepare 1.04, final 0.86, Flatten 0.84, world 0.80, gbuffers_hand 0.75, gbuffers_skybasic 0.72, Animated sprites 0.48, mipmaps colortex1 0.37

MakeUpUltraFast medium antes · caminar: shadow 122.80, shadow (translucent) 18.49, gbuffers_water 9.23, composite1 7.11, gbuffers_terrain 7.02, composite2 3.58, deferred 2.30, composite 1.78, prepare 1.06, world 0.90, final 0.84, gbuffers_skybasic 0.76, gbuffers_hand 0.74, Animated sprites 0.56, Flatten 0.53, gbuffers_textured 0.39

MakeUpUltraFast medium cada_cuadro · sombra: shadow 124.63, shadow (translucent) 18.15, gbuffers_water 9.94, gbuffers_terrain 6.98, composite1 6.85, Flatten 4.22, composite2 3.58, deferred 2.33, composite 1.77, prepare 1.03, final 0.84, world 0.79, gbuffers_skybasic 0.77, shadow (entities) 0.77, Animated sprites 0.66, gbuffers_hand 0.61

MakeUpUltraFast medium cada_cuadro · suelo: shadow 62.17, gbuffers_water 9.13, composite1 6.73, shadow (translucent) 5.91, gbuffers_terrain 4.44, composite2 3.63, deferred 2.33, Flatten 2.11, composite 1.72, prepare 1.02, final 0.85, world 0.78, gbuffers_skybasic 0.71, gbuffers_hand 0.62, Animated sprites 0.57, mipmaps colortex1 0.36

MakeUpUltraFast medium cada_cuadro · horizonte: shadow 38.00, gbuffers_terrain 23.68, gbuffers_water 8.49, composite1 6.73, shadow (translucent) 4.79, composite2 3.57, deferred 3.33, composite 1.78, Flatten 1.67, prepare 1.02, gbuffers_skybasic 0.92, final 0.85, world 0.80, gbuffers_hand 0.58, Animated sprites 0.54, gbuffers_entities 0.49

MakeUpUltraFast medium cada_cuadro · giro: shadow 66.81, gbuffers_water 7.95, composite1 6.77, shadow (translucent) 4.27, gbuffers_terrain 3.69, composite2 3.54, deferred 2.32, Flatten 2.22, composite 1.73, prepare 1.02, final 0.85, world 0.78, gbuffers_skybasic 0.73, gbuffers_hand 0.59, Animated sprites 0.55, mipmaps colortex1 0.40

MakeUpUltraFast medium cada_cuadro · caminar: shadow 127.54, shadow (translucent) 18.40, gbuffers_water 9.61, composite1 7.20, gbuffers_terrain 7.12, Flatten 4.06, composite2 3.96, deferred 2.34, composite 1.74, prepare 1.04, final 0.86, world 0.78, gbuffers_skybasic 0.78, gbuffers_hand 0.67, Animated sprites 0.62, gbuffers_textured 0.44

MakeUpUltraFast medium repartida · sombra: shadow 30.89, shadow (translucent) 15.67, gbuffers_water 9.86, gbuffers_terrain 7.00, composite1 6.77, composite2 3.58, deferred 2.32, composite 1.69, Flatten 1.59, prepare 1.03, final 0.85, world 0.79, gbuffers_skybasic 0.78, Animated sprites 0.71, gbuffers_hand 0.67, gbuffers_textured 0.47

MakeUpUltraFast medium repartida · suelo: shadow 19.50, gbuffers_water 8.18, composite1 6.72, shadow (translucent) 5.44, gbuffers_terrain 4.43, composite2 3.72, deferred 2.19, composite 1.68, prepare 1.00, final 0.85, Flatten 0.81, world 0.77, gbuffers_skybasic 0.71, gbuffers_hand 0.57, Animated sprites 0.55, gbuffers_textured 0.38

MakeUpUltraFast medium repartida · horizonte: gbuffers_terrain 24.10, shadow 16.65, gbuffers_water 8.33, composite1 7.05, shadow (translucent) 4.75, composite2 3.83, deferred 3.50, composite 1.80, prepare 1.02, Flatten 0.95, final 0.93, gbuffers_skybasic 0.90, world 0.81, gbuffers_hand 0.68, gbuffers_entities 0.60, Animated sprites 0.57

MakeUpUltraFast medium repartida · giro: shadow 33.75, shadow (translucent) 17.47, gbuffers_water 10.93, gbuffers_terrain 10.49, composite1 6.74, composite2 3.54, deferred 2.29, Flatten 1.90, composite 1.71, prepare 1.01, final 0.85, world 0.80, gbuffers_skybasic 0.76, Animated sprites 0.65, gbuffers_hand 0.63, gbuffers_textured 0.51

MakeUpUltraFast medium repartida · caminar: shadow 32.96, shadow (translucent) 15.04, gbuffers_water 9.33, composite1 6.79, gbuffers_terrain 6.71, composite2 3.53, deferred 2.26, composite 1.75, Flatten 1.69, prepare 1.03, final 0.85, world 0.79, gbuffers_skybasic 0.77, gbuffers_hand 0.67, Animated sprites 0.63, gbuffers_textured 0.46
