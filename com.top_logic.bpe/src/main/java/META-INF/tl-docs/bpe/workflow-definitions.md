---
description: Read before creating, importing, updating, copying, exporting, releasing or revoking workflow definitions (tl.bpe.bpml:Collaboration) from Java (BPMLDefinitions, StateTransition) or TL-Script (bpmlCreate, bpmlImport, bpmlUpdate, bpmlUpdateFromDiagram, bpmlCopy, bpmlExport, bpmlRelease, bpmlRevoke, bpmlCanRelease, bpmlCanRevoke, bpmlCanDelete).
order: 10
---

# Administrating workflow definitions

A workflow definition is a `tl.bpe.bpml:Collaboration` with its participants, processes, lanes, nodes and edges. `BPMLDefinitions` (`com.top_logic.bpe.bpml`) offers the operations of a workflow administration; the classic modeler's commands and the TL-Script functions of `BPMLFunctions` delegate to it.

## Transactions

No operation opens a transaction: an operation modifying the knowledge base runs in the transaction of its caller. A classic command handler opens one itself, a `.view.xml` calls the TL-Script functions inside a `<with-transaction>` of its action chain.

## Operations

| Java (`BPMLDefinitions`) | TL-Script | Effect |
|---|---|---|
| `createCollaboration(name)` | `bpmlCreate(name)` | new workflow from the default diagram (`default-diagram.bpmn.xml`: start event, two manual tasks, end event); the collaboration and its participants get the name |
| `importCollaboration(data)` | `bpmlImport(data)` | new workflow from a BPMN file; a workflow without a name is named after the file |
| `updateCollaboration(c, data, updateExtensions)` | `bpmlUpdate(c, data, updateExtensions: false)` | makes the workflow structurally equal to the file; elements keep their identity by their BPMN ID (`extId`); the application specific extensions (forms, actors, ...) are taken from the file only with `updateExtensions` |
| `updateFromDiagram(c, xml)` | `bpmlUpdateFromDiagram(c, xml)` | the same for the XML a bpmn-js editor serialized, keeping the extensions; adds the diagram namespace declarations the bpmn-js serializer may omit (`fixDiagramNamespaces`) |
| `copyCollaboration(c, name)` | `bpmlCopy(c, name)` | independent deep copy in state `Development` |
| `export(c, pretty)`, `exportXml(c, out, pretty)` | `bpmlExport(c, pretty: true)` | BPMN XML with extensions, as `BinaryData` named `<name>.bpml` (for a `<download>`) or written to a stream |
| `canDelete(c)`, `isInUse(c)` | `bpmlCanDelete(c)` | whether the workflow may be deleted: no process execution, running or finished, refers to it or to one of its processes; a workflow that was used is revoked instead |
| `release(c)`, `canRelease(c)` | `bpmlRelease(c)`, `bpmlCanRelease(c)` | `Development` or `Retired` to `Released` |
| `revoke(c)`, `canRevoke(c)` | `bpmlRevoke(c)`, `bpmlCanRevoke(c)` | `Released` to `Retired` |

The modifying TL-Script functions result in the workflow they created or changed. An invalid BPMN file and a refused state transition fail with a `TopLogicException` the user can read.

## The delay of a timer

The delay of a timer event (`tl.bpe.bpml:TimerEventDefinition#delayInMillis`) is exchanged as BPMN 2.0 defines it: `export` writes it as a `timeDuration` in the format of ISO 8601, and an import reads the `timeDuration` of any tool:

```xml
<bpmn:timerEventDefinition>
	<bpmn:timeDuration>P1DT12H</bpmn:timeDuration>
</bpmn:timerEventDefinition>
```

A duration consists of weeks, days, hours, minutes and seconds. A `timerEventDefinition` without a `timeDuration`, or with an empty one, is a timer without a delay. Any other time - a `timeDate`, a `timeCycle`, an expression such as `${delay}`, a duration in months or years, which have no fixed length - refuses the import with an error naming the event and the time.

The delay is an application specific extension like the actors and the rules: a diagram editor does not get it, `updateFromDiagram` keeps the delay of an existing event, and `updateCollaboration` replaces it only with `updateExtensions`.

## Updating from the own diagram or file

A workflow updated from its own unchanged diagram or export keeps all its elements and all their values, and an import of its export yields an equal workflow. For this, each stored value takes one of two ways:

- What BPMN defines is part of each XML, also of the one a diagram editor gets, and each update takes it over from there: names (with their line breaks), the type of a node, source and target of a flow, the `default` flow of a gateway, `cancelActivity` and `attachedToRef` of a boundary event, the kind of an event, `isExecutable` of a process, the lanes in their order, the annotations. A node belongs to the innermost lane that references it.
- Every other attribute of the model `tl.bpe.bpml` carries the annotation `<bpml-extension/>`. It is written to the `extensionElements` of a file only. **An attribute added to a workflow type without this annotation is lost with the next saved diagram.**

An element without a BPMN ID, i.e. the definition of an event, is identified by the element that contains it. An element of the workflow that has no counterpart in the diagram is deleted.

`WorkflowUpdateCheck` (test classes of `tl-bpe`) checks this for the workflow files of a directory, e.g. those an application ships.

A pool without a process (a "black box" pool, `Participant#process` is empty) stays one. Message flows connect pools, tasks and events, also with such a pool; a message sent to it starts nothing in the application.

An exported file and the XML for a diagram editor are valid according to the XML schema of BPMN 2.0. `TestExportSchema` in `tl-bpe-view` checks this with a workflow that contains each type of element.

## State transitions

The approval state is the attribute `state` of type `tl.bpe.bpml:ApprovalState`. `releaseTransition()` and `revokeTransition()` describe the two transitions as `StateTransition` (`com.top_logic.bpe.util`): a type, an enumeration attribute, the allowed source states and the target state. `isApplicable(obj)` tests a transition, `apply(obj)` performs it or refuses it. The classic `StateBasedHandler` of the modeler builds the same `StateTransition` from its configuration.

All workflows are ``all(`tl.bpe.bpml:Collaboration`)``; no function is needed for that.
