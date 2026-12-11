# Darkroom[01] file and data specs

What the camera app writes to the memory card, written down so that other programs can read it. The companion app,
Darkroom[01] Remote, reads these files. So can any script on a laptop: [`darkroom_contact.py`](../../app/tools/darkroom_contact.py)
is the reference reader.

The two apps share these specs, not code. Each spec has a version. A change that an older reader would misread
raises the version, and the version and the change both go into [CHANGELOG.md](../../CHANGELOG.md).

| Spec | Files on the card | Version | Since |
|---|---|---|---|
| [roll.md](roll.md) | `DARKROOM/ROLL.TXT`, `DARKROOM/ROLLS.CSV` | 1 | 0.5.0 |
| [frames.md](frames.md) | `DARKROOM/FRAMES.CSV` | 1 | 0.5.1 |
| [film-meta.md](film-meta.md) | `film.*` keys in a profile line | 1 | 0.5.0 |
| [content-item.schema.json](content-item.schema.json) | (none: one picture as a reader describes it) | 1 | 0.5.1 |
| [develop.md](develop.md) | `DARKROOM/LUTS/*.cube`, `develop.*` keys | 1 | 0.5.2 |
| [remote-api.md](remote-api.md) | (none: the camera's HTTP API on port 8080) | 1 | 0.5.2 |

## Rules shared by every spec

- **Text:** UTF-8 without a BOM. Lines end with `\n`. A reader also accepts `\r\n`.
- **CSV:** RFC 4180, with a header row. A field is quoted when it holds a comma, a quote or a line break, and a quote
  inside a field is doubled.
- **Columns:** a reader looks columns up by their header name, never by position. A later version may add columns
  at the end, and a reader must skip any column it does not know.
- **Time:** `yyyy-MM-ddTHH:mm` in the camera's local time, with no time zone. Times written by Remote follow the
  same rule.
- **DCF name:** `100MSDCF/DSC01234` is the DCIM folder and the file name without its extension. Pictures are
  ordered by the folder's 3-digit number first, then by the file's 4-digit number. This order still works when a
  roll runs on into the next folder.
- **The card is read-only for readers.** No reader writes inside `DCIM/`, and only the camera app writes in
  `DARKROOM/`.

## Test card

[`fixtures/card`](fixtures/card) is a small card that both apps test against. [`fixtures/expected.json`](fixtures/expected.json)
holds what a reader of these specs must get out of it. The card covers:

- one finished roll, one dropped roll and one open roll;
- a roll that runs on into the next folder;
- JPEG+RAW, JPEG-only and RAW-only shots;
- shots outside any roll;
- RAW files with an embedded JPEG preview.

The RAW files are synthetic TIFF files built like an ARW. They hold the preview JPEG in IFD0 and the thumbnail in
IFD1, and no sensor data.

[`fixtures/develop`](fixtures/develop) holds test LUTs we generate ourselves and the pixel results a develop must give
(Python, Java and Rust match exactly). [`fixtures/api`](fixtures/api) holds the golden answers of the remote API,
written by `app/test/sim.sh --fixtures`.

`app/tools/mkcard.py` writes the card and develop files. `app/test/run.sh` checks them with the Java classes and with
`darkroom_contact.py`.

## License

Everything under `docs/specs/` (the specifications, schemas and test fixtures) is licensed under the [MIT License](LICENSE),
separately from the GPL-3.0 camera application. Companion apps and third-party tools can implement and test against these
specs without GPL copyleft obligations.
