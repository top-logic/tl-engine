---
description: The section AI models of the administration - the language models the configured providers serve, with their limits, prices and capabilities, where this data comes from, and how to enter own data for a model.
order: 60
---

# AI models

The section *AI models* of the [administration](doc:admin) lists the language models the
configured LLM providers serve, together with what the application knows about each of them: how
much text it reads and writes, what it costs and what it can do. Here you also enter own data for a
model, for example for a model of a local server.

The data comes from the public model catalog models.dev. The application knows two versions of it:

- The *bundled catalog* is a copy that is delivered with the application. It is as old as the
  release of the application.
- The *current catalog* is loaded from the internet after the start, if the setting *Load current
  catalog* of the LLM provider service is switched on, see the [services](doc:admin/system/services).

## The catalog state

The line above the table tells which catalog is in use:

- *Current catalog: ...* names the state of the current catalog and its address, and since when the
  model data in use is in place. The states are *Disabled* (the current catalog is not loaded, the
  bundled catalog is used), *Loading* (it is being fetched in the background, the bundled catalog is
  used meanwhile), *Loaded* (it is in use, completed by the bundled catalog for models it does not
  list) and *Failed* (the bundled catalog stays in use).
- If loading failed, a second line, marked as an error, says why.
- *The LLM provider service is not running.* means just that - there is nothing to list.

*Reload* reads the state and the models again, for example once the current catalog has arrived
after the start of the application.

## The table of models

The switch *Display* above the table chooses the rows:

- *Configured models* shows one row for each model of each provider, as they are entered in the
  field *Models* of the providers. The values are the ones the application uses.
- *All models of the catalog* shows every model of the catalog in use, several thousand rows, also
  the models no provider is configured with. The values are the ones the catalog states, also for a
  model that has own data. Use it to look up a model before you enter it at a provider.

The rows are grouped by provider. The filter bar above the table narrows the rows down. The columns:

| Column | Meaning |
|--------|---------|
| *Model* | The name of the model. |
| *Data source* | Where the data comes from: *Bundled catalog*, *Current catalog*, *Own data* or *No data*. |
| *Context window*, *Max. output* | How many tokens the model reads at most, and writes at most in one answer. |
| *Input $/M*, *Output $/M* | US dollars per million input and output tokens. |
| *Cache read $/M*, *Cache write $/M* | US dollars per million tokens read from or written to the prompt cache. |
| *Reasoning*, *Tool calls*, *Temperature*, *Attachments*, *Structured output* | What the model supports. An empty cell at *Attachments* means: it is not known whether the model takes attachments. |
| *Knowledge cutoff*, *Released*, *Status* | Dates and status of the model as the catalog states them. |

A row with the data source *No data* is a model that neither the catalog nor own data describes. It
still works: the application uses default limits for it (a context window of 128,000 tokens, a
maximum output of 16,384 tokens), and a run on it costs nothing in a money budget. Enter own data
for such a model.

## Changing the data of a model

Select a row and choose *Change model data*. The dialog shows the context window, the maximum
output, the capabilities and the prices of the model. The limits and the capabilities are filled
with the values in use. *Save* stores
them as *own data* of the model. The application uses own data at once, no restart is needed. A run
that is already in progress keeps the limits it was started with.

Own data applies to the model of this name at every provider that serves it. Its limits and the
capabilities *Supports reasoning*, *Supports tool calls* and *Supports temperature* replace those of
the catalog. Everything else the catalog knows about the model stays, for example its knowledge
cutoff.

**Attachments.** The field *Supports attachments (images, PDF)* has three values:

- *Default*: you make no statement, the value of the catalog applies. If the catalog does not know
  the model, nothing is known. Files are passed to the model then, and the provider of the model
  answers whether it takes them.
- *True*: the model takes images and PDF, also if the catalog says otherwise.
- *False*: the model takes no attachments, also if the catalog says otherwise. A tool then does not
  show the model an image or a PDF. The chat takes no file for this model: the entry *Upload file*
  is disabled, and a message with files is refused with the note that the model takes no
  attachments.

The field is set to *Default* unless the model has an own statement already.

**Prices.** The price fields are empty unless the model has own prices already:

- Leave them empty to keep the prices of the catalog. A later price change of the catalog then
  applies to the model.
- If you enter an input price or an output price, the prices you enter replace all prices of the
  catalog for this model, and a later price change of the catalog no longer applies to it. Enter
  all prices you need then. An empty cache price means the input price, an empty reasoning price
  the output price.

*Remove own data* removes the own data of the selected model. The application then uses the data
of the catalog for it again, or default values if the catalog does not know the model.

Both commands need a configured model. In the display *All models of the catalog* they are disabled
for a model no provider is configured with: own data for it would apply to nothing. *Remove own
data* is also disabled for a model without own data. The disabled command shows the reason.

The own data is stored in the configuration of the LLM provider service, in the list *Own model
data* of the section *Model catalog*, see the [services](doc:admin/system/services).
