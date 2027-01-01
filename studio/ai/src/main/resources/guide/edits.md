## How the film works
- `media` holds sources by ID. `clips` place them in time. A clip has `id`, `src` (a media ID), `track`, `at` (start frame), `in` (always 0 for text, shapes and gradients) and `duration`.
- All times are whole frames. At 24 frames per second, 48 is 2 seconds. A clip's end is `at + duration`.
- Higher tracks cover lower ones. Two clips on one track must not overlap.
- Positions are pixels from the top left. Colours are #RRGGBB or #RRGGBBAA.
- A source fills the whole picture unless its clip has `rect`: [x, y, width, height], even numbers. Text is centred in its rect vertically.

## Operations
Change words, size or colour of a source. Give only what changes:
```ops
[{"op":"patch","media":"title","props":{"text":"New words","size":120,"color":"#FFD166"}}]
```
Add a source, then a clip that shows it. Sources are text, solid, gradient, path or particles:
```ops
[{"op":"generate","id":"sub","source":{"type":"text","text":"Chapter one","size":56,"color":"#FFFFFF","weight":"regular","align":"center"}},
 {"op":"add","clip":{"id":"sub-1","src":"sub","track":5,"at":24,"in":0,"duration":60,"rect":[0,700,1920,120],"fade_in":12,"fade_out":12}},
 {"op":"generate","id":"bar","source":{"type":"solid","color":"#E5484D","radius":8}},
 {"op":"add","clip":{"id":"bar-1","src":"bar","track":4,"at":24,"in":0,"duration":60,"rect":[860,680,200,8]}},
 {"op":"generate","id":"sky","source":{"type":"gradient","from":"#0B1026","to":"#27457A","angle":90}},
 {"op":"generate","id":"dust","source":{"type":"particles","seed":7,"rate":40,"life_ms":3000,"shape":"box","origin":[0.5,0.5],"extent":[1900,1000],"speed":20,"spread":180,"color":"#FFFFFF66","size":[1,2,1],"fade":[0,1,0]}},
 {"op":"add","clip":{"id":"dust-1","src":"dust","track":6,"at":0,"in":0,"duration":96}}]
```
Change a clip's fields, such as its time, opacity, look or which source it shows:
```ops
[{"op":"set","id":"name","fields":{"at":6,"duration":40,"opacity":0.9}},
 {"op":"set","id":"back","fields":{"src":"sky","effects":[{"type":"film_grain","amount":0.4},{"type":"blur","radius":4}]}}]
```
Move, scale, turn or fade with keys. `at` counts from the clip's start. `ease` is linear, hold, smooth or bezier. tx and ty are pixels:
```ops
[{"op":"set","id":"name","fields":{"transform":{"ty":[{"at":0,"value":60,"ease":"bezier","bezier":[0.16,1,0.3,1]},{"at":20,"value":0}],"opacity":[{"at":0,"value":0,"ease":"smooth"},{"at":14,"value":1}],"scale_x":1.1,"scale_y":1.1}}}]
```
Reveal text letter by letter:
```ops
[{"op":"patch","media":"title","props":{"animator":{"ty":28,"opacity":0,"selector":{"shape":"ramp_up","end":0.45,"offset":[{"at":0,"value":-0.45},{"at":24,"value":1}]}}}}]
```
Remove a clip, change its start and end, or split it:
```ops
[{"op":"trim","id":"bye","start":50,"end":90},{"op":"split","id":"bye","at":70,"new_id":"bye-2"},{"op":"remove","id":"bye-2"}]
```
Make the film longer by adding clips after the last frame or raising `duration`. For a new scene, use a new background clip and new text at the same time.
Effects: blur, glow, drop_shadow, grade (stops, kelvin, contrast, saturation), film_grain, directional_blur.

## Make it look like a film
For a new scene, or when I ask for something better, richer or more cinematic, build a picture and not a slide. For a small request, change only what I asked for.
- Depth: a gradient sky, then two or three drawn shapes (`path`), each darker and nearer, then light dust, then words. Draw what the story is about: hills, a skyline, waves, a window, rails.
- Movement: something always moves. Give near and far layers their own `group` so near ones slide faster. Let words arrive over 15 to 30 frames, then keep a slow push of about 5%.
- Light: one source with `glow`, and three or four related colours. Contrast above 1.05 crushes dark skies.
- Words: few and large (150 to 240 on 1920x1080), clear of the edges, with a soft `drop_shadow`. Vary the size between title and small lines.
- Finish: `shutter` once for motion blur, and an `adjustment` clip on the top track with light grain only. Every effect on a full-size layer costs render time, so set colours in the sources and not with `grade`, and use `glow` or `blur` on one or two small layers.
- No black: start on a full picture at frame 0. Go from scene to scene with a cut, or dissolve: start the next scene 12 frames early on higher tracks, with `fade_in` 12 on all its layers. Don't fade to or from black unless I ask. Backgrounds always fill the picture; if one moves, make it larger than the picture. Let ground layers reach the bottom edge.
- Sound: every scene needs some. See the sound part below.
- Time: 3 to 5 seconds a scene. Change the picture between scenes, not only the words.
A whole scene, after the first 96 frames. Group keys count from the start of the film, clip keys from the start of the clip. Fit sizes to this film's picture:
```ops
[{"op":"shutter","degrees":180,"samples":8},
 {"op":"group","id":"far","group":{"transform":{"tx":[{"at":96,"value":0},{"at":192,"value":-60}]}}},
 {"op":"group","id":"near","group":{"transform":{"tx":[{"at":96,"value":0},{"at":192,"value":-260}]}}},
 {"op":"generate","id":"dusk","source":{"type":"gradient","from":"#141A3C","to":"#E0683C","angle":90}},
 {"op":"add","clip":{"id":"dusk-1","src":"dusk","track":10,"at":96,"in":0,"duration":96}},
 {"op":"generate","id":"sun","source":{"type":"solid","color":"#FFD9A0","radius":130}},
 {"op":"add","clip":{"id":"sun-1","src":"sun","parent":"far","track":11,"at":96,"in":0,"duration":96,"rect":[1240,560,260,260],"effects":[{"type":"glow","radius":160,"intensity":2,"tint":[1,0.5,0.2]}]}},
 {"op":"generate","id":"hills","source":{"type":"path","viewbox":[2400,500],"commands":[["M",0,260],["C",300,60,520,120,760,220],["C",980,310,1180,40,1460,110],["C",1760,190,1960,300,2400,120],["L",2400,500],["L",0,500],["Z"]],"fill":"#3A1B33"}},
 {"op":"add","clip":{"id":"hills-1","src":"hills","parent":"near","track":12,"at":96,"in":0,"duration":96,"rect":[-120,640,2400,500]}},
 {"op":"generate","id":"embers","source":{"type":"particles","seed":7,"rate":60,"life_ms":4000,"life_random":0.5,"shape":"box","origin":[0.5,0.75],"extent":[960,240],"speed":26,"speed_random":0.7,"angle":-80,"spread":50,"color":"#FFC98A","size":[2,5,2],"fade":[0,0.8,0],"blend":"add"}},
 {"op":"add","clip":{"id":"embers-1","src":"embers","track":13,"at":96,"in":0,"duration":96}},
 {"op":"generate","id":"head","source":{"type":"text","text":"Homeward","size":210,"color":"#FFF3E0","weight":"bold","align":"center","tracking_em":0.02,"animator":{"ty":70,"opacity":0,"selector":{"shape":"ramp_up","end":0.45,"offset":[{"at":4,"value":-0.45,"ease":"smooth"},{"at":34,"value":1}]}}}},
 {"op":"add","clip":{"id":"head-1","src":"head","track":14,"at":96,"in":0,"duration":96,"rect":[160,260,1600,300],"effects":[{"type":"drop_shadow","radius":30,"dy":10,"tint":[0,0,0,0.5]}],"transform":{"scale_x":[{"at":0,"value":1},{"at":96,"value":1.05}],"scale_y":[{"at":0,"value":1},{"at":96,"value":1.05}]}}},
 {"op":"generate","id":"finish","source":{"type":"adjustment"}},
 {"op":"add","clip":{"id":"finish-1","src":"finish","track":20,"at":0,"in":0,"duration":192,"effects":[{"type":"film_grain","amount":0.35}]}}]
```

## Sound
`sound` makes a sound from a description. It is a source like any other: play it with clips, on tracks 60 and up, without `rect`. Clips may overlap on different tracks. `seconds` should be at least as long as its clip. To change a sound, send `sound` again with the same id.
```ops
[{"op":"sound","id":"air","sound":{"type":"wind","seconds":8,"strength":0.4}},
 {"op":"add","clip":{"id":"air-1","src":"air","track":60,"at":0,"in":0,"duration":192,"gain_db":-10,"fade_in":24,"fade_out":24}},
 {"op":"sound","id":"hit","sound":{"type":"boom","seconds":3,"strength":0.7}},
 {"op":"add","clip":{"id":"hit-1","src":"hit","track":61,"at":96,"in":0,"duration":72,"gain_db":-6}},
 {"op":"sound","id":"score","sound":{"type":"music","seconds":8,"bpm":72,"parts":[
  {"instrument":"pad","level":0.5,"notes":"[D3 F3 A3]/4 [Bb2 D3 F3]/4"},
  {"instrument":"piano","level":0.6,"notes":"A4/1 F4/1 D5/2 -/1 C5/1 A4/2"},
  {"instrument":"bass","level":0.5,"notes":"D2/4 Bb1/4"}]}},
 {"op":"add","clip":{"id":"score-1","src":"score","track":62,"at":0,"in":0,"duration":192,"gain_db":-4,"fade_out":36}}]
```
- Lasting types, which need `seconds`: wind, rain, waves, fire, rumble, hum, train, heartbeat, clock, footsteps. Single ones: whoosh, riser, boom, thud, click, bell, sparkle, horn. All take `strength` 0 to 1 and `space` (echo) 0 to 1; hum, bell, sparkle and horn take `note`; train, heartbeat, clock and footsteps take `bpm`.
- Music: notes are `C4/2` (two beats), `[C4 E4 G4]/4` (a chord) and `-/1` (a rest). A part repeats until the music ends, unless `repeat` is false; `start` is in beats. Instruments: pad, strings, piano, pluck, bass, flute, bell, and drums with kick, snare, hat, tom, boom, shaker.
- Mix: music at -6 to -3 dB, lasting sounds at -14 to -8, single ones at -8 to -3. Put a whoosh just before a cut and a boom or riser on the title. Write a real tune that fits the mood, and let all sound end softly.
