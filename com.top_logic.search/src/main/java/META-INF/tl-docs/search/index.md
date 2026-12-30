---
description: Read before searching the objects of an application by their text with tl-search - which objects and attributes the search index holds (decided by the model through <fulltext-relevant> at attribute, class and module, and the access configuration's internal), the filters every enumeration, reference and truth-value attribute offers automatically, derived attributes as computed texts and filter values, which texts are embedded and found by meaning, object and type labels in every language in the word search, the label in the language of the reader, prefix search on the last word, phrases in double quotes (QueryText), how much of a long query is evaluated, the TL-Script functions searchIndex / searchSimilar / searchStatus and their arguments (types, filters, mode, limit; no limit answers every object found), the quick search, full-text filter and similar documents of the classic UI (IndexSearchEngine, IndexAnalyzeService), the configuration of SearchIndexService (location, the named embedders and the one selected by tl_search_embedder, the entries remote and onnx, the variables tl_search_embed_url, tl_search_embed_model, tl_search_embed_dimensions, tl_search_min_similarity, tl_search_embed_api_key, tl_search_model_dir, tl_search_model_download, chunking, label-boost, type-boost, other-language-factor, fusion-depth, the min-similarity of an embedder, OpenAiCompatibleEmbedder, the in-process OnnxEmbedder, its model files and their download by ModelDownloader), generations and rebuild (also after a change of the model), and the status, the rebuild and the model download in the React administration (tl-search-view, RebuildSearchIndexJob, ModelDownloadJob, the rule model-files-missing).
---

# The search index

The module `tl-search` keeps a search index of the application's objects. It finds an object by what
its text says: by its words (BM25, German and English analysis) and by its meaning (vectors of an
embedding model) in one query, fused by Reciprocal Rank Fusion, so a German question finds an English
text. Without an embedding model the index searches by words.

Every search runs under the rights of the reader, checked per hit. The index is derived data in a
Lucene directory of its own and follows the commits of the application by itself.

An application depending on `tl-search` has the index: the module switches its `SearchIndexService` on.
A React application adds `tl-search-view` for the status of the index, its rebuild and the download of
the model files in its administration (see [Administration](#administration)). The agents of
`tl-ai-index` search the same index with the tools `index.search` and `index.similar`, see the article `ai/semantic-memory` of `tl-ai-core`.

## What is indexed

The model decides what the index holds; there is no list of types to configure.

The index holds the objects of every concrete class of the model, with one text for each attribute
that is relevant for the full-text search. The text of a value comes from the attribute's `<full-text>`
annotation where it has one (a file contributes its content), otherwise from the value: a reference
contributes the label of the referenced object.

- `<fulltext-relevant value="false"/>` at an attribute leaves the attribute out.
- `<fulltext-relevant value="false"/>` at a class leaves its objects out. Its specializations inherit
  this and may set `true` again.
- At a module, `<fulltext-relevant>` is the default for the module's classes. The engine sets `false`
  at its technical modules, e.g. `tl.model`, `tl.core` and `tl.accounts`, so a search for the name of a
  model class finds no part of the model.
- A class the access configuration declares `internal` is never indexed (see
  [access configuration](doc:access-configuration)).

```xml
<module name="my.module">
	<class name="MyType">
		<attributes>
			<property name="title" type="tl.core:String"/>
			<property name="internalNote" type="tl.core:String">
				<annotations>
					<fulltext-relevant value="false"/>
				</annotations>
			</property>
		</attributes>
	</class>
</module>
```

### Computed texts and filter values

A text the object does not store, or a filter value computed from other attributes, is a derived
attribute of the class. It is indexed like a stored one and checked for read access like one; the index
computes it again when the object changes.

```xml
<property name="summary" type="tl.core:String">
	<annotations>
		<storage-algorithm>
			<query>
				<expr><![CDATA[self -> $self.get(`my.module:MyType#title`) + ' ' + $self.get(`my.module:MyType#code`)]]></expr>
			</query>
		</storage-algorithm>
	</annotations>
</property>
```

A derived text is computed from the object's state at the time the object is indexed; a change of
another object the expression reads does not index this object again. Only the object's own attributes
are followed: a reference contributes the label the referenced object had when this object was indexed.

### Filters

Every attribute of an indexed class whose value is an enumeration value, a referenced object or a truth
value - also with several values, also derived - is a filter under its name, without configuration and
whether or not the attribute is relevant for the full text. A search filtered by it finds only the
objects with one of the given values. A reader filtering by an attribute must be allowed to read that
attribute.

### Which texts are found by meaning

Only the text of a text-like attribute is embedded and found by meaning: one whose value type is a
primitive of the kind `String`, or one with an explicit `<full-text>` annotation at the attribute or its
value type (formatted text, internationalized text, the content of a file) - unless the value is a
number, a date or a truth value. All other texts (numbers, dates, the labels of referenced objects) are
found by their words only, a number and a date in the format of every language of the application, a
number also without grouping. The text a hit shows holds only one of these spellings: a number without
grouping (`9137531`), a date in the default language of the application. What is embedded starts with the label of the object's class and the
object's label, both in the default language of the application (`Event: Hamburg Data Summit 2027`),
followed by the chunk's text; the meaning side compares languages by itself, so one language
suffices there. An object without a name or a configured label contributes no label: only the label
of its class precedes its text, and the text the application displays instead of a name ("Unnamed
object of type ...") does not find it.

## Searching

- **Name and type.** Every chunk also carries the labels of its object and of the object's class in
  every language of the application, each computed in that language (whatever the locale of the
  indexing thread) and held in a field of its language (`label_de`, `type_en`, ...). A query word
  counts most in the label of the object (`label-boost`), less in a label of the class
  (`type-boost`), least in the text of an attribute. So `searchIndex("data")` answers the object
  named "Data Summit" before long texts that mention data, and "Veranstaltungen zum Thema Daten"
  finds the objects of a class labelled "Veranstaltung". These weights hold for the labels in the
  language of the reader (the locale of the searching user); a label in another language counts
  `other-language-factor` of them. So for a German reader "data" finds "Hamburg Data Summit 2027"
  before a page labelled "Datentypen", even though its English label is "Data types". An
  object whose type is restricted to some attributes (`search-attributes` of the quick search) is not
  found by its labels alone: a word must occur in the text of an allowed attribute, and only then its
  match in the labels counts as well.
- **Punctuation inside a word.** The index keeps `8.0.12`, `9,137,531` or `report.pdf` as one word. A
  query finds it as it is written; its parts (`report`, `pdf`) also find texts that hold them alone.
- **Apostrophes.** The texts, the labels and the query, including its phrases, are treated alike before
  they are split into words:
  - A French or Italian article or pronoun before an apostrophe is dropped, so `échéancier`,
    `l'échéancier` and `d'échéancier` all find "voir l'échéancier" and "un échéancier". An article at
    the end of the query (`voir l'`) is not searched when there is something else to search.
  - The `'s` at the end of a word is dropped: `company` and `company's` find the same texts.
  - Any other apostrophe between letters separates two words: `Neill` and `O'Neill` find "O'Neill".
    A single letter split off a longer part (the `O` here, the `t` of `don't`) raises the rank but finds
    no text on its own, so `O'Neill` does not find "O'Brien"; a search that requires all words requires
    the letter as well.
  - An apostrophe between digits belongs to the number (`1'000`), and one around a word is a
    quotation mark.

  The typographic apostrophe `’` equals `'`, and so do the characters typed in its place (`‘`, `ʼ`, `＇`,
  and next to a letter also the accent `´` and the backtick).
- **Prefix search.** The last word of a query also matches as the beginning of a word, so a field that
  searches while the user types finds "Ticket" for "Tick" and "Dat" finds "Data Summit". Such a match
  counts half of a match of the whole word, so a text with the whole word ranks higher; a word before
  the last matches only whole, and the middle of a word never matches. When many words of the index begin
  with it, the 50 most frequent ones are searched, per text analysis and per label field; so a single
  letter finds the objects with the common words it begins, not every object.
- **Phrases.** A part of the query in double quotes is a phrase: an object is found only when one of
  its texts holds the words of the phrase one after the other, in this order, each as a whole word -
  `"pump housing"` finds "the pump housing leaks" but neither "housing of the pump" nor
  "pumphousing". Every phrase of a query must occur, also by meaning: a phrase restricts the meaning
  side to the objects holding it. The words outside quotes keep their rules (one of them suffices, the
  last one is also a beginning of a word unless the query ends with a phrase, a label counts more
  than a text); a phrase matches in the texts of the object, not in its labels. A quote without a
  closing quote is ignored, so a field that searches while the user types finds the words of a phrase
  that is not closed yet. In Java, `QueryText` splits a query into its phrases and words.
- **Long queries.** A query may be of any length, e.g. a pasted paragraph, but the word search evaluates
  only as much of it as the search library allows: 1024 conditions per search (`getMaxClauseCount()` of
  Lucene, which applies to the whole JVM and is not changed). A word needs one condition for the German and
  one for the English analysis of the texts, and two for each language of the application (the label of the
  object and of its class). With two languages that is about 170 different words, with five about 85, and
  fewer when the search is restricted to some attributes.
  - Words and phrases count from the start of the query, a repeated word once. What lies behind the limit
    finds nothing and is not required either, also when all words must occur.
  - In a query that is cut off this way, no word matches as the beginning of a word: its last word is not
    evaluated. Shortly before the limit, the last word stands for fewer than 50 of the words
    it begins, again the most frequent ones.
  - A word of more than 255 characters does not match as the beginning of a word: the index holds no longer
    words, it splits them into pieces of this length. The pieces still find a text that holds the word.
  - The meaning side is given the whole query.
- **Languages.** Every text is analyzed as German and as English, and both analyses remove the stop
  words of both languages. A word that is a stop word in the other language ("die", "war", "hat",
  "Not") is therefore found by meaning only. German compounds are not split; the meaning side covers
  many of them.
- **Rights.** Per hit, best first: the object must be readable, and so must the attribute the matched
  text comes from and every attribute the search filters by. A page that is not full searches on until
  it is full or the index has nothing more for the query. A search in a system context, where every read
  is allowed, is refused.
- **Order.** Each side ranks objects, an object by the best of its chunks, so an object with one short
  text is ranked as well as one with hundreds of chunks. The first round fuses `fusion-depth` objects
  per side, every further round twice as many behind them. The rounds do not depend on the limit: the
  first n hits are the same objects in the same order for every limit of at least n and without a
  limit.
- **Freshness.** A search does not see the commits of the last seconds, nor the running transaction.

### TL-Script

| Function | Answer |
|---|---|
| `searchIndex(query, types, filters, mode, limit)` | The objects found for the query, best first. |
| `searchSimilar(object, types, filters, mode, limit)` | The objects whose content is close to the given object's, best first, without it. |
| `searchStatus()` | Where the index stands: a dictionary with `ready`, `indexedRevision`, `headRevision`, `pendingRevisions`, `rebuilding`, `buildTotal`, `buildDone`, `meaning`, `lastError` (the technical message of the last failure) and `embedderProblem` (why the selected embedder is not used, a message in the language of the reader). |

Every argument after the first is optional and can be given by position or by name:

| Argument | Meaning |
|---|---|
| `types` | A type, a qualified type name or a list of them; a hit has one of them or a specialization. |
| `filters` | A dictionary from a filter attribute name to an enumeration value, an object, a truth value, or a list of them. |
| `mode` | `"hybrid"` (default), `"words"` or `"meaning"`. |
| `limit` | How many objects at most. Without it, every object found: by words every object whose texts hold a word of the query, by meaning every object with a chunk at least `min-similarity` near to the query, in hybrid mode both. |

```
searchIndex("pump",
	types: `my.module:MyType`,
	filters: {"state": `my.module:State#OPEN`},
	limit: 20)
```

The answer holds only objects the current user may read. Without an active `SearchIndexService` the
functions fail with a message for the user.

A search field over a table is an input writing to a channel and a table whose rows are the answer of
`searchIndex`, computed again when the channel changes:

```xml
<value-input clearable="true" debounce="300ms" type="tl.core:String" value="query">...</value-input>
<table>
	<inputs>
		<input channel="query"/>
	</inputs>
	...
	<rows>if($query == null || $query.trim() == '', [], searchIndex($query))</rows>
</table>
```

In Java, `SearchIndexService.getInstance().index()` answers `search(SearchRequest, SearchSecurity)`
and `similar(...)` with `Hits` carrying the matched chunk, its locator (attribute, offsets, page) and
the ranks.

### Quick search, full-text filter and similar documents

The module switches on the search service (`SearchFactory`) with the engine `IndexSearchEngine` and
the document analysis (`DefaultAnalyzeService`) with `IndexAnalyzeService`. So the classic UI searches
the index too:

- **Quick search.** What the user types finds the objects the user may read, of the configured
  `include-types`. Every word must occur in a text of the object, the last one may be the beginning
  of a word; the quick search searches by words only. An object of a type listed in `search-attributes` is found only by the texts of these
  attributes, not by its label or the label of its class. A hit on a document or folder counts for the object holding the folder in one of its
  attributes. Hits without a goto target are left out, and the search fetches further hits until the
  list holds the configured number of results.
- **Full-text filter** of the attribute search: keeps the objects the words of the text find, by words
  only. The options of the search form decide whether all words must occur ("All words") and whether
  the last word also matches as the beginning of a word (not with "Exact match").

Both accept phrases in double quotes, see [Searching](#searching).

A search request (`SearchRequest`) states this with its `WordMatch`: `allWords` requires every word
somewhere in the object - in any attribute the reader may read and, with `search-attributes`, in one of
these attributes - and ranks the objects as a search for one of the words would; `exact` turns off the
prefix match of the last word. Requiring all words searches by words only, as the meaning of a text
cannot tell whether it holds a word. Its cost is bounded by the text parts holding the rarest word of
the query.
- **Similar documents** of a folder: the objects of the same type closest to the document.

## Configuration

The configuration of the service is technical; the module configures the service with its defaults.
An operator chooses the embedder by environment variable, an application tunes the shipped entries or
adds its own.

```xml
<config service-class="com.top_logic.search.SearchIndexService">
	<instance class="com.top_logic.search.SearchIndexService"
		download-model="%SEARCH_MODEL_DOWNLOAD%"
		embedder="%SEARCH_EMBEDDER%"
	>
		<embedders>
			<embedder class="com.top_logic.search.embed.OpenAiCompatibleEmbedder"
				base-url="%SEARCH_EMBED_URL%"
				dimensions="%SEARCH_EMBED_DIMENSIONS%"
				model="%SEARCH_EMBED_MODEL%"
				name="remote"
				query-prefix="query: "
			>
				<api-key name="tl_search_embed_api_key"/>
			</embedder>
		</embedders>
		<chunking max-chars="1200" overlap-sentences="1" page-marker="^\[p\.(\d+)\]$"/>
	</instance>
</config>
```

| Setting | Meaning |
|---|---|
| `location` | Directory of the index, default `%VAR_PATH%/tl-search`. Holds the text of every indexed object: protect it like the database files. |
| `embedders` | The embedders the index can use, each `<embedder>` with a `name`. An entry an application gives with the name of a shipped one is merged into it (`<embedder name="remote" timeout-seconds="120"/>`), an entry of another name is added. Only the selected entry is created. |
| `embedder` | The name of the entry of `embedders` that turns texts into vectors. Empty: the index searches words only. A name that is not in `embedders` is an error in the log and in the status (`embedderProblem` of `searchStatus()`); the index then searches words only, and the application starts. |
| `download-model` | Whether the service downloads the missing model files of the selected embedder in the background when it starts, see [The model files](#the-model-files). Default `false`. |
| `chunking` | `max-chars` (default 1200), `overlap-sentences` (1), `page-marker` (a regular expression for a line that starts a page, the page number as group 1), `max-text-chars` (2,000,000 per text). |
| `label-boost`, `type-boost` | How much a query word counts in the label of the object (4) and in a label of its class (3), relative to the text of an attribute (1). |
| `other-language-factor` | The factor of `label-boost` and `type-boost` for a label in another language than the reader's (0.5). |
| `fusion-depth` | How many objects each side ranks before the first fusion (50); later rounds fuse twice as many. A larger value lets an object ranked low on one side but high on the other rise further. |
| `max-candidates` | How many chunks each side reads in one round of a search (2000). It bounds the work of a round, not the depth of a search. |
| `batch-size`, `revision-slice`, `build-step-millis` | Worker tuning: objects per batch (64), revisions per commit (1000), length of a build step (10 s). |

### Environment variables

| Variable | Alias | Default | Meaning |
|---|---|---|---|
| `tl_search_embedder` | `%SEARCH_EMBEDDER%` | empty; `onnx` with `tl-ai-index-onnx` | The name of the embedder: `remote`, `onnx` or the name of an entry of the application. Empty for words only. |
| `tl_search_embed_url` | `%SEARCH_EMBED_URL%` | `http://localhost:8080` | Address of the OpenAI-compatible endpoint of `remote`. |
| `tl_search_embed_model` | `%SEARCH_EMBED_MODEL%` | `Snowflake/snowflake-arctic-embed-m-v2.0` | Model name the endpoint of `remote` knows the model by. |
| `tl_search_embed_dimensions` | `%SEARCH_EMBED_DIMENSIONS%` | `768` | Number of dimensions of the vectors of `remote`. |
| `tl_search_min_similarity` | `%SEARCH_MIN_SIMILARITY%` | `0.2` | The lowest cosine between query and text that finds the text by meaning, for `remote` and `onnx`. Measured for snowflake-arctic-embed-m-v2.0; set it for another model. |
| `tl_search_embed_api_key` | - | none | The plain API key of `remote`, a named secret; without it the requests carry no key. |
| `tl_search_model_dir` | `%SEARCH_MODEL_DIR%` | `%VAR_PATH%/models/snowflake-arctic-embed-m-v2.0` | Directory of the model files of `onnx` (module `tl-ai-index-onnx`). |
| `tl_search_model_download` | `%SEARCH_MODEL_DOWNLOAD%` | `false` | `true` downloads the missing model files of the selected embedder when the service starts, see [The model files](#the-model-files). |

`tl-ai-index-onnx` defines `%SEARCH_EMBEDDER%` again with the default `onnx`: an application that contains
it runs the in-process model, unless `tl_search_embedder` names another embedder or is set empty. An
alias defined in the configuration of a module loaded later overrides the definition of a module it
depends on.

### Embedders

- `OpenAiCompatibleEmbedder` (entry `remote` of `tl-search`) - `POST <base-url>/v1/embeddings`, one
  batch per request, retried on network errors, 429 and 5xx. vLLM, text-embeddings-inference, the
  server of llama.cpp and Ollama serve this route. `send-dimensions="true"` asks the server to cut the
  vector. The key is sent as `Authorization: Bearer`; best as `<api-key name="my_embed_api_key"/>`,
  naming the variable that holds the plain key. The attribute form `api-key="..."` is an encrypted key,
  or one with the prefix `unencrypted:` written without a space after the colon. Instead of a key,
  `<credentials>` take any `CredentialProvider`, e.g. an OAuth2 access token; configuring both is an
  error. A request rejected with 401 is repeated once with fresh credentials.
- `OnnxEmbedder` (entry `onnx` of module `tl-ai-index-onnx`) - runs the model in the application's JVM
  on the CPU, see [below](#the-in-process-model).
- Every embedder has `name` (mandatory, its key in `embedders`), `dimensions` (mandatory; fewer than the
  model's own cut a Matryoshka-trained vector and normalize it again), `query-prefix`, `passage-prefix`,
  `batch-size` and `min-similarity`: the lowest cosine to the query that finds a chunk by meaning (0:
  off). Without it, a query that nothing means still gets the nearest, unrelated chunks, and a search
  without a limit answers by meaning every object that has a vector. It depends on the model: measure
  related and unrelated texts and set it between. Both shipped entries take `tl_search_min_similarity`,
  0.2 for snowflake-arctic-embed-m-v2.0 (related queries and texts measured 0.24 to 0.50, unrelated ones
  at most 0.14). The prefixes per model: e5 `query: ` / `passage: `; arctic-embed v2 `query: ` /
  none.

### The in-process model

The entry `onnx` that `tl-ai-index-onnx` ships:

```xml
<embedder class="com.top_logic.ai.index.onnx.OnnxEmbedder"
	dimensions="768"
	model-dir="%SEARCH_MODEL_DIR%"
	model-file="model_int8.onnx"
	name="onnx"
	pooling="CLS"
	query-prefix="query: "
>
	<files>
		<file name="model_int8.onnx"
			sha256="03d923bb1850ebdccb068e2f3abd8aa43fe81c50d07d037ef103fe3d0fb78e3b"
			url="https://huggingface.co/Snowflake/snowflake-arctic-embed-m-v2.0/resolve/main/onnx/model_int8.onnx"
		/>
		<file name="tokenizer.json"
			sha256="f1cc44ad7faaeec47241864835473fd5403f2da94673f3f764a77ebcb0a803ec"
			url="https://huggingface.co/Snowflake/snowflake-arctic-embed-m-v2.0/resolve/main/tokenizer.json"
		/>
	</files>
</embedder>
```

For `multilingual-e5-small`: `pooling="MEAN"`, `dimensions="384"`, `query-prefix="query: "`,
`passage-prefix="passage: "`. Further settings: `max-tokens` (512), `max-batch-tokens` (8192),
`rows-per-inference` (1, see below), `model` (the stored model name; the directory's name by default).
The module brings ONNX Runtime (MIT) and the DJL tokenizers (Apache-2.0), about 73 MB of native
libraries.

#### The model files

The model files are not in any jar. `<files>` (interface `ModelFiles`, which the configuration of an
in-process embedder extends) names each file of the model directory with its download address and its
SHA-256 checksum. The application downloads them only when it is told to - never on its own, so a test
or demo run does not fetch hundreds of megabytes:

- **Administration.** The command *Download embedding model* on the page of the search index in the
  administration downloads the missing files as a background job and restarts the service, which then
  creates the embedder.
- **At the start.** With `tl_search_model_download=true`, the service downloads the missing files in
  the background when it starts, without delaying the start, and restarts itself afterwards; meanwhile
  the index searches words only. The log names start, success and failure. For unattended
  installations, e.g. a container whose model directory is a volume.

A file is streamed into a temporary file in the model directory and moved into place only when its
checksum matches; a failed or cancelled download leaves no partial file and an installed file as it
was. Redirects are followed (Hugging Face answers with one to its CDN), and the proxy of the JVM
(`-Dhttps.proxyHost`, `-Dhttps.proxyPort`) is used. The checksum of an installed file is computed once
and stored next to it as `.<name>.sha256` with the file's size and modification time; a file replaced
by hand is checked anew. An application points a file to a mirror by naming it in its own entry:
`<embedder name="onnx"><files><file name="model_int8.onnx" url="https://mirror.example/model_int8.onnx"/></files></embedder>`.

**Cluster.** Each node reads the files from its own model directory (`tl_search_model_dir`). Nodes that
share the directory download once; a node that does not share it downloads its own copy.

**Without internet access** (air-gapped servers), put the files into the model directory by hand and
compare the checksums:

| Model | File | Source | SHA-256 (2026-10-14) |
|---|---|---|---|
| snowflake-arctic-embed-m-v2.0 | `model_int8.onnx` | `https://huggingface.co/Snowflake/snowflake-arctic-embed-m-v2.0/resolve/main/onnx/model_int8.onnx` | `03d923bb1850ebdccb068e2f3abd8aa43fe81c50d07d037ef103fe3d0fb78e3b` |
| snowflake-arctic-embed-m-v2.0 | `tokenizer.json` | `https://huggingface.co/Snowflake/snowflake-arctic-embed-m-v2.0/resolve/main/tokenizer.json` | `f1cc44ad7faaeec47241864835473fd5403f2da94673f3f764a77ebcb0a803ec` |
| multilingual-e5-small | `model_int8.onnx` | `https://huggingface.co/intfloat/multilingual-e5-small/resolve/main/onnx/model_qint8_avx512_vnni.onnx` | `dd476dd0c2514e9b9be83aeb3853fac0763e0bdf4a71645407587d77c48a2d88` |
| multilingual-e5-small | `tokenizer.json` | `https://huggingface.co/intfloat/multilingual-e5-small/resolve/main/tokenizer.json` | `0b44a9d7b51c3c62626640cda0e2c2f70fdacdc25bbbd68038369d14ebdf4c39` |

```bash
sha256sum $VAR_PATH/models/snowflake-arctic-embed-m-v2.0/*
```

Licences: arctic-embed-m-v2.0 Apache-2.0, multilingual-e5-small MIT.

- **Offline.** The embedder sets `ai.djl.offline=true` before the tokenizer loads; without it DJL
  downloads a GPU build of itself when it finds a CUDA GPU and reports telemetry. The native library of
  the tokenizer is extracted into `~/.djl.ai` (or `DJL_CACHE_DIR`), the one of ONNX Runtime into
  `java.io.tmpdir` (or `onnxruntime.native.path`) - both must be writable. Linux needs glibc 2.28; on a
  musl image (Alpine) the native libraries do not load, and the index searches words only.
- **CPU.** `threads` per inference, on the low-priority thread of the index worker. On a laptop CPU
  (4 threads, int8, passages of about 60 tokens): arctic-embed-m-v2.0 about 47 passages/s, e5-small
  about 140 (230 with `rows-per-inference="16"`); a first load of a million chunks wants a night or an
  embedding server with a GPU. A query takes about 8 ms (arctic) or 3 ms (e5).
- **One text per inference.** An int8 model quantizes its activations with a scale computed over the
  whole batch, so a text's vector depends on its batch-mates. `rows-per-inference` is therefore 1 by
  default.
- **Memory.** 0.5 to 1.3 GB of native memory outside the Java heap.
- **Redeploy.** Restart the JVM: a native library stays loaded until the JVM ends.

## How the index follows the application

A commit only wakes the index worker. The worker reads every change after its watermark from the
history of the database: rows of the indexed types' tables and of their link tables, mapped to the
owning object. It indexes the changed objects again in batches - one embedder call per batch - and
commits the new watermark with their chunks. A crash, a restart and a long downtime are the same loop as
normal work. The worker runs in a system interaction with low thread priority.

- **Generations.** The indexed classes of the model with the labels of the classes in every language,
  the chunking, the embedder and the layout of the index documents have a fingerprint.
  A configuration with another fingerprint builds a new generation beside the serving one
  (`<location>/gen-<n>`), from a key file of all objects, in batches, resumable after a stop; it then
  catches up with the history and replaces the old one. Vectors of texts that did not change are taken
  over, so a change of the analysis embeds nothing; a changed class label embeds the chunks of the
  objects of this class anew. A changed translation takes effect with the next computation of the
  indexed classes: at the next start or the next commit that changes the model. While the new generation is built, the old one
  serves and follows the commits.
- **Model changes.** A commit that changes the model - a class, an attribute, an annotation such as
  `<fulltext-relevant>` - makes the worker compute the indexed classes anew before its next step, on
  every node, since each node reads the commits. When the fingerprint changes, a new generation is built
  as above; until it serves, the old one answers and follows the commits with the new indexed classes.
  An attribute deleted in the meantime is left out of the objects indexed before the worker has caught
  up: the other attributes of the object are still indexed.
- **Rebuild.** `SearchIndex.rebuild()` builds a new generation of the same configuration the same way,
  e.g. after a defect of the index; a stop continues it at the next start.
- **Embedder not available.** When the configured embedder cannot be created (model files missing,
  native library not loaded), the existing index serves and follows the commits with words only. No new
  generation is built and nothing is deleted. At the next start with the embedder, a new generation
  embeds only the chunks written without a vector meanwhile.
- **Failing object.** When the text of one object cannot be computed (a derived attribute fails), the
  object keeps its chunks, a warning names it, and the worker goes on with the others. An embedder that
  fails stops the worker for the whole batch; it tries again after a growing pause (up to 10 minutes).
- **History compaction.** A watermark the history no longer reaches builds a new generation.
- **Another database.** A generation remembers the commit date of its watermark revision. When the
  database has no such revision or one of another date - a new database, or one restored from a
  backup, below an existing index directory - the generation is deleted at the start and a new one is
  built from the objects of the database.
- **Cluster.** Each node keeps its own index and reads the shared history itself; nothing is locked or
  shared.
- **Not followed:** unversioned types after `HistoryCleanup` removed their old rows.
- **Scripted tests.** Since the index follows the commits asynchronously, a scripted test that
  searches for objects it has just created waits for the index first with the action
  `com.top_logic.search.scripting.WaitForSearchIndexActionOp` of the module `tl-search-classic`
  (attribute `max-sleep` in milliseconds); it fails when the index does not reach the last revision of the database in time.

## Administration

With `tl-search-view`, the page of the service in the administration of a React application
(Administration → System → Services → *Search index*) shows where the index stands - the revision it
holds of the revisions of the database, whether it searches by meaning, a rebuild in progress with the
objects indexed so far, and the last error of the index or of its embedder - for missing model files,
where they belong and how to get them. The page follows the index while it is displayed: the server
publishes the status anew whenever it changes (the source channel `SearchIndexStatusSource` of
`tl-search-view`, looking once a second), also after a restart of the service. Its commands run as
background jobs on the page:

- *Rebuild* builds the index anew (`RebuildSearchIndexJob`): the current index answers searches
  meanwhile, the job shows how many objects the new index holds, and it ends with the revision the new
  index holds once it serves.
- *Download embedding model* is shown while the selected embedder reads model files (see
  [The model files](#the-model-files)) and is disabled while all of them are installed (the
  executability rule `<model-files-missing/>`, `ModelFilesMissing`). It downloads the missing files
  (`ModelDownloadJob`), naming the file and the megabytes that have arrived; the job can be
  cancelled. Only after a successful download it restarts the service, which then creates the
  embedder.

Both commands require the operation Administration on the security root (`<access>`) and are disabled
while a job runs.

## Operation

- Java 20 to 23 with `--add-modules jdk.incubator.vector` lets Lucene use SIMD vector code; Java 17
  works, slower.
- About 1 GB of page cache per million 768-dimensional chunks for the vectors; the stored text and the
  word fields need about as much disk again.
