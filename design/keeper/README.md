# The Keeper

A furry padlock whose striped tail is the shackle. Modelled, coloured and moved by code in Blender 5.3.

![The Keeper in five poses](keeper.webp)

| File | Does |
|---|---|
| `keeper.py` | Builds one pose and renders it. All sizes and colours are in the table at the top |
| `rig.py` | One skin with one coat of fur that bends into every pose, so moving fur does not flicker |
| `clips.py` | The five motions: arrive, listen, give, hold, friend |
| `export.py` | Renders the strips of pictures the app plays, without eyes: those are drawn live |
| `pack.py` | Puts them into one file for the app |
| `sheet.py` | Puts the rendered poses on one page |
| `setp.py` | Changes values in the table: `python setp.py fur_length=0.04` |

```bash
blender -b -P keeper.py -- --pose idle --size 1000 --samples 256
blender -b -P clips.py -- --only listen --size 400 --samples 28

blender -b -P export.py -- --samples 72
python pack.py ../../android/app/src/main/assets
```

Pictures land in `out/`, which is not part of the repository. A graphics card helps a lot.
