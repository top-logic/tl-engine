---
description: Read before changing the object tools updateObject / createObject / deleteObject (ObjectEditTool, group data.write) or reasoning about what they check - read check through TidResolver, a reference target with the Discover check, canWrite per attribute, canCreate for every created part, canDelete over the composition subtree and DeleteChecker, model constraints, isAllowedInitial for initial values, a file given by the id of the object that carries it (limits of accepted-types and max-upload-size), the refusal to run in a system context, and the elements of a reference that the account may not discover (the placeholders of a read), which a call keeps.
order: 32
---

# Object tools

`updateObject`, `createObject` and `deleteObject` (`ObjectEditTool`, group `data.write`, mode `DATA_WRITE`) are the write path for one object the agent knows by its id. They are core tools of the entry-point agent, so they reach exactly the accounts whose roles hold `data.write` on the security root (L1), and the approval prompt of a `DATA_WRITE` tool comes on top. What they check below L1:

| Question | Where it is asked |
|---|---|
| May the account read the object it names? | `TidResolver.resolve` - an object it may not read is "not found", like one that does not exist |
| May a reference point to the object a value names? | `TidResolver.resolveDiscoverable` - a reference may point to every object the account may discover ([rule R7](doc:access-discover-spec#r7---setting-references)); one it may not discover is "not found", like one that does not exist |
| May the account use the file a value names? | `TidResolver.resolveFile` - the Read right on the object that carries the file and on its file attribute; an object it may not read, an expired one and one without a file are "not found", like one that does not exist. See [files as values](#files-as-values) |
| May it change this object, and **each** attribute in the call? | `canWrite(obj)` and `canWrite(obj, attr)` for every attribute, all before the first write; the refusal names the withheld attributes |
| May it create this type here? | `canCreate(type, container)`, and `canCreate(container, composition)` when the object is created inside another one - for **every** object a `createObject` call creates, the parts given in its `values` included |
| May it delete this object **and everything it contains**? | `canDelete` for the object and, by type, for every object of its composition subtree; then the engine's own `DeleteChecker` veto |
| Do the values satisfy the model? | the checks `ModelService` vetoes a commit with (mandatory, `TLSize`, `TLRange`, error-level `TLConstraints`), asked after the handlers of the model have reacted, on every object that the call and the handlers changed - for a new object with its parts once the whole tree exists, so a mandatory composition can be satisfied; a violation anywhere fails the call and rolls back the whole step (`ChangeRefused`, see [the agent loop](doc:ai/agent-loop)) |
| What does the answer show? | only attributes the account may read; a written attribute it may not read is reported as written, without its value |
| What does a new value replace? | only the value as the account reads it: the elements of a reference that it may not discover stay, see [below](#a-value-that-the-account-reads-only-in-part) |

**Every refusal happens before anything is written** (or after the call undid its own write), so it is reported as a failed tool call that the turn does not roll back - other permitted changes of the same turn survive. These checks are the security of the write: the turn commits what its tools wrote.

**Never with the security checks bypassed.** `ModelAccessRights` grants every right while the security checks of the thread are bypassed (`ThreadContext.isSecurityBypassed()`) - in a system context and within `ThreadContext.withoutSecurityChecks` -, whatever account the run names, and in a system context the knowledge base records the context's id as the author of the commit. So the tools refuse to run there, and without a user, instead of writing something nobody checked and nobody authored. In a chat the tools run in the user's sub-session, and the revision names the user (`SecDemoObjectEditTest` asserts the author). A scheduled `AgentTask` binds its configured account to its sub-session, so it acts - and is recorded - as that account, bounded by the `<background-allowlist>`.

## Days and points in time

An attribute that holds a day (`tl.core:Date` and every type that is displayed as a day) is written and answered as `yyyy-MM-dd`, as the reading tools write it, so a model can send the value back unchanged. The day does not depend on the time zone of the user. An attribute that holds a point in time is answered with its time and offset; a value without an offset is a time in the time zone of the user.

## A value that the account reads only in part

The read tools show each element of a reference that the account may discover with its identity, also when it may not read the element, and each other element as the placeholder `{"_hidden": true}`, which names nothing; `TidResolver` refuses the identifier of such an element. So a model can never send it back. `updateObject` therefore applies the new value to the value as the account reads it, and it never removes what the account does not see. What the account sees is decided by the Discover check of the run, as in `getInstance`; a security context factory can make it narrower than the rights of the person:

- **A multi-valued reference:** the list is the new value of the elements the account may discover. The tool removes such an element that the list does not have - also one the account may discover but not read - and it adds a new element. Each element that the account may not discover stays. In an ordered reference, the list gives the order of the discoverable elements, and each other element stays at its stored place.
- **A single-valued reference:** `null` does not remove a target that the account may not discover, because the account sees a placeholder there and no object it could name. A new target replaces it: the reference holds one target, and a refusal would tell the model that there is a target.
- **A reference that the account may write but not read:** the account sees none of its elements. For a multi-valued reference, each stored element stays, the tool adds the elements of the call, and the answer says so in one fixed sentence. For a single-valued reference, `null` clears it, and a new target replaces it.
- **Every other attribute** takes the new value as it is.

A call is a change only if it is different from the value that the account reads. If it is equal, the tool writes nothing and answers "No change". An attribute that the account may write but not read has no value that it reads, so each call that names this attribute is a change: "No change" would tell the model the stored value. The answer shows the old and the new value as the account reads them, so no count and no placeholder gives a sign of the other elements.

**A refusal of a constraint.** The constraints of an attribute (for example a maximum number of elements) and the veto of the commit check the stored value, with the elements that the account may not discover ([rule R10](doc:access-discover-spec#r10---writing-a-multi-valued-reference-replace-or-change)). A constraint holds for the whole value: a check of only the readable elements would let a call break it. So a refusal can tell the model that such elements exist, as a form tells the number of elements to a person who may read the attribute ([rule R11](doc:access-discover-spec#r11---form-fields-mask-undiscoverable-elements)). The message of a constraint is passed on only for an attribute that the account may read; a violation elsewhere, for example at an object that a handler changed, is reported without the object and without the message.

This is the rule of the rows of a composition table, which keep the parts that the user may not discover, and both use one implementation (`HiddenElements`): the rows with the `Discover` check of the user, the tool with the `Discover` check of the run.

To remove an element that the account may not discover, a person who sees it changes the value in a form, or a script replaces the whole value with `set`. `set` removes also the elements that the user may not discover ([rule R10](doc:access-discover-spec#r10---writing-a-multi-valued-reference-replace-or-change)).

## Files as values

A binary attribute takes the identifier of the object that carries the file - an `AgentFile` or a `GeneratedDocument`, see [files a user gives to the agent](doc:ai/extensibility#files-a-user-gives-to-the-agent). The content never passes through the model: a text or an object that holds it is refused, and the answer of a call describes the old and the new file by `name`, `contentType` and `size` only.

The attribute stores the file itself, not a link to the object. So the value stays when the `AgentFile` expires and is deleted.

The limits of an upload in a form apply:

- **The type:** `<accepted-types>` of the attribute, otherwise of its type, matched by the file name (`AcceptedTypesChecker`). The refusal names the allowed types.
- **The size:** `<max-upload-size>` of the attribute, otherwise of its type, and the application-wide `max-upload-size` of `UploadConfig`; the smaller one applies (`UploadSupport.effectiveMaxUploadSize`). The refusal names the limit. In a list, the limit applies to each file.

The same content with another name or content type is a change.

The attribute `file` of a `GeneratedDocument` cannot be set: it is made from the `source` of the document.

## Engine facts the tools inherit

- **A new object's attributes are checked as the create dialogs check them.** `isAllowed` allows every operation on an object that is not committed yet, because the roles that decide it are derived at commit time. The create dialogs of the React UI ask `ModelAccessRights.isAllowedInitial` instead, and so does `createObject`, per attribute it sets, once the object stands in its container (`ModelSecurity.canSetInitial`): a `<part>` Write grant restricts an initial value where the type has an access parent, decided on the committed object that parent leads to; for a type that decides by its own roles, the right to create the object covers its initial values, because those roles exist only once the object does. The agent never has more rights than the user has in the UI.
- **A part of a specialized type is asked as that type.** The composition check (`ModelSecurity.canCreate(parent, composition, type)`, engine `isAllowedCreate` with a type) asks CREATE for the type actually created, not for the composition's declared target type.
- **A part created with its container is checked by the container's creation.** For a part whose container is created by the same call, the engine answers the create question with yes: a context built in the current transaction has no computed roles yet, and its own creation was asked (`SecurityConfigurationService.isAllowedCreate`). Since the calls of a turn share one transaction, creating the tree in one call changes the number of approvals, not the answer.
- **Contained objects take their rights from their container** when the application configures the container as their access parent: deleting a session of an event is then writing the event. A `deleteObject` that also removes contained objects is therefore within the rights of an account that may write the container, exactly as the delete command of the UI is.
