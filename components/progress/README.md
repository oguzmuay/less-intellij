# progress

Progress bar plus a live log. Shows a long-running job instead of a terminal.

## Data contract

Each message is a JSON object; every field is optional and merges into the current state:

| field | meaning |
|---|---|
| `done`, `total` | numbers; the bar shows `done / total` and a percentage |
| `percent` | 0-100; used when `done`/`total` are absent |
| `label` | current step, shown above the bar |
| `status` | `running` (default), `ok`, `error` |
| `log` | one line appended to the log |
| `stderr` | `true` marks the `log` line as an error line |
| `exitCode` | job ended; 0 means `ok`, anything else means `error` |

The `command` source sends this for free: print one JSON line per update,
e.g. `echo '{"done":3,"total":10,"label":"Migrating users"}'`. Other output lines become `log` lines.

```json
{"done": 42, "total": 120, "label": "Importing orders"}
```
