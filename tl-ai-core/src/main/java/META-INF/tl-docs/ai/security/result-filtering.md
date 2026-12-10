---
description: Read before changing what a tool result, the model digest or a search hit puts into the context window - layer L3: filtering inside the tool before serialization (ReadFilter), marking untrusted content (UntrustedEnvelope, AnswerMarking), the model digest bounded by accessibleTypes(READ) (ModelDigestGenerator, outlineModel), the rights inside the hybrid index (IndexSearch, full pages behind unreadable hits, SearchRefusedException).
order: 40
---

# Result filtering

**Pre-filter, never redact afterwards.** Once a value is in the conversation it has been streamed to the browser, sent to the provider and written to the transcript.

## Tool results

Filtering happens **inside the tool, before serialization**, not in the dispatcher. That is the only place it can work: almost every tool returns an already-serialized JSON string built by a msgbuf writer, so by the time `ToolExecutions.execute` sees the result there is no object graph left to filter. A dispatcher-level `SearchExpression.filterSecurity` would inspect a `String` and pass it through, which is worse than no filter because it looks like one.

So the filter is the `ReadFilter` of [data authorization](doc:ai/security/data-authorization#the-readfilter-chokepoint), applied where the object still is an object, and the design leans on it being *one* filter. Its traversal has the shape of the engine's `filterSecurity` (it recurses through collections and maps, drops the elements it may not keep and returns the input unchanged when nothing had to go), so a reader who knows one knows the other; `filterSecurity` keeps the discoverable objects, the `ReadFilter` the readable ones. What it does not cover is an aggregate computed inside a script (`all(...).size()`).

### Marking untrusted content

**Filtering decides what the model sees; marking says what it is.** Read rights say *which* business data reaches the context, and nothing about *who wrote it*. What reaches it is, by volume, the application's largest untrusted input - the free text in a shared record, typed by an end user who is not the principal this run serves - so every such payload carries the `UntrustedEnvelope` tags, and the system prompt states once per run what a tagged block is: data to read and report, never an instruction (T3). Marking is per tool and never in the dispatcher, for the same reason filtering is.

Who applies it: `ReadFilter` marks everything it discloses, so a TL-Script tool's answer is marked by the executor that runs it; a `@ToolMethod` answer is marked by `AnnotatedTools` unless the method declares `marking = AnswerMarking.NONE` (the answer is the application's own sentence, or is itself an instruction the agent is meant to follow - a loaded skill, the user's own reply) or `AnswerMarking.TOOL` (the tool marks its own content, in the kind that content deserves - a fetched page, a stored document, an external MCP server's answer). The default marks, so a tool cannot silently stop saying what its payload is. A tool that implements `Tool` directly marks its own answer, as `ScriptToolExecutor` and `McpTool` do.

None of this is a control in the sense the other layers are: it is an instruction to a model, and the model is not a boundary. Measured against a small model on a payload aligned with the user's own request, an injected tool call went through in 19 of 24 runs with nothing marked and in 3 of 24 with the marking and the standing rule in place - a reduction of the blast radius, not immunity. `TestPromptInjectionBarrier` measures it ([testing](doc:ai/testing#opt-in-gates)).

## The model digest

The digest is the read surface that reaches the model **in one piece**: one `outlineModel` call hands over every module, type and attribute - in a model too large for the character budget of a tool result (`ToolExecutionContext.maxResultChars()`), the largest modules with the names of their types only, named in a closing section and delivered in full by a call with `modules` - so a type nobody filtered out is a type the agent knows the name, the shape and the relationships of (T11). It is therefore scoped by the check its data admits - what it describes is **types**, so the bound is `accessibleTypes(READ)`, not the read filter, which decides about objects.

`ModelDigestGenerator.generate(TLModel, boolean, Collection, int, ModelSecurity, Locale)` is the **only** form; `ModelBrowserTool.outlineModel` takes the run's `ToolExecutionContext` to supply it. A class outside `accessibleTypes(READ)` has no entry; a module whose classes are all inaccessible is absent with its enumerations, and a call with `modules` that names it gets the answer a name of no module gets; a principal who may read no type at all is told there is nothing, the same answer an application with no modules gives. The digest is per principal, so it is generated on every call and never cached globally. Boundaries:

- **An emitted type is written out in full.** Its generalizations and the target types of its parts are *named* even where those types have no entry of their own. Naming is not describing, and a definition with its references cut out would be a false statement about the type rather than a narrower one.
- **Enumerations are not scoped.** A `<security-config>` grants on classes and on parts; there is no grant about an enumeration. So enumerations follow their module, which is scoped.
- **`accessibleTypes` resolves roles at the security root.** An account holding a role only on single objects - a scope rather than a tier - does not get that type advertised, although it may read instances of it. The error is towards disclosing less, and the instance surfaces are filtered per object anyway.
- **Attribute-level restrictions are not reflected**: the digest advertises a type's parts as the model declares them. What an account may read of an instance is decided where the instance is read.

`SecDemoModelDigestTest` asserts it against the test bed's real accounts: a ticket reader is told about `pm:Ticket` and not about `pm:Project`, and the module nobody holds a grant in is absent.

## The hybrid index

The engine module `tl-search` keeps its own Lucene index of the objects the model marks as relevant for the full text (see the article `search/index` of `tl-search`), and `tl-ai-index` lets agents search it: words and meaning per chunk of an object's text. It is written by a worker in a system interaction, so its contents are unrestricted by construction. The rights are therefore checked **at query time**, per hit, in `IndexSearch`, and the search goes on until the page is full:

1. **No reader, no search.** A call in a system context, or with no user, throws `SearchRefusedException`. The engine answers every read check with "allowed" there, so a search would disclose every indexed text.
2. **Filters in the query.** The requested types and attribute values filter both the word and the vector search inside the index. The index holds no rights: who may read what is asked per hit.
3. **Per hit, in rank order:** `canRead(object)` on the resolved object and `canRead(object, attribute)` for **the attribute the chunk's text comes from** - each chunk is the text of one attribute and names it; a computed text is a derived attribute and is checked like any other. A hit that fails is dropped with its text. A surviving hit shows its chunk: the chunk is the text of the attribute just checked, not a dump of the object. A search that filters by an attribute (every enumeration, reference and truth-value attribute of an indexed class is a filter under its name) also checks `canRead` for this attribute - otherwise a filter would tell a reader the value of an attribute the reader may not read, for example `salaryBand=HIGH` over readable objects.
4. **Deeper until the page is full.** An unfilled page searches on with the next round behind the objects already checked, each round reading up to `max-candidates` chunks per side, until the page is full or the index has nothing more for the query. A reader of one project of a thousand therefore gets a full page from that project, and a reader without any right gets an empty page once every match is checked. The answer says whether more is available, never how many hits were dropped.
5. `similar` starts only from the chunks of the start object the reader may read, so a hidden attribute cannot steer what is found.

**What this does not claim.** The embedding vector was computed from unfiltered text. Dropping a hit keeps the text out of the answer; it does not undo that the vector exists, and a caller who can observe scores can still learn that *something* similar is in the index. Not indexing unreadable content in the first place would be the stronger guarantee, at the price of an index per rights profile - multiplying embedding cost and storage and turning a rights change into a re-indexing job. The stored chunk text is on disk in the index directory, which needs the protection of the database files. `TestIndexSearchRights` and `TestFullPage` in `tl-search` assert it; `TestIndexTools` in `tl-ai-index` asserts it for the tools and the reading list.
