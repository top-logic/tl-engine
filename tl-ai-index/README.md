# tl-ai-index - the search index for agents

Gives agents the search index of the engine module `tl-search`: hybrid search by words and meaning
over the application's objects, under the rights of the run. What the index holds, how it searches,
its TL-Script functions and its configuration (embedders, the in-process model of `tl-ai-index-onnx`)
are described in the article `search/index` of `tl-search`.

## Switching it on

Depend on `tl-ai-index` (it brings `tl-search`), choose the embedder of `SearchIndexService` with the
environment variable `tl_search_embedder` as the article describes (with `tl-ai-index-onnx` the in-process
embedder `onnx` is the default), and give an agent the tools `index.search` and `index.similar`.

The model files of the in-process embedder are in no jar. The application downloads them when it is
told to, never on its own: with the command *Download embedding model* on the page of the search index
in the administration, or, for unattended installations, at the start of the service with
`tl_search_model_download=true`. Each node of a cluster downloads into its own model directory
(`tl_search_model_dir`) unless the nodes share it. For a server without internet access, the section
"The model files" of the article `search/index` lists the files, their sources and checksums to install
by hand.

## The tools

`index.search(query, types?, filters?, mode?, limit?)` and `index.similar(id, ...)`:

1. Refused in a system context, where the engine allows every read.
2. Search as `searchIndex` / `searchSimilar` do, under the rights of the run: per hit the object, the
   attribute the matched text comes from and every attribute filtered by must be readable, and a page
   is never short while readable hits remain. Filters are given as `name=value`: an enumeration value by
   its name (`status=PLANNED`), a referenced object by its id, a truth value by `true` or `false`.
   Unlike the script functions, the tools answer 10 objects without `limit` and at most 50
   (`IndexTools.DEFAULT_LIMIT`, `IndexTools.MAX_LIMIT`): every hit costs the run the context of its
   passage.
3. Each hit names the object (its id for other tools), a brief description where its type has an
   `<agent-representation>` with one, the matched passage and where it is (the page of a document).
4. Each hit is registered on the run's reading list with the text shown, so the answer can cite and
   quote it.

## Tests

`mvn -pl com.top_logic.search,tl-ai-index test -DskipTests=false` - the index (recall, the hybrid query,
the embedder against a fake server, the chunker, the sync against an H2 knowledge base, the rights and
the bounded search) and the tools in a scripted agent run.

The real models are behind `-Dtl.ai.index.model.e2e=true` (`OnnxModelE2e`, skipped without it): 30
German sentences must find their English translation as nearest passage at least 28 times (both
models: 30 of 30), and a text's vector must not depend on its batch-mates.

```bash
mvn -pl tl-ai-index,tl-ai-index-onnx test -DskipTests=false -Dtest=TestOnnxEmbedder \
  -Dsurefire.failIfNoSpecifiedTests=false -Dtl.ai.index.model.e2e=true \
  -Dtl.ai.index.model.dir=$HOME/.cache/tl-ai-index-models/snowflake-arctic-embed-m-v2.0
```
