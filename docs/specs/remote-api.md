# Remote API spec, version 1

This is the HTTP API that the camera app serves for Darkroom[01] Remote and other clients. Source:
`core/RemoteApi.java`, `core/Pairing.java` and `core/Json.java`.

The camera serves on port 8080 over the camera's Wi-Fi. Responses are UTF-8 JSON. Request bodies are plain
`key=value;key=value` text, in the same format as a recipe line, so the camera never has to parse JSON.

[`fixtures/api/`](fixtures/api) holds sample responses from the camera core, written by
`app/test/src/pmca/superapp/test/ApiFixtures.java`. Remote tests its driver against them.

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
| `GET /api/system` | | `{"api":1,"app":"darkroom01","ver","model","caps":[…]}` |
| `GET /api/status` | | `{"mode","battery","shots","roll":<roll or null>}` |
| `GET /api/props` | | `{"props":[{"key","value","values":[…]}]}`: only keys on the white list |
| `POST /api/set` | `key=value;…` | `{"written":[keys],"unchanged":[keys],"refused":[keys]}`. Keys not on the white list are refused, and so is a value not in `values`. Changed keys are written in restore order (white-balance mode before its temperature and shift). |
| `POST /api/action` | `capture` | `{"ok":true}`. Any other action gets `400`. |
| `GET /api/profiles` | | `{"profiles":[{"name","recipe":{…},"film":{…}}]}`. See [film-meta.md](film-meta.md). |
| `GET /api/rolls` | | `{"open":<roll or null>,"finished":[<roll>…]}` |
| `GET /api/contents?since=N` | | `{"items":[<content item>…],"cursor":N}`. These are the items with `rec_order > since`, oldest first. Pass the returned `cursor` as the next `since`. |

**Errors:** an error answers `{"error":"<short reason>"}` with status 400, 401, 404, 405, 429, or 500 when the camera fails. A path that is not
in the table above answers 404.

**There is never an endpoint** for:
- formatting the card, deleting files or updating the firmware;
- calling an arbitrary method;
- `shiftFocusPosition` on a6000.

## The white list

The keys accepted by `/api/props` and `/api/set` are exactly the keys a settings pack accepts (`SettingsPack.keys()`):
the recipe keys plus `exposure-compensation`, `iso-sensitivity`, `drive-mode`, `focus-mode` and
`long-exposure-nr`. `storage-fmt` is never on the list.

## Shapes

- **`<roll>`:** the keys of `ROLL.TXT` and `ROLLS.CSV` ([roll.md](roll.md)), in snake case:

  ```
  roll_id, open, film, push, iso, frames, shot, start, end, ended, viewed, edited, blind, lock, rec0, first_file, last_file
  ```

  An unknown value is `null`.
- **`<content item>`:** see [content-item.schema.json](content-item.schema.json), with `id` written as `cam:<dir>-<file>`.
