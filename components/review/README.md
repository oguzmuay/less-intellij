# review

Code review findings as a filterable list; clicking a finding opens the file at that line.

## Data contract

A message with `findings` replaces the list; a message with `finding` appends one.

| field | meaning |
|---|---|
| `title` | review title (optional) |
| `summary` | short overall verdict (optional) |
| `findings[]` / `finding` | `{file, line, severity, title, detail}` |

- `file`: project-relative (or absolute) path; `line`: 1-based.
- `severity`: `important`, `nit`, `pre_existing` or any word (shown as a chip).
- `detail`: plain text: what is wrong, how it fails, the fix.

```json
{"title": "PR #12", "summary": "2 issues", "findings": [
  {"file": "src/Order.kt", "line": 31, "severity": "important", "title": "Entity in response", "detail": "Return OrderResponse instead."}
]}
```
