---
description: Read before calling, granting or writing a TL-Script function that reads the configuration of the application or has an effect outside of it - the operations Administration and ExternalCommunication a function requires on the security root in a secured script (FunctionOperations), granting them to a role in the singleton entry SecurityStructure#ROOT, opening one specific call with a privileged-script, declaring the operation of an own function with @RequiresOperation (TLScriptFunctions method or class, GenericMethodWithSecurity), and where the administration lists the functions requiring an operation (SearchBuilder.getRequiredOperations, OperationUseIndex).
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
kind to the role: sending mail and every configured external call.

## Letting a user make one specific call

A user who should trigger one well-defined effect - send exactly this notification about exactly
this object - does not need the operation. The application wraps the call in a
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
  (`getRequiredOperation()`); a builder that is not typed with its expression class overrides that
  method.

In both forms the declaration has the same consequences: an id that is no registered command group
is a configuration error when the functions are registered at startup, and a function requiring an
operation is not evaluated at compile time, since its outcome depends on the user and on the
security setting of the calling script.

## Where the administration sees the functions

`SearchBuilder.getRequiredOperations()` lists every registered function requiring an operation with
that operation - annotated methods, hand-written expressions and dynamically registered functions
alike. The `OperationUseIndex` of `com.top_logic.layout.view` reports each of them to the
[coverage check](doc:access-configuration#checking-that-the-definition-is-complete-the-coverage-check)
as a place checking the operation on the security root, named `TL-Script <function>()`.

The administration shows them in *Administration → Access control → Grants*. Select the type of the
security root in the type tree (module *Central security*, type *Central security*):

- The table has a column per operation declared for the root singleton, after the built-in ones:
  *Administration* and *External communication*.
- The group *SecurityRoot* in the column *Grant on* has a row per role a user can hold on the
  security root or that is granted an operation there. Its check boxes show the grants in effect
  on the root - a role granted *External communication* is checked in that column - and cannot be
  changed there: the grants are edited in the `<singleton name="SecurityStructure#ROOT">` entry of
  the configuration. The rows of the group named after the type are the grants on the type, which
  do not decide the root once its singleton entry grants an operation.
- The tooltip of the column header describes the operation and lists, after *Checked on the
  security root by:*, the views checking the operation there (`<access-control operation="…">`)
  and the functions requiring it. A function is named `TL-Script sendMail()`; functions sharing
  the first word of their name are told as one family with their number, e.g.
  `TL-Script config… (17)`.

## Demo

The page *Demos → Functions requiring an operation* of the React demo
(`com.top_logic.demo.react`, `views/demo/function-operations-demo.view.xml`) shows the rule with
three commands: a direct call of `configVariable`, the same value read through the privileged
function `demoTranslationEnabled`, and a call of `sendMail`. The roles `demo.react.Administrator`
and `demo.react.Notifier` are granted the two operations in `demoReactConf.config.xml`; the members
of the groups `demoAdministrators` and `demoNotifiers` hold them on the security root.
