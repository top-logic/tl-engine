---
description: Read before calling, granting or writing a TL-Script function that reads the configuration of the application or has an effect outside of it - the operations Administration and ExternalCommunication a function requires on the security root in a secured script (FunctionOperations), granting them to a role in the singleton entry SecurityStructure#ROOT, giving one function an operation of its own (required-operations of the SearchBuilder), opening one specific call with a privileged-script, releasing the folders webResource can read (ResourceAccess), declaring the operation of an own function with @RequiresOperation (TLScriptFunctions method or class, GenericMethodWithSecurity), where the operation a function requires is told (the documentation of the function, SearchBuilder.getRequiredOperations, OperationUseIndex), and where the administration shows the operations of the security root and the roles holding them.
order: 25
---

# TL-Script functions requiring an operation

Most TL-Script functions work on model objects, and the rights of the current user on those objects
decide what a secured script may do with them (see [checking access](doc:access-checks)). A function
that reads the configuration of the application or reaches out of it has no object to check a right
on. Such a function names an operation instead.

## The rule

A function requiring an operation may be called from a **secured** script - one evaluated with the
access rights of the current user, see rule R12 of [the Discover
specification](doc:access-discover-spec#r12---secured-and-unsecured-script-kinds) - only by a user
holding that operation on the security root (`SecurityStructure#ROOT`). The call of another user
fails with a `TopLogicException` naming the function and the operation, before the arguments are
evaluated. A call from an unsecured script is not checked. Whether the user holds the operation is
decided by the access check of the application as for every other object and operation: by the
grants of the security root and the roles the user holds on it (see [the access configuration
article](doc:access-configuration)).

## The two operations

The engine declares two operations for functions (`FunctionOperations`), both registered as command
groups and declared for the security root in `modelSearchConf.config.xml` of
`com.top_logic.model.search`:

| Operation | Kind of function | Examples |
|---|---|---|
| `Administration` | reads or changes the configuration or the technical state of the application: configuration values, aliases, services, the database, logs, schedulers, the access definition, data that is not filtered by access rights | `appConfig`, `resolveAlias`, `configVariable`, `changeLog`, `webResource`, the functions behind the views of the administration |
| `ExternalCommunication` | sends a message to, or calls, a system outside of the application | `sendMail`, the functions calling an external API configured in the OpenAPI client (`ServiceMethodRegistry`) |

`Administration` is also the operation the administration area of the user interface checks. A role
holding it may therefore open that area as well as call these functions.

## Granting an operation to a role

Without a grant, only the technical super user holds the operations. An application grants an
operation to its roles in the entry of the security root singleton of the
`SecurityConfigurationService`:

```xml
<config service-class="com.top_logic.model.security.SecurityConfigurationService">
	<instance>
		<security-config>
			<singleton name="SecurityStructure#ROOT">
				<grant operation="ExternalCommunication" roles="myapp.Notifier"/>
				<grant operation="Administration" roles="myapp.Operator"/>
			</singleton>
		</security-config>
	</instance>
</config>
```

The grant takes effect for a user holding the role on the security root. A grant of `ExternalCommunication` opens every function of that
kind to the role: sending mail and every configured external call. To open less, either
[give one function an operation of its own](#giving-one-function-an-operation-of-its-own) or
[let a user make one specific call](#letting-a-user-make-one-specific-call).

## Giving one function an operation of its own

The operation a function declares is the default of the engine. An application that wants to allow
one of these functions to a role without the others - a role may read web resources with
`webResource`, but call no other administrative function - assigns that function an operation of its
own in the configuration of the script functions. Three entries are needed.

The operation is a command group of the `CommandGroupRegistry`, with the labels
`commandGroup.ReadWebResources` and `commandGroup.ReadWebResources.tooltip` in a resource bundle of
the application:

```xml
<config service-class="com.top_logic.tool.boundsec.simple.CommandGroupRegistry">
	<instance>
		<group name="ReadWebResources" type="read"/>
	</instance>
</config>
```

The security root declares the operation and grants it:

```xml
<config service-class="com.top_logic.model.security.SecurityConfigurationService">
	<instance>
		<security-config>
			<singleton name="SecurityStructure#ROOT">
				<operations>
					<operation name="ReadWebResources" implied-by="Administration"/>
				</operations>
				<grant operation="ReadWebResources" roles="myapp.ResourceReader"/>
			</singleton>
		</security-config>
	</instance>
</config>
```

The function is assigned the operation by its TL-Script name in `required-operations` of the
`SearchBuilder`:

```xml
<config service-class="com.top_logic.model.search.expr.config.SearchBuilder">
	<instance>
		<required-operations>
			<function name="webResource" operation="ReadWebResources"/>
		</required-operations>
	</instance>
</config>
```

From then on `webResource` requires `ReadWebResources` instead of `Administration`: the check of a
call, the error message, the documentation of the function and
`SearchBuilder.getRequiredOperations()` all name the assigned operation. The entries of all configuration layers are merged by the name of the
function; an entry of a higher layer for the same function replaces the operation.

- **Who keeps the function.** A holder of the declared operation holds the assigned one only where
  the declaration says so: with `implied-by="Administration"` administrators keep `webResource`,
  without it only the roles granted `ReadWebResources` may call it (see
  [operations](doc:access-configuration#operations-which-operations-apply-to-a-type)).
- **Which functions.** The name is the one used in a script, whatever defines the function: a
  method of a `TLScriptFunctions` class, a function registered in `methods`, or a function a
  service defines, such as an external call of the OpenAPI client (`ServiceMethodRegistry`). A
  function declaring no operation can be given one this way, too, if it is a
  `GenericMethodWithSecurity` - every method of a `TLScriptFunctions` class is.
- **What the operation does not open.** `webResource` reads only resources in the folders released
  for reading, whatever operation the caller holds and also in a script evaluated without access
  checks, see [released folders](#folders-webresource-can-read).
- **What is refused at startup.** An entry naming a function that does not exist, a function that
  cannot check an operation, an operation that is no registered command group, or no operation at
  all is a configuration error. The requirement of a function cannot be removed by configuration. Two
  names registered in `methods` for the same `MethodBuilder` class without an id of their own
  (`getId()`) must be assigned the same operation, since a call may be rebuilt under the other
  name when its expression is transformed.

Use the assignment to open **the whole function** - every call with every argument - to a role. To
open one fixed call with fixed arguments, use a privileged script instead.

## Folders `webResource` can read

`webResource(path)` applies a second condition besides its operation: the resource must be in a
folder released for reading. `webResourceEditable(path)` requires no operation and tells whether the
application runs in a development checkout whose file can be written back; its answer is `false` for
a path outside of the folders released for writing. The engine releases `/WEB-INF/data/` for reading
and writing and `/images/` for reading. An application releases a further folder in the `<configs>`
section of its configuration:

```xml
<config config:interface="com.top_logic.util.ResourceAccess$Config">
	<readable>
		<folder path="/my-folder/"/>
	</readable>
</config>
```

The list `writable` has the same form; a folder that is only `writable` is not readable. A folder
the engine releases is withdrawn with `config:operation="remove"` at its entry. A path outside of
the released folders is an error of `webResource`, also for an administrator and in a script that
is evaluated without access checks.

## Letting a user make one specific call

A user who should trigger one well-defined effect - send exactly this notification about exactly
this object - needs neither the operation of the function nor
[an operation assigned to the function](#giving-one-function-an-operation-of-its-own), which would
let the user call the function with any argument. The application wraps the call in a
[privileged function](doc:access-privileged-scripts) with an operation of its own: the
`<privileged-script>` checks that operation on a security object computed from its arguments and
then evaluates its implementation unsecured, where the function requiring an operation is not
checked.

```xml
<privileged-script name="notifyReviewer"
	command-group="RequestReview"
	security-object="$document"
>
	<parameters>
		<parameter name="document"/>
	</parameters>
	<implementation>sendMail(
		subject: "Review requested",
		to: $document.get(`my.module:Document#reviewerAddress`),
		body: $document.get(`my.module:Document#name`))</implementation>
</privileged-script>
```

The implementation fixes what leaves the application; the caller only chooses the document, and only
one it holds `RequestReview` on.

## Giving an own function a required operation

The operation is declared with the annotation `@RequiresOperation`, whose value is the id of a
registered command group - one of the two above, or one the application registers in the
`CommandGroupRegistry` and declares for the security root:

- At a method of a `TLScriptFunctions` class, or at the class for all of its methods (an annotation
  at a method takes precedence):

  ```java
  @ScriptPrefix("report")
  public class ReportFunctions extends TLScriptFunctions {

  	@RequiresOperation(FunctionOperations.EXTERNAL_COMMUNICATION)
  	public static void publish(@Mandatory String text) {
  		...
  	}
  }
  ```

- At the expression class of a function implemented with a `MethodBuilder`, which extends
  `GenericMethodWithSecurity`:

  ```java
  @RequiresOperation(FunctionOperations.ADMINISTRATION)
  public class ReadSetting extends GenericMethodWithSecurity {
  	...
  }
  ```

  `GenericMethodWithSecurity` performs the check before it evaluates the function; `eval` contains
  no check of its own. The `MethodBuilder` reports the operation of the expression class it builds
  (`getDeclaredOperation()`); a builder that is not typed with its expression class overrides that
  method.

In both forms the declaration has the same consequences: an id that is no registered command group
is a configuration error when the functions are registered at startup, and a function requiring an
operation is not evaluated at compile time, since its outcome depends on the user and on the
security setting of the calling script. The declared operation is the default an application can
replace for the single function, see
[giving one function an operation of its own](#giving-one-function-an-operation-of-its-own).

## Where the administration sees the operations

The administration shows the operations of the security root in *Administration → Access control →
Grants*. Select the type of the security root in the type tree (module *Central security*, type
*Central security*):

- The table has a column per operation declared for the root singleton, after the built-in ones:
  *Administration* and *External communication*, and the operations the application declares
  there.
- The tooltip of the column header is the description of the operation - the label
  `commandGroup.<Name>.tooltip` -, telling what a role granted the operation may do.
- The group *SecurityRoot* in the column *Grant on* has a row per role a user can hold on the
  security root or that is granted an operation there. Its check boxes show the grants in effect
  on the root - a role granted *External communication* is checked in that column - and cannot be
  changed there: the grants are edited in the `<singleton name="SecurityStructure#ROOT">` entry of
  the configuration. The rows of the group named after the type are the grants on the type, which
  do not decide the root once its singleton entry grants an operation.
- The tooltip of a role is the description of the role, see
  [describing a role](doc:access-configuration#describing-a-role).

Which operation a function requires is stated in the documentation of the function: the help the
script editor shows for a function ends with a sentence naming the operation the function requires
in a secured script. `SearchBuilder.getDocumentation` adds that sentence for every function
requiring an operation - the assigned one, if the configuration assigns the function an operation,
else the declared one - whatever defines the function and its documentation.

`SearchBuilder.getRequiredOperations()` lists every registered function requiring an operation with
that operation, for annotated methods, hand-written expressions and dynamically registered
functions alike. The `OperationUseIndex` of `com.top_logic.layout.view` reports each of them to the
[coverage check](doc:access-configuration#checking-that-the-definition-is-complete-the-coverage-check)
as a place checking the operation on the security root, named `TL-Script <function>()`.

## Demo

The page *Demos → Functions requiring an operation* of the React demo
(`com.top_logic.demo.react`, `views/demo/function-operations-demo.view.xml`) shows the rule with
four commands: a direct call of `configVariable`, the same value read through the privileged
function `demoTranslationEnabled`, a call of `sendMail`, and a call of `webResource`, which the
application assigns the operation `ReadWebResources` of its own. The application also opens one
view of the administration with an operation of its own, `ManageInvitations`: the overlays
`views/app.view.xml` and `views/admin/admin.view.xml` check it at the navigation item
*Administration*, at the section *Access control* and at the view *Invitations* (see the section
*Opening one view of the administration* of the article `view-layer/access-control` of the module
`com.top_logic.layout.view`).

`demoReactConf.config.xml` declares the two operations on the security root, both implied by
`Administration`, and grants the operations to four roles. The members of a group hold the role of
that group on the security root:

| Group | Role | Operation | What a member can do |
|---|---|---|---|
| `demoAdministrators` | `demo.react.Administrator` | `Administration` | the whole administration, `configVariable`, `webResource` |
| `demoNotifiers` | `demo.react.Notifier` | `ExternalCommunication` | `sendMail` |
| `demoInviters` | `demo.react.Inviter` | `ManageInvitations` | *Administration → Access control → Invitations* only: create and send an invitation |
| `demoResourceReaders` | `demo.react.ResourceReader` | `ReadWebResources` | `webResource`, no other administrative function |

The groups start without members. To try the demo, log in as `root`, create an account per group in
*Administration → Access control → People* and add it to its group in *Groups*; an account in none
of the groups is refused every command but the privileged function.
