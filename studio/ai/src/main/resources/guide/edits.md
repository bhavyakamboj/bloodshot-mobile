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
Effects: blur, glow, drop_shadow, grade (stops, contrast, saturation), film_grain, directional_blur.
