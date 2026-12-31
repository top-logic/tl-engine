---
description: Read before writing commands, drops or other action chains in a .view.xml - the named arguments of a chain (command inputs with as, the value names of triggers such as activate-as, value-as, submit-as, link-as), actions with a result and their follow-up actions in <with-result> (result, as), transactions with <with-transaction>, telling the user what model-level code (a ModificationListener) changed in a commit once it succeeded (CommitActions.afterCommit, AfterCommitAction receiving the UpdateEvent of the commit, InfoService), value= on single-value actions, scripts using the arguments as variables, <write-channel clear>, branching with <if> / <switch>, <notify>, uploading files with <upload-command> (accept, multiple, drop, as entry of a menu or on a row), writing a binary value back into a file of the development checkout with <write-resource>, applying a changed language, country or time zone of the user with <apply-regional-settings>, opening a web address with <open-url>, copying a text to the clipboard with <copy-to-clipboard> (confirm, the text a browser refuses to copy), opening a window of a view with <open-window> (singleton-key, channel-values, the popup blocker), context menus with <context-menu> (target-channel, clicked-channel: what the menu was opened on), toolbar groups (command cliques), the key of a command (key: shown in the tooltip and the menu entry, keyHint, aria-keyshortcuts, Ctrl as the command key on the Mac, the Option key, the Shift rule for punctuation, keys typed into text fields) and the overview of the keyboard shortcuts (?, <show-shortcuts/>, ShowShortcutsEvent, the global scope, useKeyboardBinding with a description, KeyboardScopeProvider label, activeShortcuts), offering a command of an enclosing element at a second place with <command-ref> (empty state, context menu, placement NONE), floating action buttons and speed dials with <floating-action>, the access a command declares (<access> with <operation> and <create>), <create-transient>, <persist-transient>, <delete-object>, moving the keyboard focus to an element of the view with <focus element> (its target, its scope, a request waiting for the element to be built, the load check of the id), intrinsic rules following further objects with TypeObservingRule, reverting a commit with <revert-change-set>, long-running jobs with <start-job> / <job-status> (the follow-up actions of a completed job in <with-result> and of a cancelled one in <on-cancel>, a point of no return with jobUncancelable / JobMonitor.uncancelable, closing the display of an ended job, closing a dialog from the follow-up of its job), and a command written in Java (ViewCommand) and how it fails or refuses with a TopLogicException.
order: 50
---

# Commands and actions

## A command is a chain of actions over named arguments

`<generic-command>` (`GenericViewCommand`) runs the `<execute-script>`, `<store-form-state>`, `<enter-edit-mode>`, `<leave-edit-mode>` (which switch the edit mode of the form running the command, see [saving with an action chain](doc:view-layer/forms#saving-with-an-action-chain)), `<confirm>`, `<notify>`, `<verify-identity>`, `<with-transaction>`, `<open-dialog>`, `<open-window>`, `<write-channel>`, `<download>`, `<copy-to-clipboard>`, `<write-resource>`, … actions written inside it as one chain (`ViewActionChain`). A drop, an upload, an activation and every other trigger of a chain runs its actions the same way.

**The arguments of a chain are named values** (`ActionArguments`), and **they flow unchanged through the chain**: every action of the chain sees the same arguments, whatever the actions before it produced. Which names exist is decided by what triggered the chain:

- **A command's `inputs`** — one argument per channel, named after the channel: `inputs="selection as ticket, editMode"` or `<inputs><input channel="selection" as="ticket"/><input channel="editMode"/></inputs>` (`NamedInputs`; `as` renames the argument). The first entry is the **main argument**, the value the command's rules deciding over a single value decide over; its script rules see all arguments (see [branching](#branching-if-and-switch)).
- **A trigger that supplies a value itself** names it; the value is the main argument, and the command's `inputs` are available beside it. Each trigger has a default name and a property renaming it:

  | trigger | name | renamed by |
  |---|---|---|
  | activation of a `<table>` / `<tree-table>` row, a row command column | `row` | `activate-as` on the table |
  | `<on-activate>` of a table column, a press on the value of a cell | `value`, beside `row` and, in `<dynamic-columns>`, `column` | `value-as` on the column, `row-as` on the table, `column-as` on the `<dynamic-columns>` (see [values that open something](doc:view-layer/tables#values-that-open-something-on-activate-on-a-column)) |
  | activation of a `<tree>` node | `node` | `activate-as` on the tree |
  | `<on-submit>` of a `<value-input>` | `value` | `submit-as` on the value input |
  | `<on-link>` of an `<html>` element | `link` | `link-as` on the element |
  | click into a chart (`ClickHandlerConfig`) | `element`, and the names the click handler declares with `parameters` | `as` on the click handler |
  | click on an element of a diagram (`CommandClickHandler`) | `element`, and the names the click handler declares with `parameters` | `as` on the click handler (see the article `view-layer/flow-diagrams` of `tl-react-flow-server`) |
  | upload command (`UploadCommand`) | `file`, beside the value of the trigger that started it (`row`, …) | `as` on the command |
  | `<file-drop>` | `file` and its `paths` plus the references of a `<drop>` | `as`, `paths-as`, and those of a `<drop>` (see [dropping files](doc:view-layer/file-drop)) |
  | `<drop>` | `objects` and their `paths` plus its references `target` / `parent` / `before` | `as`, `paths-as`, `target-as`, `parent-as`, `before-as` (see [drag and drop](doc:view-layer/tables#drag-and-drop-of-table-rows)) |

- **A command with neither inputs nor a trigger value** has the single argument `input`, whose value is `null` (`CommandArguments.DEFAULT_ARGUMENT`).

An action that has to wait — `<confirm>`, which opens a dialog — suspends the chain and resumes it from the dialog's answer, or aborts it on cancel. While the question is open, others go on working. On the affirmative answer the command is therefore checked once more (`ConfirmedContinuation`): if an object among its arguments has been deleted, or if its executability rules forbid it now, the chain is aborted and the user is told the reason. The same holds for `<verify-identity>` and `<verify-second-factor>`. Its affirmative answer is drawn in the tone of the command (see [the tone of a command](#the-tone-of-a-command)): destructive when what follows it in the chain is destructive — a `<delete-object/>`, also nested in a `<with-transaction>` or a branch — or when the command is destructive by its configuration: a command deleting by `<execute-script>` says so with `tone="danger"`. The dialog shows the message of a `<confirm>` with its line breaks, so a message is structured into lines with `\n` — the escape of a TL-Script string literal (`#('Delete milestone {0}?\nDue: {1}'@en)`), and equally a line break in a `ResKey` from Java; `<verify-identity>` (`VerifyIdentityAction`) is the same shape with the answer being the proof that the person at the keyboard still is the holder of the session's own account, given with any factor the account has; the user chooses among them in one dialog. The password is offered only to an account that has one (`AuthenticationDevice#hasPasswordLogin`), and the account's `AuthenticationDevice` checks it. A sign-in at an external identity provider is offered for the login method that established the session and for every method the account has a connected identity at (`LoginMethod#isLinked`, with `canIdentify()`). It re-authenticates in a second browser window — the provider's answer returns to the authentication servlet, which completes the pending `IdentityVerifications` entry and resumes the chain in the window that asked (a failure of the resumed chain is shown in that window like any other command failure, through `CommandErrors`, and leaves the confirmed identity itself standing). Further factors are `IdentityFactor`s that modules list in the `IdentityFactorsConfig` of their configuration fragment (e.g. the passkeys of `tl-security-passkey`), each offered as a button when `isOffered` answers for the account. An account whose only factor is one sign-in is sent to a dialog waiting for that sign-in directly. Whichever factor answers first settles the chain; the others are withdrawn, so a sign-in arriving later continues nothing. `<identify-externally handler="..."/>` (`IdentifyExternallyAction`) waits the same way for a sign-in at the login method its input names (a `LoginMethod` ID whose method `canIdentify()`), whichever method established the session. It hands the identity the provider confirms to the configured `IdentityVerificationHandler` with the session's account, resumes the chain when the handler accepts it, and shows the handler's reason and aborts when it refuses or fails. Both actions answer in the window that ran the command, never in the window of the provider's sign-in: a sign-in as another account (`<verify-identity>`) or one that comes back after the token has expired (`IdentityVerificationHandler#expired`) also shows its reason there and aborts (`ChainAwaitingIdentity`). A result that reached that window is `VerificationResult#delivered()`, and the sign-in window closes itself. It fails closed: a cancelled prompt, an account without any factor, or a context without a dialog all abort; an abort skips the remaining actions and runs the compensations the executed actions registered, newest first, as does a failure.

## Uploading files: `<upload-command>`

An `<upload-command>` (`UploadCommand`) opens the file chooser of the browser and runs its actions once per uploaded file, one file after the other, with the file as argument `file` (renamed by `as`):

```xml
<upload-command accept="image/*,.pdf" multiple="true">
	<with-transaction>
		<execute-script function="{ doc = new(`demo.documents:Document`); $doc.set(`demo.documents:Document#data`, $file); }"/>
	</with-transaction>
</upload-command>
```

- **`accept`** lists the accepted file types, separated by commas: MIME types (`application/pdf`), MIME patterns (`image/*`) and file extensions (`.pdf`). The default `*` accepts every file. The file chooser offers matching files, and the server checks every uploaded file: a file matches by its name or by the content type the browser declared for it, regardless of case. The generic type `application/octet-stream` as declared type proves nothing, then the name decides. The content of the file is not inspected, so actions that depend on it must check it themselves.
- **A file that is not accepted is reported like a file whose actions fail**: the message names the file and the reason, no action runs for it, and the remaining files are processed.
- **`multiple="false"`** (default `true`) accepts a single file: an upload of several files is refused as a whole with one message.
- **`drop="true"`** (default `false`) lets the user also drop files on the surface carrying the command - its panel, dialog or data list, or its button where there is no such surface. They are processed like files picked with the button; see [dropping files from the desktop](doc:view-layer/file-drop).
- **The rules** of the command (`<executability>`, `<access>`) decide whether files may be uploaded at all, before there is a file. They see the `inputs` and the value of the trigger, never the file.

### An upload in a menu, on a row or a tile

An upload command stands wherever a command does: as entry of a [context menu](#context-menus-context-menu), among the `<row-commands>` of a table or a data list, on a tile, as `<on-activate>` of a double click. Triggered there, it opens the file chooser. What it was triggered on is an argument beside the file, and the default argument of its rules. This entry in the menu of a table replaces the file of the row the menu was opened on:

```xml
<context-menu target-channel="target">
	<commands>
		<upload-command
			inputs="target as document"
			multiple="false"
			placement="CONTEXT_MENU"
		>
			<label>
				<en>Replace file</en>
				<de>Datei ersetzen</de>
			</label>
			<executability>
				<null-input-disabled/>
			</executability>
			<with-transaction>
				<execute-script function="$document.set(`demo.files:Document#data`, $file)"/>
			</with-transaction>
		</upload-command>
	</commands>
	<table>…</table>
</context-menu>
```

A trigger supplying the object itself, such as the row command column of a `<table>`, hands it over under its own name (`row`, or the name given by `activate-as`) without an entry in `inputs`.

## Actions with a result: `<with-result>`

The result of an action does not reach the actions *following* it. An action with a useful result takes its **follow-up actions in its `<with-result>` element** (`WithResultActions`, `WithResult`); they run once the action has completed — including a commit the action does itself, so a follow-up action never sees an uncommitted object — with the arguments of the chain, extended by the result under the name `result`, or the name the `as` of `<with-result>` gives. The result is their default value. An inner name shadows an equal outer one. Once the follow-up actions are done, the chain goes on with the siblings of the action, which see the arguments without the result.

```xml
<generic-command inputs="model" placement="BUTTON_BAR">
  <store-form-state/>
  <persist-transient container="container" reference="milestones">
    <with-result>
      <write-channel name="selection"/>
      <close-dialog/>
    </with-result>
  </persist-transient>
</generic-command>
```

- **Actions with a result**: `<execute-script>` and `<evaluate-script>` (the value of the script), `<create-transient>`, `<persist-transient>`, `<read-form-object>`, `<store-form-state>`, `<link-element>`, `<remove-element>`, `<start-job>`, `<create-account>`, `<set-password>`, `<with-transaction>` (the result of its last inner action, see [transactions](#transactions-with-transaction)) and the load actions of the administration views. Chains of producers nest: `<store-form-state><with-result><persist-transient><with-result><write-channel name="selection"/></with-result></persist-transient></with-result></store-form-state>`.
- An action with a result accepts follow-up actions only inside its `<with-result>`; an action written directly into it is a configuration error.
- **Actions without a result**: `<open-dialog>` (the chain goes on once the dialog is open), `<open-window>`, `<write-channel>`, `<close-dialog>`, `<close-popover>`, `<delete-object>`, and the containers `<if>` and `<switch>`. The actions inside a container run with the arguments the container sees; a sibling following the container does not see what happened inside, so an action working with a result produced inside a branch is nested there too.

## Transactions: `<with-transaction>`

`<with-transaction>` (`WithTransactionAction`) runs the actions written inside it in one transaction with the arguments of the chain, commits it with its `<commitMessage>` (filled with the label of the default argument) and results in the result of its last inner action. When an inner action throws, the transaction is rolled back and the command fails.

The actions in the transaction only read and modify the model. An action that changes the state of the view — `<write-channel>`, `<open-dialog>`, `<close-dialog>`, `<close-popover>`, `<notify>`, `<show-object>`, `<show-view>`, `<download>`, `<write-resource>`, `<open-url>`, `<copy-to-clipboard>`, `<open-window>`, `<scroll-to-anchor>`, `<history-back>`, the wizard and tile-stack navigation, … (`ViewAction#changesViewState()`) — would keep its effect when the commit fails, e.g. a channel holding an object that was never created. Configured inside the transaction, it is reported as a configuration error when the view is loaded. It belongs to the `<with-result>` of the transaction, whose actions run only after a successful commit, with the arguments of the chain and the result of the transaction under the name `as` gives (`result` without one):

```xml
<generic-command inputs="model" placement="BUTTON_BAR">
  <store-form-state/>
  <with-transaction>
    <commitMessage><en>Created ticket {0}.</en><de>Ticket {0} angelegt.</de></commitMessage>
    <persist-transient>
      <with-result as="created">
        <execute-script function="$created.set(`demo.tickets:Ticket#status`, `demo.tickets:TicketStatus#closed`)"/>
      </with-result>
    </persist-transient>
    <with-result>
      <write-channel name="selection"/>
    </with-result>
  </with-transaction>
  <close-dialog/>
</generic-command>
```

- The follow-up actions of an action *inside* the transaction run inside it as well, before the commit, so they are model operations too — like the `<execute-script>` setting the status above.
- The actions of the `<with-result>` of the transaction run outside the transaction, as its follow-up actions: they may suspend (a `<confirm>`, an `<open-dialog>`) and abort the chain, the committed changes stay. Their scripts see the result as a variable, and the script editor offers it.
- Inner actions must complete synchronously; a `<confirm>` or another suspending action inside a transaction fails, place it before the `<with-transaction>`.
- A `<with-transaction>` nested in the actions of another transaction commits with the outer one; its `<with-result>` then still runs inside the outer transaction and is restricted the same way.
- A `<store-form-state/>` inside the transaction stores the input of the form in it. The form holds the input as unsaved changes until the commit, and keeps it when the commit fails; `<leave-edit-mode/>` therefore follows the `<with-transaction>`: `<with-transaction>` ... `</with-transaction>`, then `<leave-edit-mode/>` (see [saving with an action chain](doc:view-layer/forms#saving-with-an-action-chain)).

### Reporting implicit changes after the commit

Model-level code that changes data during the commit on its own account — a `ModificationListener` whose `Modification` adjusts related objects — cannot tell the user directly: the commit may still be vetoed (a `CommitChecker`, a model constraint) or roll back. It registers an `AfterCommitAction` on the `CommitActions` handle it is given instead. The action runs once, in the committing thread, after the outermost transaction has committed; on a rollback or a failed commit it is dropped. Code that holds the `Transaction` registers the same way, since `Transaction` is a `CommitActions` handle. The action receives the `UpdateEvent` of the commit — its revision number (`getCommitNumber()`), the created, updated and deleted objects and the change set (`getChanges()`), including the changes of the `Modification`s — or `null` for a commit without changes.

```java
@Override
public Modification createModification(KnowledgeBase kb, CommitActions commitActions,
		PendingChanges changes) {
	List<TLObject> adjusted = collectAdjusted(changes.getUpdated());
	if (adjusted.isEmpty()) {
		return Modification.NONE;
	}
	return () -> {
		adjust(adjusted);
		commitActions.afterCommit(changes -> InfoService.showInfo(
			I18NConstants.RELATED_OBJECTS_ADJUSTED, I18NConstants.RELATED_OBJECTS_ADJUSTED_DETAIL));
	};
}
```

The action reports through `InfoService` (`showInfo`, `showWarning`, `showError` with a summary and an optional detail `ResKey`), which reaches the user in both UIs: a classic layout shows it in its info area, a React window in the snackbar of its `ErrorSink`.

The declarative way to react on changes within the commit, without writing a `ModificationListener`, are handlers annotated in the model to an attribute (`<change-handlers>`) or a type (`<lifecycle-handlers>`), see [reacting to changes in the commit](doc:model/change-handlers).

## Actions processing one value: `value`

`<write-channel>`, `<open-dialog>` (the value it binds into the dialog), `<delete-object>`, `<persist-transient>`, `<show-object>`, `<show-view>`, `<download>`, `<write-resource>`, `<open-url>`, `<copy-to-clipboard>`, `<scroll-to-anchor>`, `<wizard-goto>` and the other actions working on a single value (`WithValueArgument`) process the **default argument**: the innermost result of an enclosing action, or the main argument of the trigger outside of follow-up actions. `value="<name>"` selects another argument by name:

```xml
<generic-command inputs="selection as ticket, project">
  <execute-script function="$project.get(`demo.tickets:Project#lead`)">
    <with-result>
      <write-channel name="lead"/>                      <!-- the result -->
      <write-channel name="lastTicket" value="ticket"/> <!-- an argument by name -->
    </with-result>
  </execute-script>
</generic-command>
```

**`<write-channel name="…" clear="true"/>`** empties a channel instead of writing a value; it selects no argument, so `clear` and `value` exclude each other.

## Scripts use the arguments as variables

Every script of a chain — the `function` of `<execute-script>` and `<start-job>`, the `test` of `<if>`, the `value` of `<switch>` and the `match` / `test` of its cases, the `expr` of `<confirm>`, `<notify>` and `<copy-to-clipboard>`, the `file-name` of `<download>`, the `url` of `<open-url>`, the `<channel-values>` of `<open-window>`, the `target` of `<scroll-to-anchor>`, `<evaluate-script>`, and the `refuse-if` of a `<drop>` — **uses the arguments defined at its position as variables, without declaring them** (`ActionEnvironment`): `$ticket`, `$result`, `$objects`. A script has no lambda header; one that declares parameters anyway is a function and computes nothing.

- The names are known when the view is loaded: every trigger and every action with a result declares the names it defines, and the actions, the `<executability>` rules and the `<access>` checks are compiled against the names of their position (`ActionScope`). A script using a name that is not defined there is a **configuration error** reported at load time; the script editor offers exactly the defined names for completion.
- **An action's own `inputs`** (`<execute-script>`, `<if>`, `<confirm>`, `<notify>`, `<download>`, `<open-url>`, `<copy-to-clipboard>`, `<start-job>`) add one variable per channel, named after the channel or its `as`, behind the arguments of the chain: ``<execute-script function="$context.add(`m:Container#items`, $ticket)" inputs="context"/>``.
- The `<bind expr>` and `label-expr` of `<show-view>` / `<show-views>` are scripts of the chain as well; a `<bind>` without `expr` receives the value the action processes.
- **The `label-expr`, `tooltip-expr`, `image-expr` and `active-expr` of a command see the arguments of the command**: its inputs, the value its trigger supplies and its parameters, each once (`CommandArguments`).
- **Each of these scripts implements a function** (`ActionFunction`; `ActionValueFunction` for the `match` / `test` of a `<case>`, which take the switch value; the scripts of `<start-job>` and `<drop>` excepted). A value that is a qualified class name configures a Java implementation in place of the script; it reads the arguments and the inputs by name from the `ActionValues` it is called with, which also give it the context the action executes in. A static method taking the `ActionValues` is referenced by its class and name (`my.app.Actions#close`, see [a static method as implementation](doc:tl-script-properties#a-static-method-as-implementation)).
- **Executability rules see the arguments of their command** in the same way: `<visible-if expr="$ticket != null"/>` and `<disabled-if expr="…"/>` use the command's inputs (named after their channels or their `as`) and the value its trigger supplies (the activated row, the uploaded file) as variables. The button state is computed from the same arguments the command runs with; before a trigger supplied its value, that argument is `null`. A rule guarding a single value of an element sees it under the name the element gives it: the dragged row of a table as `row` (`row-as`), the node of a tree as `node` (`node-as`), the card of a board as `element` (`element-as`), the target of a drop as `target` (`target-as`), the object of a `<form>` in its `edit-executability` as the form's `input` channel name, and the rules of a `<drag>` / `<drop>` as a whole the values of their `inputs` (with `as`), which the rules for a single row, node, card or target see as well.
- The scripts of channels and elements outside a chain see named variables as well: the values of their inputs and the values the element supplies (see [named inputs](doc:view-layer/channels#named-inputs-variables-instead-of-parameters)); [which names a script sees](doc:view-layer/channels#which-names-a-script-sees) lists them for every script of the view layer, the scripts of a chain included.

```xml
<value-input value="jump">
  <on-submit>
    <execute-script function="all(`demo.tickets:Ticket`).filter(t -> $t.get(`demo.tickets:Ticket#name`) == $value).firstElement()">
      <with-result>
        <if test="$result != null">
          <then>
            <write-channel name="ticket"/>
          </then>
          <else>
            <notify kind="warning" stop="true" expr="#('No ticket {0}.'@en, 'Kein Ticket {0}.'@de).fill($value)"/>
          </else>
        </if>
      </with-result>
    </execute-script>
  </on-submit>
</value-input>
```

`<confirm mark-invisible="true"/>` names each invisible character of the question by its code where it stands. Set it where the question quotes a text from outside the application, for example the title of a chat to delete: a character that turns the writing direction would otherwise change how the question reads. The rows of a list have [the same option](doc:view-layer/lists), so has [a field](doc:view-layer/forms).

`<notify>` (`NotifyAction`) tells the user something from inside the chain. Its `expr` computes the message over the arguments, exactly like every other script of an action; a result of `null` or an empty text is nothing to say — so the message itself decides whether the user hears anything. `kind="info|warning|error"` (`info` by default) says how serious the notice is, `display="snackbar|dialog"` (`snackbar` by default) where it is read: a snackbar passes by beside the user's work and is shown synchronously, while a dialog is a single-OK message that suspends the chain until it is acknowledged, exactly as a `<confirm>` does (a chain running headless has no dialog to open and falls back to the snackbar). Either way the notice changes the state of the view, so after a model change it is placed in the `<with-result>` of the transaction, where it reports only what was committed. `stop="true"` ends the chain after the notice: the compensations of the actions before it run, the remaining actions are skipped, and nothing is logged or reported beyond the message — the notice *is* the outcome. That is what separates it from a failure raised by the TL-Script `throw(#('…'@en, '…'@de))` inside an `<execute-script>`, which travels the error path: it is logged and reported through `CommandErrors` like any other failure of the command. A message shown as a dialog keeps its line breaks, as the message of a `<confirm>` does.

## Branching: `<if>` and `<switch>`

Two actions branch the chain by a script over its arguments. `<if>` decides between two chains; `<switch>` computes a switch value with its `value` script (the default argument when no `value` is configured) and gives it to the `<case>`s, each of which either names the value it stands for with `match` or decides with a `test` condition. The scripts of the cases see the switch value as the variable `value`, or the name the switch's `as` gives:

```xml
<generic-command inputs="ticket">
  <switch value="$ticket.get(`demo.tickets:Ticket#status`)" as="status">
    <case match="`demo.tickets:TicketStatus#closed`">
      <with-transaction>
        <execute-script function="$ticket.set(`demo.tickets:Ticket#status`, `demo.tickets:TicketStatus#open`)"/>
      </with-transaction>
    </case>
    <case test="$status == null">
      <confirm expr="#('The ticket has no status.'@en)"/>
    </case>
    <default>
      <with-transaction>
        <execute-script function="$ticket.set(`demo.tickets:Ticket#status`, `demo.tickets:TicketStatus#closed`)"/>
      </with-transaction>
    </default>
  </switch>
</generic-command>
```

- The chosen branch runs as a *nested* chain (`ViewActionChain.nest`) with the same arguments as the branch action. A branch that is not configured — a missing `<else>`, a `<switch>` without a matching case and without a `<default>` — does nothing, so a branch never breaks the chain. An action that needs a result produced inside a branch is nested into that branch.
- An abort inside a branch aborts the whole command, and a compensation registered inside a branch takes its place in the enclosing chain's unwind: it runs whenever the command is later aborted or fails, before the compensations of the actions preceding the branch. A `<confirm>` therefore works inside a branch exactly as beside it, including the suspension: the branch may resume long after the command returned.
- `<if>` reads its condition in the fuzzy sense of TL-Script, so an object stands for a true condition and nothing (`null`, an empty list, an empty text) for a false one. A `<case match="…">` holds an expression that matches when the switch value equals its value under the TL-Script comparison (`==`), so a classifier is written as `` `module:Enumeration#literal` ``, a text as `'text'` and a number as the number it is. A `<case test="…">` holds a condition read in the same fuzzy sense as an `<if>` condition; a case configures exactly one of the two. Without a `value` script the switch value is the default argument, so `<switch><case test="$value == null">` decides on the main argument of the command.
- **`<executability>` guards the command with rules over its arguments**: `<visible-if expr="…"/>` hides the command while its predicate over the arguments (see above) does not return `true`; `<disabled-if expr="…"/>` keeps it visible but disabled and takes the reason from its script — no value or `false` means executable, `true` disables it with a generic reason, a resource key or a text disables it with that reason, which the button shows as its tooltip. A rule that inspects objects beyond the main argument needs those types in the command's `observed-types`, otherwise their changes do not re-evaluate it (`<delete-veto-disabled/>` follows every change of its own); a change of any of the command's input channels re-evaluates it. A rule deciding over a single value (`<null-input-disabled/>`, `<delete-veto-disabled/>`, …) decides over the main argument: the trigger's value, otherwise the first input. `<null-input-disabled/>` and `<null-input-hidden/>` name the arguments they check with `inputs="…"`: `<generic-command inputs="owner, attachment">` with `<null-input-disabled inputs="attachment"/>` is disabled while no attachment is selected, whatever the owner; with several names the command is disabled (or hidden) as soon as one of them is `null`. A name that is not an argument of the command is a configuration error.
- **`<access>` declares what the command does in the model**: `<operation name="Write" object="$ticket" type="demo.tickets:Ticket"/>` offers the command only to a user holding `Write` on the ticket (without `object`, on the object of the enclosing UI unit with an `<access-control>`, or on the security root); `<create in="$ticket" reference="demo.tickets:Ticket#comments"/>` only to a user who may create a comment in the ticket (the created type is the type of the reference unless `type` names a specialization; an abstract type passes where at least one concrete specialization may be created). All checks must pass; they are decided by the model access rights and come after the `<executability>` rules, see [the access of a command](doc:view-layer/access-control#commands-the-access-they-declare).

## Toolbar groups: command cliques

A command names its clique (`clique="…"` on any view command, default `create`); the commands of one clique form one group of the toolbar (`ToolbarBuilder`). Which cliques exist, in which order their groups are displayed, and whether a group is shown inline or folded into a menu is application configuration of the `CommandCliqueService` — the standard cliques are configured in `tl-layout-view.conf.config.xml`: `create`, `edit`, `delete`, `commit`, `navigate` inline, then `view`, `export` and `more` as menus. A menu clique carries a `label` (a `ResKey`, resolved in the user's language when the toolbar is built) and optionally an `icon` (a `ThemeImage`); a menu with an icon shows the label as the trigger's accessible name, one without shows it as the trigger's text. The clique decides where a command is placed, not whether it is destructive. Its tone is a property of its own, see [the tone of a command](#the-tone-of-a-command).

An application adds or relabels a clique in its own configuration; entries are keyed by `name`, so an entry with an existing name overrides that clique, and a new name is appended (or placed with `config:position`/`config:reference`):

```xml
<config service-class="com.top_logic.layout.view.command.CommandCliqueService">
	<instance>
		<cliques>
			<clique name="more" display="menu" icon="css:bi bi-three-dots">
				<label><en>Actions</en><de>Aktionen</de></label>
			</clique>
			<clique name="report" display="menu"
				config:position="before" config:reference="more"
			>
				<label><en>Reports</en><de>Berichte</de></label>
			</clique>
		</cliques>
	</instance>
</config>
```

A clique that is not configured is not an error: its commands form an inline group without label after the groups of all configured cliques.

### The tone of a command

Whether a command is destructive is its *tone* (`tone="…"` on any view command, `default` or `danger`, `ButtonTone`). The tone colours the command's button or menu entry and the affirmative answer of every `<confirm>` in its chain, so a command in the overflow menu can be destructive as well:

```xml
<generic-command name="closeWorkspace" clique="more" tone="danger">
  <confirm expr="..."/>
  <execute-script function="..."/>
</generic-command>
```

- **A set `tone` always wins** — over the clique and over the actions: `tone="default"` draws also a command in the clique `delete`, or one with a `<delete-object>` in its chain, and its confirmations as ordinary.
- **Without `tone`**, the tone follows what the command does: a command with a destructive action (`<delete-object>`, also nested) is destructive, and so is a command in the clique `delete` whatever its actions are.

The tone a command takes from its configuration is resolved in one place, `CommandCliques#tone(ViewCommand.Config)`; without one, the tone of its actions applies (`ViewCommand#getTone()`).

## Icon, label or both: the display mode

Whether a button shows the command's icon, its label or both is the command's `display="icon-only|icon-label|label-only"` (on any view command, `ViewCommand.Config#getDisplay`). An icon-only button shows its label as tooltip. `icon-only` on a command without an `image` is refused with a warning, and the button shows its label; a command with an image that requests nothing shows icon and label. A command scope sets the default for every button it renders whose command requests no mode: `command-display` on `<panel>`, `<window>` and `<full-page>` (`CommandScopeElement`) applies to the configured commands and to those contributed by child elements (e.g. a form's edit and save buttons), and `command-display` on `<accordion>` (default `icon-only`) to the buttons of its section headers; the command's own `display` always wins.

A `<button>` (`ButtonElement`) shows its one command the same way, so its mode is set on its command:

```xml
<button appearance="ghost" size="small">
	<generic-command
		display="icon-only"
		image="css:bi bi-x"
	>
		<label><en>Close</en><de>Schließen</de></label>
	</generic-command>
</button>
```

The command of a `<button>` and of a `<command-item>` in the sidebar is written directly in it with its tag. The form `<action class="...">` names the implementation class instead, for a command without a tag.

## The same command at a second place: `<command-ref>`

`<command-ref name="...">` (`CommandReference`) offers a command of an enclosing element once more: the toolbar command *Create* again as *Create first ticket* where the list is empty, or in a context menu. The original gets a `name`, the reference names it:

```xml
<panel>
	<commands>
		<generic-command name="createTicket"
			image="css:bi bi-plus-lg"
			key="F4"
			placement="TOOLBAR"
		>
			<label><en>Create</en><de>Anlegen</de></label>
			...
		</generic-command>
	</commands>
	<visible-if expr="$tickets.isEmpty()" input="tickets">
		<button>
			<command-ref name="createTicket">
				<label><en>Create first ticket</en><de>Erstes Ticket anlegen</de></label>
			</command-ref>
		</button>
	</visible-if>
	...
</panel>
```

- **Both offers are the same command.** The second one runs in the context of the original, with its inputs, rules, access checks and dirty check, and shows its label, icon and executability as they are at any time. A referenced `<upload-command>` opens the file chooser. The default message of a commit names the label of the original, so the history reads the same whichever of the two was used. While the command is processed, a second activation is ignored, whichever of its places it comes from.
- **A reference stands wherever a command does**: in a `<button>`, a `<command-item>`, in `<commands>` of an element further inside, a menu, a `<form>`, an `<alert>`, the `<handler>` of a `<chart>` or a `<flow-diagram>` (the object of the clicked element then takes the place of the first input), as `<on-activate>` of a table (the activated row then takes the place of the first input of the command).
- **What can be set at the reference**: `label`, `image`, `tooltip`, `display`, `placement` and `clique`. A value set there replaces the one of the original, also one computed by `label-expr`, `image-expr` or `tooltip-expr`. Any other property is refused when the view is loaded.
- **`placement`** says where the second offer appears; without it, the one of the original applies. So a toolbar command gets into a `<context-menu>` by `placement="CONTEXT_MENU"` at the reference. A command with `placement="NONE"` has no button of its own and is offered by its references only; in the `<commands>` of a panel, such a reference needs a `placement` to be seen. A `<button>` shows its command whatever the placement is.
- **`clique`** says which group of a toolbar or menu the second offer stands in; without it, the one of the original applies. A command of the folded clique `more` becomes a button of its own by another clique at the reference. The tone does not change with it: a deleting command stays destructive in every clique.
- **The `key` stays with the original.** The second offer neither triggers on it nor shows it.
- **What can be referenced**: the commands declared in the `<commands>` of an element around the reference - `<panel>`, `<window>`, `<full-page>`, a section of an `<accordion>`, and the `<app-bar>` for the content of the `<app-shell>`. The innermost element declaring the name wins. A command of the same `<commands>` list is not around the reference. A dialog starts anew: its content does not see the commands behind it. Commands that a form or a table contributes to the toolbar around it (*Edit*, *Save*, the `<commands>` of a `<form>`) come and go with their element and have to be offered there.
- An unknown name fails when the element is displayed; the message gives the name, the place in the view file and the names available there.
- Demo: *Commands at two places* (`demo/command-ref-demo.view.xml` in `com.top_logic.demo.react`).

## A badge at the button

A command carries a badge - a count or a dot at its button, its menu entry and its `<command-item>` in the sidebar - through `badge`, `badge-role` and `badge-label` on its configuration (`ViewCommand.Config` mixes in `WithBadge`). The badge stands after the label, over the corner of the icon of an icon-only button, and is part of the button's accessible name. The value rules and how the badge follows the model are described in [Badges](doc:view-layer/badges).

## A toggle: `active-expr`

A command whose effect can be in force - a button that opens and closes a panel, a filter that is on or off - is a toggle: its `active-expr` is an expression over the command's arguments like `label-expr`, `image-expr` and `tooltip-expr`, evaluated whenever those are. While it yields a value TL-Script takes as true, the button is shown pressed; assistive technology reads the button of a toggle as pressed or not pressed (`aria-pressed`). A command without `active-expr` is no toggle.

```xml
<generic-command image="css:bi bi-layout-sidebar-reverse" inputs="railOpen" active-expr="$railOpen">
	<label><en>Side rail</en></label>
	<execute-script function="!$railOpen">
		<with-result>
			<write-channel name="railOpen"/>
		</with-result>
	</execute-script>
</generic-command>
```

## Keys: `key` and the overview of the keyboard shortcuts

A command runs on a key with `key` (`ViewCommand.Config#getKey`): a key, optionally after modifiers joined by `+`, e.g. `F2`, `Ctrl+S`, `Shift+ArrowDown`, `Ctrl+Enter`, `Delete`. The modifiers are `Ctrl`, `Alt`, `Shift` and `Meta`; a key is a character or a key name of the browser (`Enter`, `Escape`, `Space`, `ArrowUp`, `Home`, `PageDown`, `F1` to `F12`, ...), in any case. The key holds where the button of the command stands: on the page, in its dialog or window while it is open, in a table while the table has the focus. It holds while its button is drawn and enabled: the buttons in the body and the button bar of a minimized panel are not drawn and hold no key, while the commands of the toolbar in its head stay visible and usable, and so do their keys. Without `key`, a dialog gives its single or primary button `Enter` and its cancel action `Escape`.

**Two commands with the same key.** The keys are asked from the innermost area outward - an open dialog, a table with the focus, the page - and the first area binding the key runs it; an open dialog or window keeps every key from the page behind it. Within one area, the command whose button was drawn last runs. While it is disabled or hidden, it passes the key on to the command with the same key drawn before it in the same area, and only when none of them runs, to the area around it. The overview of the keyboard shortcuts lists the command that would run.

**Keys the browser keeps.** The browser and the operating system handle some keys before the page sees them, so a command cannot use them: `Ctrl+W`, `Ctrl+T` and `Ctrl+N` (closing a tab, opening a tab or a window; on a Mac ⌘W, ⌘T, ⌘N), ⌘Q on a Mac, and depending on the browser `F11` (full screen) and `F12` (developer tools). `F5` and `Ctrl+R` reach the page, but a command on them takes the reload away from the user. A key that a focused control answers itself - the arrow keys and Enter in an open menu or dropdown list, the keys of an input method while it composes a word - runs no command either.

```xml
<generic-command key="Ctrl+S" image="css:bi bi-floppy" display="icon-only">
	<label><en>Save</en><de>Speichern</de></label>
	...
</generic-command>
```

**The key is shown.** The tooltip of the button names the key after its text - "Save (Ctrl+S)", also at a button with a visible label - and an entry of a menu (a command of the `more` clique, an entry of the user menu) shows it at the end of its line. Assistive technology reads it from `aria-keyshortcuts`. Only the command's own `key` is shown: the server marks the button with `keyHint` (`ReactButtonControl#setKeyHint`, a property of the button's state beside `keyGesture`), so the `Enter` and `Escape` a dialog derives work without being written at its buttons.

**`Ctrl` is the command key of the platform.** On a Mac (also an iPhone or iPad), `Ctrl` in a key means ⌘, and a key with `Meta` is the same key. The Control key of the Mac triggers no command: its combinations belong to the system and the text fields there. The controls keep it where the Mac convention is Control (Ctrl+Space opening the suggestions of a field). The display follows the platform: elsewhere the key names are translated ("Strg+Umschalt+S" in German), on a Mac they are the symbols of the system in its order (⌥⇧⌘S, ↩, ⎋, ⌫, ↑).

**Alt is the Option key (⌥) on a Mac.** With a letter or a digit, ⌥ types a special character there (⌥S gives "ß"), so the key is taken from the position of the key on the keyboard: `Alt+S` runs at ⌥S. The position is the one of a US keyboard: on a keyboard where letters sit elsewhere, the key labelled differently runs it - on a German keyboard `Alt+Z` runs at ⌥ and the key labelled Y, on a French one `Alt+A` at ⌥ and the key labelled Q. A key whose letter matters on every keyboard uses `Ctrl` instead.

**Shift is no part of a punctuation key.** For a character that is neither a letter nor a digit, the character already says whether Shift was held: `?` and `Shift+?` are the same key, and on most keyboards `?` takes Shift. A key is written as the character it types, `?`, `/`, `+`. With a letter or a digit, Shift counts: `Shift+A` and `A` are two keys.

**The keys of a field stay with the field.** While the focus is in a text field (also a field for a number, a date or a time), a multi-line text or a rich-text editor (an element editable in place), these keys run no command:

- a key typing a character without `Ctrl`, `Meta` or `Alt` - a letter, a digit, a punctuation character -, which is typed; in a native select it picks the option starting with it;
- the arrow keys, `Home`, `End`, `PageUp` and `PageDown`, `Delete`, `Backspace` and `Space`, also with a modifier (`Shift+ArrowDown` extends the selection of the text, `Ctrl+Backspace` deletes a word);
- `Ctrl+A` (⌘A on a Mac), which selects the text of the field;
- in a multi-line text or a rich-text editor, `Enter` without `Ctrl` or `Meta`, which starts a new line; `Ctrl+Enter` runs its command from there.

On a focused button, `Enter` presses that button. Function keys, `Enter` in a single-line field, `Escape` and the other keys with `Ctrl`, `Meta` or `Alt` run their commands from a field, e.g. `F2` or `Ctrl+S` while the user writes. A command that should work from a field therefore uses such a key; a single letter works only outside a field.

### The overview of the keyboard shortcuts

`?` opens a dialog listing the keys that are in force where the user is, with what they do; the entry "Keyboard shortcuts" of the user menu and the action `<show-shortcuts/>` (`ShowShortcutsAction`, which sends `ShowShortcutsEvent` to the browser) open it as well. A chain running without a window opens nothing and goes on with its value.

```xml
<generic-command image="css:bi bi-keyboard">
	<label><en>Keyboard shortcuts</en><de>Tastenkürzel</de></label>
	<show-shortcuts/>
</generic-command>
```

The overview groups the keys by the area they hold in, innermost first: a dialog or window that is open, a table with the focus, then the page, and last the keys holding everywhere. An open dialog hides the keys of the page behind it, so the overview opened in a dialog lists only the keys of the dialog. A command is listed by its label, without one by its tooltip, and only while it is enabled and shown; a key covered by the same key of an inner area is listed only there. The keys of one area doing the same - Shift with each arrow key extending the selection of a table - stand in one row. Escape, the close buttons and a press beside the dialog close it.

`?` is a key of the global scope: the keys there hold on every surface of the page, also in a modal dialog, which keeps every other key of the page from running. The dispatcher asks the global scope after all others, so a binding of the same key on the page or in a dialog wins.

### Keys of a control (React)

A control binds a key with `useKeyboardBinding(gesture, handler, describe?)` of `tl-react-bridge` in the keyboard scope around it - the page, or the `KeyboardScopeProvider` of a dialog, a window or a table. The handler answers `false` to decline the key, which then goes to the scope outside. `describe` names what the key does for the overview of the keyboard shortcuts: it answers the name in the language of the user interface, or `null` while the key is not in force (the key is then listed by the scope outside, as it would run there). A binding without `describe` is not listed. A scope names its group by the `label` of its `KeyboardScopeProvider` (the title of a window, "Table"); `modal` makes it hide the scopes behind it.

```tsx
const i18n = useI18N(I18N_KEYS);
useKeyboardBinding('Ctrl+D', () => {
  if (disabled) return false;
  duplicate();
  return true;
}, () => (disabled ? null : i18n[KEY_DUPLICATE]));
```

`EscapeToClose` of `tl-react-bridge` binds Escape of a dialog, named "Close". A key holding on every surface is bound in the global scope: `addBinding(globalScope(), gesture, handler, describe)`. `activeShortcuts()` returns the keys in force with their names, `showShortcuts()` opens the overview.

## Floating actions: `<floating-action>`

`<floating-action>` (`FloatingActionElement`) offers the one or few actions a page is about - adding an entry to a list, starting a conversation - as round buttons floating over a corner of the content, instead of a button among others in the toolbar. Its commands are written directly inside it, like the `<action>` of a `<button>`, either by the tag of the command or as `<action class="…"/>`; at least one is required. Each command decides with its own rules whether its action is shown and executable, and the element adds no rules of its own.

- **One action** is a round floating action button showing the command's icon, with its label as tooltip; a command with `display="icon-label"` shows its label beside the icon (an extended button).
- **Several actions** form a speed dial: a round button (`image`, default a plus sign; `label`, its tooltip and accessible name) that opens the actions beside it, their labels as tooltips; the first command stands next to the button. While all commands are hidden, nothing is shown.
- **Anchoring**: the actions float over the corner `position="bottom-end|bottom-start|top-end|top-start"` (default `bottom-end`; start and end follow the text direction) of the body of the enclosing `<panel>` or `<window>`, and stay there while the body scrolls. Where the element stands within the panel does not matter. Outside any panel or window they float over the corner of the browser window.
- A snackbar shown in the same corner pushes the actions aside instead of covering them.

```xml
<panel>
	<title><en>Notes</en><de>Notizen</de></title>
	<table …/>
	<floating-action>
		<generic-command image="css:bi bi-plus-lg" inputs="project">
			<label><en>New note</en><de>Neue Notiz</de></label>
			…
		</generic-command>
	</floating-action>
</panel>
```

## Creating and deleting objects: `<create-transient>`, `<persist-transient>`, `<delete-object>`

Three actions perform the model operations of a create dialog and a delete button. Each enforces the model access right of its operation like the TL-Script function it corresponds to, and brings the matching executability rule itself (`ViewAction#getIntrinsicRule()`), so the command offering it is hidden or disabled before the operation would fail — no `<executability>` configuration for the right is needed. The rule decides after the command's `<executability>` rules and its `<access>`, so a configured `<visible-if>` hides the command even where the built-in rule would only disable it. The rule decides on the *command's* main argument, not on the value the action processes (see `IntrinsicAccessRules` and `ModelAccessPolicy` for hide vs. disable).

- **`<create-transient type="…" [include-specializations="true"] [container="ch" reference="attr"] [command-id="…"]/>`** (`CreateTransientAction`) results in a transient object of the type — the draft the dialog edits, as `new(type, transient: true)` creates it; its follow-up actions (e.g. the `<open-dialog>` binding it into the dialog) see it as `result`. Its rule is the right to create an object of the type: without `container` against the security root (refused → hidden), with `container` in the context of the channel's object and, with `reference`, together with Write on that reference (refused → disabled). An empty `container` channel creates the draft without container: without `reference` it is checked against the security root (refused → hidden), with `reference` there is nothing to add the object to and the command is disabled. `container`/`reference` serve the check only; the dialog gets the container through the `<open-dialog>` bindings. With `include-specializations`, and for an abstract `type` in any case, the user chooses the type of the draft among `type` and its specializations: the concrete ones the user may create are listed in a menu at the button of the command (closing it without a choice ends the command); with a single one left, nothing is asked. The command is offered where at least one of them may be created. A dialog whose `<form>` holds `<type-fields/>` then shows the fields of the chosen type, see `demo/model-views/form-of-type.view.xml` of `tl-demo-react`.
- **`<persist-transient [type="…"] [container="ch" reference="attr"] [command-id="…"]/>`** (`PersistTransientAction`) makes the transient object it processes (its [default argument or `value`](#actions-processing-one-value-value)) persistent the way `$draft.copy(transient: false)` does (values and composition parts; a refusal reports a refused *creation*), in the context of the container if one is given, and with `reference` adds the created object to that reference of the container, the way `$container.add(reference, $created)` does including its Write check. It runs in a transaction of its own and results in the persistent object. Its rule is the same creation check, an empty `container` channel included; the created type is `type` if given, else the reference's type, else the type of the command's main argument — so the dialog's Create button names the draft as its input: `inputs="model"`.
- **`<delete-object [command-id="…"]/>`** (`DeleteObjectAction`) deletes the object (or the objects of a collection) it processes the way `delete()` does, compositions included, in a transaction of its own; a following `<write-channel name="…" clear="true"/>` empties the channel that showed it. Its rule is Delete on the command's main argument (refused → disabled with "You may not delete this object.", hidden when no role may ever delete the type), combined with `<delete-veto-disabled/>` (`DeleteVetoDisabled`): an input that refuses its deletion disables the command with the refusal as reason - if the input is several objects, the reason names the refusing one -, whether by its `TLObject#tDeleteVeto()` or by a constraint of the annotation `<delete-constraints>` of its type (inherited ones included). A constraint that fails to evaluate disables the command as well; the error is in the log. The constraints of the parts deleted with the input are checked at commit only; the refusal then names the part, as far as the user may discover it ("part: reason"). A constraint may read any object, so the rule decides again after every commit and needs no `observed-types`. A command deleting by script configures `<delete-veto-disabled/>` explicitly, and so does a command with `<remove-element/>` whose list deletes the element, see [the object list](doc:view-layer/layout#repeating-a-template-over-a-computed-list-object-list).

An intrinsic rule is re-decided when the command's arguments change, including edits of the objects they hold. A rule that reads further objects - the other parts of the input's container, say - wraps itself into a `TypeObservingRule` (`new TypeObservingRule(rule, Set.of(type, ...))`), which re-decides it whenever an object of one of the given types is created, changed or deleted: the counterpart of the `observed-types` of a configured rule. `<delete-passkey/>` of `tl-security-passkey` decides this way whether a passkey is the last second factor of its account. A rule that cannot name the types it reads implements `ObservableRule` and observes the changes itself, as `DeleteVetoDisabled` does.

A transaction nested in a `<with-transaction>` commits with it, so the actions compose with further script steps in one transaction. A command whose effect is a free script declares what it does in its `<access>` instead: `<create [type="…"] [in="…"] [reference="…"]/>` for a script creating an object, `<operation name="…" object="…" type="…"/>` for an operation on an object (see [the access of a command](doc:view-layer/access-control#commands-the-access-they-declare)).

A check of an operation on a concrete object (an `<operation>` in the `<access>` of a command, or the rule `<delete-object>` brings) also asks the global `CommandApprovalService` once the access rights allow the operation: the approval checks configured for the object's type — e.g. that the anonymous account is neither edited nor deleted — disable the command with the approval's reason, as in the classic UI. A creation in a container (a `<create>`, `<create-transient>`, `<persist-transient>`) asks about `Create` on the container and, with a `reference`, also about `Write` on it. The attribute `command-id` of the check or action exempts it from the approval checks excluding this ID; the ID in the `<access>` does not cover the check an action brings. See [approval rules](doc:view-layer/access-control#approval-rules-commandapprovalservice).

The opener and the dialog of a creation in a container:

```xml
<!-- opener, e.g. in the list toolbar -->
<generic-command image="css:bi bi-plus-lg" placement="TOOLBAR">
  <create-transient type="tl.demo.projectManagement:Milestone" container="selectedScope" reference="milestones">
    <with-result>
      <open-dialog bind-input-to="model" dialog-view="demo/create-milestone.view.xml">
        <bind channel="container" to="selectedScope"/>
        <bind channel="selection" to="selectedMilestone"/>
      </open-dialog>
    </with-result>
  </create-transient>
</generic-command>

<!-- dialog: the form edits the draft in "model" -->
<generic-command image="css:bi bi-check-lg" inputs="model" placement="BUTTON_BAR">
  <store-form-state>
    <with-result>
      <persist-transient container="container" reference="milestones">
        <with-result>
          <write-channel name="selection"/>
          <close-dialog/>
        </with-result>
      </persist-transient>
    </with-result>
  </store-form-state>
</generic-command>
```

A dialog whose form also edits the rows of a `<table>` puts `<store-form-state/>` and `<persist-transient>` into one `<with-transaction>`, since storing the form stores these rows, see [rows of a table in a form over a new object](doc:view-layer/tables#rows-of-a-table-in-a-form-over-a-new-object).

While `selectedScope` is empty, the opener is visible but disabled: with `reference`, there is no container to add the milestone to. A top-level creation omits `container` and `reference` on both actions. Deleting the selected object:

```xml
<generic-command image="css:bi bi-trash" inputs="project">
  <executability>
    <null-input-disabled/>
  </executability>
  <delete-object/>
  <write-channel name="project" clear="true"/>
</generic-command>
```

A command on the object selected in a list stands in the `<commands>` of the list's panel, not in those of the detail; an `<adaptive-detail>` offers it at the detail as well where that covers the list, see [commands on the selected object](doc:view-layer/mobile#commands-on-the-selected-object-belong-to-the-list).

## Moving the keyboard focus: `<focus>`

`<focus element="…"/>` (`FocusAction`) moves the keyboard focus to the element of the view whose `id` it names, so that the user can type right away - into the name field of an object a command has just created, say. Every run of the action moves the focus, also when the element had it before.

- **The target** is the first input field of the element: its first enabled form field, or, without one, its first focusable control. A text field gets the caret at the end of its text. A control can name another target by marking it (`focusTargetProps` of `tl-react-bridge`, the attribute `data-tl-focus-target`): the chat names its input field, so a focused chat keeps its draft and the user writes on. A control whose first field is not where the user continues names the field a focus entering it goes to (`useFocusEntry` of `tl-react-bridge`): a table editing its rows names the first editor of its selected row, which takes the focus when the first input field of the focused element lies in the table; fields in front of the table keep it. The id of a part with content of its own - a `<tab>`, an accordion section, a `<pane>`, a `<case>` of a `<switch>`, a `<nav-item>` - names that content.
- **The scope** is the view file of the command and the overlays of that file. An element of a view embedded with `<view-ref>`, of a dialog or of another window is out of reach; each view file has its own ids.
- **An element that is not built yet** gets the focus as soon as it appears: a request for the content of a tab the same command reveals, or for a form a `<write-channel>` before it shows, waits until the element is built in that interaction. An element that does not appear in it, because its tab stays hidden or its case is not chosen, is not focused, and the request is dropped (`FocusTargets`).
- **The load check**: an id that names no element of the view, or a part without content of its own (a menu group, an entry of the bottom bar, a group, section or command of the sidebar), is an error of the view when it is loaded.

The Edit button of a `<form>` puts the cursor into the first input field of the form without a `<focus>`; an `<edit-action>` of the form with a `<focus>` names another element (see [forms](doc:view-layer/forms#saving-with-an-action-chain)).

A command creating a keyword, showing it in the form beside the list and putting the caret into its name field (`keywords.view.xml` of the React demo). The command belongs to the form's `<commands>`, so `<enter-edit-mode>` switches that form:

```xml
<form id="keywordForm" input="keyword">
  <field attribute="name"/>
  <field attribute="catalog"/>
  <commands>
    <generic-command image="css:bi bi-plus-circle" placement="TOOLBAR">
      <label><en>Create</en><de>Anlegen</de></label>
      <access>
        <create type="demo.tickets:Keyword"/>
      </access>
      <with-transaction>
        <execute-script function="new(`demo.tickets:Keyword`)..set(`demo.tickets:Keyword#name`, 'Keyword')"/>
        <with-result>
          <write-channel name="keyword"/>
          <enter-edit-mode/>
          <focus element="keywordForm"/>
        </with-result>
      </with-transaction>
    </generic-command>
  </commands>
</form>
```

## Opening a web address: `<open-url>`

`<open-url>` (`OpenUrlAction`) opens an address in the browser — the homepage of the selected company, a document in another system. Its `url` is a script over the arguments of the chain and the action's `inputs` computing the address, absolute or relative to the address of the application's page; without `url`, the value the action processes (see [`value`](#actions-processing-one-value-value)) is the address. A chain that computes no address — `null` or an empty text — opens nothing and goes on. The action passes its value on unchanged.

`new-window="true"` (the default) opens the address in a browser window (or tab) of its own, cut off from the application's page (no `window.opener`); `new-window="false"` loads it into the window of the application, which leaves its page as after a logout. The address is computed on the server and sent to the client as an `OpenUrlEvent` (`SSEUpdateQueue#openUrl`), which opens it.

A toolbar command opening the address of the selected row, and the same as the activation of a row:

```xml
<panel>
  <commands>
    <generic-command inputs="selection as company" image="css:bi bi-box-arrow-up-right">
      <label><en>Open homepage</en><de>Homepage öffnen</de></label>
      <executability>
        <null-input-disabled/>
      </executability>
      <open-url url="$company.get(`demo:Company#homepage`)"/>
    </generic-command>
  </commands>
  <table selection="selection" ...>
    <on-activate class="com.top_logic.layout.view.command.GenericViewCommand">
      <open-url url="$row.get(`demo:Company#homepage`)"/>
    </on-activate>
  </table>
</panel>
```

- **A browser opens a window only shortly after a click of the user** (Chrome keeps the activation for about five seconds), and the address takes one round trip to the server. Place `<open-url>` in a command the user triggers — a button, a menu entry, the activation of a row — before anything that takes long. A window the browser refuses anyway is offered to the user as a link in a warning of the window's snackbar, which the user's own click opens (the client reports the refusal with the command `openUrlRefused`, see `SSEUpdateQueue#offerRefusedUrl`).
- An address another application opens — `mailto:`, `tel:` — is handed to the browser like a clicked link, whatever `new-window` says: no empty window opens, and the page of the application stays.
- An address of a scheme that runs script (`javascript:`, `vbscript:`, `data:`) is never opened, and the `LinkDisplay` of a column shows it without a link (`bridge/address.ts`).
- A cell that shows the address itself as a link the user clicks is a column `display` (`LinkDisplay`), see [displaying a cell](doc:view-layer/tables#displaying-a-cell-or-a-node-display-and-nodecontent); row activation is described in [tables](doc:view-layer/tables#row-activation).

## Copying to the clipboard: `<copy-to-clipboard>`

`<copy-to-clipboard>` (`CopyToClipboardAction`) copies a text to the clipboard of the user — the e-mail address of a contact, the number of a ticket, a summary the user pastes into a message. Its `expr` is a script over the arguments of the chain and the action's `inputs` computing the value to copy; without `expr`, the value the action processes (see [`value`](#actions-processing-one-value-value)) is copied. The action passes its value on unchanged.

The value is copied as plain text. A text is copied as it is, with its white space and line breaks; an internationalized text is copied in the language of the user, and any other value — an object, a number, a date — as its label. A collection is copied as the labels of its elements separated by a comma and a space, a set sorted by the text, number or name of its elements; a script that needs one line per element joins them itself: ``expr="$contacts.map(c -> $c.get(`demo:Contact#email`)).join('\n')"``. Where there is nothing to copy — `null`, an empty text or an empty collection — the clipboard keeps its content, and the chain goes on.

`confirm="true"` (the default) tells the user in the window's snackbar that the text was copied; `confirm="false"` copies silently, e.g. where a `<notify>` of the chain says more.

An entry in the context menu of a table, copying the e-mail address of the row clicked:

```xml
<context-menu clicked-channel="contact">
  <table types="demo:Contact" selection="selected" ...>
    ...
  </table>
  <commands>
    <generic-command inputs="contact" image="css:bi bi-copy" placement="CONTEXT_MENU">
      <label><en>Copy e-mail</en><de>E-Mail-Adresse kopieren</de></label>
      <executability>
        <null-input-disabled/>
      </executability>
      <copy-to-clipboard expr="$contact.get(`demo:Contact#email`)"/>
    </generic-command>
  </commands>
</context-menu>
```

- **A browser permits copying only shortly after an action of the user** (Chrome for about five seconds), and the text takes one round trip to the server. Place `<copy-to-clipboard>` in a command the user triggers — a button, a menu entry, the activation of a row — before anything that takes long. A text the browser refuses to copy is offered to the user in a dialog with a button copying it, since the browser does not refuse the copy the user's own click starts. In Safari, which permits copying only within the click itself, the dialog is the usual case.
- The text is computed on the server and sent to the client as a `CopyTextEvent` (`SSEUpdateQueue#copyText`); the client reports back whether it was copied, so the confirmation appears only for a text that is in the clipboard. The chain does not wait for this report.
- A chain running without a window (headless) copies nothing and goes on.
- Demo: *List* (`demo/data-list-demo/contacts.view.xml` in `com.top_logic.demo.react`) — *Copy e-mail* in the context menu of a contact — and *Keyboard shortcuts* (`demo/commands-demo.view.xml`) — a text of several lines copied at once, and one copied after a wait that makes the browser refuse it.

## Context menus: `<context-menu>`

A `<context-menu>` offers its commands of `placement="CONTEXT_MENU"` on a right click into its content, and on the context menu key or `Shift+F10` for the element carrying the keyboard cursor. Two optional attributes each name a channel that tells the commands what the menu was opened on. The menu registers these channels itself, they are visible within it only, and a command reads them through its `inputs`:

```xml
<context-menu target-channel="targets" clicked-channel="node">
  <commands>
    <generic-command inputs="targets" placement="CONTEXT_MENU">
      <label><en>Delete</en><de>Löschen</de></label>
      <executability>
        <null-input-disabled/>
      </executability>
      <with-transaction>
        <delete-object/>
      </with-transaction>
    </generic-command>
    <generic-command inputs="node, selected" placement="CONTEXT_MENU">
      <label><en>Select subtree</en><de>Teilbaum auswählen</de></label>
      ...
    </generic-command>
  </commands>
  <tree-table selection="selected" selection-mode="multi" ...>...</tree-table>
</context-menu>
```

| Opened on | `target-channel` | `clicked-channel` |
|---|---|---|
| a selected element | the whole selection | the object of this element |
| an element outside the selection | the object of this element alone | the object of this element |
| no element: the empty area, the header of a table, the header of a group | `null`; in a diagram, the object of its `empty-area-selection` | `null` |

- **Most commands read the target channel**: they act on the selection where the user opened the menu on it, and on the clicked element otherwise. Its value has the form of a selection channel: one object as itself, several as a set (see [selecting rows and nodes](doc:view-layer/tables#selecting-rows-and-nodes)).
- **A command relative to one element reads the clicked channel**: selecting the subtree of a node must not depend on what else is selected.
- **Opening the menu never changes the selection.** The element the menu was opened on is framed while the menu is open, so the user sees what a command acts on. A command that is to change the selection writes the selection channel (`<write-channel>`).
- `<table>`, `<tree-table>`, `<tree>`, [`<data-list>`](doc:view-layer/lists#context-menu) and `<flow-diagram>` (article `view-layer/flow-diagrams`) report their elements to the innermost `<context-menu>` around them. A control of its own does so with `ContextMenuSupport` on the server and `useMenuTarget` of the `tl-react-bridge` on the client.
- The commands decide on their executability, label and icon anew each time the menu opens.
- **Where a form with unsaved input depends on one of the two channels**, the user is asked before the menu opens. After *Discard* or *Save* it opens for the element it was requested on, unless that was deleted meanwhile, after *Cancel* it does not, and both channels keep their values.
- **An entry chosen for an object that was deleted while the menu was open** is refused with a message saying so. Where only some objects of a selection were deleted, the command runs for the others.
- Demo: *Demos → Subtree selection* (`demo/subtree-selection-demo.view.xml` in `com.top_logic.demo.react`).

## Opening a window of a view: `<open-window>`

`<open-window view="…">` (`OpenViewWindowAction`) opens a browser window of its own showing a `.view.xml` - a side window such as the help of the application, the script recorder or a detail pop-out. `view` names the view relative to `/WEB-INF/views/`, `title` the title of the window (it follows the [language of the window](doc:view-layer/app-shell#the-language-of-a-session)), `width` and `height` its initial size in pixels (a window up to 768 px wide, also one with the default width of 600, is [compact](doc:view-layer/mobile#the-display-classes): `<adaptive-detail>` shows one side at a time there, and a horizontal `<split-panel>` stacks its panes), `resizable` whether the user may resize it. With a `singleton-key`, the action brings an open window of the same key to the front instead of opening a second one. Its `<channel-values>` are scripts over the arguments of the chain, computed in the window executing the chain and written into channels of the window's view - also into an already open singleton window, as a navigation of it, see [the values of a window](doc:view-layer/channels). The chain goes on with its value unchanged; a chain running without a window (headless) opens nothing and goes on as well.

A menu entry opening the script recorder - name, image, label and the rules of visibility belong to the command, the properties of the window to the action:

```xml
<generic-command name="record" image="css:bi bi-record-circle">
  <label><en>Record</en><de>Aufzeichnen</de></label>
  <executability>
    <authenticated-only/>
  </executability>
  <open-window view="script-recorder.view.xml" singleton-key="script-recorder" width="420" height="320">
    <title><en>Script Recorder</en><de>Skript-Rekorder</de></title>
  </open-window>
</generic-command>
```

- **A browser opens a window only shortly after a click of the user**, like for [`<open-url>`](#opening-a-web-address-open-url). Place `<open-window>` in a chain the user triggers, before anything that takes long. A chain run without a click of the user - e.g. a page command an AI agent runs (`<agent-command>`) - may find its window blocked by the browser; the blocked window is not reported back to the chain.

## Writing a file of the development checkout: `<write-resource>`

`<write-resource path="…"/>` (`WriteResourceAction`) replaces the content of a resource of the web application in the development checkout with the binary value it processes (see [`value`](#actions-processing-one-value-value)), for example the result of `instanceExport(...)`, so that objects edited in the running application can be committed as initial data. `path` is relative to the root of the web application. The action passes its value on unchanged.

A command saving the contacts, shown only where the file can be written back:

```xml
<generic-command image="css:bi bi-save">
  <label><en>Save contacts</en><de>Kontakte speichern</de></label>
  <executability>
    <visible-if expr="webResourceEditable('/WEB-INF/data/contacts.objects.xml')"/>
  </executability>
  <execute-script function="all(`my.module:Contact`).instanceExport(name: 'contacts.objects.xml')">
    <with-result>
      <write-resource path="/WEB-INF/data/contacts.objects.xml"/>
    </with-result>
  </execute-script>
</generic-command>
```

- **Where it writes.** The resource must be in a folder released for writing, by default `/WEB-INF/data/`; the list `writable` of `ResourceAccess$Config` releases further folders, see [folders `webResource` can read](doc:access-script-functions#folders-webresource-can-read). The application must run in a development checkout (`tl_operation_mode=development`) that contains the file: a file that does not exist is not created, and a deployed application writes nothing. `webResourceEditable(path)` answers the same question in advance.
- **What fails.** A path not released, a deployed application, a missing file, a value that is empty or not binary, and an I/O error each fail the command with a message of their own; the actions following it do not run. The value is produced completely before the file is touched, so an export that fails leaves the file as it was.
- **When success is reported.** The message follows the actions after the `<write-resource>`: if one of them fails or aborts the chain, no success is reported. The file stays written, since a chain does not roll back files. If a later action waits for the user, e.g. a `<confirm>`, the message appears while the chain waits.
- Writing a file is not part of a transaction: the action belongs to the `<with-result>` of a `<with-transaction>`, not into it.

## Reverting a commit: `<revert-change-set>`

`<revert-change-set/>` (`RevertChangeSetAction`) reverts the commit (`tl.changelog:ChangeSet`) it processes, in a transaction of its own committed with the revert message of that commit, as the classic `RevertCommandHandler` does: a commit not yet reverted is undone, an already reverted commit is re-applied by reverting its undo, a redone commit is undone again by reverting its redo — the action follows the chain `revertedBy` to its end (`ChangeSetReverter#revertTarget`), so no change set is reverted twice. The change log links that chain: an undo is the `revertedBy` of the commit it undoes, a redo the `revertedBy` of the undo it reverts. All of them are listed with their own messages, so a reverted commit stays visible next to its revert; a list marks it by `revertedBy` being set. Whether a commit is undone is decided by that chain, every revert in it toggles the commit: the TL-Script function `changeSetUndone($commit)` (`ChangeSetReverter#isUndone`) is `true` when the chain following the commit has an odd length. This holds for a listed undo or redo as well, so undoing an undo redoes the commit it undid. A command offering "Undo" tests `!changeSetUndone($commit)`, one offering "Redo" `changeSetUndone($commit)`. When later commits modified the same objects, the revert reports conflicts. With `check-conflicts="true"` (the default) the revert is rolled back and a dialog lists the conflicts — confirming applies the revert anyway and resumes the chain, declining aborts it; a chain without a dialog aborts. With `check-conflicts="false"` the revert is committed and the conflicts are reported as a warning. The action results in the commit it processed; any other value is left alone and results in nothing. Since it may ask the user, it is not placed in a `<with-transaction>`.

```xml
<generic-command inputs="changeSet">
  <executability>
    <null-input-disabled/>
  </executability>
  <revert-change-set/>
</generic-command>
```

## Applying the language, country and time zone of the user: `<apply-regional-settings>`

A window displays texts, numbers and points in time with the settings its user had when the page was built. A command that stores another language, country or time zone on the account of the current user therefore runs `<apply-regional-settings/>` (`ApplyRegionalSettingsAction`) after storing them:

```xml
<generic-command>
  <label>
    <en>Save</en>
    <de>Speichern</de>
  </label>
  <store-form-state/>
  <apply-regional-settings/>
  <close-dialog/>
</generic-command>
```

- **Every window of the user in the session whose settings have changed builds its page anew**, the window of the command included, see [the language of a session](doc:view-layer/app-shell#the-language-of-a-session) for unsaved changes and running jobs. A window displayed with these settings already stays as it is, so the action does nothing after storing the account of somebody else, or a change of another field.
- **It stands after the transaction**, not inside it: it changes the state of the view.
- The view of the personal settings (`settings-tabs.view.xml`) and the account administration (`accounts.view.xml`) run it. An application with an own view for these settings adds it there.

## Long-running jobs: `<start-job>` and `<job-status>`

Work that takes longer than a request may take does not belong in the request. `<start-job>` (`StartJobAction`) is the action that hands it to a worker thread, publishes what it reports on a channel, and **suspends the command** until the work has ended — the same suspension a `<confirm>` uses, so the chain simply continues afterwards, and the follow-up actions in the `<with-result>` of the `<start-job>` see the job's result as `result`:

```xml
<action class="com.top_logic.layout.view.command.GenericViewCommand" inputs="progress">
  <executability>
    <disabled-if expr="if(jobIsRunning($progress), #('A job is already running.'@en), null)"/>
  </executability>
  <start-job job="progress" cancelable="true" update-interval="200">
    <phases>
      <phase name="read"><label><en>Reading</en><de>Lesen</de></label></phase>
      <phase name="check"><label><en>Checking</en><de>Prüfen</de></label></phase>
    </phases>
    <function><![CDATA[{
	$job.jobPhase('read');
	$job.jobMessage(#('Reading the records.'@en));
	count(1, 6).foreach(i -> { sleep(400); $job.jobProgress($i, 5); });
	$job.jobPhase('check');
	$job.jobIndeterminate();
	sleep(1500);
	#('5 records processed.'@en);
}]]></function>
    <with-result>
      <write-channel name="report"/>
    </with-result>
  </start-job>
</action>
```

- **The channel carries immutable snapshots.** The `progress` channel holds a `JobState` from the moment the job starts, and a *new* one on every report, so nothing a display would have to observe ever changes. `update-interval` is the shortest time in milliseconds between two published snapshots: a job counting thousands of items is followed at that pace instead of flooding the browser, the last report of a burst is never lost, and the snapshot that ends the job is always delivered. The body runs in the sub-session of the starting request and publishes under the window's interaction through a `ChannelPublisher` (the mechanism behind a [`<source-channel>`](doc:view-layer/channels#channels-fed-by-a-server-side-source-source-channel) as well), so the channel write, the controls updating from it and the updates reaching the browser are serialized against the requests of the same session exactly like a command is.
- **The work runs outside any transaction, on a thread that serves no request.** Persisting what the job produced is the business of the follow-up actions in the `<with-result>` of the `<start-job>`: the command continues where it left off, and they see the job's result as `result` (or the name its `as` gives), so a `<with-transaction><execute-script function="… $result …"/></with-transaction>` or a `<write-channel>` in that `<with-result>` is where the result lands. A job that fails **aborts** the command instead — the remaining actions are skipped, the compensations of the ones before it run, and the failure stays visible in the last state of the job rather than in a snackbar. A cancelled job aborts the command the same way, unless the `<start-job>` declares what to do with it in `<on-cancel>` (see below).
- **The follow-up actions see what the job committed.** They run in the window of the command, and before they run, the window takes up the model events of the commits made meanwhile — those of the job included — exactly as before a command of its own page. A table on the page therefore already has the rows of the objects the job created, so a `<write-channel>` in the `<with-result>` selecting the object the job returned selects its row, and a script there finds the objects through the model like any other script.
- **The body is a TL-Script `function=` or a Java `<body class="…"/>`**, exactly one of the two. The function sees the **monitor of the job as the variable `job`**, beside the arguments of the chain and the values of the action's own `inputs` as variables named after them (`ScriptJobBody`, `StartJobAction.jobScope`); the monitor hides an argument of the same name. It reports with `$job.jobPhase('name')` (entering a step marks the steps passed over as done; naming a step that was never declared ends the job with an error), `$job.jobPhases([…])` or `$job.jobPhases({name: label})` for a job that learns its steps only while running, `$job.jobProgress(done, total)`, `$job.jobIndeterminate()` and `$job.jobMessage(text)`. What the function returns is the result of the job.
- **Reading a snapshot** is `jobIsRunning($s)`, `jobIsFinished($s)`, `jobStatus($s)` (the texts `running`, `completed`, `failed`, `cancelled`, so a `<switch><case match="'completed'">` decides on it), `jobResult($s)`, `jobError($s)` and `jobErrorDetails($s)` (the messages explaining the error, e.g. the individual problems behind a commit the model constraints rejected; empty for a failure without details). Each of them answers over no job at all as well, which is what the channel holds before the first start — so a start button guards itself with `inputs="progress"` plus `<disabled-if expr="jobIsRunning($progress)"/>` and needs no case of its own for the time before the first run.
- **Cancellation is cooperative.** `cancelable="true"` offers the reader a cancel button; pressing it cancels the `CancelScope` the body runs in. A cancel never interrupts the worker thread at an arbitrary point — the body may be reading or committing to the database, and an interrupt reaching that access closes the database file for the whole application. The job ends instead at the next point it *reports* from: every report on the `JobMonitor` (`$job.jobProgress(…)` and the other `job…` functions in TL-Script) checks for the cancel, and `JobMonitor.checkCancelled()` is that check on its own for a stretch of work that reports nothing. A wait is woken only when it is declared as an interruptible section of the scope: TL-Script `sleep()` is one, so a sleeping job ends at once as cancelled. A Java body wraps its blocking waits — bus I/O, an HTTP request, a future — in `CancelScope.runInterruptibly(…)` (or sleeps with `CancelScope.sleep(…)`) to have them end on a cancel, and never wraps database work in it. Only declare a job cancelable for work that may be given up half-done: a cancelled job has done part of what it was started for.
- **A point of no return: `$job.jobUncancelable()`** (`JobMonitor.uncancelable()` in Java). A cancel never stops a commit in the middle, so a job whose last step cannot be undone — saving what it prepared — must not end as cancelled after that step has saved its work. The body declares the step with `$job.jobUncancelable()` right before it: a job cancelled before ends as cancelled right there, so the step is taken only when nobody asked to stop the job; from there on the display offers no cancel button any more, a cancel is refused, and the job ends with what the body returns (or as failed). For a job that is not cancelable and for a second call it is the same as `checkCancelled()`.
- **A partial result: `<on-cancel>`.** A body whose work consists of parts that stand once done — an import committing file by file — may catch the cancel and return what it got done: the job still ends as cancelled, but with that value as its result, which `jobResult($s)` answers and the display shows. A TL-Script body catches the cancel with `try(…, catch: msg -> …)` around a step; every later report and `sleep()` raises it again, so each step catches it on its own. A Java body catches the `AbortExecutionException` the monitor raises. A body that lets the cancel pass ends without a result. By default a cancelled job aborts the command; the actions in the `<on-cancel>` of the `<start-job>` run instead, with what the cancelled job returned (nothing when it returned nothing) under the name `result`, or the name its `as` gives, and the chain goes on after them exactly as after a completed job — the compensations of the actions before the `<start-job>` do not run, since the part of the work the job got done stands. A failed job aborts the command with or without `<on-cancel>`.

```xml
<start-job job="progress" cancelable="true">
  <function><![CDATA[{
	done = count(0, 10)
		.foreach(i -> try({ $job.jobProgress($i, 10); importFile($i); true; }, catch: msg -> false))
		.filter(ok -> $ok)
		.size();
	#('{0} of 10 files imported.'@en).fill($done);
}]]></function>
  <with-result>
    <write-channel name="report"/>
  </with-result>
  <on-cancel as="partial">
    <write-channel name="report"/>
    <notify kind="warning" expr="$partial"/>
  </on-cancel>
</start-job>
```

- **A job started in a dialog keeps the dialog open while it runs.** The command waiting for the job belongs to the dialog, so while the job holds it, the close button, Escape, the backdrop and a `CancelDialogCommand` of the dialog refuse to close it; cancelling the job in its display is the way out. Once the job has ended, its follow-up actions run with the command no longer held, so a `<close-dialog/>` in the `<with-result>` (or the `<on-cancel>`) closes the dialog at once, and the actions after it — a `<notify>` telling the result — run on: `<with-result><close-dialog/><notify expr="$result"/></with-result>`. A `<close-dialog/>` of another command of the dialog, run while a job still holds one, closes the dialog once the job has ended — the dialog it was run in, not whichever dialog is on top by then.
- **A change of the language waits for the job.** The window the job was started in is not built anew for another language, country or time zone of its user before the job has ended and its dialog and message are closed, see [the language of a session](doc:view-layer/app-shell#the-language-of-a-session).
- **`<job-status input="progress"/>`** (`JobStatusElement` → `ReactJobStatusControl` / `TLJobStatus`) is the display, bound to the channel alone and holding no state of its own. It shows the status, the declared steps as done / active / pending, the bar (determinate or indeterminate), the message while the job runs, the elapsed time — counted in the browser, so it ticks without a server round trip and freezes when the job ends — and at the end the result or the error, with the messages explaining the error (`jobErrorDetails`, e.g. each problem behind a commit the model constraints rejected) listed below it. A channel holding anything that is not a job state displays nothing. Once the job has ended, the header offers a close button instead of the cancel button: it clears the input channel, so the display — and anything shown only while the channel holds a job — disappears until the next start. `closable="false"` leaves it out; a display of a channel that cannot be written (a derived channel without a reverse function) offers none. Every text is resolved for the reader on the server: the phases and the message by their `ResKey`, the result through `MetaLabelProvider`, so a body returning an i18n literal `#('…'@en, '…'@de)` is displayed in the reader's language.
- **CSS hooks**: the design system's block `tl-job-status` (`job-status.css`) with the elements `__header`, `__state`, `__elapsed`, `__cancel` (while the job runs), `__close` (once it has ended), `__live`, `__bar`, `__message`, `__error`, `__details` (the list of the messages explaining the error, inside `__error`), `__result`; the steps are the design system's `tl-steps tl-steps--vertical` (`steps.css`) with `tl-steps__item`, `__disc`, `__name`, a step done marked by `data-tl-state="done"`, the current one by `aria-current="step"`. The status is no class: it is named in the header and in the live line. Only `__live` is a live region (`role="status"`: the state, the current step and the message), so the elapsed time, which changes every second, is never announced; an error stands in its own line with `role="alert"`. The bar inside `__bar` is the design system's `tl-progress` (`progress.css`), addressed through its own classes `tl-progress__track|__fill|__label`.
- **Demo**: `com.top_logic.demo.react/…/views/demo/long-job-demo.view.xml` — a three-phase job with a determinate loop, an indeterminate phase and a result written to a second channel, a failing job, a job whose step "Save" is its point of no return, a job catching the cancel and continuing in `<on-cancel>` with its partial result, a job in a dialog that closes the dialog from its `<with-result>`, and a standalone indeterminate `<progress>`, plus a chunked import creating 500 tickets in one pass and closing every second of them in a next one, and the chunked removal of what it created.

### Committing in chunks: `ChunkedScriptJobBody`

A job that *creates persistent objects* runs outside any transaction and TL-Script opens none, so the body needs a transactional frame. `<body class="com.top_logic.layout.view.job.ChunkedScriptJobBody" chunk-size="200">` is that frame written in configuration; `ChunkedJobBody` is the same frame for a body written in Java, with the hooks `hasInit()/init`, `elements`, `stepCount()/step` and `hasFinish()/finish`:

```xml
<start-job job="importState" cancelable="true">
  <body class="com.top_logic.layout.view.job.ChunkedScriptJobBody" chunk-size="200">
    <init-label><en>Reading the file</en><de>Datei einlesen</de></init-label>
    <init><![CDATA[{ s = new(`my:Import`, transient: true); $s.set(`my:Import#rows`, $file.parse()); $s; }]]></init>
    <elements><![CDATA[$state.get(`my:Import#rows`)]]></elements>
    <steps>
      <step>
        <label><en>Creating the records</en><de>Datensätze anlegen</de></label>
        <expr><![CDATA[$chunk.foreach(r -> $state.get(`my:Import#target`).create($r))]]></expr>
      </step>
      <step>
        <expr><![CDATA[$chunk.foreach(r -> $r.resolveReferences())]]></expr>
      </step>
    </steps>
    <finish><![CDATA[$state.get(`my:Import#created`)]]></finish>
  </body>
</start-job>
```

- **Every script sees the monitor of the job as `job`**, exactly like the `function=` body, and its further values as variables, without declaring them: `init` the values the job was started with, named after them (`$file` for an upload command's file); `elements` the `state`; a `<step>` the `chunk` and the `state`; `finish` the `state`. So every one of them reports with `$job.jobMessage(…)`, `$job.jobProgress(…)` and friends.
- **The state ties the scripts together.** What `init` returns is what `elements`, every pass and `finish` receive; without an `<init>` the state is the *first value the job was started with* (the main argument of the chain, or the first of the action's `inputs` where the chain has none). For a state that has to change while the job runs, make it a transient object — `new(\`my:Import\`, transient: true)` — whose attributes the passes set; several objects the passes need are a map literal `{'target': $t, 'index': $byKey}`.
- **`elements` is evaluated once, read-only and outside any transaction**, against the state. A collection is the list of work items, any other value is the single item it stands for, nothing at all is no items. The whole list is held for the run, so what it selects has to fit in memory — the chunking bounds the *transactions*, not the list.
- **Every `<step>` is a full pass over that list**, applied to successive chunks of `chunk-size` items (200 by default), each chunk in a transaction of its own. A pass begins once the pass before it has committed every chunk, which is what makes a *second* pass the place for work that needs all the items of the first one — resolving cross references between them, for instance.
- **A chunk that fails is retried item by item**, each item in a transaction of its own; only the items that genuinely cannot be processed are skipped, each of them logged and reported as a message naming the item and the failure, and counted. A step script therefore has to be **repeatable for an item it already saw** in the failed chunk. A failure in `init` or in `finish` is *not* caught: it ends the job with its own message, and its transaction is given up with it.
- **Cancellation takes effect between two committed chunks**, and at once at a report from *inside* a chunk: the chunk in progress is rolled back, the chunks that committed stay, and the job ends as cancelled rather than counting the item as one that could not be processed.
- **The phases are the steps of the job**: `init` where there is one, `step-1` … `step-n`, `finish` where there is one — announced by the body itself, so `<start-job>` needs no `<phases>` for it. `<init-label>`, a `<step>`'s `<label>` and `<finish-label>` name them for the reader; unnamed, a pass is shown as its number. The progress within a pass counts its chunks.
- **The result of the job is what `finish` returns**; a body without a `<finish>` ends with the text saying how many items it processed and how many it skipped — which the job reports as its last message either way.

## A command in Java: `ViewCommand`

A command the actions cannot express is a `ViewCommand` of its own, configured as the `<action>`
of a button or menu entry. `execute(ReactContext, Object)` returns nothing: a command succeeds or
fails. It fails by throwing - a `TopLogicException` with a message for a failure the user can act
on, `CommandErrors.notExecutable(ExecutableState)` for a refusal (shown as a warning), any other
`RuntimeException` for an internal problem:

```java
@Override
public void execute(ReactContext context, Object input) {
	if (!(input instanceof Ticket ticket)) {
		throw CommandErrors.notExecutable(ExecutableState.NO_EXEC_NO_MODEL);
	}
	if (ticket.isClosed()) {
		throw new TopLogicException(I18NConstants.ERROR_TICKET_CLOSED__TICKET.fill(ticket.getName()));
	}
	reopen(ticket);
}
```

The failure reaches the user in the window of the command, through `CommandErrors`: the message
of a `TopLogicException` with its details below it, a generic message for any other exception,
which is logged as an internal error. A caller running a command itself - a value listener of a
field, an agent tool - catches the `TopLogicException` to report it its own way. The dirty check
(`ChannelVetoException`) and a chain suspended by a dialog are no failures: they hold the command
until the user has answered.
