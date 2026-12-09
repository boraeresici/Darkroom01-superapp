# Remote API spec, version 1

This is the HTTP API that the camera app serves for Darkroom[01] Remote and other clients. Source:
`core/RemoteApi.java`, `core/Pairing.java`, `core/RemoteEvents.java`, `core/EmbeddedJpeg.java` and `core/Json.java`.

The camera serves on port 8080 over the camera's Wi-Fi. Responses are UTF-8 JSON, except `/api/thumb`, which
answers JPEG bytes. Request bodies are plain `key=value;key=value` text, in the same format as a recipe line, so
the camera never has to parse JSON.

[`fixtures/api/`](fixtures/api) holds sample responses from the camera core, written by
`app/test/src/pmca/superapp/test/ApiFixtures.java`. Remote tests its driver against them. Each file is one
exchange: `method`, `path`, `query`, `body`, `auth`, `status` and the JSON `response`; a binary answer
(`thumb.json`) has `content_type` and `response_base64` in place of `response`.

## Discovery

Every 2 seconds the camera sends a UDP broadcast to port 8080. The payload is the same object as `GET /api/system`
returns, in short form:

```json
{"darkroom":1,"port":8080,"model":"ILCE-6500","ver":"0.5.1"}
```

## Pairing and tokens

- `POST /api/pair` with the body `code=123456` is the only call that works without a token. The 6-digit code is
  shown on the camera screen. The answer is `{"token":"<32 hex>"}`.
- **Code lifetime:** a code works once and lasts 5 minutes.
- **Lockout:** after 5 wrong codes, pairing is locked for 60 seconds and the answer is `429`.
- **Every other call** needs the header `Authorization: Bearer <token>`. Without a valid token the answer is `401`.
  The one exception is `GET /api/system`, which works without a token so a client can find out what it is talking
  to.
- **Token lifetime:** tokens live until the app stops. "Forget remotes" on the camera clears them.

## Endpoints

| Method and path | Body | Answer |
|---|---|---|
| `GET /api/system` | | `{"api":1,"app":"darkroom01","ver","model","caps":[…]}`. See [Caps](#caps). |
| `GET /api/status` | | `{"mode","battery","shots","roll":<roll or null>}` |
| `GET /api/props` | | `{"props":[{"key","value","values":[…]}]}`: only keys on the white list |
| `POST /api/set` | `key=value;…` | `{"written":[keys],"unchanged":[keys],"refused":[keys]}`. Keys not on the white list are refused, and so is a value not in `values`. Changed keys are written in restore order (white-balance mode before its temperature and shift). |
| `POST /api/action` | `capture` | `{"ok":true}`. Any other action gets `400`. |
| `GET /api/profiles` | | `{"profiles":[{"name","recipe":{…},"film":{…}}]}`. See [film-meta.md](film-meta.md). |
| `GET /api/rolls` | | `{"open":<roll or null>,"finished":[<roll>…]}` |
| `GET /api/contents?since=N` | | `{"items":[<content item>…],"cursor":N}`. These are the items with `rec_order > since`, oldest first. Pass the returned `cursor` as the next `since`. |
| `POST /api/recipe/apply` | `name=<profile>` | `{"profile","written":[keys],"unchanged":[keys],"refused":[keys]}`. Applies a profile from `/api/profiles` by its exact name, with the rules of `/api/set`. A recipe key the camera does not report is refused too. Unknown name: `404`. |
| `GET /api/thumb?file=<DCF name>` | | The picture's thumbnail: JPEG bytes, `Content-Type: image/jpeg`. See [Thumbnails](#thumbnails). |
| `GET /api/events?since=N&wait=MS` | | `{"events":[<event>…],"cursor":N,"reset":false}`. See [Events](#events). |

**Errors:** an error answers `{"error":"<short reason>"}` with status 400, 401, 404, 405, 429, or 500 when the camera fails. A path that is not
in the table above answers 404.

**Reserved:** `GET /api/screennail?file=<DCF name>` (the ~1616 px review JPEG) needs the camera's own screennail
output, which is not checked on a body yet. Until it is, the path answers 404 and is not in `caps`; a client shows
the thumbnail or fetches the full file.

## Caps

`caps` in `/api/system` lists what this camera serves: `status`, `props`, `set`, `capture`, `profiles`, `rolls`,
`contents`, and, added after 0.5.2, `thumb`, `recipe_apply` and `events`. A client checks `caps` before it calls a later
endpoint, and skips any cap it does not know. Adding a cap or an endpoint does not change the spec version.

**There is never an endpoint** for:
- formatting the card, deleting files or updating the firmware;
- calling an arbitrary method;
- `shiftFocusPosition` on a6000.

## The white list

The keys accepted by `/api/props` and `/api/set` are exactly the keys a settings pack accepts (`SettingsPack.keys()`):
the recipe keys plus `exposure-compensation`, `iso-sensitivity`, `drive-mode`, `focus-mode` and
`long-exposure-nr`. `storage-fmt` is never on the list.

`/api/set` and `/api/recipe/apply` write the way the camera loads a settings pack: only keys whose value differs,
in restore order, and never `storage-fmt`. The profile name in `/api/recipe/apply` is everything after `name=`, as
is, so it may hold `;` or `=`. A trailing line break is dropped.

## Thumbnails

`file` is a DCF name such as `101MSDCF/DSC00001` (percent-encoding is decoded first). Anything else answers
`400 bad file name`, a name that is not a picture on the card `404 no such picture`, and a picture without an
embedded thumbnail `404 no thumbnail`.

The thumbnail is the smallest JPEG embedded in the picture's files: the RAW first, then the JPEG's Exif thumbnail.
Embedded JPEGs are found through `JPEGInterchangeFormat` (0x0201/0x0202) in the TIFF IFD chain and SubIFDs, or
in the TIFF inside a JPEG's APP1 `Exif` segment, and "smallest" is by the pixel size in their SOF marker. The
answer is those bytes unchanged.

## Events

A client follows the camera by long-poll. The camera's server is NanoHTTPD on Android API 10: it answers each
request on a thread of its own and has no event-stream support, so server-sent events would hold a thread and its
memory for as long as a client stays connected. There is no SSE stream; a long-poll holds a thread for 25 seconds at
most.

- `since` is the last `seq` the client has seen (0 = everything still held). Leave it out for "from now on": the
  answer holds no old events, and its `cursor` is where to start. A `since` or `wait` that is not a whole number
  of 0 or more answers `400`.
- `wait` is how long the camera may hold the request open when nothing is new, in milliseconds: 0 (the default)
  answers at once, and the camera caps it at 25000. A client's HTTP timeout must be longer than its `wait`.
- The answer lists the events after `since`, oldest first. Pass `cursor` as the next `since`.
- The camera keeps the last 256 events. `reset` is `true` when the client missed some: `since + 1` is no longer
  held (the answer then lists what is still held), or `since` is ahead of the camera (the app restarted; the list
  is empty). After a reset the client reads `/api/status`, `/api/props`, `/api/rolls` and `/api/contents` again.
- `seq` counts up from 1 while the app runs. An app restart also ends every token, so a client meets it as `401`
  first, pairs again and starts without `since`.

Every `<event>` is `{"seq":N,"type":"<type>",…}`. A client skips a type it does not know, and a field it does
not know. The types:

| Type | Fields | When |
|---|---|---|
| `prop` | `key`, `value` | a white-listed key changed (one event per key) |
| `shot` | `name` (DCF name), `rec_order` | a picture was taken |
| `contents_changed` | `cursor` | `/api/contents?since=<old cursor>` has new items |
| `roll` | `roll`: `<roll>` or `null` | the open roll changed (a frame, loaded, finished) |
| `warn` | `code`, `text` | something the photographer should see. Codes so far: `battery_low`, `roll_full` |

`text` is English, for a log. A client shows its own words for a `code` it knows.

## Shapes

- **`<roll>`:** the keys of `ROLL.TXT` and `ROLLS.CSV` ([roll.md](roll.md)), in snake case:

  ```
  roll_id, open, film, push, iso, frames, shot, start, end, ended, viewed, edited, blind, lock, rec0, first_file, last_file
  ```

  An unknown value is `null`.
- **`<content item>`:** see [content-item.schema.json](content-item.schema.json), with `id` written as `cam:<dir>-<file>`.
