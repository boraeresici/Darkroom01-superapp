# Film info spec, version 1

Source: `core/FilmMeta.java`. Film info is what the film shelf knows about a profile: its shelf, box ISO, suggested
roll length, process and tags.

The info is stored as extra `film.*` keys after the recipe keys in the profile line:

```
Portrait film<TAB>contrast=-1;saturation=1;…;film.kind=neg;film.iso=400;film.frames=36;film.tags=warm,skin
```

It is written this way, rather than as a third TAB column, because readers from 0.4.0 and older skip keys they do
not know. A third column would have ended up inside the last recipe value.

| Key | Values | Meaning |
|---|---|---|
| `film.kind` | `neg`, `slide`, `bw`, `instant` | Shelf. Any other value, or no value, puts the profile on the "mine" shelf. |
| `film.iso` | int > 0 | Box ISO. |
| `film.frames` | int > 0 | Suggested roll length. |
| `film.process` | word | `c41`, `e6`, `bw`, `instant` or a free word. When it is missing, the kind's usual process is used: neg → c41, slide → e6, bw → bw, instant → instant. |
| `film.tags` | words separated by `,` | Free tags. |

Values never contain `;`, `=`, `,`, TAB or a line break: the camera replaces each of them with a space.

## Names and looks

A profile may be named after a film, for example "Portra 400 style". The film and brand names belong to their
owners, and Darkroom[01] is not affiliated with them. A canister drawing may echo a film's colours and the layout
of its bands. It never uses a logo, the brand's typeface, or the exact wording or photo of a real box.
