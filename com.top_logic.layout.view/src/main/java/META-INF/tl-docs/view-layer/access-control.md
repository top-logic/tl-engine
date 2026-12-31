---
description: Read before restricting who sees a part of a .view.xml or who runs a command - <access-control> on a whole <view>, on <nav-item>, sidebar <group> and <section>, <tab>, accordion <section> and <tile> (operation, inputs, object, type, denied), the hidden / empty / "no access" decision, hiding a denied unit (UnitHiding) or showing a placeholder, showing a unit only for some objects or types with <visibility inputs expr> instead of a type mismatch, the Administration operation on the security root, the SecuredObject a unit publishes to its content, the <access> of a command with <operation name object type> and <create type in reference> (CommandAccess, OperationAccess, CreateAccess, hidden / disabled), the approval rules of the CommandApprovalService and exempting a command from one with command-id, the checks actions bring (<link-access> / <remove-access> of an <object-list>), the edit-operation of a <form>, and how fields, columns, form saves and option lists follow the Read / Write rights of an attribute (ModelAccessPolicy.onAttribute, BufferSave, isAllowedInitial for drafts).
order: 75
---

# Access control of UI units

A navigation item, a sidebar group or section, a tab of a `<tab-bar>`, a section of an `<accordion>` or a
`<side-rail>`, a tile of a `<dashboard>` and a whole `<view>` take an `<access-control>`. It states **which operation** the user needs **on which
object** to see the content of the unit. It has no grants of its own: the decision is made by the model
access rights, i.e. the grants of the `<security-config>` of the `SecurityConfigurationService` (see
[access configuration](doc:access-configuration)), with `ModelAccessRights.isAllowed(person, object,
operation)` per checked object.

```xml
<!-- Checked on the security root. -->
<nav-item id="administration">
	<access-control operation="Administration"/>
	<view-ref view="admin/admin.view.xml"/>
</nav-item>

<!-- Checked on the project selected in the channel "project". -->
<tab id="planning">
	<access-control operation="ShowPlanning" inputs="project" object="$project"
		type="tl.demo.projectManagement:ProjectScope"/>
	<view-ref view="planning.view.xml"/>
</tab>
```

| Attribute | Meaning |
|---|---|
| `operation` | Mandatory. A command group: a built-in operation (`Read`, `Write`, …) or one declared with `<operation name="…"/>` for the type (see [operations](doc:access-configuration#operations-which-operations-apply-to-a-type)). |
| `inputs` | The input channels of the unit, written like the inputs of a command: `inputs="selection as projects, mode"`. The `object` expression sees them as variables. |
| `object` | TL-Script expression over the inputs yielding the checked object(s): a single object, or a collection, where the operation must be allowed on every element. Without `object`, the operation is checked on the security root (the singleton `SecurityStructure#ROOT`). |
| `type` | The qualified name of the static type of the checked object(s), mandatory with `object`. |
| `denied` | How the unit is displayed while the operation is refused on a checked object: `hide` (default) or `placeholder`, see below. |

## Decision

The unit is displayed as the check decides for the current user (`UnitAccess`, mapped like
`ModelAccessPolicy` maps the decision of a command):

- **Hidden** - the user currently holds the operation on no object: none of the roles granted it (or
  an operation implying it) on the `type`, its specializations or, for a type with an access parent,
  the parent types; or the user is restricted. Without `object`, a refusal on the security root hides
  the unit as well. A hidden unit is left out of its container regardless of `denied` - the sidebar
  shows no entry, the tab bar no tab, the accordion and the side rail no section, the dashboard no tile, and a hidden
  sidebar group or section withholds every item in it - and its content is neither created nor sent
  to the client (see [following the rights of the session](#following-the-rights-of-the-session)).
- **Empty** - the expression yields `null` or an empty collection (e.g. nothing is selected): the unit
  is shown without content.
- **No access** - the operation is refused on a checked object, or a checked value is no object of the
  declared `type` (logged). With `denied="hide"` (the default), the unit is not displayed, see
  [hiding a denied unit](#hiding-a-denied-unit). With `denied="placeholder"`, the unit stays and shows
  a "no access" placeholder naming the refused operation instead of its content. The placeholder stands
  off the edge of a page, a tab or a rail section, which leave the inset to their content.
- **Content** - the operation is allowed on every checked object.

The decision follows the inputs: it is made again when an input channel takes a new value, when an
object an input holds is changed, and after every commit (see
[following the rights of the session](#following-the-rights-of-the-session)). Content that is no longer
allowed is disposed at once (`ContentControls.retire`), before it hears of the refused object, also where
it reads that object from a channel derived from an input of the check; a content allowed again is built
anew. A
sidebar `<group>` or `<section>` with an `<access-control>` applies its check to the content of every `<nav-item>` in it, in
addition to the check of the item itself.

## Hiding a denied unit

A unit with `denied="hide"` is left out of its container while the check fails on its object, and
drawn again as soon as the object is allowed again - e.g. when the selection moves to another
project. The container neither removes nor rebuilds the unit, it only does not draw it:

- a tile is left out of the dashboard grid, which closes the gap; it is not offered to be added
  again, unlike a tile the user hid;
- a tab is left out of the tab strip; when the selected tab is hidden, the nearest visible tab is
  selected (the next one, the previous one at the end of the strip). A tab shown again is not
  selected again: the selection the user made in the meantime stays;
- an accordion section is left out, header included, keeping its expansion;
- a section of a side rail is left out with its strip icon, keeping its expansion; the rail stays open,
  also when no other section is expanded. Its [badge](#the-badge-of-a-side-rail-section) is withheld;
- a sidebar entry (a `<nav-item>`, or a `<group>` or `<section>` with all its items) is left out. An open navigation
  item stays open: the user navigated there, so its content shows the "no access" placeholder
  rather than a blank page.

The state is one mechanism, `UnitHiding` (`AccessChecks.hiding(…)`): the container builds the
entry as hidden or not and binds the state to its control, which follows the inputs of the unit for
as long as the control lives. The entries carry a `hidden` flag the client skips: `TabBarState.Tab`,
`AccordionState.Section` and `SideRailState.Section` in `state.proto`, the items of the sidebar and the tiles of the
dashboard in their state maps (`ReactTabBarControl.setTabHidden`, `ReactAccordionControl.setSectionHidden`,
`ReactSideRailControl.setHidden`, `ReactSidebarControl.setItemWithheld`, `ReactDashboardControl.setTileWithheld`).

A unit whose expression yields no object is displayed empty with either setting.

### No visible entry: `<empty>`

A `<sidebar>` and a `<tab-bar>` never open a hidden entry. While the user sees none, they open none and
show the content of their `<empty>`, or nothing without it, and contribute nothing to the URL. The entry
shown next is opened in its place: the start entry (`active-item`, `active-tab`) if the user sees it,
otherwise the first one the user sees. Empty content holding unsaved input stays until the user chooses
an entry.

```xml
<tab-bar active-tab="plan">
	<empty>
		<inset>
			<text>
				<label>
					<en>Nothing is planned for this project.</en>
				</label>
			</text>
		</inset>
	</empty>
	<tab id="plan">...</tab>
</tab-bar>
```

The two differ when the entry that is open is hidden: the tab bar selects another tab, and changes to
`<empty>` with its last visible tab. The sidebar leaves the item open, so `<empty>` shows only until the
first item is opened.

Where some entries are visible, a hidden start entry is replaced: in the sidebar by the first item the user
sees, in the tab bar by the visible tab nearest to it.

An `<accordion>` and a `<side-rail>` have no `<empty>`, since they stand beside other content: without a
visible section they display nothing and take no room. The drawer a sidebar becomes on a phone is not
offered while there is nothing in it, neither a visible item nor a header or footer; an open one closes.

A command, a link or a URL does not open a hidden entry. For a hidden tab, the nearest visible tab is
opened; a hidden sidebar item, accordion section or rail section is refused with the message that the view
is not available, as is a tab while the user sees none. A URL refused this way leaves the display as it is.

When an entry disappears while it, or something in its content, has the keyboard focus, the focus stays in the
element: it goes to the selected tab, the entry of the page shown in the sidebar, or the header or icon now at the
place of the section. In a tab bar without a visible tab, and in a sidebar without another entry to open, it goes to
the content region or, where its content marks the place the keyboard enters it, such as the selected row of a list,
to this place.

### The badge of a side rail section

The badge of a section tells something about its content, e.g. how many entries it lists. The badge of a
`<side-rail>` section with an `<access-control>` is therefore shown, and counted in the `badge-channel`
of the rail, only while the check allows the content and the `<visibility>` holds - not in a section
showing the placeholder, nor in one without an object. A section without `<access-control>` keeps
counting while its `<visibility>` hides it.

The page *Hidden entries* of `com.top_logic.demo.react` (`demo/hidden-entries-demo.view.xml`) shows
hidden entries in all four navigation elements.

## A view protecting itself

An `<access-control>` at the container guards one way to a view. A view that must not be shown without the
right wherever it is displayed - embedded by a `<view-ref>`, as page, in a dialog or in a window - carries the
check itself, as child of its `<view>`:

```xml
<view>
	<access-control operation="Administration"/>
	<channels>
		<channel name="statement"/>
	</channels>
	<panel fill="true">
		...
	</panel>
</view>
```

- **Checked on the security root**, the decision comes before everything else: while the operation is refused,
  the channels of the view are not created, so none of its scripts and none of the Java methods it calls runs.
- **With an `object`**, the check guards the content, and its `inputs` name channels of the view itself, also
  those its container binds: `<access-control operation="Read" inputs="project" object="$project"
  type="…"/>`. The channels of the view exist while the content is refused.

While the operation is refused, no control of the content exists, so a request made by hand finds no command
to execute. The view shows nothing, or the "no access" placeholder with `denied="placeholder"`. It does not
withdraw the unit it is displayed in: the tab leading to a refused view stays, with empty content. Therefore the
unit leading to the view carries the same check, which leaves out its entry.

A Java method a view calls (`expr="my.app.MyPage#rows"`) is not checked by itself. A view calling methods that
show or change something not everybody may see demands the right itself.

## Following the rights of the session

Whether a unit is offered at all follows the rights of the user during the session, not only at
login: every unit with an `<access-control>` is built, and whether it is hidden is part of its
current display. After each commit - a role rule that now names the user (the user becomes the
manager of an object, say), a new group membership, a direct role assignment - the decision is made
again, and the unit appears without a new login, at the latest with the user's next interaction after
the commit. A role the user loses hides the unit the same way. The same holds for the "no access"
decision on the unit's object and for a unit checked on the security root.

While a unit is hidden, nothing of it reaches the client but its entry with the `hidden` flag: its
content is created only when it is displayed (`AccessGuardControl`), a hidden accordion section
sends neither its header actions nor its content, and a withheld tile neither its content nor its
action. An open navigation item whose unit becomes hidden shows nothing.

Both `UnitHiding` and `AccessGuardControl` observe every change of the window's `ModelScope` while
their control is attached (`AnyChangeObserver`), and decide again once when it is attached again.
The answer of `AccessManager.hasRoleOnAnyObject` is memorized per revision of the knowledge base
within an interaction (`InteractionRevisionMemo`), so the units of a page deciding again after a
commit share the lookups of the user's roles.

## Showing a unit only for some objects: `<visibility>`

A unit that belongs to its container only for some objects - a tab offered only while the selected
element is a project, a tile only for open tickets - declares a `<visibility>` condition. It is no access
check and does not replace one: it decides whether the unit is meant for the object at all, the
`<access-control>` decides whether the user may see it.

```xml
<tab id="maturity">
  <visibility inputs="element" expr="$element.instanceOf(`prime:Project`)"/>
  <access-control operation="Read" inputs="element" object="$element" type="prime:Project"/>
  ...
</tab>
```

- **Units.** `<nav-item>`, sidebar `<group>` and `<section>`, `<tab>`, `<section>` of an accordion and of
  a side rail, and `<tile>`
  (the configurations extending `WithVisibility`).
- **Truth.** The `expr` sees the `inputs` as variables, like the `object` of an `<access-control>`. The unit
  is shown while it yields a value TL-Script takes as true (`SearchExpression.isTrue`): `null`, `false`, an
  empty collection and an empty string leave the unit out.
- **Reaction.** The condition is decided again when an input takes a new value and when an object an input
  holds is changed, through the same `UnitHiding` as a [denied unit](#hiding-a-denied-unit): the unit is left
  out of its container the same way, and drawn again when the condition holds again.
- **No check meanwhile.** While the condition does not hold, the `<access-control>` of the unit is not
  consulted, and its content shows nothing. The condition of a sidebar `<group>` or `<section>` applies to
  every item in it.
- **Input is kept.** Content displayed before the condition failed is kept out of the display, with what
  the user entered in it: it counts as unsaved, so leaving the page asks about it, and it is displayed again when the
  condition holds and the check, decided again, allows it. Kept content is removed, its input
  included, as soon as the checked object is another one, and when the check refuses it.

Do not rely on the `type` of an `<access-control>` to leave a unit out for objects of other types: such an
object is denied, but every decision on it logs a warning, because the check is meant for objects of its
type. The condition says what the unit is meant for, and saves the check for those objects.

## Checks when the view is loaded

When the view is loaded, the operation must apply to the `type` (or, without `object`, to the security
root): an operation that is not declared there is a configuration error, as is an `object` without
`type`, a `type` without `object`, an unknown type and an unknown command group.

## The administration

The engine declares the operation `Administration` on the security root and checks it with
`<access-control operation="Administration"/>` at every unit leading into the administration: at the
administration entry of `app.view.xml`, at the tab of every section of `admin/admin.view.xml` and at
the tab of every view in a section. A module contributing a section or a view gives its tab the same
check; `TestAdministrationTabs` fails for a tab of the administration without an `<access-control>`
(an application runs it from its test suite with a class whose `suite()` method returns
`TestAdministrationTabs.suite(<that class>)`, which checks the administration as merged from all
its modules).

The views calling Java methods that do not check the rights themselves
[demand the operation themselves](#a-view-protecting-itself), including their frames and dialogs:
`grants` and `effective-access` below `admin/access-control`, and `sql-console`, `secrets`, `environment`,
`database`, `compact-history`, `scheduler` and `services` below `admin/system`, and in `tl-ai-core` the page on
the tool access of the agents. An application can embed them anywhere. `TestProtectedViews` fails for a view
that calls a method of such a class and carries no check; a module with page classes of its own runs it with
`TestProtectedViews.suite(<test class>, "my.app.admin.")`, naming their packages.

Without a grant, only the technical super user (`root`) holds the operation. An
application grants it to its administrator roles:

```xml
<security-config>
	<singleton name="SecurityStructure#ROOT">
		<grant operation="Administration" roles="my.app.Administrator"/>
	</singleton>
</security-config>
```

The rights of a singleton with grants of its own replace the rights of its type for that singleton, so
an application that also grants other operations on the security root through its type (`<class
name="SecurityStructure:Root">`) repeats those grants in the `<singleton>` entry.

### Opening one view of the administration

Since every tab checks for itself, an application lets a role into one view without the rest of
the administration by replacing the operation on the way to that view. It declares an operation of
its own on the security root, implied by `Administration`, so that an administrator keeps the
view, and grants it to the role:

```xml
<singleton name="SecurityStructure#ROOT">
	<operations>
		<operation name="ManageInvitations" implied-by="Administration"/>
	</operations>
	<grant operation="ManageInvitations" roles="my.app.Inviter"/>
</singleton>
```

Its [overlays](doc:view-layer/overlays) put the operation on the three units leading to the view -
the navigation item, the tab of the section and the tab of the view:

```xml
<!-- WEB-INF/views/app.view.xml -->
<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
	<sidebar config:ref="sidebar">
		<items>
			<section id="system">
				<nav-item id="administration">
					<access-control operation="ManageInvitations"/>
				</nav-item>
			</section>
		</items>
	</sidebar>
</view>

<!-- WEB-INF/views/admin/admin.view.xml -->
<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
	<tab-bar config:ref="sections">
		<tabs>
			<tab id="access-control" config:operation="update">
				<access-control operation="ManageInvitations"/>
			</tab>
		</tabs>
	</tab-bar>
	<tab-bar config:ref="access-control-views">
		<tabs>
			<tab id="invitations" config:operation="update">
				<access-control operation="ManageInvitations"/>
			</tab>
		</tabs>
	</tab-bar>
</view>
```

A user holding only `ManageInvitations` sees the administration with the section *Access control*
and the view *Invitations*; the other sections and views stay hidden, since their tabs check
`Administration`. The tab of a section is displayed by its own check, not by the tabs inside it: a
section that holds views opened by different operations gets an operation each of them implies,
declared once per implying operation (`<operation name="OpenAccessControl"
implied-by="ManageInvitations"/>` and `<operation name="OpenAccessControl"
implied-by="ManageRegistrations"/>`; `Administration` implies it through them). The role also needs the rights on the objects the view
shows, here `Read`, `Write` and `Create` on the invitations. The demo `tl-demo-react` shows the
case with its group `demoInviters`.

A view that [demands the operation itself](#the-administration) needs its own check replaced as well, by an
overlay of the view:

```xml
<!-- WEB-INF/views/admin/access-control/grants.view.xml -->
<view>
	<access-control operation="ShowGrants"/>
</view>
```

The frames and dialogs of a view that has some get the same overlay. A TL-Script function the view calls that
[requires an operation](doc:access-script-functions) of its caller - the functions of the scheduler and of the
services, for instance - still demands its own.

## The object of a unit in its content

A unit with an `<access-control>` publishes what it checks to its content as a `SecuredObject` in the
`ViewContext` (`SecuredObject.of(context)`): the static `type` (or the security root), the input
channels and the current checked value (`getValue()`, computed anew from the current input values),
and the operations applying to it (`getOperations()`). It is independent of the operation of the unit,
so that a command inside the unit can check an operation of its own on the same object. The innermost
unit wins.


## Commands: the access they declare

A command (`<generic-command>`, `<upload-command>`, the `<action>` of a `<button>`, …) declares in
`<access>` what it does in the model (`ViewCommand.Config#getAccess()`, combined by `CommandAccess`):
the operations it performs on objects and the objects it creates. Like a unit, it has no grants of
its own.

```xml
<generic-command inputs="ticket, selection as milestones">
	<access>
		<!-- Approve on the projects of all selected milestones. -->
		<operation name="Approve" object="$milestones.map(m -> $m.container())"
			type="tl.demo.projectManagement:ProjectScope"/>
		<!-- A comment created in the ticket and added to its comments. -->
		<create in="$ticket" reference="demo.tickets:Ticket#comments"/>
	</access>
	...
</generic-command>
```

All checks must pass. When one of them can never pass for the current user, the command is
**hidden**; otherwise the first failing check **disables** it, giving its refusal as tooltip. The
access decides the state of the button and, again, whether a command sent by the client runs.

The rules of a command decide in this order, and the first rule refusing the command decides:
the configured `<executability>` rules, then the `<access>` checks, then the checks the actions bring
(see [below](#checks-the-actions-bring)). A configured `<visible-if>` therefore hides a command even
where a built-in check would only disable it, e.g. a `<delete-object>` command offered to a user
who may not delete the object. The access is evaluated anew when an input of the command or an
input of the enclosing unit changes.

The expressions (`object`, `in`) see the arguments of the command as variables (its inputs and the
value its trigger supplies, as for the scripts of its actions) and are evaluated without the user's
rights. They yield a single object, or a collection, where every element must pass; `null` or an
empty collection is no object, which disables the command.

### Operations on objects: `<operation>`

`<operation name="…" object="…" type="…"/>` (`OperationAccess`):

| Attribute | Meaning |
|---|---|
| `name` | Mandatory. A command group, as the `operation` of a unit. |
| `object` | The object(s) the operation is checked on. Without `object`, the operation is checked on the object of the innermost enclosing unit with an `<access-control>` (its `SecuredObject`), and without such a unit, or for a unit checked on the security root, on the security root. |
| `type` | The static type of the checked object(s), mandatory with `object`. An object that is no instance of it is refused. |
| `command-id` | The ID under which the [approval rules](#approval-rules-commandapprovalservice) of the application know the command. A rule excluding this ID does not apply to the operation. |

The command is hidden when the user can never hold the operation on the type (as for a unit), or,
on the security root, when it is refused there. On a checked object, a refusal disables it, and an
allowed operation is finally decided by the [approval rules](#approval-rules-commandapprovalservice)
of the application (e.g. the anonymous account is neither edited nor deleted). On the security root,
the access rights alone decide: no approval rule is asked, and a `command-id` has no effect.

### Creating objects: `<create>`

`<create type="…" in="…" reference="…"/>` (`CreateAccess`):

Creating an object is no operation on an object: the user needs the `Create` grant of the created
`type` on the roles held on the context the object is created in (for a type with an access parent:
`Write` on the context), and, when it is added to a composition `reference` of the context, `Write`
on that reference.

| Attribute | Meaning |
|---|---|
| `type` | The qualified name of the type of the created object. Mandatory without `reference`; with `reference`, it defaults to the type of the reference and must be compatible with it (e.g. a specialization). |
| `in` | The context(s) the object is created in. Without `in`, the context is the object of the enclosing unit with an `<access-control>`; without such a unit, or for a unit checked on the security root, the object is created without context, decided against the security root. |
| `reference` | The qualified name of the composition reference of the context the object is added to, e.g. `demo.tickets:Ticket#comments`. It needs a context. |
| `command-id` | The ID under which the [approval rules](#approval-rules-commandapprovalservice) of the application know the command. A rule excluding this ID does not apply to the creation. |

The command is hidden when the user can never create the type (no role is granted `Create` on it,
or, with `reference`, no role may write the reference), and disabled with the refusal when the
creation is refused in a context. A creation the access rights allow in a context is finally decided
by the [approval rules](#approval-rules-commandapprovalservice) for the context object.

**An abstract type** stands for the choice among its concrete specializations, e.g. a command
asking the user which kind of object to create. The check passes in a context where *at least one*
concrete specialization may be created (`ModelAccessRights.isAllowedCreate` per concrete type, with
`reference` together with `Write` on the reference); in a collection of contexts, in every one. It
hides the command only when no role can ever create any of them, and disables it otherwise. The
concrete specializations are computed once, when the command is built. The chooser should offer only
the kinds the user may create there, with the TL-Script function `canCreate(parent, reference,
type)`:

```xml
<value-input inputs="project" type="tl.model:TLClass" value="kind"
	options="[`my.app:Specification`, `my.app:Prototype`, `my.app:Report`]
		.filter(t -> $project.canCreate(`my.app:Project#deliverables`, $t))"/>
<generic-command inputs="project, kind">
	<access>
		<create in="$project" reference="my.app:Project#deliverables"/>
	</access>
	<execute-script function="new($kind, context: $project, transient: true)">…</execute-script>
</generic-command>
```

The demo `tl-demo-react` shows this in the Deliverables tile of a project cockpit
(`projects/deliverables.view.xml`).

The actions creating objects (`<create-transient>`,
`<persist-transient>`) bring the same check of their own, see
[creating and deleting objects](doc:view-layer/commands#creating-and-deleting-objects-create-transient-persist-transient-delete-object).

### Approval rules: `CommandApprovalService`

The access rights say what a user may do with an object. What nobody may do with it while it is in a
certain state - modify a locked plan, delete the anonymous account - is configured once per type in the
`CommandApprovalService`, and applies to every command checking the operation on an object of the type,
in the views as in the classic UI:

```xml
<config service-class="com.top_logic.tool.execution.service.CommandApprovalService">
	<instance class="com.top_logic.tool.execution.service.ConfiguredCommandApprovalService">
		<check type="my.app:Plan">
			<!-- A locked plan is not modified, except by the command removing the lock. -->
			<rule>
				<contexts>
					<command-with-group command-group="Write"/>
				</contexts>
				<excluded-contexts>
					<command-of-component command-id="unlockPlan"/>
				</excluded-contexts>
				<executability>
					<rule>
						<is-executable><![CDATA[plan -> if($plan.get(`my.app:Plan#locked`), #('The plan is locked.'@en, 'Der Plan ist gesperrt.'@de), true)]]></is-executable>
					</rule>
				</executability>
			</rule>
		</check>
	</instance>
</config>
```

The service is asked after the access rights have allowed the operation. A refusal hides or disables the
command as the rule decides, a disabled command shows the reason of the rule. It is asked with the
operation as command group:

| Check | Asked about |
|---|---|
| `<operation>`, `<delete-object>`, the `edit-operation` of a `<form>` | the operation, on every checked object |
| `<create>`, `<create-transient>`, `<persist-transient>` | `Create` on the container; with a `reference` also `Write` on the container, as adding the object modifies it |
| adding a row in a table, or a part to a composition in a form | the same as a `<create>` in the object holding the row or part; nothing for a row of a `<table>` whose `rows` are computed, which has no container |
| removing a stored row or part that is deleted by the removal | `Delete` on the row or part, as for `<delete-object>` |
| moving a part from one composition to another in one save | `Write` on both containers; not `Delete` on the part, which is not deleted |
| editing a value in a form or a row-editing table | `Write` on the object holding the attribute |
| saving a form or a row of a table | `Write` on every changed stored object, once for all its changed attributes; the creations and deletions as above |

It is not asked for an operation on the security root, for a creation without a container, and for an
object or container that is a draft not saved yet. A creation asks about the container, never about the
type of the created object. A rule on `Write` alone therefore does not refuse a `<create>` without
`reference`.

A save asks before it writes anything, so a rule decides about the state that is stored: a form that
sets the very attribute locking its object is saved, and the next edit is refused.

**Exempting a command from a rule.** The command that removes the lock writes the locked plan and would be
refused by the rule above. It declares a `command-id`, and the rule lists this ID in its
`<excluded-contexts>`:

```xml
<generic-command inputs="plan">
	<access>
		<operation name="Write" object="$plan" type="my.app:Plan" command-id="unlockPlan"/>
	</access>
	<with-transaction>
		<execute-script function="plan -> $plan.set(`my.app:Plan#locked`, false)"/>
	</with-transaction>
</generic-command>
```

- Only the rules listing the ID are skipped. All other rules for the type still apply, and so do the
  access rights.
- A check without `command-id` matches no exclusion (and no context) naming a command ID, so the rule
  applies to it. This includes editing in a `<form>` or in the cells of a table and adding and removing
  rows, which have no ID.
- The ID is independent of the `name` of the command. It need not be unique: the ID of a classic command
  shares the exclusion configured for that command.
- An action bringing [a check of its own](#checks-the-actions-bring) takes its own `command-id`. The one
  in the `<access>` of the command does not cover it.
- The view layer knows no component: a `<command-of-component component="…">` never matches a view command.

**Turning a classic button into a view command.** A classic command handler is checked under its command
group, also when its configuration names no `group`: a script command (`CommandHandlerByExpression`)
defaults to `Write`, a handler without a default of its own to `Read`. A view command is checked only for
what it declares. Declare the operation of that group in the `<access>` of the view command
(`<operation name="Write" …/>`); without it, the approval rules are not asked, and the button is offered
to users whose script then fails for a missing access right.

### Checks the actions bring

Some actions bring a check of their own, so the command running them needs no `<access>` for it;
the checks decide on the main argument of the command, after its `<executability>` rules and its
`<access>`:

- `<create-transient>` and `<persist-transient>`: the creation in their container, the check of a
  `<create>`. An empty container channel means a creation without container: without `reference`
  it is checked against the security root (refused → hidden), with `reference` there is nothing to
  add the object to and the command is disabled. The approval rules decide about the container as for
  a `<create>`; the attribute `command-id` of the action exempts it from the rules excluding the ID;
- `<delete-object>`: `Delete` on every processed object, including the approval rules (with the
  `command-id` of the action), plus the delete veto. Without an object
  the command is disabled - or hidden, when its input channel declares the class of its values
  (`type`, see [channels](doc:view-layer/channels#declaring-the-class-of-the-values-type)) and the
  user may perform the operation on no object of that class;
- `<link-element>` and `<remove-element>`: the `<link-access>` and `<remove-access>` the enclosing
  `<object-list>` declares, with the same `<operation>` and `<create>` checks over the inputs of the
  list and the element (see [the object list](doc:view-layer/layout#repeating-a-template-over-a-computed-list-object-list)). Without a declaration
  nothing is checked.

### Checks when the command is built

The operation of an `<operation>` must apply to its `type`, or, without `object`, to the type of the
enclosing unit or to the security root. An `object` needs a `type` and vice versa. The `type` of a
`<create>` must be a class, its `reference` a composition reference whose type is compatible with
the `type`. A `<create>` without `reference` needs a `type`, and an abstract created type needs at
least one concrete specialization. A violation is a configuration error.

## Editing a form

Entering the edit mode of a `<form>` requires the `edit-operation` on the displayed object, `Write` by
default. It is checked like the operation of a command, with the type of the displayed object: the
Edit button is hidden for a user who can never hold the operation on that type, and disabled with the
refusal as reason for a user refused on the object. The draft of a create dialog is always editable.
An operation that does not apply to the type of the displayed object is reported and refuses editing.
The rules of `<edit-executability>` decide in addition. The [approval
rules](#approval-rules-commandapprovalservice) apply to editing without a command ID, so a rule excluding
single commands refuses it.

```xml
<form input="milestone" edit-operation="Approve">
	...
</form>
```

## Attributes in forms and tables

Fields and columns over a model attribute follow the access rights of the attribute on the displayed
object by themselves; a view configures nothing for it (`ModelAccessPolicy.onAttribute`):

- **Reading.** A `<field>` whose attribute the user may not read on the displayed object is hidden,
  and its value is not sent to the client. In a table, a `<column>` over such an attribute shows an
  empty cell in that row. A column is withheld only by security at attribute level: the attribute has
  a `Read` grant of its own that lists no role the user holds (`ModelAccessPolicy.onAttributeColumn`),
  so that the column would be empty in every row. Such a column is neither displayed nor offered in
  the column selection, and a preset with a criterion on it is not offered. The `Read` grant of the
  type never withholds a column: it decides which rows the table shows, so a user who holds no role
  on any object yet sees a table with all its columns and no rows. The table asks again on every
  update (a change of its rows, of an observed object, of an input): once the user gains a role the
  attribute's `Read` grant lists, the column appears without the table being built again, and the user's arrangement
  of it (position, width, shown or hidden) is kept (`ColumnSetup#released()`, `ColumnExistence`).
- **Writing.** In edit mode, a field the user may not write is read-only; when the refusal depends on
  the object (the user holds `Write` elsewhere, not here), the field is disabled and names the
  refusal in its tooltip. A table edits only the cells the user may write.
- **Saving.** Saving a form checks `Write` for every changed attribute of an existing object before
  anything is written, the right to delete every part taken out of a composition, and the right to
  create every new object in its context; a refusal rolls the save back (`BufferSave`). A part that
  the same save adds to another composition is moved, not deleted: it needs the right to write the
  composition it leaves, whether the user took it out there or only added it to the other one. A row-editing
  table checks the same for its changed, added and removed rows (`RowSetEditSession`). For writing,
  creating and deleting, the [approval rules](#approval-rules-commandapprovalservice) are asked as
  well, and their refusal reports the reason of the rule. The values and parts of an object that is
  created by the same save are not subject to approval rules on that object.
- **Adding and removing rows.** A table offers what the save accepts: the types the user may create in
  the object holding the rows, and the removal of the rows the user may delete. While one of the
  selected rows must not be deleted, *Delete selected* is disabled and gives the reason, as does the
  add command of a `<tree-table>` for a parent in which nothing may be created. *Copy* creates an
  object: it is offered on a row whose type the user may add where the copy goes, including the
  approval rules, and missing on the others. The
  `<attribute-table>` of an ordinary reference neither creates nor deletes an object: choosing a row
  links an existing object and removing a row unlinks it. Both modify the object holding the
  reference and are decided by `Write` on it, including its approval rules; the `Create` and `Delete`
  rules of the owner and of the linked object are not asked.
- **Losing a right while editing.** A form and a table editing its rows without a form check the rights
  and approval rules again after every commit (`RightsRecheck`). An input that was made while it was
  allowed, and that the save would refuse now, is dropped: the field shows the stored value read-only,
  an added or removed row is taken back. A warning tells the user once which inputs were discarded
  and why. An input the user may still save stays. Nothing is asked about an object that was deleted
  meanwhile: its input is not discarded for a missing right but
  [lost with the object](doc:view-layer/tables#without-a-form-row-by-row).
- **New objects.** The attributes of a draft - the transient object of a create dialog - are decided
  by `ModelAccessRights.isAllowedInitial` (see [checking access](doc:access-checks#the-api-modelaccessrights)): for a
  type with an access parent on the roles at the end of the draft's access-parent chain, while
  attribute grants of a type deciding by its own roles do not restrict a draft. The locked field is
  the enforcement - it rejects values from the client -, and persisting the draft writes its values
  without a check per attribute, so that values the application prefills are kept.
- **New rows entering a container.** A new row in no container is not restricted. When it is put into one
  - by a drop, or by the function of a table saving its rows one by one -, its cells and the demand for
  values follow the rights in that container. A value entered before, which the user may not write
  there, goes back to the value before the input, with the same warning as for a lost right. The
  values the row was created with are kept.
- **Options.** The options of a reference field leave out the objects the user may not discover,
  like the result of every TL-Script an application executes (`AttributeOptions.readable`).

Writes a view performs through TL-Script (`set`, `add`, `new`, `copy`, `delete` in an
`<execute-script>`) are checked by the script functions themselves, see [secured evaluation](doc:access-checks#secured-evaluation-in-own-code).

## Administration of grants

Units, commands, forms and privileged scripts only name the operation they check; who holds it is
decided by the grants of the type of the checked object. The administration edits these grants per
type under *Administration → Access control → Grants* (`admin/access-control/grants.view.xml`):

- The left side is the type tree of the security coverage (`SecurityCoverageTable`); "Apply
  configuration" makes the stored changes effective.
- The right side shows the grants of the selected type as a matrix (`TypeGrants` of
  `com.top_logic.element`, presented by the static methods of `SecurityGrantFunctions`, which the
  view references as `class#method`): a row per role a user can hold on objects of the type -
  delivered by a role rule or a role parent rule, or assigned to such an object directly
  (`SecurityCoverageAnalysis.getHoldableRoles`) - or holding a grant that takes effect
  (`SecurityCoverageAnalysis.isLiveGrant`: a `Create` grant counts where an object is created, on
  its container or, for a type no composition holds, on the security root) - and a row per such
  role on each attribute; a
  column per operation applying to the type, the built-in ones first. An attribute row offers
  `Read` and `Write` only. Roles that cannot be held on the type and operations that do not apply
  to it are not offered, since a grant of them has no effect.
- The tooltip of a column is the description of the operation (`commandGroup.<Name>.tooltip`),
  followed by the places checking the operation on the type or one of its generalizations; for an
  operation the application declares, also the places not declaring the type they check
  (privileged scripts, forms, commands outside a unit of their view file).
- The tooltip of a role is the description of the role
  ([describing a role](doc:access-configuration#describing-a-role)), in the role column as
  everywhere a role is displayed, e.g. among the read roles of the type tree.
- A module singleton of the type with a `<singleton>` entry of its own - the security root - gets a
  group of rows named after it (`TypeGrants.getSingletons`): a row per role a user can hold on the
  type or that is granted an operation on the singleton, a column per operation declared for the
  singleton in addition to those of the type. The cells show the grants in effect on the singleton
  and cannot be changed in the table; an operation declared for the singleton only is not offered
  in the rows of the type. The tooltip of the column of such an operation is its description alone:
  what a role granted the operation may do. Which TL-Script function requires an operation of the
  security root is told by the documentation of the function (article `access-script-functions`
  of the module `com.top_logic`).
- A click on a cell stores the grant, or its revocation, at once: a single `<grant>` or `<revoke>`
  of the role in the entry of the type (or of the attribute) in the autoconf file of the
  `SecurityConfigurationService`, applying to the type alone, not to its specializations. A cell
  whose stored state is not in effect yet is tinted in the role `warning` (`cell-role`) until "Apply
  configuration". A grant held through an implying operation (`implied-by`, and every operation
  implying `Discover`) is shown checked and cannot be changed in that column. An attribute without a
  grant of the operation is not restricted; granting it to a role restricts the attribute to the
  roles granted, and revoking it from the last of them lifts the restriction again.
- A role that is granted an operation on the type (in effect or by a stored rule) none of whose
  grants takes effect gets a row as well, marked ineffective (role `warning` by `row-role`, with a hint after the
  description in the tooltip of the role), so that the grant the coverage check reports as dead can be revoked here.
- A grant held through an implying operation shows a read-only check box.
- A type delegating to an access parent, and a type exempt from access control, has no grants:
  the panel names the access parent by the labels of its type and reference
  (`AccessParentFunction.getLabel()`), or says that the type is exempt, instead of showing a
  matrix.

The matrix is a plain `<table edit-in-place="true">` with a `<dynamic-columns>` per operation (see
[tables](doc:view-layer/tables#column-declarations)) inside a `<switch rebuild="true">`, which
builds the table anew for every selected type, since the columns of a table are computed when it is
built.

The places checking an operation come from the `OperationUseIndex`, the provider this module
contributes to the `operation-uses` of the `SecurityCoverageCheck`. It scans every `*.view.xml` of
the application - `<access-control>` (checked on its `type`, or on the security root without
`object`), `<access>` with `<operation>` (on its `type`, or on what the innermost enclosing unit of
the same file checks) and `<create>` (`Create` on the created type), `<form edit-operation>` (type
not declared) - and the privileged scripts of the configured TL-Script functions (type of the
security object not declared). A view is scanned again when the `ViewLoader` reads it anew. The
coverage check reports a place checking an operation that does not apply to the checked type, or
that is unknown, see
[the coverage check](doc:access-configuration#checking-that-the-definition-is-complete-the-coverage-check).
