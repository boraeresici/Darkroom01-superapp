# Frame marks spec, version 1

Source: `core/FrameNotes.java`. A mark is a note on a single frame of a roll. The idea comes from the clip flags in
Sony's Monitor & Control app.

## `DARKROOM/FRAMES.CSV`

The camera app appends one row each time a mark changes and never rewrites the file.

```
roll_id,frame,file,flag,time
R0001,1,100MSDCF/DSC09997,keep,2026-12-08T14:05
R0001,2,100MSDCF/DSC09998,,2026-12-08T14:10
```

| Column | Meaning |
|---|---|
| `roll_id` | The roll (see [roll.md](roll.md)). |
| `frame` | Frame number on the roll, counted from 1. |
| `file` | The frame's DCF name when the camera knew it, otherwise empty. |
| `flag` | `keep`, `ok`, `ng`, or empty to clear the mark. |
| `time` | When the mark was set. |

To read the marks, take the rows of one roll in file order. For each frame, the last row wins, and an empty `flag`
removes that frame's mark. A reader skips any row whose `frame` is not a number.

In Remote a mark becomes `flag` on the content item, and an XMP export can turn it into a rating or a label.
