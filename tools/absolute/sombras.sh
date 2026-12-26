#!/usr/bin/env bash
# The ways of drawing the shadows compared in the real game (juego.yml).
export SOMBRAS_PACKS=Super-Duper-Vanilla:MEDIUM,MakeUpUltraFast:medium
export VK_DRIVER_FILES=$(ls /usr/share/vulkan/icd.d/lvp_icd*.json | head -1)
python3 tools/absolute/sombras.py target/fast/sunrise-client .local/sunrise-client/26.3 packs sombras \
  antes=SUNRISE_SHADER_SHADOW_EVERY:2 cada_cuadro=SUNRISE_SHADER_SHADOW_EVERY:1 repartida=SUNRISE_SHADER_SHADOW_MODE:apart
