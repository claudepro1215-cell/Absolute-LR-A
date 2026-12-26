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
# Sombras en el juego · corrida 4 · 480x270 · GPU por software

| Pack y modo | Escena | Cuadros | Medio ms | p50 | p90 | p99 | Máx | 1 % bajo FPS | CPU ms | GPU ms | GPU p50/p90 | Salto entre cuadros |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Super-Duper-Vanilla MEDIUM antes | sombra | 98 | 124.2 | 203.3 | 214.4 | 225.0 | 225.0 | 4.4 | 62.4 | 119.1 | 197.8/207.5 | 138 % |
| Super-Duper-Vanilla MEDIUM antes | suelo | 156 | 76.9 | 113.0 | 119.9 | 130.3 | 133.4 | 7.5 | 49.9 | 72.4 | 110.1/115.1 | 105 % |
| Super-Duper-Vanilla MEDIUM antes | horizonte | 170 | 70.5 | 89.5 | 97.0 | 116.7 | 118.0 | 8.5 | 37.5 | 66.7 | 85.8/92.1 | 70 % |
| Super-Duper-Vanilla MEDIUM antes | giro | 130 | 95.2 | 112.8 | 203.3 | 213.2 | 231.1 | 4.3 | 51.7 | 89.6 | 53.5/197.3 | 118 % |
| Super-Duper-Vanilla MEDIUM antes | caminar | 49 | 122.1 | 45.0 | 211.4 | 223.7 | 223.7 | 4.5 | 94.0 | 120.1 | 196.0/206.1 | 133 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | sombra | 58 | 209.2 | 208.4 | 217.6 | 222.7 | 222.7 | 4.5 | 124.2 | 202.0 | 200.7/209.1 | 3 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | suelo | 100 | 120.3 | 119.5 | 125.9 | 155.6 | 155.6 | 6.4 | 67.7 | 115.1 | 114.0/119.8 | 4 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | horizonte | 126 | 95.9 | 94.8 | 101.0 | 113.3 | 114.3 | 8.7 | 49.9 | 91.5 | 90.2/97.1 | 5 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | giro | 77 | 158.2 | 133.1 | 208.0 | 225.0 | 225.0 | 4.4 | 88.3 | 151.9 | 127.0/200.8 | 5 % |
| Super-Duper-Vanilla MEDIUM cada_cuadro | caminar | 29 | 212.8 | 211.2 | 224.8 | 230.1 | 230.1 | 4.3 | 134.4 | 205.5 | 204.8/218.7 | 3 % |
| Super-Duper-Vanilla MEDIUM repartida | sombra | 125 | 96.3 | 95.4 | 100.7 | 115.1 | 115.4 | 8.7 | 54.2 | 91.5 | 90.7/95.3 | 5 % |
| Super-Duper-Vanilla MEDIUM repartida | suelo | 180 | 67.1 | 66.6 | 69.8 | 80.9 | 83.6 | 12.0 | 37.7 | 63.4 | 62.8/65.8 | 6 % |
| Super-Duper-Vanilla MEDIUM repartida | horizonte | 164 | 73.6 | 72.9 | 77.1 | 90.8 | 92.4 | 10.8 | 38.2 | 69.7 | 69.1/72.4 | 5 % |
| Super-Duper-Vanilla MEDIUM repartida | giro | 137 | 88.1 | 89.0 | 99.0 | 122.0 | 129.1 | 7.7 | 50.3 | 83.5 | 84.3/93.9 | 8 % |
| Super-Duper-Vanilla MEDIUM repartida | caminar | 64 | 96.4 | 95.0 | 101.7 | 181.8 | 181.8 | 5.5 | 51.8 | 91.5 | 90.0/96.7 | 7 % |
| MakeUpUltraFast medium antes | sombra | 121 | 99.0 | 55.3 | 173.4 | 177.3 | 179.8 | 5.6 | 51.9 | 95.2 | 144.7/168.5 | 122 % |
| MakeUpUltraFast medium antes | suelo | 182 | 66.2 | 88.3 | 98.3 | 110.0 | 111.7 | 9.0 | 39.8 | 62.7 | 84.9/94.2 | 89 % |
| MakeUpUltraFast medium antes | horizonte | 167 | 72.1 | 70.3 | 90.8 | 97.2 | 104.8 | 9.5 | 46.4 | 68.8 | 83.0/87.3 | 48 % |
| MakeUpUltraFast medium antes | giro | 138 | 88.1 | 91.7 | 165.9 | 189.7 | 190.1 | 5.3 | 42.5 | 84.1 | 87.9/160.3 | 110 % |
| MakeUpUltraFast medium antes | caminar | 59 | 100.5 | 54.5 | 167.0 | 174.7 | 174.7 | 5.7 | 69.3 | 97.6 | 149.3/159.8 | 120 % |
| MakeUpUltraFast medium cada_cuadro | sombra | 77 | 156.2 | 154.4 | 171.1 | 176.9 | 176.9 | 5.7 | 87.7 | 149.9 | 148.1/165.3 | 4 % |
| MakeUpUltraFast medium cada_cuadro | suelo | 128 | 94.4 | 92.7 | 102.4 | 147.9 | 160.9 | 6.2 | 49.8 | 89.7 | 88.3/96.4 | 10 % |
| MakeUpUltraFast medium cada_cuadro | horizonte | 132 | 91.4 | 91.0 | 94.2 | 103.0 | 103.4 | 9.7 | 48.1 | 87.2 | 86.8/89.2 | 4 % |
| MakeUpUltraFast medium cada_cuadro | giro | 93 | 130.2 | 140.8 | 163.4 | 190.9 | 190.9 | 5.2 | 70.0 | 124.5 | 134.8/156.9 | 6 % |
| MakeUpUltraFast medium cada_cuadro | caminar | 37 | 162.5 | 160.1 | 179.3 | 193.3 | 193.3 | 5.2 | 93.2 | 156.1 | 153.8/170.6 | 6 % |
| MakeUpUltraFast medium repartida | sombra | 150 | 80.1 | 80.0 | 82.9 | 91.0 | 91.6 | 10.9 | 43.1 | 76.0 | 76.1/78.4 | 3 % |
| MakeUpUltraFast medium repartida | suelo | 205 | 58.8 | 58.4 | 61.8 | 72.7 | 89.1 | 11.4 | 33.2 | 55.2 | 55.0/57.3 | 6 % |
| MakeUpUltraFast medium repartida | horizonte | 159 | 75.5 | 74.8 | 78.6 | 90.0 | 98.6 | 10.1 | 39.0 | 71.7 | 71.3/73.9 | 5 % |
| MakeUpUltraFast medium repartida | giro | 154 | 78.4 | 77.4 | 94.4 | 104.3 | 111.6 | 9.0 | 45.6 | 73.9 | 72.2/89.2 | 4 % |
| MakeUpUltraFast medium repartida | caminar | 73 | 83.5 | 82.4 | 88.2 | 143.5 | 143.5 | 7.0 | 46.8 | 78.9 | 77.9/82.3 | 8 % |

Memoria del proceso (MiB): Super-Duper-Vanilla-MEDIUM-antes 1670, Super-Duper-Vanilla-MEDIUM-cada_cuadro 1671, Super-Duper-Vanilla-MEDIUM-repartida 1627, MakeUpUltraFast-medium-antes 1606, MakeUpUltraFast-medium-cada_cuadro 1593, MakeUpUltraFast-medium-repartida 1589

Píxeles distintos en Super-Duper-Vanilla (más de 24/255), forma nueva contra mapa entero / mapa entero contra sí mismo: sombra 10.20 % / 10.15 %, suelo 13.29 % / 13.05 %, horizonte oeste 10.20 % / 12.63 %, horizonte este 7.05 % / 8.90 %, abajo 6.05 % / 9.02 %

Píxeles distintos en MakeUpUltraFast (más de 24/255), forma nueva contra mapa entero / mapa entero contra sí mismo: sombra 7.31 % / 6.95 %, suelo 6.78 % / 5.62 %, horizonte oeste 7.03 % / 9.49 %, horizonte este 6.88 % / 8.86 %, abajo 4.73 % / 2.88 %

Listas de sombra de Super-Duper-Vanilla MEDIUM antes: sombra 1143 secciones, 467073 caras, suelo 606 secciones, 242875 caras, horizonte 284 secciones, 119240 caras

Listas de sombra de Super-Duper-Vanilla MEDIUM cada_cuadro: sombra 1142 secciones, 466849 caras, suelo 605 secciones, 242825 caras, horizonte 284 secciones, 119262 caras

Listas de sombra de Super-Duper-Vanilla MEDIUM repartida: sombra 278 secciones, 91275 caras, suelo 164 secciones, 47507 caras, horizonte 129 secciones, 42468 caras

Listas de sombra de MakeUpUltraFast medium antes: sombra 938 secciones, 392276 caras, suelo 507 secciones, 202442 caras, horizonte 275 secciones, 115465 caras

Listas de sombra de MakeUpUltraFast medium cada_cuadro: sombra 938 secciones, 392263 caras, suelo 507 secciones, 202432 caras, horizonte 275 secciones, 115480 caras

Listas de sombra de MakeUpUltraFast medium repartida: sombra 269 secciones, 86249 caras, suelo 169 secciones, 50772 caras, horizonte 129 secciones, 42477 caras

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

Super-Duper-Vanilla MEDIUM antes · sombra: shadow 144.33, shadow_water (translucent) 22.45, composite 6.64, gbuffers_terrain 5.88, gbuffers_water 5.04, deferred1 2.43, composite11 1.94, composite4 1.56, deferred 1.43, composite3 1.04, composite1 1.00, world 0.95, composite12 0.65, composite14 0.51, composite2 0.49, Animated sprites 0.46

Super-Duper-Vanilla MEDIUM antes · suelo: shadow 70.75, shadow_water (translucent) 10.17, composite 5.99, gbuffers_water 4.41, gbuffers_terrain 3.94, deferred1 2.37, composite11 1.95, composite4 1.60, deferred 1.38, composite1 1.09, composite3 1.08, world 0.84, composite12 0.65, composite2 0.52, composite14 0.51, Animated sprites 0.37

Super-Duper-Vanilla MEDIUM antes · horizonte: shadow 39.16, gbuffers_terrain 15.74, shadow_water (translucent) 7.28, composite 5.42, gbuffers_water 4.29, deferred1 2.19, composite11 2.19, composite4 1.60, deferred 1.25, composite1 1.22, composite3 1.06, Flatten 1.04, world 0.80, composite12 0.67, composite2 0.54, composite14 0.50

Super-Duper-Vanilla MEDIUM antes · giro: shadow 142.32, shadow_water (translucent) 22.52, composite 6.11, gbuffers_water 3.99, gbuffers_terrain 3.15, Flatten 2.97, deferred1 2.57, composite11 1.97, composite4 1.52, deferred 1.47, composite3 1.05, composite1 0.95, world 0.79, composite12 0.65, composite14 0.51, composite2 0.49

Super-Duper-Vanilla MEDIUM antes · caminar: shadow 144.88, shadow_water (translucent) 22.60, composite 6.72, gbuffers_terrain 5.78, gbuffers_water 5.07, deferred1 2.45, composite11 1.96, composite4 1.64, deferred 1.42, composite1 1.10, composite3 1.08, world 0.97, composite12 0.65, composite2 0.54, composite14 0.50, gbuffers_entities 0.44

Super-Duper-Vanilla MEDIUM cada_cuadro · sombra: shadow 148.61, shadow_water (translucent) 22.64, composite 6.13, gbuffers_terrain 5.80, gbuffers_water 4.96, Flatten 2.97, deferred1 2.51, composite11 1.94, composite4 1.56, deferred 1.44, composite3 1.02, composite1 1.01, world 0.79, composite12 0.67, Animated sprites 0.53, composite14 0.51

Super-Duper-Vanilla MEDIUM cada_cuadro · suelo: shadow 71.25, shadow_water (translucent) 10.28, composite 6.02, gbuffers_water 4.58, gbuffers_terrain 4.19, deferred1 2.56, composite11 2.11, Flatten 1.61, composite4 1.55, deferred 1.54, composite3 1.03, composite1 1.02, world 0.80, composite12 0.65, composite14 0.52, composite2 0.52

Super-Duper-Vanilla MEDIUM cada_cuadro · horizonte: shadow 38.49, gbuffers_terrain 15.76, shadow_water (translucent) 7.23, composite 5.70, gbuffers_water 4.32, deferred1 2.21, composite11 2.03, composite4 1.57, composite1 1.24, deferred 1.19, composite3 1.04, Flatten 1.01, world 0.79, composite12 0.62, composite14 0.52, composite2 0.49

Super-Duper-Vanilla MEDIUM cada_cuadro · giro: shadow 138.91, shadow_water (translucent) 22.20, composite 6.03, gbuffers_water 4.00, gbuffers_terrain 3.58, Flatten 2.94, deferred1 2.42, composite11 1.95, composite4 1.48, deferred 1.42, composite3 1.04, composite1 0.91, world 0.80, composite12 0.66, Animated sprites 0.54, composite14 0.51

Super-Duper-Vanilla MEDIUM cada_cuadro · caminar: shadow 145.87, shadow_water (translucent) 23.61, composite 6.45, gbuffers_terrain 5.86, gbuffers_water 4.92, Flatten 3.08, deferred1 2.54, composite11 1.98, deferred 1.51, composite4 1.47, composite3 1.02, composite1 1.01, world 0.82, composite12 0.64, Animated sprites 0.60, composite14 0.52

Super-Duper-Vanilla MEDIUM repartida · sombra: shadow 35.42, shadow_water (translucent) 20.37, composite 6.10, gbuffers_terrain 5.94, gbuffers_water 4.99, deferred1 2.45, composite11 2.11, composite4 1.65, deferred 1.52, composite3 1.05, composite1 0.92, Flatten 0.89, world 0.79, composite12 0.66, Animated sprites 0.53, composite2 0.52

Super-Duper-Vanilla MEDIUM repartida · suelo: shadow 20.08, shadow_water (translucent) 9.66, composite 6.01, gbuffers_water 4.93, gbuffers_terrain 4.10, deferred1 2.54, composite11 1.93, composite4 1.56, deferred 1.40, composite3 1.06, composite1 0.94, world 0.78, composite12 0.65, composite14 0.53, composite2 0.52, Flatten 0.48

Super-Duper-Vanilla MEDIUM repartida · horizonte: shadow 18.17, gbuffers_terrain 15.80, shadow_water (translucent) 6.63, composite 5.65, gbuffers_water 4.14, deferred1 2.21, composite11 2.19, composite4 1.54, deferred 1.23, composite1 1.15, composite3 1.10, world 0.80, composite12 0.65, Flatten 0.60, composite2 0.52, composite14 0.52

Super-Duper-Vanilla MEDIUM repartida · giro: shadow 25.95, shadow_water (translucent) 19.16, gbuffers_terrain 7.85, composite 5.94, gbuffers_water 5.61, deferred1 2.57, composite11 1.94, composite4 1.53, deferred 1.47, composite1 1.05, composite3 1.04, Flatten 0.82, world 0.79, composite12 0.65, Animated sprites 0.53, composite14 0.52

Super-Duper-Vanilla MEDIUM repartida · caminar: shadow 35.01, shadow_water (translucent) 20.52, composite 6.27, gbuffers_terrain 5.77, gbuffers_water 5.17, deferred1 2.42, composite11 1.97, composite4 1.59, deferred 1.43, composite3 1.09, composite1 1.04, Flatten 0.93, world 0.77, composite12 0.64, Animated sprites 0.55, composite2 0.53

MakeUpUltraFast medium antes · sombra: shadow 101.16, shadow (translucent) 14.39, composite1 8.05, gbuffers_water 7.75, gbuffers_terrain 5.85, composite2 2.98, deferred 1.86, composite 1.56, prepare 0.95, world 0.86, final 0.83, gbuffers_skybasic 0.65, gbuffers_textured 0.47, gbuffers_hand 0.45, mipmaps colortex1 0.33, shadow (entities) 0.32

MakeUpUltraFast medium antes · suelo: shadow 53.44, composite1 8.06, gbuffers_water 6.92, shadow (translucent) 4.80, gbuffers_terrain 3.87, composite2 2.95, deferred 1.85, composite 1.50, prepare 0.95, final 0.82, world 0.81, gbuffers_skybasic 0.60, gbuffers_hand 0.50, Animated sprites 0.37, mipmaps colortex1 0.32, mipmaps colortex0 0.31

MakeUpUltraFast medium antes · horizonte: shadow 32.11, gbuffers_terrain 20.52, composite1 8.17, gbuffers_water 6.63, shadow (translucent) 3.67, composite2 3.29, deferred 2.53, composite 1.51, prepare 0.96, world 0.82, final 0.82, gbuffers_skybasic 0.77, gbuffers_entities 0.61, gbuffers_hand 0.47, Animated sprites 0.35, mipmaps colortex1 0.32

MakeUpUltraFast medium antes · giro: shadow 63.28, composite1 8.23, gbuffers_water 6.20, shadow (translucent) 3.13, composite2 2.94, gbuffers_terrain 2.62, deferred 1.78, composite 1.53, prepare 0.96, Flatten 0.95, final 0.85, world 0.77, gbuffers_skybasic 0.62, gbuffers_hand 0.51, Animated sprites 0.41, mipmaps colortex1 0.33

MakeUpUltraFast medium antes · caminar: shadow 71.14, composite1 8.47, gbuffers_water 7.83, gbuffers_terrain 5.78, shadow (translucent) 3.20, composite2 2.97, Flatten 1.85, deferred 1.84, composite 1.63, prepare 0.95, final 0.84, world 0.84, gbuffers_skybasic 0.67, gbuffers_hand 0.52, Animated sprites 0.47, gbuffers_textured 0.42

MakeUpUltraFast medium cada_cuadro · sombra: shadow 96.71, shadow (translucent) 15.22, composite1 8.48, gbuffers_water 8.04, gbuffers_terrain 6.05, composite2 3.01, Flatten 2.44, deferred 1.86, composite 1.60, prepare 1.00, world 0.83, final 0.81, gbuffers_skybasic 0.69, Animated sprites 0.58, gbuffers_hand 0.55, gbuffers_textured 0.42

MakeUpUltraFast medium cada_cuadro · suelo: shadow 49.85, composite1 8.08, gbuffers_water 6.87, shadow (translucent) 4.72, gbuffers_terrain 3.68, composite2 2.96, deferred 1.83, composite 1.53, Flatten 1.26, prepare 0.96, final 0.82, world 0.80, gbuffers_skybasic 0.63, gbuffers_hand 0.52, Animated sprites 0.43, mipmaps colortex1 0.34

MakeUpUltraFast medium cada_cuadro · horizonte: shadow 31.03, gbuffers_terrain 20.50, composite1 8.17, gbuffers_water 7.19, shadow (translucent) 3.71, composite2 3.08, deferred 2.76, composite 1.56, Flatten 0.97, prepare 0.95, final 0.83, gbuffers_skybasic 0.81, world 0.81, gbuffers_hand 0.52, gbuffers_entities 0.49, Animated sprites 0.46

MakeUpUltraFast medium cada_cuadro · giro: shadow 61.99, composite1 8.15, gbuffers_water 7.14, shadow (translucent) 4.91, gbuffers_terrain 3.37, composite2 2.99, Flatten 1.84, deferred 1.84, composite 1.54, prepare 0.95, final 0.85, world 0.80, gbuffers_skybasic 0.66, gbuffers_hand 0.51, Animated sprites 0.46, mipmaps colortex1 0.34

MakeUpUltraFast medium cada_cuadro · caminar: shadow 102.07, shadow (translucent) 15.26, composite1 8.12, gbuffers_water 8.08, gbuffers_terrain 5.84, composite2 3.00, Flatten 2.60, deferred 1.87, composite 1.60, prepare 0.95, final 0.81, world 0.81, gbuffers_skybasic 0.68, Animated sprites 0.56, gbuffers_hand 0.51, gbuffers_textured 0.38

MakeUpUltraFast medium repartida · sombra: shadow 26.62, shadow (translucent) 12.86, composite1 8.64, gbuffers_water 7.72, gbuffers_terrain 5.84, composite2 3.35, deferred 1.82, composite 1.65, prepare 0.97, Flatten 0.83, final 0.81, world 0.79, gbuffers_skybasic 0.68, Animated sprites 0.53, gbuffers_hand 0.45, gbuffers_textured 0.38

MakeUpUltraFast medium repartida · suelo: shadow 16.99, composite1 8.15, gbuffers_water 7.16, shadow (translucent) 4.32, gbuffers_terrain 3.76, composite2 3.01, deferred 1.85, composite 1.52, prepare 0.96, final 0.84, world 0.79, gbuffers_skybasic 0.64, Flatten 0.49, gbuffers_hand 0.40, Animated sprites 0.40, mipmaps colortex1 0.33

MakeUpUltraFast medium repartida · horizonte: gbuffers_terrain 20.79, shadow 13.78, composite1 8.17, gbuffers_water 6.79, shadow (translucent) 3.64, composite2 3.02, deferred 2.68, composite 1.56, prepare 0.96, final 0.81, gbuffers_skybasic 0.80, world 0.79, Flatten 0.55, gbuffers_hand 0.49, gbuffers_entities 0.46, Animated sprites 0.44

MakeUpUltraFast medium repartida · giro: shadow 21.57, shadow (translucent) 8.36, composite1 8.22, gbuffers_water 7.53, gbuffers_terrain 3.89, composite2 2.96, deferred 1.93, composite 1.57, prepare 0.98, final 0.86, world 0.80, gbuffers_skybasic 0.65, Flatten 0.57, Animated sprites 0.47, gbuffers_hand 0.46, gbuffers_textured 0.38

MakeUpUltraFast medium repartida · caminar: shadow 28.79, shadow (translucent) 13.10, composite1 8.50, gbuffers_water 8.05, gbuffers_terrain 5.68, composite2 3.05, deferred 1.89, composite 1.65, prepare 0.97, Flatten 0.86, final 0.85, world 0.79, gbuffers_skybasic 0.67, Animated sprites 0.54, gbuffers_hand 0.50, gbuffers_textured 0.41
