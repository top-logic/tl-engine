---
description: Read before writing a tool that reads or discloses model objects, when an agent sees too much or nothing, or when an agent run is to read less than its account - layer L2: the ModelSecurity facade over ModelAccessRights (canRead/canWrite/canCreate/accessibleTypes, ModelAccessRightsSecurity), the ReadFilter chokepoint, TidResolver and TidDiagnostics, why counts and object labels are not read-scoped (filterSecurity), which tools disclose what, restricting what a run reads (an operation in <security-config>, a SecurityContextFactory that narrows modelSecurity() with canPerform, the script tools denied, RunSecurityBinding.modelSecurity() for aiIndexSearch, aiIndexSimilar, vectorIndexSearch and AgentObjectFormat, the MCP resources) and its limits (TL-Script in a tool or written by an administrator computes with the rights of the account; A2A artifact sources and other Java code of the application can read with the access of the run through ToolContext.forCurrentUser()), and how tool RBAC on the security root and per-object rights combine.
order: 30
---

# Data authorization

## The `ModelSecurity` facade

Every tool reaches the model access rights through the context it receives:

```java
public interface ModelSecurity {

    boolean canRead(TLObject obj);
    boolean canRead(TLObject obj, TLStructuredTypePart attribute);
    boolean canWrite(TLObject obj);
    boolean canWrite(TLObject obj, TLStructuredTypePart attribute);
    boolean canDelete(TLObject obj);
    boolean canCreate(TLClass type, TLObject context);
    boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute);
    boolean canPerform(TLObject obj, BoundCommandGroup operation);   // custom business operations

    <T extends TLObject> List<T> filterReadable(Collection<T> objects);
    Set<TLClass> accessibleTypes(BoundCommandGroup operation);

    /** Throws ToolSecurityException instead of returning false. */
    void requireRead(TLObject obj);
    void requireWrite(TLObject obj);
}
```

- It is reached as `context.modelSecurity()` from the `ToolExecutionContext`, so tools need no plumbing of their own.
- It is bound to the run's `Person` at construction; there is no per-call `TLContext` read ([identity](doc:ai/security/identity)).
- It delegates straight to `ModelAccessRights.getInstance()` and adds **no policy of its own** - two places deciding "may this be read" is one place too many.
- `ToolSecurityException` carries a message safe to feed back to the model (it names the operation and the type, never the withheld value) and is mapped by the dispatcher to a denied tool result and a log record.

`ModelAccessRightsSecurity` implements it against the engine:

| Facade | Engine call |
|---|---|
| `canRead(obj)` | `isAllowed(person, obj, SimpleBoundCommandGroup.READ)` |
| `canRead(obj, attr)` | `isAllowed(person, obj, attr, SimpleBoundCommandGroup.READ)` |
| `canWrite(obj)` | `isAllowed(person, obj, SimpleBoundCommandGroup.WRITE)` |
| `canDelete(obj)` | `isAllowed(person, obj, SimpleBoundCommandGroup.DELETE)` |
| `canCreate(type, ctx)` | `isAllowedCreate(person, type, ctx)` |
| `canCreate(parent, attr)` | `isAllowedCreate(person, parent, attr)` |
| `canPerform(obj, group)` | `isAllowed(person, obj, group)` |
| `accessibleTypes(group)` | `getAccessibleTypes(person, group)` |
| `filterReadable(coll)` | `isReadAllowed(person, obj)` per element |

`filterReadable` iterates rather than calling `SearchExpression.filterSecurity(person, coll)`: that helper is `Object`-typed and shape-preserving, so a `Collection<T>` routed through it would need an unchecked cast, for no gain. There is no mode in which the facade answers `true` everywhere; `ModelSecurity.UNCHECKED` does, but no run of an account carries it: it is a test seam in the first place, and outside the tests the model security of the trusted internal calls that act for no account, for example a check of the configuration.

## The `ReadFilter` chokepoint

Every conversion of a `TLObject` into something a model sees goes through **one** class, `ReadFilter`, and an instance of it cannot exist without the `ModelSecurity` of the run being served (`ReadFilter.of(context)` refuses a call that has no agent run to name a principal). Tools do not write serializers of their own, because a serializer of its own is a check one can forget. Two shapes make the unsafe path absent rather than discouraged:

- **`TidResolver.resolve(String, ModelSecurity)` has no single-argument form.** It is the only place a model-supplied TID becomes a live object in `tl-ai-core`, so a tool cannot reach an object the run named without saying whose rights apply. An object the principal may not read is refused with the message of one that does not exist - "exists but hidden" is itself a disclosure.
- **`ExecutionResult.toJson(ReadFilter)` has no argument-less form.** The engine's `all()` leaves securing the result to the caller; this is where the agent framework does.

What `ReadFilter` enforces:

1. An unreadable object contributes **nothing** - no `_tid`, no `_type`, no `_display`, no attribute value - and is *omitted* from a collection rather than replaced by a placeholder, because a placeholder still discloses existence and count.
2. `attributesOf` respects **per-attribute** Read; an attribute the principal may not read is left out and the object still renders.
3. Filtering is recursive, through collections, map keys, map values, arrays and object-valued attributes. The traversal mirrors `SearchExpression.filterSecurity`, down to returning the input unchanged when nothing had to be removed.
4. A formatted text (an HTML attribute, also in several languages) keeps each object link with a copy of the label and the identity of its object. A link to an object the principal may not read becomes the placeholder of a masked element, as in the user interface, see [the rule for object links in a formatted text](doc:access-discover-spec#r11b---object-links-in-a-formatted-text-are-masked-elements).

**What a refused identifier is told.** "Invalid TID format" is true of every wrong identifier and helps with none of them, so `TidDiagnostics` classifies the string the model wrote and names the remedy: a uuid copied out of a read answer, an object pasted in its printed form, a type name no table has, an abstract table, an id the engine's parser rejects, or none of those. An application adds the one class the framework cannot know - the code its own users speak, `LEAD-014` - as a pattern and a sentence in the `<object-ids>` section of `AgentApplicationService`; a configured hint is tried first. The classification runs on the error path only and asks the type repository about the type name, never the database about the object. Every refusing branch of `resolve` calls the same method with the same string, so an object the principal may not read and an object that does not exist are refused with the same sentence, character for character (`TestTidResolverDiagnostics.testAHiddenObjectIsRefusedLikeAMissingOne`).

### What it does not claim: aggregates

A count computed inside TL-Script is a number by the time it arrives, and no read filter can tell which objects it counted. What bounds it is the **secured evaluation** of the script: a tool's script runs on behalf of the acting account, so `all(...)`, reference navigation and the inputs of the script deliver only the objects that account may *discover* - the engine's [Discover right](doc:access-discover-spec), implied by every right on an object or one of its attributes. An aggregate therefore counts discoverable objects and no other. `TestReadFilter` states the filter's own boundary as a test so it is not mistaken for an oversight, and `SecDemoReadFilterTest` asserts the bound against the test bed's accounts.

### What labels are

A **label** is not read-scoped by the filter either - and that is the engine's own position on what a label *is*:

```
TL-Script  toString($obj)   ->  ToString
           "" + $obj        ->  the same coercion
                            ->  SearchExpression.asString(value)
                            ->  (not a number, boolean or CharSequence)
                            ->  MetaLabelProvider.INSTANCE.getLabel(value)
                            ->  generic Java model access, NOT access-checked
                            ->  a String
```

Only TL-Script's **attribute** access (`AccessLike.lookupValue`) consults `ModelAccessRights` for the Read right; label rendering does not. What keeps a label from leaking is one step earlier: a secured script never *holds* an object the account may not discover, because every object source - `all`, references, `referers`, the inputs - delivers discoverable objects only. A label is therefore visible exactly where the object is, which is how the user interface shows a referenced object by its label and secures navigation into it. Two consequences:

- **A label is as visible as the object.** An account that may discover an object - because it holds *some* right on it or one of its attributes - sees its label, in a table, a tooltip, a selector and a coerced script value alike, even where it may not read a single attribute.
- **The modeller carries the obligation.** An application must not encode confidential information in the name of an object that accounts may discover without reading it. If a contract's *name* has to be secret, the secret belongs in an attribute with its own `<part>` grant - which *is* read-scoped - and the label must not repeat it.

A label discloses whatever the model's label provider renders. A type with a `name` attribute is labelled by its name; a type without one gets the generic *"Unnamed object of type Ticket"*, so coercing such objects discloses how many of them the account may discover and nothing else.

**The caller narrows further with `filterSecurity(...)`** - the engine's TL-Script function behind `SearchExpression.filterSecurity` - which applies the current user's *Read* permissions to a value, dropping the objects the user may discover but not read, recursively through collections and maps. Applied *before* the coercion, there is no object left to label:

```
filterSecurity(all(`pm:Project`)).map(p -> toString($p))   // the labels of the projects the user may read
all(`pm:Project`).map(p -> toString($p))                   // the labels of the projects the user may discover
```

The cheat sheet of the query language (`QueryLanguage`, which a failing query is answered with and which the skill `TL_writingDataChanges` carries) and that skill's security section say so. A script reaches a reader through `query` and `present`, which are in `data.read`: what it may count or label is bounded by the account's rights on the objects, not by the tool layer.

## What the tools disclose

| Tool | Disclosure |
|---|---|
| `InstanceBrowserTool.listInstances` | Filters the instance list through `readable(...)` **before** the count is taken and before the page is cut, so `totalCount` is the number of instances the user may see. An unfiltered `totalCount` leaks cardinality; a page cut before the filter leaks it through short pages. |
| `InstanceBrowserTool.getInstance` | Resolves the TID through the read check, then serializes only the attributes `canRead(obj, attr)` allows. The container is another object's identity and is disclosed only when that object is readable too. |
| `QueryTool.query`, `ChangeDataTool.changeData` | The result is disclosed through `ReadFilter`: an unreadable object is left out, so a script whose whole result is one hidden object reports `null`. `changeData`'s report of what changed names an attribute the principal may not read without its values, and an object it may not read without its label. Inside TL-Script the engine enforces the model access rights itself; `changeData` and its dry run refuse a system context. |
| `ScriptToolExecutor` (every TL-Script tool) | The result is disclosed as JSON through `ReadFilter.markedJson(...)`, every object in it as its identity. Object *arguments* are read-checked with the model access of the run when the arguments are bound to the declared parameters (`DeclaredParameters`, `AgentObjectFormat`), so a script body cannot be handed an object the run may not read. |
| `ViewDocumentTool.viewDocument` | Uses the resolver's check, so "no such object" and "not yours" are one answer. |
| `VectorIndexSearchTool`, `index.search` | Filtered per hit at query time, see [result filtering](doc:ai/security/result-filtering#the-vector-index). |
| The MCP resources `InstanceResource`, `TypeInstancesResource`, `<dynamic-resources>` | Read with the model access of the request - the security context that the tools of the endpoint get - and disclosed through the same filter: "not found" for an unreadable object, unreadable attributes left out, listings filtered before they are counted and paginated. |
| The TL-Script functions `aiIndexSearch`, `aiIndexSimilar`, `vectorIndexSearch` | In a run, they return only what the run may read (`RunSecurityBinding.modelSecurity()`); outside a run, what the account may read. |
| `ModelSearchTool.searchModel`, `ModelBrowserTool.listModules` / `listTypes` / `listTypeParts` / `listClassifiers`, `TypeAnalysisTool.*`, the MCP model-metadata resources | Disclose model *structure* - types, attributes, labels - not business data, so the read filter has nothing to filter. `outlineModel`, which hands over the whole model in one call, is bounded by `accessibleTypes(READ)` ([the model digest](doc:ai/security/result-filtering#the-model-digest)); these tools enumerate the same information a type at a time and are not bounded by it. |
| `ModelEditorTool.*`, `ModelAnnotationEditorTool.*` | Structural: gated by the `model.structure` group at L1, which is their only check - they ask no per-object model right. |
| `McpTool` (remote tools), `ScriptToolExecutor` | Declare no group, so they are denied until an administrator classifies them in `<tool-groups>`. |

## Restricting what a run reads

A run reads with the `modelSecurity()` of its `SecurityContext`. The shipped factory gives it the model access rights of the account. An application can make it narrower: a person reads every ticket, and an agent that acts for this person reads only some of them. The `SecurityContextFactory` on `AgentRuntimeService` ([approval decided from the call](doc:ai/security/administration#approval-decided-from-the-call)) builds the context of each run, and these read paths read with its model access:

| Read path | Where it gets the model access of the run |
|---|---|
| a tool | `ReadFilter.of(context)`, `context.modelSecurity()` |
| an object argument of a script tool or a page command (`AgentObjectFormat`) | the rights that the tool binds for the read; without them, `RunSecurityBinding.modelSecurity()` |
| the MCP resources `toplogic://instance/{tid}`, `toplogic://model/.../instances` and `<dynamic-resources>` | the security context that the tools of the endpoint get for the request (`ToolContext.forBackgroundRun`). The resource binds it while it computes its content (`RunSecurityBinding`), as a tool call does: in TL-Script of the resource - an agent representation, a derived attribute, the script of a `<dynamic-resources>` entry - `agentRef`, `agentRepresentation` and `aiIndexSearch` read with this context, and a run that the script starts with `aiCallTool` has the limits of the request |
| `aiIndexSearch`, `aiIndexSimilar`, `vectorIndexSearch` | in a run, the context that the engine binds to the thread of the run (`RunSecurityBinding.modelSecurity()`); outside a run, for example in a view, the rights of the account, as before |
| the subject of a run | `RunSecurity.contextFor` checks Read with the context the factory returns |

With the shipped factory, each of them reads exactly what the account may read. The paths that do not follow the access of the run are in [the limit of the factory](#the-limit-of-the-factory).

### The recipe

1. **An operation.** Declare an operation of the application on the types whose objects a run reads only with it, and grant it to the roles whose runs may read them. An operation is a command group of `CommandGroupRegistry` with the labels `commandGroup.<Name>` and `commandGroup.<Name>.tooltip` ([operations](doc:access-configuration#operations-which-operations-apply-to-a-type)). A type that does not declare it stays as it is. Grant the operation only to roles that already read the type: like every right on an object, the operation gives Discover on it, so a role that holds only the operation lets its members discover these objects - labels in references, options, `all(...)` - and a restriction of the runs widens what a person sees.

   ```xml
   <config service-class="com.top_logic.tool.boundsec.simple.CommandGroupRegistry">
       <instance class="com.top_logic.tool.boundsec.simple.CommandGroupRegistry">
           <group name="AgentRead" type="read"/>
       </instance>
   </config>
   <config service-class="com.top_logic.model.security.SecurityConfigurationService">
       <instance>
           <security-config>
               <class name="pm:Ticket">
                   <operations>
                       <operation name="AgentRead"/>
                   </operations>
                   <grant operation="AgentRead" roles="projectPartner, agentReader"/>
               </class>
           </security-config>
       </instance>
   </config>
   ```

2. **A factory that narrows `modelSecurity()` with `canPerform`.** Build the shipped context, and wrap its model access: an object of a type that declares the operation is read, changed and deleted only if the account may also perform the operation on it.

   ```java
   @Override
   public SecurityContext createSecurityContext(RunPrincipal run) {
       return new AgentReadContext(DefaultSecurityContextFactory.defaultContext(run), agentRead);
   }

   // AgentReadContext extends SecurityContextProxy: modelSecurity() answers the restricted access,
   // copy(SecurityContext) wraps the narrowed delegate again, so that the restriction survives
   // withBackgroundCeiling(). The restricted access asks in canRead, canWrite, canDelete,
   // canPerform and filterReadable, after the account's own answer:
   boolean reaches(TLObject obj) {
       return !ModelAccessRights.getInstance().getObjectOperations(obj).appliesTo(_operation)
           || _account.canPerform(obj, _operation);
   }
   ```

   Configure it with `<security-context class="..."/>` on `AgentRuntimeService`. `SecDemoAgentReadFactory` of `tl-ai-demo` is the complete class ([the test bed](doc:ai/security/test-bed#what-a-run-reads)).

3. **The script tools denied.** Deny the tools that compute with TL-Script to the roles whose runs read less than the account, see the limit below:

   ```xml
   <role name="ticketReader">
       <denies>
           <deny group="script"/>
           <deny tools="model-query.query, present.present"/>
       </denies>
   </role>
   ```

   `present.present` is in `interaction`, which every run gets implicitly; a `<deny>` still wins over it.

   A script tool of the application whose script reads a restricted type belongs in the same `<deny>`.

### The limit of the factory

The factory restricts what a run reads, not what a script of the run computes. These paths do not follow the access of the run:

- **TL-Script in a tool** - `query`, `present`, `changeData`, a script tool of the application - computes with the rights of the account: `all(...)`, references and attribute values deliver what the account may read. The factory sees only the result. The read filter removes from the result each object that the run may not read, but a value computed from such an object - a title, a count, a label, the data of a chart - is a text or a number by then. In the test bed, ``all(`pm:Ticket`).map(t -> $t.get(`pm:Ticket#title`))`` in a run of Cara answers the titles of the tickets of Alpha, which her run may not read (row R7). Step 3 denies these tools.
- **TL-Script that an administrator wrote** and that a run executes: the facts of an agent, the `prompt-expression` and `subject-expression` of a scheduled `AgentTask`, the script of a `<dynamic-resources>` entry, a derived attribute. It computes with the rights of the account, and a role cannot deny it. Its result reaches the run as the administrator wrote it; a value that is not an object is not filtered.
- **A2A artifacts.** `GET /a2a-artifacts` and the tool `fetchArtifact` ask the `A2AArtifactSource` of the application in the `TLContext` of the account. The engine ships no source, so the engine itself reads no object there; a source is Java code of the application, see the next item.
- **Java code of the application** - its own TL-Script function, an `A2AArtifactSource`, an MCP resource that builds `new ModelAccessRightsSecurity(caller)` - reads with what it builds. In a run, `ToolContext.forCurrentUser()` answers the context of the run, so ``ReadFilter.of(ToolContext.forCurrentUser())`` reads with the access of the run, as a tool does. Outside a run, the same call asks the factory for a new run of the account (`RunEntryPoint.SCRIPT`) and fails without an account. An MCP resource of the application runs its handler with `McpCallerContext.inRequestContext(readFilter -> ...)`: it reads with the access of the request, and TL-Script in it runs as in a tool call of the request.

## How the two layers combine

```
        ┌───────────── L1 RBAC: may this PERSON use this TOOL? ─────────────┐
        │  role grants tool  AND  agent grants tool  AND  mode allows mode  │
        └───────────────────────────────┬───────────────────────────────────┘
                                        │ pass
        ┌───────────────────────────────▼───────────────────────────────────┐
        │  L2: may this PERSON perform this OPERATION on THIS OBJECT?       │
        │  ModelAccessRights.isAllowed(person, instance, commandGroup)      │
        │  = type/module/attribute grant  AND  role held on the instance    │
        └───────────────────────────────┬───────────────────────────────────┘
                                        │ pass, per object
        ┌───────────────────────────────▼───────────────────────────────────┐
        │  L3 pre-filter results                                            │
        └───────────────────────────────────────────────────────────────────┘
```

**The two layers ask about the same role at different objects, and that is what makes one role name do both jobs.** L1 reads roles **on the security root**, because a tool call has no object yet when the gate runs; L2 reads them **on the object being touched**. So a role has to be assigned *twice* to be useful: once on the root, by a `<singleton-rule>` - the *tier*; and once on business objects, by a role rule derived from the data - the *scope*.

Worked example: a clerk holding the role `SalesAssistantUser` asks "list all customers and raise their credit limit". `SalesAssistantUser` is assigned by two rules: a `<singleton-rule>` on `SecurityStructure#ROOT` for the members of the group `salesAssistants`, and a `<rule type="reference">` that derives it on each `Customer` of the clerk's own region.

1. **L1** - the clerk holds `SalesAssistantUser` on the security root through the tier rule, and the policy grants that role `data.read`. `listInstances` passes. `changeData` is in `script` (privileged, not granted) - denied, and the model is told so.
2. **L2** - `listInstances` calls `readable(...)`. `ModelAccessRights` finds the Read grant of `Customer` for `SalesAssistantUser` and evaluates the role *per instance*: through the scope rule the clerk holds it on their own region's customers only. Result: their region's customers.
3. **L3** - the filtered list is serialized; `totalCount` reports the filtered count.

**The scope assignment alone is not enough.** A role held only on regional customers is invisible to L1, which looks at the root and nowhere else, so step 1 would deny `listInstances` and step 2 would never run. The tier assignment makes L1 pass; the scope assignment makes L2 narrow. Neither substitutes for the other, and `use-default-security-parent` must stay `false`, or the tier assignment swallows the scope one. The [worked example](doc:ai/security/role-model-worked-example) builds exactly this, in full.

The clerk sees their customers and a clear denial for the write. Neither layer alone gets this right: RBAC alone would return every customer; per-object rights alone would let the clerk run arbitrary TL-Script and merely fail per object, leaking type structure and cardinality in the process.

At boot, `AiToolAccessService` warns about a `<tool-access>` role that no role rule can produce on the security root (`AccessManager.canHaveRole`), and about a role granted `data.read` or `data.write` that appears in no Read, Write or Create grant of `<security-config>` - an account with read tools that see nothing. These are warnings, not errors: a direct runtime assignment can still arrive, and model rights can come from a `<part>` grant or an annotation the check does not read.
