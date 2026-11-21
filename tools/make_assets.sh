#!/bin/bash
# Builds BellChime's assets from the asset lab and the shared tools (run from the workspace root):
# the prepared models, the hall panorama and its image-based light, every bell's two tones and the
# other effects (synthesized). No background sound: the player's bells are the music (a synthesized
# hall air sounded like noise).
set -eu
A=Pico_Vibe_Lab/BellChime/app/app/src/main/assets
L=assets_lab/bianzhong
B=~/.local/blender-dl/blender-4.2.3-linux-x64/blender
CMGEN=~/.local/filament-dl/filament/bin/cmgen
mkdir -p $A/models $A/textures $A/audio
# The bell is built (Seed3D's came out hollow), in a bronze skin painted by Seedream.
if [ ! -f $L/ai/bell.glb ]; then
  T=$(mktemp -d)
  ffmpeg -loglevel error -y -i $L/tex/bell_skin.jpeg -vf scale=1024:1024 -q:v 3 $T/skin.jpg
  $B -b --factory-startup --python Pico_Vibe_Lab/BellChime/tools/make_bell.py -- $L/ai/bell.glb $L/ai/bell.png $T/skin.jpg 2>&1 | grep "^bell:"
  rm -rf $T
fi
for m in bell pillar drum qing mallet musician; do [ -f $L/ai/$m.glb ] && cp $L/ai/$m.glb $A/models/; done
cp Pico_Vibe_Lab/FarSight/app/app/src/main/assets/models/sky.glb $A/models/sky.glb
if [ -f $L/pano/hall_pano.jpeg ]; then
  ffmpeg -loglevel error -y -i $L/pano/hall_pano.jpeg -q:v 3 $A/textures/hall.jpg
  T=$(mktemp -d)
  $B -b --factory-startup --python Pico_Vibe_Lab/ClockShop/tools/ibl_source.py -- $L/pano/hall_pano.jpeg $T/hall.hdr 1.6 >/dev/null 2>&1
  (cd $T && $CMGEN --format=ktx --size=256 --deploy=$T/out hall.hdr >/dev/null 2>&1)
  cp $T/out/out_ibl.ktx $A/textures/ibl_hall.ktx
  rm -rf $T
fi
[ -f $L/tex/floor.jpeg ] && ffmpeg -loglevel error -y -i $L/tex/floor.jpeg -vf scale=1024:1024 -q:v 3 $A/textures/floor.jpg
[ -f $L/tex/treasure.jpeg ] && ffmpeg -loglevel error -y -i $L/tex/treasure.jpeg -vf scale=1600:-1 -q:v 3 $A/textures/treasure.jpg
# Bells: each bell's middle and side tones (MIDI from core/Bells.kt: tier by tier, left to right).
python3 - > /tmp/bells.$$ <<'PY'
tiers = [[(55, 4), (60, 4), (62, 3), (64, 3)], [(67, 4), (69, 3), (72, 4), (74, 3), (76, 3), (79, 4), (81, 3), (84, 4)], [(86, 3), (88, 3), (91, 4), (93, 3), (96, 4), (98, 3)]]
i = 0
specs = []
for t in tiers:
    for m, gap in t:
        sec = 2.4 if m < 66 else 2.0 if m < 85 else 1.5
        specs.append(f"bell:{m},{sec}=bell_{i}_m")
        specs.append(f"bell:{m + gap},{sec}=bell_{i}_s")
        i += 1
print(" ".join(specs))
PY
uv run -q --with numpy python -I tools/sfx_synth.py $A/audio $(cat /tmp/bells.$$) woodblock:84=count drum=drum chime:79=qing thunk=damp click:60=wrong fanfare=fanfare gong:3=gong swish=swap >/dev/null
rm -f /tmp/bells.$$
du -sh $A
