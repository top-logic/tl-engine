---
description: The view AI models in the section AI of the administration - the language models the configured providers serve, with limits, prices and capabilities from the model catalog.
order: 60
---

# AI models

The view *AI models* in the section *AI* of the [administration](doc:admin) lists the language models the
configured LLM providers serve, together with what the application knows about each of them: how
much text it reads and writes, what it costs and what it can do. It answers the question every
budget meeting eventually asks: "and which model is the expensive one?"

## The catalog state

The line above the table tells where the model metadata comes from:

- *Remote catalog: ...* names the state of the remote catalog and its address, and since when the
  metadata in use is in place. The states are *Disabled* (no remote catalog is loaded, the bundled
  catalog is used), *Loading* (it is being fetched in the background, the bundled catalog is used
  meanwhile), *Loaded* (it is in use, completed by the bundled catalog for models it does not list)
  and *Failed* (the bundled catalog stays in use).
- If loading failed, a second line, marked as an error, says why.
- *The LLM provider service is not running.* means just that - there is nothing to list.

*Reload* reads the state and the models again, for example once the remote catalog has arrived
after the start of the application.

## The table of models

The table has one row per configured model, grouped by provider. The filter bar above it narrows
the rows down. The columns:

| Column | Meaning |
|--------|---------|
| *Model* | The name of the model. |
| *Origin* | Where the metadata comes from: *Bundled catalog*, *Remote catalog* or *Model override*. |
| *Context window*, *Max. output* | How many tokens the model reads at most, and writes at most in one answer. |
| *Input $/M*, *Output $/M* | US dollars per million input and output tokens. |
| *Cache read $/M*, *Cache write $/M* | US dollars per million tokens read from or written to the prompt cache. |
| *Reasoning*, *Tool calls*, *Attachments*, *Structured output* | What the model supports. |
| *Knowledge cutoff*, *Released*, *Status* | Dates and status of the model as the catalog states them. |

A row with an empty *Origin* is a model the catalog does not describe. It still works; the
application just knows no limits and no prices for it.

A *Model override* is an entry in the configuration of the LLM provider service; it wins over the
catalog entry of the same model. Overrides are edited there, see the
[services](doc:admin/system/services), not in this table.
