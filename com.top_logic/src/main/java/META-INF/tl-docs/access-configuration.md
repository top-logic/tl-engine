---
description: Read before configuring or checking who may read, write, create or delete objects of a model type - grants in <security-config> (SecurityConfigurationService), attributes readable with Discover (discover-attributes), operation declarations (<operations>, implied-by), the internal / without-security marks, what a denied attribute read does in TL-Script (the ReadDenied abort, catch points of filter / map / try, `*****` in displays, restrictive conditions, rolled-back operations), access parents (also restricted to operations, `operations` of an access parent, Discover only through them with `discover="implied"`; several access parents with <any-of>, <referer>, a multi-valued <target> or a <script> yielding several objects; a custom AccessParentDefinition combining access parents), the Delete right a remove from a composition in the view layer needs (a remove in TL-Script keeps the part, the classic layout UI does not check it), role rules of the AccessManager, the role PersonalProfile (what a user may write on the own account tl.accounts:Person and contact Contacts:PersonContact, the write-locked account attributes, locking own attributes of an application), the access to historic versions of objects (history, anchors), the autoconf files (only the changes against the base configuration, as written by the service editor and the access definition editors) and the SecurityCoverageCheck.
order: 20
---

# Model based access configuration

How TopLogic decides whether a user may read, write, create or delete an object of a model type,
where that is configured, and how to check that the configuration is complete.

## The access check in one sentence

A user may perform an operation on an object if the user **holds** a role on that object that is
**granted** the operation on the object's type. Two independent definitions feed this check:

| Question | Answered by | Configured in |
|---|---|---|
| Which roles is the operation *granted* on the **type**? | grants (access rights) | `SecurityConfigurationService` |
| Which roles does the user *hold* on the **object**? | role sources: role rules, role parent rules, direct role assignments | `AccessManager` (`ElementAccessManager`) |

Both must be satisfied. A role parent inherits **roles**, never grants: a type with a role parent
rule but no grant is unreadable for every user except a technical admin, however many roles the
user inherits from the container.

A type that needs neither has an **access parent** instead: its objects delegate the decision,
grants and roles, to another object, or to several, any of which may allow the operation - the
*whole* decision, unless the access parent is restricted to some operations or names the object
itself as candidate, see [Access parent](#access-parent-delegating-the-decision). The rows of a
composition table, the comments of a ticket or the attachments of a comment typically get their
container as access parent (`<access-parent><container/></access-parent>`), so they need no grants
and no roles of their own. An access parent is always configured: a composition part without one
decides for itself like any other type. See
[Access parent](#access-parent-delegating-the-decision).

The check itself is `SecurityConfigurationService.isAllowed(Person, TLObject, BoundCommandGroup)`.
It applies to every persistent object, whatever its implementation class; a transient object (a
draft of a create dialog, a form object editing a persistent object) is not checked. Every
persistent wrapper can hold roles (`AbstractWrapper` is a `BoundObject`); a persistent object that
cannot (a plain knowledge item standing for itself) grants no role, so only the bypasses, the mark
`without-security` and an access parent give access to it.


1. Bypasses: code running with bypassed security checks (`ThreadContext.isSecurityBypassed()`), a
   system command group, and an administrator (`ThreadContext.isAdmin()`, the one check whether the
   current context has administrative rights: the person of the current context is an administrator)
   are allowed; a restricted user is denied operations outside the restricted set. The security checks are bypassed in a
   system context (`ThreadContext.inSystemContext(caller, job)`, no person) and within
   `ThreadContext.withoutSecurityChecks(job)`, which keeps the person of the current context, e.g. as
   author of the changes the job commits. `TLContextManager.inPersonContext(person, job)` runs a job
   for the given person with checked security; without a person, every access is denied. An object that is not yet committed is not checked (its
   roles are computed at commit time), unless a handler of the model created it in a transaction that
   conceals this (`KnowledgeBase.concealReactions()`). A check in a transaction with uncommitted changes decides in
   the committed state, see [Checks in a running transaction](#checks-in-a-running-transaction).
2. The decision for the person, object and operation is answered from the memo of the current
   interaction, if it was made before (see [Caching](#caching-of-decisions)).
3. A type marked `without-security` is not checked at all.
4. A type with an access parent asks the object the relation leads to, with the same operation, or
   with `Write` in place of `Create` and `Delete`; an operation
   [implying](#operations-which-operations-apply-to-a-type) the requested one on the type is asked
   as well. A relation leading to several objects (see
   [Several access parents](#several-access-parents-any-of-referer)) asks each of them until one
   allows the operation. With `operations` on the access parent, only the delegated operations
   (and delegated implying ones) are asked; if the parent does not allow them, the decision
   continues at step 5 with the roles on the object itself, as for the operations not delegated.
   The same holds for every operation when the access parent names the object itself as candidate
   (`<any-of><self/>...</any-of>`, see [The object itself as candidate](#the-object-itself-as-candidate-self)).
   The parent may delegate further. An object whose relation leads nowhere (no container, an empty
   reference) is denied the delegated operations (without `operations`: every operation), unless
   the own grants of the type imply them. The same holds where the chain of access parents runs in
   a cycle: the check that reaches itself again is denied, so an unrestricted type is denied
   altogether, while a restricted one is still decided by its own roles; another access parent of
   the object may still allow the operation.
5. The roles granted the operation, or an operation implying it, on the object's type are looked
   up (for a module singleton whose `<singleton>` entry names the operation, its own grants
   **replace** those of its type for this operation, see
   [Singleton rights](#singleton-rights-which-operations-a-singleton-decides)).
6. `AccessManager.hasRole(person, object, roles)` decides whether the user holds one of them on the
   object.
7. For an attribute value: the attribute rights in effect for the object's type and the attribute's
   name are looked up (see [Attribute rights](#attribute-rights-which-types-a-part-applies-to)). If
   they grant the operation, they **replace** the class grant for this attribute - the user must
   hold one of those roles, on the object or, for a delegating object, on the end of one of its
   chains of access parents (for an access parent restricted to operations: the chain is followed
   only while the requested operation is delegated); a grant without roles denies everyone. Without
   attribute-level grants the class-level decision stands.

Model elements (types, attributes, modules, the classifiers of an enumeration, all objects of
`tl.model`) are meta-data, not business objects: every user may discover and read them and the
values of their attributes, without a grant on `tl.model`, so a reflective script (the target type
of a reference, whether an attribute is multiple or composite) works for every user. This rule is applied
before the steps above; a deleted model element stays inaccessible. Modifying, creating and deleting a model element is checked like for any other
object, so no application needs a definition for `tl.model`.

`Discover` - every right on an object or one of its attributes implies the operation `Discover`, see [the Discover specification](doc:access-discover-spec).
How code and TL-Script ask for a decision (`ModelAccessRights`, `canRead`, ...) and which objects
are exempt from the check is described in [checking access in Java and TL-Script](doc:access-checks).
The classic layout UI does not check attribute rights; an application using model based security
with `Discover`-only roles must use the React view layer for such types.
On which object a view of the classic layout UI checks access (`securityObject`, `isSecurityMaster`)
is described in the article `access-layouts` of `tl-core-classic`.

## Grants: which roles may do what on a type

Grants live in the `SecurityConfigurationService` configuration (`<security-config>`). Each entry
names a model element and lists rules; the rules of all configuration layers (framework, modules,
application, in-app edits) are **appended**, so an application extends the framework's rights
instead of replacing them.

```xml
<config service-class="com.top_logic.model.security.SecurityConfigurationService">
	<instance>
		<security-config>
			<!-- An operation of the application, declared on the type it applies to. -->
			<class name="tl.demo.projectManagement:ProjectScope">
				<operations>
					<operation name="Show" implied-by="Read"/>
					<operation name="Approve"/>
				</operations>
				<grant operation="Approve" roles="demo.react.ProjectMember"/>
			</class>
			<!-- Grants on one class. -->
			<class name="tl.accounts:Person">
				<grant inherit="true" operation="Read" roles="PersonalProfile"/>
				<grant inherit="true" operation="Write" roles="PersonalProfile"/>
			</class>
			<!-- Baseline for every class of a module. -->
			<module name="tl.demo.projectManagement">
				<grant inherit="true" operation="Read" roles="demo.react.ProjectMember, demo.react.ProjectAdmin"/>
			</module>
			<!-- Grants on a module singleton, replacing the class grants of the operations it names. -->
			<singleton name="SecurityStructure#ROOT">
				<grant operation="Read" roles="Viewer"/>
			</singleton>
			<!-- Grants on the values of one attribute, replace the class grants for this attribute. -->
			<part name="tl.accounts:Person#password">
				<grant operation="Read" roles="Administrator"/>
			</part>
			<!-- Marks, see below. -->
			<class name="my.module:Cache" internal="true"/>
			<class name="my.module:PublicNotice" without-security="true"/>
			<!-- Access parents, see below: the container through any composition, the container
			     through one composition, the target of a reference, a computed parent, and no
			     delegation. Several access parents (<any-of>, <referer>) are shown further below. -->
			<class name="demo.tickets:Attachment">
				<access-parent><container/></access-parent>
			</class>
			<class name="demo.tickets:Comment">
				<access-parent><container reference="demo.tickets:Ticket#comments"/></access-parent>
			</class>
			<class name="demo.tickets:Reminder">
				<access-parent><target reference="demo.tickets:Reminder#ticket"/></access-parent>
			</class>
			<class name="demo.tickets:Task">
				<access-parent>
					<script expr="t -> $t.get(`demo.tickets:Task#milestone`).container()"/>
				</access-parent>
			</class>
			<class name="demo.tickets:Signature">
				<access-parent><self/></access-parent>
				<grant operation="Read" roles="Signer"/>
			</class>
		</security-config>
	</instance>
</config>
```

- `operation` is a command group id that applies to the type: one of the built-in operations
  `Read`, `Write`, `Create`, `Delete`, `Discover`, `Export`, or an operation declared for the type,
  see [Operations](#operations-which-operations-apply-to-a-type). The operation `Discover` is
  implied by every other right on the object or one of its attributes, so it is rarely granted on
  its own; see [the Discover specification](doc:access-discover-spec).
- `roles` is a comma separated list of role names (`InitialRolesManager` declares roles, see
  [describing a role](#describing-a-role)).
- `<grant>` adds roles, `<revoke>` takes them away again, in the order the rules appear. A
  `<revoke>` with `roles` removes these roles and leaves the operation restricted to the remaining
  ones (possibly none). A `<revoke>` without `roles` drops the operation's entry: on a `<class>` or
  `<module>` the operation is then granted to nobody (including what the module and the
  generalizations contributed), on a `<part>` the attribute is no longer restricted and the class
  decision applies. A later `<grant>` may grant the operation again.
- On a `<part>`, a `<revoke>` with `roles` needs a preceding `<grant>` of the operation on the same
  attribute, in the same or an underlying configuration layer; otherwise the start fails with a
  configuration error. Without such a grant the attribute is not restricted, and the class rights
  apply, so there are no roles to take away. To deny an operation on an attribute to all roles,
  write `<grant operation="Read" roles=""/>` on the `<part>`; to leave it to some roles only, name
  these roles in the `<grant>` of the `<part>`.
- `inherit="true"` passes the rule on to the specializations of the type. The rights of a type are
  computed as: what its generalizations pass on, plus the module rules of its module, plus its own
  rules. A module rule applies to every class of the module, also to specializations defined in
  the module, whatever its `inherit`; `inherit="true"` additionally passes it on to
  specializations defined in other modules.

### Attribute rights: which types a `<part>` applies to

A `<part name="T#a">` entry configures the rights of the attribute `a` for the type `T` and all
its specializations, no matter whether `T` defines the attribute, overrides it or only inherits it.
For an object, the **most specific** entry on the way from its type to its generalizations decides:

- An entry of the type itself wins.
- Otherwise the entries the generalizations pass on count, and an entry of a type is dropped when
  an entry of one of its specializations is passed on as well.
- An entry replaces the entries of the generalizations for **all** operations: an entry of `T#a`
  granting only `Read` leaves `Write` on `a` of `T` to the class rights, even if a generalization
  restricts `Write`.
- A generalization without an entry for the attribute adds nothing.
- If two independent generalizations pass on entries with **different** rights and the type has no
  entry of its own, the start fails with a configuration error. Entries with equal rights are no
  conflict. An entry of the type itself resolves the conflict.

Example with the type `Named` defining `name`, its specialization `Foo` overriding `name`, and its
specializations `Bar` and `Bar`'s specialization `Sub` inheriting `name` unchanged:

```xml
<part name="my.module:Named#name">
	<grant operation="Write" roles="Editor"/>
</part>
<part name="my.module:Foo#name">
	<grant operation="Read" roles="Keeper"/>
</part>
<part name="my.module:Sub#name">
	<grant operation="Read" roles="Keeper"/>
</part>
```

- `name` of a `Bar` is read by the class rights of `Bar` and written by `Editor` only.
- `name` of a `Foo` is read by `Keeper` only and written by the class rights of `Foo`, since the
  entry of `Foo` replaces that of `Named`.
- `name` of a `Sub` (and of its specializations) behaves like that of a `Foo`, while `Bar` and the
  other specializations of `Bar` keep the rights of `Named`.

The check of an object uses its type: TL-Script `` $bar.get(`my.module:Named#name`) `` sees the rights
of `Bar`, `` $foo.get(`my.module:Named#name`) `` those of `Foo`. A question without an object names the
type explicitly with `ModelAccessRights.getAllowedRoles(TLClass, TLStructuredTypePart, ...)` and
`hasGrant(TLClass, TLStructuredTypePart, ...)`. The variants without a type refer to the owner of
the given attribute, except that `hasGrant(TLStructuredTypePart, ...)` is conservative: it is true as
soon as the owner or any of its specializations has an attribute right for the attribute's name, so
that a decision taken without a type never skips the check a specialization needs.

The "Access rights…" dialog of a type shows and edits the attribute rights in effect for that type
and stores a change as an entry of that type. When the type has no entry of its own for the
attribute yet, the dialog creates it with the rights the type inherits, so that an edit changes
nothing but the grant edited.

A custom operation can also authorize a configured TL-Script function as a whole, see
[privileged TL-Script functions](doc:access-privileged-scripts). The UI units of the React view
layer (navigation items, tabs, sections, tiles) name the operation they check and the object they
check it on with `<access-control>` and are decided by these grants as well (article
`view-layer/access-control` of the module `com.top_logic.layout.view`). The operation `Administration` of the
engine's administration views is declared on the security root (`<singleton
name="SecurityStructure#ROOT">`) and granted there.

### Singleton rights: which operations a `<singleton>` decides

A `<singleton name="...">` entry grants operations on one module singleton. It replaces the grants
of the singleton's type **per operation**, like an attribute right does for an attribute:

- An operation the entry names in a `<grant>` or `<revoke>` is decided by the entry alone. The
  grants of the type for this operation do not apply to the singleton. A `<revoke>` without roles
  denies the operation to everyone on the singleton.
- Every other operation is decided by the grants of the singleton's type (with its module and
  inherited grants), as for any other object of the type.
- `Discover` on the singleton is held by every role holding an operation on it, and by the rights on
  the attributes and compositions of its type.
- An operation granted on the singleton implies the operations declared `implied-by` it, as on a
  type.

```xml
<singleton name="SecurityStructure#ROOT">
	<grant operation="Read" roles="Viewer"/>
	<grant operation="Administration" roles="Administrator"/>
</singleton>
<class name="SecurityStructure:Root">
	<operations>
		<operation name="MyOperation"/>
	</operations>
	<grant operation="Read" roles="Guest"/>
	<grant operation="MyOperation" roles="Administrator"/>
</class>
```

On `SecurityStructure#ROOT`, `Read` is granted to `Viewer` only (the singleton entry names it),
`Administration` to `Administrator`, and `MyOperation` to `Administrator` by the class grant (the
singleton entry does not name it). An entry with `<operations>` only, like the one of the engine
declaring `Administration`, decides nothing: the singleton is decided by the grants of its type.

The coverage check counts the rights of a singleton for its type: a type whose singleton is granted
`Read` (or another operation) is not reported as having no read grant, and an operation the
singleton grants is not reported as ungranted.

### A denied read in TL-Script

A secured TL-Script that reads an attribute the user may not read gets no value, not even the empty
value: the evaluation is aborted with the message "You do not have the right to read this value."
The access - and everything computed from it - is undefined, not empty. So
`` $x.get(`my.module:Named#name`) == null `` is not `true` for a denied `name`, and neither are
`isEmpty()` or a negation; `and` / `or` evaluate from left to right and stop as soon as the result
is known, so a denied operand that is not reached does no harm.

| Where the denied read happens | Result |
|---|---|
| predicate of `filter` | the element is dropped |
| function of `map`, `flatMap`, key function of `groupBy`, key or value function of `indexBy` | the element is dropped |
| mapping function of `groupBy` (applied to a whole group) | not caught, the abort propagates |
| attribute access on a list (`` $list.get(`my.module:Named#name`) ``) | the element is dropped |
| `try(...)` | its catch function is called with the message |
| `{...}` part of an HTML template | the placeholder `*****` |
| `foreach`, `set`, `new`, other side effects | not caught, the abort propagates |

Where the script does not catch the abort, the engine reacts by the use of the script: a display
(label, tooltip, template text, a script column of a table of a view) shows `*****`, a script column
of a table of the classic user interface shows an empty cell; a channel of a view (the `init` of a
`<channel>`, the `expr` of a `<derived-channel>`) holds no value; the rows of a table or list, the
options of a select and the children of a tree node of a view are empty; a condition
(executability, visibility, `accept`, ...) takes the restrictive outcome (not executable, hidden,
`false`); an operation is aborted and its changes are rolled back. For a command started in the
user interface, the user sees the message above; a REST request (OpenAPI server) is answered with
status 403 and the message. A part of a view whose building is aborted nevertheless shows the
message in place of its contents. Scripts that represent or identify an object are computed without
the rights of the user and never abort: the label, icon and color the model computes for an object
(`LabelProviderByExpression`, `IconProviderByExpression`, `ColorByExpression`, and a script
implementing `LabelProvider`, `IconProvider` or `ValueColorProvider` directly), the name, label,
heading role and heading class of a dynamic column of a view, and the personalization key of a
dashboard. Scripts that style a row, a cell or an element of a view by its data - `cell-class`,
`cell-role`, `row-class` and `row-role` of a table, `css-class` and `role` of a displayed object,
`CellClassProviderByExpression` - are part of the display of that data and run with the rights of
the user, like the cell value and its tooltip: a cell colored red because a budget is exceeded would
otherwise reveal the budget to a user who may not read it. Where such a script reads a denied value,
the row or cell gets no class or role. A script that should treat a denied attribute as empty checks the right
explicitly: `` if($x.canReadAttribute(`my.module:Named#name`), $x.get(`my.module:Named#name`), null) ``.

An object being edited in a form is read like the object it stands for: the values are those of the
form, the right is the one on the edited object. So a script of a form - an options expression, a
`dynamic-visibility`, a column of a table being edited - gets no value the user may not read on the
stored object, and `canReadAttribute(...)` answers accordingly. The attributes of an object being
created can be read.

Java code executing a secured script through a `QueryExecutor` receives the abort as the
`RuntimeException` `ReadDenied` (module `tl-model-search`): a display catches it and shows
`*****`, a condition catches it and answers `false`, any other caller lets it propagate to the
central error handling. A secured filter on a value attribute of the filtered object is still
compiled into the database query; every database hit is evaluated in memory once more, so the
result equals that of the interpreted evaluation. The check of the single hits is only omitted when
the rights of the user are the same on all of them, see [queries with equal rights on all
hits](doc:access-checks#queries-with-equal-rights-on-all-hits).

### Discover attributes: what `Discover` makes readable

An object a user may only discover shows its label, but none of its attributes (see
[the Discover right](doc:access-discover-spec)). Where a user must tell the objects apart by more
than their label - e.g. in an option list that shows the objects to choose from as a table - the
class entry names the attributes that `Discover` makes readable:

```xml
<class name="my.module:Product" discover-attributes="name,number">
	<grant inherit="true" operation="Read" roles="Editor"/>
	<grant inherit="true" operation="Discover" roles="Buyer"/>
</class>
```

A `Buyer` sees `name` and `number` of a `Product` it may discover, but no other attribute.

- Only reading is extended. Writing a discover attribute still requires `Write`.
- An attribute with a read grant of its own (`<part>` entry granting `Read`) is decided by that grant,
  not by the discover attributes.
- When a discover attribute is a reference, a target the user may not discover is still filtered
  (TL-Script, tables) or masked (form fields).
- The setting applies to the class and its specializations. A specialization with a setting of its own
  replaces it; an empty setting (`discover-attributes=""`) withdraws all discover attributes. A class
  entry without the setting keeps the setting of the generalizations.
- If two independent generalizations pass on different settings and the type has none of its own, the
  start fails with a configuration error.
- An attribute name the class does not have is a configuration error. The editor of the access rights
  offers the attributes of the class to choose from.
- A module entry has no discover attributes: configure them on a common generalization instead.

The question without an object is `ModelAccessRights.getDiscoverAttributes(TLClass)`. In the
"Access rights…" dialog of a type, the `Read` cell of a discover attribute without a read grant of its
own says that the attribute is readable with `Discover`.

### Operations: which operations apply to a type

An operation is a command group with a global name: `Approve` on a project and `Approve` on a
device is the same operation, the grants on the two types decide separately. Only an operation
that **applies** to a type may be granted on it:

- The built-in operations `Read`, `Write`, `Create`, `Delete`, `Discover` and `Export` apply to
  every type without a declaration (`ApplicableOperations.BUILT_IN`).
- Any other operation applies where an `<operation name="..."/>` entry in the `<operations>` of a
  `<class>`, `<module>` or `<singleton>` entry declares it. A class declaration applies to the
  class and all its specializations, a module declaration to every class of the module and their
  specializations, a singleton declaration to that singleton object (in addition to the operations
  of its type).
- The declarations of all configuration layers are appended, like the grants.
- The operation must be a command group of the `CommandGroupRegistry` and needs labels
  `commandGroup.<Name>` and `commandGroup.<Name>.tooltip` in a resource bundle of the application.
  The tooltip is one sentence telling an administrator what a role granted the operation may do:
  the administration shows it at the operation.
- A type with an access parent may declare operations, too (it has no grants of its own for the
  delegated operations): a custom operation on such a type, if delegated, is checked as the same
  operation on the parent, so it must apply to the parent type as well, unless it is implied by an
  operation the parent has.

**`implied-by="X"`**: whoever holds the operation `X` on an object also holds the declared
operation on it. This generalizes "every right implies `Discover`": an application that grants
nothing beyond the model rights declares `<operation name="Show" implied-by="Read"/>`, and a
later explicit `<grant operation="Show" .../>` changes no view. Implications are transitive
(`Inspect` implied by `Show`, `Show` implied by `Read`: a reader holds `Inspect`); several
declarations of the same operation add their implying operations. The implied roles count
everywhere a grant counts: `isAllowed`, `getAllowedRoles(TLClass, BoundCommandGroup)`,
`getAccessibleTypes`, the checks on a singleton and the coverage check. For a type with an access
parent, the implying operation is checked on the parent (with `operations`: only if it is delegated).

**Configuration errors**, reported when the service starts:

- a `<grant>` or `<revoke>` of an operation that does not apply to the type of the entry (for a
  `<module>` entry: neither built-in nor declared for the module; for a `<part>` entry: not applying
  to the owner of the attribute; for a `<singleton>` entry: not applying to the singleton),
- an `implied-by` naming an operation that does not apply where the declaration is made,
- `implied-by` declarations forming a cycle (also one combining class and module declarations),
- a declaration of a built-in operation, and an operation or `implied-by` naming a command group
  that does not exist.

In Java, `ModelAccessRights.getOperations(TLClass)` (and `getObjectOperations(TLObject)`, which
includes the declarations of a singleton) returns the `ApplicableOperations` of a type:
`appliesTo(operation)`, `getOperations()`, `getImpliedBy(operation)` (declared) and
`getImplying(operation)` (transitive). `ModelAccessRights.appliesTo(TLClass, BoundCommandGroup)` is
the short form.

### The two marks

`<class>` and `<module>` entries carry two boolean marks. They exclude each other: a configuration
setting both on one entry is rejected at startup (constraint `NotBothTrue`), the in-app editor drops
the one mark when the other is set, and the access rights dialog refuses to save both.

- **`without-security="true"`** — the type is not access controlled: every user may access its
  objects and attribute values and may create such objects; only a restricted user stays excluded.
  Specializations inherit the mark; on a module it covers every class of the module.
  **Warning:** the mark is dangerous — every user may read, modify, create and delete such objects,
  whatever roles they hold. Use it only as a temporary measure (e.g. right after an upgrade) until
  the type's grants and roles are configured properly; a type only the application code touches is
  `internal`, not `without-security`.
- **`internal="true"`** — the type is used by the application code alone and never accessed on
  behalf of a user. The access check is *not* changed (a user asking for such an object is denied,
  since no role is granted), but the coverage check does not report the missing definition.
  Specializations inherit the mark; on a module it covers every class of the module.

The engine sets these marks for its own types in `com.top_logic.element/…/ElementConf.config.xml`:
the modules `tl.changelog` and `tl.imagegallery` are `internal` (maintained by the engine's own
code; for the change log see the section "Access rights" of the article `change-log` of
`com.top_logic.element`), the class `tl.core:Revision` is `without-security` (commit metadata readable by everyone; a
revision cannot hold roles). The attribute `author` of a revision is the exception: the authors of
all commits would form an activity profile of every person, so that only an administrator reads the
author of every revision, every other person only the own one. The engine decides this rule itself; an application
cannot change it by grants.

### Access parent: delegating the decision

A `<class>` entry with an `<access-parent>` element other than `<self/>` makes the type
delegate to its **access parent**, the object whose access definition decides. The marks
`internal` and `without-security` contradict an access parent and are rejected at startup and by
the editor. Unless the access parent is restricted to some operations (see below) or names the
object itself as candidate (see [The object itself as candidate](#the-object-itself-as-candidate-self)),
the type has no grants and no roles of its own: grants of the type for an operation the access
parent decides alone take no effect. They are no error, since a module may ship the grants and an
application the access parent in the entry merged from both; they are reported as a warning at
startup ("... decides the operations ... alone, the grants of the type for them are ignored"), by
the editor, and as finding "ignored grant" of the [coverage check](#checking-that-the-definition-is-complete-the-coverage-check):

- Read, Write and Export on the object are Read, Write and Export on the parent.
- Create and Delete of the object are **Write** on the parent, since a part is created or deleted
  by editing the whole. Creating an object of such a type in a context requires Write on that
  context; creating one without a context (the transient-then-copy pattern of the view layer) is
  not restricted, since the object is inaccessible until it is put into a container, which is a
  write of the container. A `<referer>` never decides the creation, and with several access
  parents only a container candidate does, see
  [Several access parents](#several-access-parents-any-of-referer).
- The parent may delegate further; the chain is followed at runtime. An object whose relation
  leads nowhere is denied the delegated operations (without `operations`: every operation), unless
  the own grants of the type imply them. A chain running in a cycle is logged as an error (as info
  where the access parent has several candidates): the check reaching itself again is denied, so an
  unrestricted type is denied altogether, while a restricted one is still decided by its own roles.
- Attribute-level `<part>` grants on the type are checked against the roles the user holds at the
  end of the chain (for an access parent restricted to operations: at the object deciding the
  requested operation, the object itself where the operation is not delegated; for several access
  parents: at the end of any of the chains).
- A historic object (one of an earlier revision) is checked with its access parents in that
  revision: its container, the targets of its references and the objects referring to it are those
  of the revision, not the current ones.
- Specializations inherit the setting unless they have one of their own.

The `<access-parent>` element holds exactly one definition of the relation. The kind of relation is
stated explicitly, the reference only names the way. There is no guessing from the shape of the
reference, so a to-one composition a type both owns and is held in (`Node#detail : Node`) is
unambiguous:

| `<access-parent>` content | Access parent |
|---|---|
| (no `<access-parent>` element) | inherited from the generalizations, else none: the type decides for itself, a composition part as well |
| `<container/>` | the container, whichever composition holds the object (`TLObject.tContainer()`) |
| `<container reference="..."/>` with a composition holding the type | the container, only when it holds the object through that composition (navigated backwards) |
| `<target reference="..."/>` with a reference of the type (mandatory) | the objects the reference points to (navigated forwards), each of a multi-valued reference |
| `<referer reference="..."/>` with a reference pointing to the type | the objects pointing to the object through the reference (navigated backwards), any cardinality |
| `<script expr="..."/>` | the objects a TL-Script function computes, see below |
| `<any-of>` with several of the above | the access parents of all candidates, see [Several access parents](#several-access-parents-any-of-referer) |
| `<self/>` | none: the type decides through its own grants and roles; as candidate of `<any-of>`, the type decides beside the other candidates, see [The object itself as candidate](#the-object-itself-as-candidate-self) |

A reference not fitting the definition (a composition not holding the type for `container`, a
foreign reference for `target`, a reference whose target type does not fit the type for `referer`)
and an empty `<access-parent/>` are configuration errors.

**Delegating only some operations (`operations`).** The building blocks `<container>`, `<target>`,
`<referer>` and `<script>` take an optional attribute `operations="Read,Write,..."`
(comma-separated, the operation names of the grants). Without it everything is delegated as
described above. With it the access parent decides only the listed operations; the type decides
all others itself:

- The list is literal: **Create** and **Delete** are delegated only if listed, `Write` does not bring
  them along. **Discover** is delegated whenever any operation is delegated, unless
  `discover="implied"` is set, see below.
- The names are the operations on the delegating object. The mapping of Create and Delete to Write
  on the parent happens afterwards.
- An operation `Y` is allowed through the parent if `Y` is delegated and the parent allows `Y`, or
  if a delegated operation `X` implies `Y`
  (see [operations](#operations-which-operations-apply-to-a-type)) and the parent allows `X`, also
  when `Y` itself is not delegated. Conversely, an operation `X` that is not delegated may imply a
  delegated `Y`: holding `X` by a grant of the type on the object itself allows `Y` as well.
- The operations that are not delegated fall back to the grants of the type itself, checked with
  the roles the user holds on the object itself (assignments, role rules, role parents). Without a
  grant the operation is denied.
- Grants of the type for an operation it delegates take no effect and are reported as ignored
  (see above), whether the type declares them itself or inherits them with `inherit="true"` from a
  generalization. Grants it receives from the entry of a module only take no effect either, but
  are not reported: a module grants to all of its types, the delegating ones included. To leave the operation to the
  access parent without a warning, revoke them (`<revoke operation="Read"/>`, also for a delegated
  operation); to let them decide beside the access parent, name the object itself as candidate.
- Unknown or inapplicable operation names are configuration errors. `operations` is not allowed on
  `<self/>`, on `<any-of>` nor on `<access-parent>` itself.
- At runtime, the role holder (the object whose roles decide, see step 7 above), the explanation of
  the effective access and the type-level checks (commands, view elements) work per operation.
- In the tooling, the grants editor shows grant columns only for the operations the type decides
  itself, and the coverage check treats the built-in operations of such a type like those of a
  self-deciding type and reports declared operations that are neither delegated nor granted.

Example: an entry of a catalog is readable by everybody who may read the catalog, but writing it is
a right of its own, granted to a role the user holds on the entry itself:

```xml
<class name="my.module:Entry">
	<access-parent>
		<target reference="my.module:Entry#catalog" operations="Read"/>
	</access-parent>
	<grant operation="Write" roles="Editor"/>
</class>
```

Read and Discover of an entry follow the catalog; Write is allowed to holders of `Editor` on the
entry. A Read grant on `my.module:Entry` would be ignored and reported.

**Discover only through the delegated operations (`discover="implied"`).** By default a restricted
building block delegates Discover together with its operations, and the access parent is asked for
Discover: whoever may discover the access parent - by a `Discover` grant, a helper role or a
`<referer>` of its own - discovers every object below it, labels included. Where a role shall see
the container, but of the objects below it only a subset decided elsewhere, the building block
takes `discover="implied"` (default `discover="delegated"`):

```xml
<class name="my.module:Document">
	<access-parent>
		<any-of>
			<container operations="Read,Write,Create,Delete" discover="implied"/>
			<referer reference="my.module:ShareScope#documents" operations="Read"/>
		</any-of>
	</access-parent>
</class>
```

- Discover is then not delegated as an operation of its own. Through the building block, the
  object is discoverable only for a user the access parent allows one of the listed operations
  (each mapped as usual, Create and Delete to Write): every right on an object implies Discover.
  Discover on the access parent alone no longer makes the object discoverable.
- In an `<any-of>`, Discover stays delegated as long as another candidate delegates it (the
  `<referer>` above); only that candidate is asked for Discover itself, the candidate with
  `discover="implied"` through its listed operations. A partner holding only Discover on the folder
  and Read on a `ShareScope` discovers exactly the documents the scope holds.
- Where no candidate delegates Discover, the grants of the type decide it as well, checked with the
  roles on the object itself; a `Discover` grant of the type is then no longer ignored.
- `discover="implied"` requires `operations`, which must not list `Discover`; both are configuration
  errors otherwise.

**Upgrading from `TL_8.0.0-alpha9`.** The attributes `access-parent="..."` and `access-reference="..."`
of a `<class>` entry are gone and rejected at startup: `access-parent="container"` becomes
`<access-parent><container/></access-parent>`, `access-parent="container" access-reference="X"`
becomes `<access-parent><container reference="X"/></access-parent>`, `access-parent="target"
access-reference="X"` becomes `<access-parent><target reference="X"/></access-parent>`,
`access-parent="self"` becomes `<access-parent><self/></access-parent>`, and `access-parent="auto"`
is dropped. Check the `WEB-INF/autoconf/com.top_logic.model.security.SecurityConfigurationService.config.xml`
of the application, too: the access rights dialog of the coverage view writes there.

**Upgrading: no implicit container for composition parts (#30641).** A composition part without a
role rule, a role parent rule, a mark and an `<access-parent>` setting no longer delegates to its
container implicitly. Before the update, the "Access parent" column of the coverage view shows
"Container (default)" for each such type; give each of them (or a common generalization)
`<access-parent><container/></access-parent>`. After the update, a type left out is reported as "no
role source" and its objects are inaccessible to everybody but the technical admin.

**Computed access parent (TL-Script).** Where none of the fixed relations fits - several steps, a
backward navigation over a reference that is no composition, a multi-valued or derived attribute -
a TL-Script function computes the access parent (`ScriptAccessParent`, module `tl-model-search`):

- The function receives the object and yields its access parents: one object, or a collection of
  objects, each of them an access parent of its own (allowed as soon as one of them allows the
  operation, see [Several access parents](#several-access-parents-any-of-referer)).
- `null` or an empty collection: no access parent, so nobody but the technical admin may access
  the object (with `operations`: the grants of the type decide). Not logged. A `null` inside a
  collection is ignored.
- A value that is no object or an object without access control of its own (one that cannot hold
  roles, a transient object for instance) is skipped and logged as an error; the other objects
  remain access parents. Following an object nobody decides access for would open the object to
  every user.
- Only committed objects count: an object created in the running transaction is skipped without a
  verdict, since whoever creates it sets it up without any check on the object it would open. An
  object whose type is `without-security` is not access controlled and opens the object to
  everybody.
- A failure of the function denies access and is logged as an error.
- The function is evaluated without access checks: it can navigate through objects the user may
  not read, and it does not recurse into the check it is part of.
- The function is evaluated once per object and interaction (request), whichever operations and
  persons are checked; a `<referer>` searches the referring objects once as well
  (`AccessParentMemo`). A new commit, uncommitted changes of the running transaction, or an object
  not committed yet let it be evaluated again. A function must therefore depend on the object
  only, never on the current user or the time.
- A check that depends on no concrete object (the commands of a type) counts a type with a
  computed access parent as accessible, since the types of its parents are unknown; the check of
  each object follows the function.
- The coverage view shows such a type as delegated, with the script text in the access parent
  column.

**Composition parts.** A type held in a composition has no access parent unless one is configured
for it or for one of its generalizations. A composition part following its container states this
with `<container/>`; configured on a common generalization (an interface, too), it covers all of its
specializations. Without it, the type decides for itself: without a role rule or a role parent
rule, no user can hold a role on its objects, and the coverage check reports it as "no role
source", naming the compositions holding it.

- Whether a type has an access parent depends on the `<security-config>` alone. A role rule or a
  role parent rule of the `AccessManager` never switches an access parent on or off; applying to a
  type with an access parent delegating every operation, it has no effect, and the coverage check
  reports it as shadowed.
- `<self/>` stops a specialization from inheriting the access parent of its generalization.

In Java, `ModelAccessRights.getAccessParent(TLClass)` returns the relation in effect as an
`AccessParentFunction` (`ContainerRelation` - any or one composition -,
`TargetRelation`, `RefererRelation`, `ScriptAccessParent`, `AnyOfRelation`, wrapped in a
`RestrictedRelation` where `operations` restricts it; `null` for a type deciding for itself).
`AccessParentFunction.resolveAll(object, operation)` yields the access parents deciding an
operation, `ModelAccessRights.getRoleHolders(object, operation)` the objects at the ends of their
chains, whose roles decide. The configured side is an `AccessParentDefinition`, resolved once per
type at startup; an application can add its own implementation with a tag name of its own, see
[Combining access parents in an application](#combining-access-parents-in-an-application).

### Several access parents (`<any-of>`, `<referer>`)

An object may have several access parents: the objects referring to it, the targets of a
multi-valued reference, the objects a script yields, or the access parents of several building
blocks combined with `<any-of>`. Each access parent gives a verdict of its own, and the operation
is allowed **as soon as one of them allows it**.

Example: a contact is readable by everybody who may read a document naming it as author or
reviewer, or who may read a task it is assigned to. Write and everything else stay with the grants
of the contact itself:

```xml
<class name="my.module:Contact">
	<access-parent>
		<any-of>
			<referer reference="my.module:Document#author" operations="Read"/>
			<referer reference="my.module:Document#reviewers" operations="Read"/>
			<referer reference="my.module:Task#assignee" operations="Read"/>
		</any-of>
	</access-parent>
	<grant operation="Write" roles="ContactEditor"/>
</class>
```

Example: a part keeps every right of the folder holding it, and is additionally readable by
everybody who may read a document relating it:

```xml
<class name="my.module:Part">
	<access-parent>
		<any-of>
			<container/>
			<referer reference="my.module:Document#relatedParts" operations="Read"/>
		</any-of>
	</access-parent>
</class>
```

A reader of such a document reads the part, but may neither write nor delete it; the owner of the
folder may do everything with it.

- **`<referer reference="T#r"/>`**: the access parents are the objects holding the object in the
  reference `r`, navigated backwards (`TLObject.tReferers`); `r` may have any cardinality. Its
  owner `T` is the type of the access parents; the target type of `r` must fit the configured type,
  which is checked when the configuration is loaded.
- **`<target reference="..."/>`** of a multi-valued reference: every object the reference points to
  is an access parent of its own.
- **`<any-of>`** holds the building blocks (`<container>`, `<target>`, `<referer>`, `<script>`) as
  its candidates; the access parents of the object are those of all candidates. A building block
  directly in `<access-parent>` behaves like a single candidate (also for Create, see below). A
  nested `<any-of>` adds its candidates, an `<any-of>` with a single candidate is that candidate.
  An empty `<any-of>` and `operations` on `<any-of>` are configuration errors; each candidate
  restricts its own operations. `<self/>` is a candidate as well, see
  [The object itself as candidate](#the-object-itself-as-candidate-self).
- **A candidate not delegating an operation abstains** for it. An operation delegated by no
  candidate is decided by the grants of the type itself, as for a single restricted access parent.
  Discover is delegated by a candidate delegating any operation, unless the candidate sets
  `discover="implied"`, see [Access parent](#access-parent-delegating-the-decision).
- **No access parent, no verdict.** An object for which no candidate yields an access parent (no
  referring object, an empty reference) has no verdict from the parents: as with a single access
  parent, the grants of the type decide where a restricted candidate leaves them room (the contact
  above, read by nobody but through a document or task), otherwise the operation is denied.
- **Only committed, access controlled objects count.** An object referring to the object, or
  yielded by a script, that was created in the running transaction gives no verdict: whoever
  creates it sets it up without a check on the object it refers to, so it could otherwise open any
  object. A referring object that cannot hold roles gives no verdict either; it is skipped and
  logged as an error, like such an object yielded by a script. Only a referring object whose type
  is `without-security` opens the object to everybody, since every user may access it.
- **Create and initial values.** Nothing refers to an object being created, so only the candidates
  leading to the container (`<container>`) decide whether it may be created and which initial
  attribute values may be set (Write on the container, as described above). An `<any-of>` without
  a container candidate delegating Create does not delegate Create at all, and neither does a
  `<referer>` directly in `<access-parent>`: the grants of the type itself decide it, checked with
  the roles on the context the object is created in, and such a `Create` grant is allowed even
  though every other operation is delegated. `Create` in the `operations` of a `<referer>` is a
  configuration error. Where no container candidate delegates the operation of an attribute grant
  (an `<any-of>` of only `<referer>`, `<target>` or `<script>` candidates, a `<referer>` alone, or
  a `<container>` candidate restricted to other operations), a draft being created (a transient
  object, whose access parents are found by `resolveDraft`) has no access parent for it yet: it is
  free-standing, and the attribute grant does not restrict its initial values
  (`isAllowedInitial`). A persistent object created in the running transaction, not committed yet,
  is checked on the access parents all its candidates already yield (`resolveAll`), e.g. a target
  it already points to; it is free-standing only where they yield none. The grant applies as soon
  as the object exists and its access parents are found.
- **Cycles.** Access parents referring to each other (two nodes pointing to each other with `next`)
  form a cycle. The path that reaches a check under way again is denied, while another candidate
  may still allow the operation. A denial computed while such a cycle was hit is stored in the
  [memo of the interaction](#caching-of-decisions) only provisionally, until the check under way is
  decided: if it is allowed, the provisional denials are discarded, so the object closing the cycle
  is decided anew when it is checked on its own. The cycle is logged once per object and check,
  as info where the access parent has several candidates (a matter of the data), as an error
  otherwise.
- **Role holders and explanation.** `getRoleHolders` yields the ends of all chains, each deciding
  the operation for itself. The explanation of the effective access (React admin hub) lists every
  object deciding an operation; a user may perform it when holding an admitting role on one of
  them.
- **Type level.** A check that depends on no concrete object (the commands of a type, the
  accessible types) counts a type with several candidates as accessible as soon as one of the
  parent types of one candidate is; a container candidate leads to the types owning a composition
  of the type, a script candidate to unknown types, which count as accessible. This is a pre-filter:
  the check of each object decides.
- **Tooling.** In the access rights dialog, the reference options of the building blocks work
  inside `<any-of>` as well. The grants editor shows grant columns for the operations no candidate
  delegates (and `Create` where no container candidate delegates it); the coverage view names every
  candidate in the access parent column, separated by semicolons.

### The object itself as candidate (`<self/>`)

`<self/>` as candidate of `<any-of>` lets the type decide by its own grants and the roles users
hold on its objects, **beside** its access parents: an operation is allowed when the grants of the
type allow it on the object itself, or when one of the access parents deciding it allows it. A
candidate restricted to some operations abstains for the others, which are decided by the grants
of the type alone, as before.

Example: a module ships Read and Write on its chat sessions for the role of their owner. An
application lets every user who may read the subject of a session read the session as well, without
taking the rights away from the owner and without a role rule of its own:

```xml
<class name="tl.ai.execution:AgentSession">
	<access-parent>
		<any-of>
			<self/>
			<target reference="tl.ai.execution:AgentSession#subject" operations="Read"/>
		</any-of>
	</access-parent>
</class>
```

Read is allowed to the owner (the shipped grants) or to a reader of the subject; Write stays with
the owner. A session without subject is decided by the grants of the type alone, it does not
become inaccessible.

- `<self/>` is resolved by `<any-of>` only; inside a combinator of an application it is a
  configuration error. An `<any-of>` naming nothing but `<self/>` is the type deciding for itself.
- The roles held on the object itself are checked directly, not by a decision on the object, so the
  candidate closes no cycle.
- The object is a role holder of every operation beside the ends of the chains of its access
  parents (`getRoleHolders`), attribute grants are checked on it as well, and Create is allowed by
  Write on the container or by the own `Create` grants of the type, checked on the context.
- No grant of the type is ignored, so the warning of ignored grants does not apply. Role rules of
  the type take effect and are not reported as shadowed.
- In the tooling, the grants editor shows grant columns for every operation, setting such an access
  parent in the access rights dialog keeps the grants of the type, and the explanation of the
  effective access and the coverage view describe the type as deciding itself and through its
  access parents.

### Combining access parents in an application

`<any-of>` combines its candidates by OR. An application needing another combination (all of
several access parents, for instance) adds an `AccessParentDefinition` of its own with a tag name
of its own, like any custom access parent definition:

- Its configuration holds the building blocks as a list of
  `PolymorphicConfiguration<? extends AccessParentDefinition>`, and extends `ConfigPart` (as
  `AnyOfAccessParent.Config` does), so that the building blocks inside it offer their reference
  options in the access rights dialog.
- It overrides `resolveWith(context, type, candidates)` and resolves each building block through
  the given `CandidateResolver`, which applies the `operations` of the building block as well.
- The resulting `AccessParentFunction` overrides `allows(object, operation, check)`, which combines
  the verdicts: `check.test(parent, operation)` checks the operation on one access parent.

The contract of `allows`, on which caching, cycle handling and the type level rely:

1. `resolveAll(object, operation)` yields at least every object `allows` may pass to the check.
2. `allows` returns `true` only when the check returned `true` for at least one of these objects.
3. The decision is monotonic: a check returning `true` for more objects never turns an allowed
   operation into a denied one. (A check closing a cycle answers `false` provisionally; allowed
   decisions computed meanwhile are stored.)

A combinator that is not an OR returns `false` from `isDisjunctive()`. The users holding an
admitting role on one of the role holders are then a superset of the users the combinator admits,
and the explanation of the effective access says so. `delegates(operation)` tells which
operations the combinator decides; `delegatesAll()` tells whether it decides every operation, so
that the type has no grants of its own (`includesSelf()` tells whether the object itself decides
beside the access parents, as the candidate `<self/>` of `<any-of>` does). By default this is the
case unless `getOperations()`
lists the delegated operations: a combinator of restricted building blocks that does not override
`delegatesAll()` decides every operation, denying those no building block delegates, and the grants
the type inherits do not apply. `getParentTypes(type)` returns the union of the parent types of
the building blocks, `null` where they are not known statically.

### Removing a part from a composition

To take a part out of a composition does not delete the part. The part stays without container,
and it can be added to another composition, also of another object: a move is a remove followed by
an add. This needs only the `Write` right on the composition. The TL-Script functions `set` and
`remove` and `<persist-transient>` into a single-valued composition take a part out in this way.

The view layer deletes the part that the user removes from a composition. This delete needs the
`Delete` right on the part, as `delete()` does, in addition to the `Write` right on the
composition. The check runs before the save changes anything: the save of a form, of a
`<attribute-table>` and of a row-editing `<table>` or `<tree-table>` with `on-remove="DELETE"`
(also for the parts removed in the dialogs that edit the compositions of the rows, at any depth),
and the delete of rows in a row-editing `<table>` without a form, which deletes them at once.
A refusal has the message of `delete()`, and nothing changes. For a part the user may not discover
(a dialog sees only the parts the user may discover), the refusal names only the container and the
composition, not the part. A row-editing `<table>` or `<tree-table>` with
`on-remove="DELETE"` deletes each removed row, so it asks the `Delete` right also for a row that is
no part of a composition.

- A part with an access parent (such as `<container/>`) needs `Write` on its parent for `Delete`,
  see above. A user who writes the container and the composition removes its parts.
- A part type that decides for itself (`<self/>`, or a role rule of its own) needs a `Delete`
  grant for each role that removes such parts in the view layer. The rule "a member adds, only
  an owner removes" is configuration: grant `Create` to the member and the owner, and `Delete` to
  the owner only.
- A part that is deleted with another removed part is not checked on its own, as a delete checks
  only the deleted object.

The view layer does not offer the remove of a row the user may not delete: a table shows no delete
button for it and does not execute *Delete selected* while it is selected
(`RowSetTableControl#isRemovable(Object)`).

The classic layout UI does not check this `Delete` right: its composition field deletes a removed
part with the `Write` right on the composition alone, as it does not apply the model based
security throughout (see the note on attribute rights above). An application that relies on the
`Delete` right of parts must use the view layer for such compositions.

### Caching of decisions

Every decision of `isAllowed` is memoized per interaction (request) in an `AccessDecisionCache`
stored on the `InteractionContext`, keyed by person, object and operation. A composition table of
two hundred rows that all delegate to one container costs one real check of the container. The
memo is replaced when the knowledge base has a newer revision than the one it was created for, so
a command that commits and then renders does not reuse decisions from before its change; outside
an interaction a memo serves a single check and its delegations. Uncommitted changes of the running
transaction do not invalidate the memo, since every decision is made in the committed state, see
[Checks in a running transaction](#checks-in-a-running-transaction). The memo also detects cycles: a
decision is marked while it is being computed, and a chain of access parents that reaches the mark
again is denied. A denial computed while a mark was reached relies on the decision marked being a
denial: it is kept provisionally, answers further checks reaching it, and becomes final when the
decision marked is denied, or is discarded when that decision is allowed. Allowed decisions are
always stored. So even a dense graph of access parents referring to each other (every node
pointing to every other one) is decided with each object checked a few times, not once per path
through the graph. The attribute checks, the initial values, the role holders and the admitting
roles follow the chains of access parents the same way.

### Checks in a running transaction

The roles a person holds are computed when a transaction commits. A check in a transaction with
uncommitted changes therefore decides in the committed state: the access parents and the role
parents of a committed object are navigated as they were committed, and the roles come from the
committed role assignments. A command that moves an object under another access parent or role
parent, or sets the reference a role rule follows, sees the effect of the change on access only
after the commit; until then, the object is decided as before the change. A rolled back change
never counts.

Two things are settled in the state of the transaction before:

- An object deleted in the running transaction is accessible for nobody.
- An object created in the running transaction is not checked (it has no roles yet). For the
  initial attribute values of such an object, its access parents are followed in the state of the
  transaction up to the first committed object; from there on, the check decides in the committed
  state.

The same holds for `AccessManager.hasRole` on a committed object, which the checks of the classic
UI use.

## Role sources: which roles a user holds on an object

Roles on an object come from three sources, all collected by `ElementAccessManager.getRoles`:

1. **Direct assignments** — a `BoundedRole` assigned to a person or group on a specific object
   (`getLocalAndGlobalAndGroupRoles`). This is data, not a definition: it says nothing about the
   next object that is created.
2. **Role rules** — computed roles, configured in `<role-rules>` of the `AccessManager`.
3. **Role parent rules** — the object inherits every role the user holds on its role parents,
   configured in `<security-parents>` of the `AccessManager` (the tag keeps its historical name;
   the concept is called *role parent* since it passes on roles, not the access decision — that is
   the access parent above). Parents are collected transitively, so a sub-project reaches the
   project through its parent project. The Java API keeps the historical name as well
   (`BoundObject.getSecurityParents()`).

```xml
<config service-class="com.top_logic.tool.boundsec.manager.AccessManager">
	<instance>
		<role-rules>
			<rules>
				<!-- Every member of the group "users" holds AccountReader on every account. -->
				<rule id="AccountsReadableByUsers" inherit="true"
					meta-element="tl.accounts:Person" role="demo.react.AccountReader">
					<group-with-name name="users"/>
				</rule>
				<!-- Identity rule without a path: the account itself is the role holder, so a
				     user holds PersonalProfile on exactly their own account. -->
				<rule id="PersonalProfileForPerson" inherit="true"
					meta-element="tl.accounts:Person" role="PersonalProfile"/>
			</rules>
		</role-rules>
		<security-parents>
			<rules>
				<!-- A sub-project inherits the roles of the project containing it, on top of the
				     roles its own rules deliver: the rule navigates the composition
				     Project#subProjects backwards. -->
				<rule id="SubProject_roleParent" inherit="true" meta-element="demo.projects:SubProject">
					<step attribute="demo.projects:Project#subProjects" inverse="true"/>
				</rule>
			</rules>
		</security-parents>
	</instance>
</config>
```

- `meta-element` is the type the rule applies to, `inherit="true"` extends it to specializations.
- A rule's `<step attribute="…" inverse="true|false"/>` elements form the navigation path from the
  object to the role holder (role rule) or to the role parent: `inverse="false"` follows the
  attribute value, `inverse="true"` the objects referencing the object through the attribute.
  `inverse="true"` needs a reference that can be navigated backwards, see
  `TLReference.supportsReferers()` (the TL-Script function `referersSupported()`). A step over a
  reference with `<fallback-storage>` navigates its value in force in both directions: the explicit
  value, or the fallback value where no explicit value is set. The rule is recomputed when the
  storage attribute or the fallback attribute changes; a computed fallback attribute does not report
  its changes and is rejected in a rule path like a computed reference.
- The engine ships the role parent rule `FolderForDocument`: a `tl.folder:Document` inherits the
  roles of the folder owning it, navigating `tl.folder:WebFolder#ownedContent` backwards (the
  inverse reference is `tl.folder:Document#folder`). A folder merely linking the document passes
  on nothing.
- Several role parent rules for one type (or a path reaching several objects) give an object
  several role parents; the user holds the roles of all of them, collected transitively with a
  guard against cycles.
- A role parent is the right choice where the type has grants of its own on top of the inherited
  roles (a sub-project with its own roles). Where the type has nothing of its own, an access parent
  is simpler and cheaper.
- A role parent rule has **no operation filter**: it passes on roles, and the grants of the type
  itself decide which operations those roles give. To treat roles of different sources differently,
  derive distinct roles with role rules of type `inheritance` and grant them separately. (Delegating
  selected operations to another object is what `operations` of an access parent does.)
- A role rule of type `inheritance` (`source-role`, `source-meta-element`) derives the role from a
  role the user holds on the object the path leads to; a rule of type `reference` derives it from
  a relation to a group.

### Describing a role

A role is declared by its name in the `<roles>` of the `InitialRolesManager`. What the role is for
and where it is held is told by its description, a text in every language of the application given
in the declaration of the role (`RoleConfig.getDescription()`):

```xml
<config service-class="com.top_logic.base.services.InitialRolesManager">
	<instance>
		<roles>
			<role name="myapp.Operator">
				<description>
					<en>Operates the application: opens the administration and calls the functions reading its configuration. The members of the group "operators" hold this role on the security root.</en>
					<de>Betreibt die Anwendung: öffnet die Administration und ruft die Funktionen auf, die ihre Konfiguration lesen. Die Mitglieder der Gruppe "operators" haben diese Rolle auf der Sicherheitswurzel.</de>
				</description>
			</role>
		</roles>
	</instance>
</config>
```

The description of a role is the value of its attribute `tl.accounts:Role#description`, an
internationalized text (`tl.model.i18n:I18NString`), and nothing else: `InitialRolesManager` writes
the declared description into it when it creates the role, and an administrator edits it per
language in *Administration → Access control → Roles* from then on. A role that already exists
keeps its description when the application starts
(`InitialRolesManager.replacesDescriptionOfExistingRole`).

The administration shows the description as the tooltip of the role wherever a role is displayed
(`BoundedRole.getDescription()`, the tooltip of `BoundedRoleResourceProvider`), in the language of
the user; `BoundedRole.getDescriptionKey()` delivers the text in all languages.
`TestRoleDescriptions` of `com.top_logic` fails for a declared role whose declaration lacks the
description in one of the languages; an application runs it from its test suite with a class whose
`suite()` method returns `TestRoleDescriptions.suite(<that class>)`.

### Roles held on the security root

The security root is never a role parent implicitly: an object whose type has no role parent rule
has no role parent at all. For the roles held on the root to reach the objects of a type, a role
parent rule must name it explicitly via `<singleton module="SecurityStructure"/>`, either on a
common base type with `inherit="true"` or per type. The `<singleton>` step yields a singleton of a
module, independent of the object: `module` names the module, `singleton-name` the singleton
(default `ROOT`). A rule may combine it with other rules of the type:

```xml
<security-parents>
	<rules>
		<rule id="Task_milestone" meta-element="myapp:Task">
			<step attribute="myapp:Task#milestone" inverse="false"/>
		</rule>
		<rule id="Task_root" meta-element="myapp:Task">
			<singleton module="SecurityStructure"/>
		</rule>
	</rules>
</security-parents>
```

The engine ships such rules for the account types `tl.accounts:Group` and `tl.accounts:Address`
(`tl.accounts.config.xml`) and for the units and currencies, `tl.units:AbstractUnit` with
`inherit="true"` (`tl.units.config.xml`). The grants are the application's: for its users to read
the currencies, it grants `Read` on the module `tl.units` to a role they hold on the security root.

### The role `PersonalProfile`: the own account and contact

Every user holds the role `PersonalProfile` on exactly two objects: the own account
(`tl.accounts:Person`, identity rule `PersonalProfileForPerson`) and, with the module
`com.top_logic.contact`, the own contact (`Contacts:PersonContact`, rule `PersonalProfileForContact`
navigating `tl.accounts:Person#contact` backwards). The engine grants the role `Read` and `Write` on
both types, so a user reads and edits the own profile without any further configuration.

On the account, `Write` covers the settings of the user: `tl.accounts:Person#language`, `#country`,
`#timezone`, and `#mfaSecret` (setting up and resetting the multi-factor authentication). The
attributes that decide who the user is and what the user may do are locked: for each of them a
`<part>` entry grants `Write` to no role, which replaces the class grant for the attribute (see
[Attribute rights](#attribute-rights-which-types-a-part-applies-to)). Only administrators, who
bypass the check, write them:

| Attribute of `tl.accounts:Person` | Locked in |
|---|---|
| `name`, `authDeviceID`, `locked`, `restrictedUser`, `mfaRequirement`, `representativeGroup`, `unusedNotified`, `admin` | `tl.accounts.config.xml` (`com.top_logic.element`) |
| `contact` | `personalProfileContactSecurity.config.xml` (`com.top_logic.contact`) |

The reference `contact` is locked because role rules typically navigate through contacts: a user
who could point the own account to the contact of another user would hold that user's roles.

An application with a role for user management gives that role the write right on a locked
attribute with a `<part>` entry of its own. The entry is appended to the engine's entry for the
attribute, so it adds the role and leaves the attribute locked for everybody else:

```xml
<config service-class="com.top_logic.model.security.SecurityConfigurationService">
	<instance>
		<security-config>
			<part name="tl.accounts:Person#locked">
				<grant operation="Write" roles="my.app.UserAdmin"/>
			</part>
		</security-config>
	</instance>
</config>
```

A `Write` grant for such a role on the class `tl.accounts:Person` alone does not reach a locked
attribute, since the attribute rights decide it.

Creating an account is decided the same way: the initial values of a new object are checked
against the attribute rights, so a role that creates accounts needs the write right on the locked
attributes the create dialog fills, at least `name`. The demo application `tl-demo` grants its role
`SecurityStructure.superuser` the locked attributes its user management edits
(`com.top_logic.model.security.SecurityConfigurationService.config.xml`).

The lock list covers the attributes the engine defines. An application that adds attributes to
`tl.accounts:Person` or `Contacts:PersonContact` which role rules or other permissions depend on
(e.g. a reference a role rule navigates) locks them the same way, optionally naming the roles that
may write - otherwise the owner of the account or contact changes them through the class grant of
`PersonalProfile`:

```xml
<part name="Contacts:PersonContact#myDepartment">
	<grant operation="Write"/>
</part>
```

### Historic versions of objects

A historic version of an object (e.g. `inRevision`, the value of a historic reference) is checked
like a current object, but each rule decides in which data its path is navigated. The attribute
`history` of a role rule or role parent rule selects it; the complete definition is the
[specification](doc:access-historic-spec).

| `history` | Current object | Historic version `Y@r` |
|---|---|---|
| `current` (default of a role rule) | path in the current data | path in the **current** data: the roles of the object hold for each of its versions |
| `historic` (default of a role parent rule) | path in the current data | path as of revision **r** |
| `anchored` | **no role** | path as of r, but only if a current object refers to the version through one of the references in `anchors` |

Without the attribute, the engine behaves as before: whoever holds a role on an object through a
role rule holds it on each version of the object, and the role parents of a version are those it
had in its revision.

```xml
<!-- A release refers to the released version of a document through the historic reference
     Release#snapshot. The users of the partner of a section read the section in exactly the
     released versions, and never the current working version. -->
<rule id="PartnerReadsReleasedSections" meta-element="myapp:Section" role="myapp.PartnerReader"
	history="anchored" anchors="myapp:Release#snapshot">
	<step attribute="myapp:Section#partner"/>
	<step attribute="myapp:Partner#group"/>
</rule>

<!-- The recipients of a release read exactly the released version of the document. -->
<inheritance-rule id="RecipientsReadReleasedDocument" meta-element="myapp:Document"
	role="myapp.ReleaseRecipient" source-role="myapp.ReleaseRecipient">
	<step attribute="myapp:Release#snapshot" inverse="true"/>
</inheritance-rule>
```

- **Anchor step.** A step with `inverse="true"` over a reference with `history-type="historic"`
  leads from a historic version to the current objects (the *anchors*) referring to exactly this
  version: same object, same revision. From a current object the step leads nowhere. A rule with
  such a step always starts at the checked version and must not set `history`. This is how the
  roles held on an anchor are passed to the version it refers to (second rule above).
- **`anchored` and `anchors`.** The rule takes the role from the data of the version itself, but
  only for a version that an anchor *covers*: the anchor refers to the version or, in the same
  revision, to one of its containers. `anchors` names the historic references that count. The role
  is given to a group only if the path leads to it and the group may read the anchor reference on
  the anchor, or if one of two such groups contains the other (then the smaller one receives the
  role). The rule grants nothing on current objects, so a type needs another rule for them.
- **Who may create an anchor grants read access.** Whoever may create an anchor, or set the
  references the groups on the anchor are taken from, decides which groups read the covered
  versions. Grant `Create` on the anchor type and `Write` on these references like the right to
  release a version.
- **Operations.** Only operations of type `read` are decided on the version. An operation of type
  `write` or `delete` checked on a version is decided on the current object, so a role granted
  through an anchor never admits a modification.
- **Direct role assignments** hold for each version of the object. A historic version is no
  context of a role assignment.
- **Storage of the anchor reference.** Store a reference used as anchor in a link table (the
  default of a reference without a column of its own). A historic reference in a column of its own
  has no index, and one stored in flex attributes by a `<historic-storage>` cannot be navigated
  backwards at all (`referersSupported()` answers `false`; the migration processor
  `MoveHistoricReferenceToColumn` moves its values to columns of their own); the coverage check
  reports both.
- **Cost.** Roles on historic versions and roles of rules navigating a historic reference in
  forward direction are not kept in the security storage. They are computed when access is checked
  and kept for the current interaction only.

### Security storage of the role rules

The `StorageAccessManager` keeps the roles that role rules and direct assignments give on current
objects in the security storage (table `SECURITY_STORAGE`, one row per group, object, role and
reason). The reason of a row from a role rule is the *number* of the rule.

- **Stable numbers.** A rule receives its number when it is loaded for the first time, keyed by the
  rule's id (the `id` of its definition, combined with the role and source role). It keeps the
  number across restarts and changes of its definition. The numbers are stored in the global
  database property `roleRules.numbers` (table `TL_PROPERTIES`), together with a hash of the
  definition each rule's rows were computed from. All cluster nodes share this state. A new rule's
  number is stored together with the rule's rows. The number of a removed rule becomes free once
  the rows of the rule are deleted. The reason column holds at most
  32768 numbers; a load that needs a number when all are taken fails with an error in the log
  naming the rule, and the rules loaded before stay in use.
- **Recomputing changed rules.** When the rules are loaded (at startup, after a refresh request of
  a contributor), the loaded rules are compared with the stored hashes. The rows of a new rule and
  of a rule whose definition changed are computed for all objects of its type, the rows of a rule
  that no longer exists are deleted, also if the role of the rule was deleted before, e.g. by a
  startup action of a migration. A row whose role, group or object no longer exists grants nothing,
  and the effective access does not show it. A commit updating the rows of a rule on an object
  deletes those of groups that no longer exist. Inheritance rules deriving their role from the role
  of a new, changed or deleted rule are computed again, too. The rows of all other rules stay
  untouched. The new rules, these changes and the new hashes take effect in one commit of the
  knowledge base, which also increments the *generation* of the storage (global property
  `roleRules.generation`). Commits of the knowledge base run one after the other across all cluster
  nodes, so a commit before it updates the rows with the former rules, a commit after it with the
  new rules.
- **Cluster.** Every commit compares the stored generation with the generation of the rules its
  node has loaded, before it computes its changes of the storage. If another node has changed the
  generation, the commit first loads the rules (configured and contributed) and continues with
  them; it recomputes nothing if their definitions match the stored hashes. If they differ, the
  commit brings the storage in line with the rules of its own node as described above. This is the
  normal case for a node whose rules are not yet in line with the storage (during the startup) and
  whose transaction changes the data of contributed rules; if instead the node had the rules of the
  former generation, the nodes run different rule definitions, which is logged as a warning naming
  the rules. Rules loaded in a commit that fails are replaced by the rules loaded before. A node that has loaded new
  rules also announces this to the other nodes, which load the rules in the background unless they
  already have the current generation; this keeps the rules of idle nodes current, the rows of the
  storage do not depend on it.
- **Complete rebuild.** The storage is rebuilt completely when `reset-on-init` is set, when the
  storage is marked dirty (e.g. by the migration processor `<invalidate-security-storage>`), when
  the stored numbers are not consistent with the storage (the first startup of a database whose
  storage holds no numbered rows, an interrupted rebuild, a change of the engine changing the rows
  unchanged rules produce), and on the administration function that rebuilds the storage
  (`securityStorageRebuild()`). The role parent rules are not part of the storage: the rows of the
  role parents are combined when access is checked, so changing them requires no rebuild. An
  inheritance rule reads the roles of its source objects without the role parents, and a role
  parent with history mode `anchored` gives roles only to historic versions, which are not stored.
- **Rebuild at the end of the startup.** A rebuild required during the startup (e.g. on a new
  database) runs at its end, after the startup hooks, with the rules loaded at that time; a load
  requested concurrently runs before it or brings the rebuilt storage in line afterwards. Commits
  and loads before the rebuild compute no entries of changed rules and report nothing.
- **Upgrade.** A database without the property `roleRules.numbers` gets a complete rebuild at the
  first startup. The properties `roleRules.version` and `security-parents.version` are deleted
  when the numbers are stored for the first time.

#### Contributed role rules

A module whose role rules are derived from data (e.g. from definitions stored in the knowledge
base) contributes them through a `RoleRuleContributor` registered at the access manager. It
delivers ordinary role rule definitions (`RoleRuleConfig`), which are resolved, numbered and stored
like the configured ones:

```xml
<config service-class="com.top_logic.tool.boundsec.manager.AccessManager">
	<instance>
		<role-rule-contributors>
			<contributor class="my.module.MyRoleRuleContributor"/>
		</role-rule-contributors>
	</instance>
</config>
```

The process engine (`tl-bpe`) gives the actors of a workflow step their roles on the process object
this way, see the section "Step security" of its article `bpe/task-execution`.

- The id of a contributed rule must not be used by another rule. A rule with a duplicate id, an
  unknown role or another problem is reported in the log and left out; the other rules are used.
  A problem in a configured rule leaves all rules unchanged instead.
- After its rules changed and the change is committed, the contributor calls
  `ElementAccessManager.refreshRoleRules()`. The node then loads the rules again in a background
  thread and recomputes the changed rules as described above; the other nodes follow as described
  under *Cluster*. `ElementAccessManager.reloadRoleRules()` loads the rules synchronously on the
  current node.
- A contributor is also asked within a commit, when the commit loads the rules of a new
  generation. It may then read the knowledge base, which is up to date with all earlier commits,
  but must not start a transaction or commit of its own.
- The contributor is asked when the access manager starts, i.e. after the knowledge base and the
  model service. A contributor depending on a service started later delivers no rules at that
  point and requests a refresh once its rules are available.
- A load replaces the rules as a whole: a request running concurrently sees either the rules
  before or the rules after the load. Loads on one node run one after the other.

## Where the files are

- Framework and module defaults: `WEB-INF/conf/*.config.xml` of the modules (for example
  `com.top_logic.element/…/personalProfileSecurity.config.xml`).
- Application: its own `WEB-INF/conf/<app>.config.xml` (the React demo keeps both services in
  `demoReactConf.config.xml`).
- In-app edits: `WEB-INF/autoconf/<service class>.config.xml`, written by
  `InAppServiceConfigStore`, one file per service (`…AccessManager.config.xml` for rules,
  `…SecurityConfigurationService.config.xml` for grants and marks). These files layer onto the
  base configuration and are read at startup and by "Apply configuration".

### What an `autoconf` file of a service holds

The base configuration of a service is everything but its `autoconf` file: the configurations of
the modules and of the application. The file holds only what differs from it, so that a setting it
does not change keeps following the base configuration, e.g. a rule a module adds in a later
release. The service editor (Administration → System → Services) and the editors of the access
definition write the same format (`InAppServiceConfigStore.store`):

- A changed property is written with its value; an unchanged one is left out.
- An entry of a keyed list or map - a rule by its `id`, the access rights entry of a type by the
  name of the type - is written alone, with `config:operation="add"`, `"update"` or `"remove"`, and
  with a `config:position` where it moved against the base.
- A list without key that differs from the base is written whole, marked `config:override="true"`;
  this replaces that list only, not the entry around it.
- An item whose implementation changed (an `<access-parent>` of a different kind, e.g. `<self/>`
  over `<container/>`) is written whole with `config:override="true"`.

The editors of the access definition (`SecurityDefinitionEditor`) read the base configuration and
the file read onto it, apply the change, and store the difference to the base again; a file that no
longer changes anything is deleted. "Stored" in these editors means differing from the base:

- The stored rules are the rules the base lacks or defines differently, each with its complete
  definition as in effect; a removed rule is an `id` of the base missing from the result.
- The grants of a type are split into those of the base and its own: when the grants in effect
  start with the grants of the base, the rest are its own; otherwise all grants in effect are its
  own. Only its own grants are offered for editing; the declared operations are edited as the full
  list in effect.

A file whose service entry is marked `config:override="true"` holds the whole configuration of the
service and replaces the base. Such a file is read as it is and stays in effect; the next save in an
editor writes it as the difference to the base.

## Checking that the definition is complete: the coverage check

`SecurityCoverageCheck` (module `com.top_logic.element`) analyses every non-abstract class of every
module not listed in its `excluded-modules` and reports, per type, the findings below. With
`log-findings` (the default), it writes them to the log at the end of the startup, after the startup
hooks, so that role rules contributed for data a startup hook creates are taken into account:

| Finding | Meaning | Fix |
|---|---|---|
| no role source | neither a role rule nor a role parent rule applies and the type has no access parent, so no user can hold a role and every access is denied (direct assignments do not count as a definition); for a composition part, the message names the compositions holding it | access parent (`<container/>` for a composition part), role parent rule, role rule, or mark internal |
| no read grant | no role is granted `Read` on the type (after module and inherited grants) or an operation on a singleton of the type, so its objects are inaccessible to every user | grant on the type, its module or its singleton, or mark internal |
| dead grant | an operation is granted to roles that no rule can deliver where the operation is checked; the grant never takes effect. `Create` is checked on the context the caller passes (`isAllowedCreate(person, type, context)`, the security root without context). As the context is not known statically, a role counts when it can be delivered on one of the plausible contexts or their role parents: the security root; a container, i.e. a concrete class whose composition - as in effect on that class, a narrowing override included - holds the type or one of its generalizations; a type the created type references (the targets of its references in effect, inverse references included, and their specializations; computed references and its own compositions left out). Every other operation is checked on the type or its role parents | add a rule delivering the role there, or grant a role delivered there |
| shadowed rules | the type has a configured access parent, but role rules or role parent rules apply to it; they have no effect | delete the rules, or drop the access parent |
| ignored grant | an operation is granted on the type (by the type or a generalization; a grant of a module entry only is not reported), but the access parent decides it alone; the grant has no effect | name the object itself as candidate (`<any-of><self/>...</any-of>`), or revoke the grant |
| ungranted operation | an operation declared for the type (not a built-in one) is held by no role there, neither by a grant nor through an implying operation, so every check of it on the type is refused | grant it to a role, or declare it `implied-by` an operation the roles hold |
| inapplicable operation | a view unit, a command, a form or a privileged script checks an operation on the type that does not apply to it (a check on the security root is reported for the type of the root) | declare the operation for the type, or check another one |
| unknown operation | such a place checks an operation that is no registered command group | register the command group, or check another one |
| unchecked grant | an operation declared for the application (not a built-in one) is granted on the type, but no view unit, command, form or privileged script checks it - nor an operation it implies - on objects of the type; the grant has no effect | remove the grant, or add the check that should use it |

The places checking an operation are reported to the check by the `OperationUseProvider`s of its
`operation-uses`: `com.top_logic.layout.view` contributes the `OperationUseIndex`, which scans the
`*.view.xml` files (`<access-control>`, the `<access>` of commands, `<form edit-operation>`) and the
privileged scripts of the configured TL-Script functions, and lists the [TL-Script functions
requiring an operation](doc:access-script-functions) as places checking it on the security root
(see the section "Administration of
grants" of the article `view-layer/access-control` of that module). A place
naming the type it checks is checked against that type and its concrete specializations; a type
delegating to an access parent, restricted to operations or not, is not checked for applicability
by the coverage analysis (the check at startup, which reports an operation not applying to the type
of a place as a configuration error, covers every type). A place not declaring its type (a
privileged script, a form, a command whose unit lies in another view file) is only checked for an
unknown operation; such findings belong to no type and are reported by
`SecurityCoverageAnalysis.getUnattachedFindings()`.

A grant of an operation counts as checked on a type when a place checks the operation itself, or an
operation it implies (holding an operation means holding every operation it implies; an operation
implying a built-in one is always in use, since the model access rights check the built-in
operations on every access), on objects of the type: on the type or one of its generalizations, on a
type whose objects delegate to an access parent of the type, on the security root when the root is of
the type, or without declaring the checked type at all - a place that does not declare its type
(privileged script, form, command outside a unit of its view file) counts as checking every type, so
that it never causes an unchecked-grant finding. Grants of built-in operations are never reported.
The unchecked grants are only reported when the places checking an operation are known, i.e. when a
module contributes an `OperationUseProvider` (as `com.top_logic.layout.view` does).

A type is **covered** when it has a role source and at least one role may read it, **delegated**
when it has an access parent (whether the parent is accessible is reported with the parent's type;
a type whose access parent is restricted to operations is delegated, too, but additionally gets the
findings of the operations it decides itself: no role source, an operation neither delegated nor
granted, dead or unchecked grants),
**exempt** when it is internal or without security, **incomplete** otherwise.

- At startup the findings of the access definition are logged at INFO (`log-findings="false"`
  switches the log off, not the analysis); the places checking an operation are read on demand, so
  their findings appear in the admin hub and in `TestSecurityCoverage`, not in the startup log.
- In the React admin hub (Administration → Access control → Coverage) the same analysis is a table
  with a findings detail; the "Access parent" column shows what a delegating type delegates to.
  Its commands edit the definition: role parent and role rules, the grants, marks and access parent
  of a type ("Access rights…"), the grants and marks of its module, mark a type internal or exclude
  it from access control. Every edit is written to the
  `autoconf` files; "Apply configuration" reads the files again and restarts the access services,
  and only then does the table show the change. An access parent the underlying configuration
  sets is dropped - by a mark, or by removing it in the dialog - by storing `<self/>`, since an
  access parent left out would leave that one in effect. The stored `<access-parent>` replaces the
  one of the underlying configuration; the rest of the `<class>` entry, e.g. the grants a module declares for the type,
  is merged as usual.
- The grants of a type are edited as a matrix in Administration → Access control → Grants: a row
  per role a user can hold on the type (`SecurityCoverageAnalysis.getHoldableRoles`) or holding a
  grant that takes effect (`SecurityCoverageAnalysis.isLiveGrant`, e.g. a `Create` grant to a role
  delivered on the container), a row marked ineffective per role none of whose grants takes
  effect, a column per
  operation applying to it (see the section "Administration of grants" of the article
  `view-layer/access-control`). A changed
  cell is stored as a single `<grant>` or `<revoke>` of the role in the entry of the type
  (`SecurityDefinitionEditor.setGranted`), not inherited by its specializations, and takes effect
  with "Apply configuration".
- An application makes the check part of its test suite with `test-security-coverage="true"` in
  the `ElementTestCollector` global test configuration; `TestSecurityCoverage` then fails on every
  incomplete type and on every finding belonging to no type.
