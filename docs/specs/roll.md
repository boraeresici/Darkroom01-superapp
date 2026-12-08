# Roll spec, version 1

Source: `core/Roll.java`. A roll is a film: a profile name, a length, and the frames shot on it.

## `DARKROOM/ROLL.TXT`: the open roll

The file holds one line, and the camera app rewrites it between frames. An empty file, a missing file or a line
without `id` all mean that no roll is open.

```
id=R0003;film=Mono 400%3B pushed%3D1;frames=24;shot=1;push=0;blind=1;lock=0;viewed=0;edited=0;start=2026-12-09T09:30;rec0=9;first=101MSDCF/DSC00004;last=101MSDCF/DSC00004
```

The line is `key=value` pairs separated by `;`. Inside a value, `%`, `;`, `=`, CR and LF are written as `%XX`
(upper-case hex), so a film name may hold any character.

| Key | Type | Meaning |
|---|---|---|
| `id` | `R` + 4 digits | Roll id. Ids count up on a card: `R0001`, `R0002`, … |
| `film` | text | Profile (film) name. May be empty. |
| `frames` | int ≥ 0 | Roll length: 12, 24 or 36. `0` means an unlimited roll. |
| `shot` | int ≥ 0 | Frames counted so far. On a limited roll this never goes past `frames`. |
| `push` | int −2…2 | Push (+) or pull (−) in stops. Display only: the shown ISO is the box ISO × 2^push. |
| `blind` | 0/1 | The review screen was hidden while shooting. |
| `lock` | 0/1 | Settings were locked for the roll. |
| `viewed` | int ≥ 0 | PLAY presses while the roll was blind. |
| `edited` | 0/1 | The recipe was changed while the roll was open. |
| `start` | time | When the roll was loaded. |
| `rec0` | int | Optional. The card index cursor at load time (the highest `rec_order` then). |
| `first`, `last` | DCF name | Optional. The roll's first and newest picture, once known. |

A reader ignores keys it does not know.

## `DARKROOM/ROLLS.CSV`: finished rolls

The file has one row per roll that ended, and rows are only ever appended.

```
roll_id,film,push,iso,frames,shot,start,end,first_file,last_file,ended,viewed,edited
R0001,"Portrait, warm",1,800,12,6,2026-12-08T14:02,2026-12-08T15:00,100MSDCF/DSC09997,101MSDCF/DSC00003,early,2,1
```

| Column | Meaning |
|---|---|
| `roll_id`, `film`, `push`, `frames`, `shot`, `start`, `viewed` | As in `ROLL.TXT`. |
| `iso` | The pushed ISO (box ISO × 2^push). Empty when the film has no box ISO. |
| `end` | When the roll ended. |
| `first_file`, `last_file` | DCF names. Both are empty when the card index was not read, and a reader then cannot place the roll's pictures. |
| `ended` | `done` means every frame was shot, `early` means the roll was ended before that, and `dropped` means it was thrown away. |
| `edited` | `1` or `0`. |

## Which pictures belong to a roll

A roll's pictures are every picture on the card whose DCF name falls between `first_file` and `last_file`, ends
included, in DCF order. A shot saved as both JPEG and RAW is one frame. Frame numbers count from 1 in that order.

- **Open roll:** use `first` and `last` from `ROLL.TXT`. If only `first` is known, the roll runs from `first` to
  the newest picture on the card.
- **Loose pictures:** pictures outside every roll are not on a roll. A reader may group them by the day they were
  taken, from EXIF `DateTimeOriginal`, or from the file's date when EXIF has none.
- **Gaps:** the count can come out lower than `shot`, for example when the user deleted pictures in the camera.
  `shot` is what was counted while shooting, and a reader shows both numbers.
