---
description: The view AI models in the section AI of the administration - the language models the configured providers serve, with limits, prices and capabilities from the model catalog, and updating that catalog from models.dev.
order: 60
---

# AI models

The view *AI models* in the section *AI* of the [administration](doc:admin) lists the language models the
configured LLM providers serve, together with what the application knows about each of them: how
much text it reads and writes, what it costs and what it can do. It answers the question every
budget meeting eventually asks: "and which model is the expensive one?"

## Which catalog applies

The line above the table tells where the model metadata comes from:

- *The bundled model catalog applies.* The application uses the copy of the
  [models.dev](https://models.dev) catalog bundled with its release. The line names the address an
  update downloads the catalog from.
- *The model catalog was updated on ... from ...* An administrator has updated the catalog; the
  line names when it was downloaded and from where.
- *The LLM provider service is not running.* means just that - there is nothing to list.

## Updating the catalog

New models and changed prices appear in the models.dev catalog long before the next release of the
application. *Update catalog* downloads the current catalog and stores it in the database of the
installation. It applies at once and also after a restart. The download takes a few seconds, at most
a minute; a display below the status line follows it and shows the outcome. If the catalog cannot be
downloaded, the display says why, and the catalog in use stays as it was.

The application asks models.dev for the catalog only when you click *Update catalog* - never on its
own. The request goes to the address in the configuration of the LLM provider service
(`https://models.dev/api.json` unless configured otherwise), so the network of the installation must
allow the application to reach it.

A model the updated catalog does not list keeps the data of the bundled catalog.

*Use bundled catalog* removes the updated catalog after a confirmation, and the bundled catalog
applies again; the display of an earlier update disappears. The command is disabled while the
bundled catalog applies anyway.

In a cluster, the other nodes take up an updated or removed catalog when their LLM provider service
starts the next time. *Reload* reads the catalog and the models of this node again, for example after
the LLM provider service was restarted with a changed configuration.

## The table of models

The table has one row per configured model, grouped by provider. The filter bar above it narrows
the rows down. The columns:

| Column | Meaning |
|--------|---------|
| *Model* | The name of the model. |
| *Origin* | Where the metadata comes from: *Bundled catalog*, *Updated catalog* or *Model override*. |
| *Context window*, *Max. output* | How many tokens the model reads at most, and writes at most in one answer. |
| *Input $/M*, *Output $/M* | US dollars per million input and output tokens. |
| *Cache read $/M*, *Cache write $/M* | US dollars per million tokens read from or written to the prompt cache. |
| *Reasoning*, *Tool calls*, *Attachments*, *Structured output* | What the model supports. |
| *Knowledge cutoff*, *Released*, *Status* | Dates and status of the model as the catalog states them. |

A row with an empty *Origin* is a model the catalog does not describe. It still works; the
application just knows no limits and no prices for it.

A *Model override* is an entry in the configuration of the LLM provider service; it wins over the
catalog entry of the same model, in the bundled catalog as in an updated one.
Overrides are edited there, see the [services](doc:admin/system/services), not in this table.
