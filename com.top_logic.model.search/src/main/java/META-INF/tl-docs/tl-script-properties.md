---
description: Read before configuring or declaring a configuration property that is implemented by a TL-Script - a property of type PolymorphicConfiguration of an interface (a filter, a LabelProvider, a ModelBuilder) or a ScriptFunction0 to ScriptFunction4 given a script instead of an implementation class - the text form and the element form of such a script, the arguments it receives (Java order of the parameters, @ScriptHidden parameters and methods, default overloads of the implemented method, @ScriptArgumentConversion, the error for a script with too many parameters), methods configured by a value (@Format on a method without parameters), how its result is converted (@ScriptConversion, ToFragment of an HTMLFragmentProvider, a function as implementation of a returned functional interface), a function evaluated in an environment whose script sees its values as variables it does not declare (@ScriptEnvironment, EnvironmentBinding, ImplicitVariables, the functions InputFunction and ItemFunction over the InputValues of the view layer), how to evaluate it without access checks (without-security, @ScriptWithoutSecurity), how to keep the result of a script computing a step of a larger operation unfiltered while its access checks stay active (@ScriptIntermediateResult), which scripts stay plain Expr properties (the handlers of the XML import), and the scripts of the model annotations (ConstraintCheck, ModeSelector, CssClassProvider, InstanceResolver, Accessor, SecurityObjectProvider, ExecutabilityRule with their converters ToConstraintMessage, ToFormVisibility, ToCssClass, ToGlobalId, ToExecutableState and the traced dependencies), a script as entry of a list property with a format of its own, how to exclude an interface or a single property from being implemented by a script (@NoScriptImplementation), Java instead of a script function for work only one place calls (ViewAction, JobBody, ViewExecutabilityRule), and a static Java method as implementation of a functional property (the method reference `my.module.MyFunctions#myMethod`, MethodReference, its matching rules and errors).
order: 30
---

# Configuration properties implemented by TL-Script

A configuration property whose value implements a Java interface `F` - declared as
`PolymorphicConfiguration<? extends F>`, as an entry of a list of those, or as an instance of `F`
(`@InstanceFormat`) - accepts a TL-Script instead of an implementation class
(`TLScriptImplementationProvider`, `ScriptImplementation`). The script is called with the arguments
of the implemented method, one lambda parameter per argument (see
[passing arguments](doc:tl-script-arguments)). The same holds for a property of type
`ScriptFunction0` to `ScriptFunction4`.

A property of type `Expr` is a script only, compiled and evaluated by the code owning the
configuration. The scripts of the XML import handlers (`com.top_logic.xio`: `<assign value>`,
`<resolve-existing>`, `<in-scope>`, `<custom-linking>`, the `predicate` of `<if>` and `<case>`, the
`condition` of `<update>`) are of this kind: they are evaluated by the model binding of each import
run - against the model of that run, and with or without access checks as the caller of the run
decides - and therefore are no function properties.

## Syntax

An interface with exactly one abstract method takes the script as the value of the property, as
attribute or as element content. A value that is a qualified class name still names a Java
implementation, and a class name followed by `#` and a method name names a static method, see
[a static method as implementation](#a-static-method-as-implementation).

```xml
<table selectionFilter="row -> $row.get(`my.module:MyType#active`)"/>

<table>
	<selectionFilter><![CDATA[row -> $row.get(`my.module:MyType#count`) < 10]]></selectionFilter>
</table>
```

In element form, each method of the interface is a property of the element, named after the method
in hyphenated form (`getModel` becomes `get-model`) or by a `@Name` annotation of the method. This
is the only form for an interface with several abstract methods; a default method is an optional
property overriding its Java implementation. A method without parameters that returns a plain value
(a boolean, a string, an enumeration) takes the value instead of a script, see
[value methods](#value-methods).

```xml
<modelBuilder>
	<get-model>model -> component -> all(`my.module:MyType`)</get-model>
	<supports-model>model -> component -> true</supports-model>
</modelBuilder>

<modelBuilder get-model="model -> component -> all(`my.module:MyType`)" supports-model="model -> component -> true"/>
```

A script function has the single property `expression` in element form.

## Arguments

A script receives the arguments of the implemented method in the Java order of its parameters, one
lambda parameter per argument. The names of the lambda parameters are free, only their order
counts. A script may declare fewer parameters than the method has and so ignore the trailing
arguments (see [passing arguments](doc:tl-script-arguments)).

A script declaring more parameters than it receives arguments would evaluate to a function instead
of a value and is a configuration error naming the property, the method, the expected parameters
and the script: *The script of property "value-changed" implementing method "valueChanged" of
"…AttributeValueListener" takes more parameters than the method passes arguments. Expected
parameters: (object, attribute, oldValue, newValue). Script: …*. The text form is checked when the
configuration is read, the element form when the implementation is created; the script of a script
function is checked the same way. Two cases are not checked: a method passing the values of a
variable arity parameter, and a method [returning a function](#function-results).

```xml
<!-- AttributeValueListener.valueChanged(object, attribute, oldValue, newValue) -->
<value-listeners>
	<listener value-changed="object -> attribute -> oldValue -> newValue -> $object.set(`my.module:MyType#other`, null)"/>
</value-listeners>

<!-- ListSelectionProvider.computeDefaultSelection(model, options, lastSelection) -->
<selector defaultSelectionProvider="model -> options -> $options.firstElement()"/>
```

A parameter annotated `@ScriptHidden` carries a value a script cannot work with and is not passed:
the script receives the arguments of the other parameters, still in their Java order. The
documentation a configuration editor shows for the script and the script it starts with name the
passed arguments only. A method whose parameters are all hidden is implemented by a plain
expression without lambda:

```xml
<!-- TLChangeHandler.changed(object, attribute, oldValue, newValue, @ScriptHidden commitActions) -->
<change-handlers>
	<handler without-security="true" changed="object -> attribute -> oldValue -> newValue -> $object.set(`my.module:MyType#changed`, now())"/>
</change-handlers>

<!-- ModelProvider.getBusinessModel(@ScriptHidden component) -->
<model class="com.top_logic.layout.channel.linking.impl.ProviderLinking" impl="`my.module#ROOT`"/>
```

An abstract method may be overloaded by default methods: the abstract method is the one the script
implements, its default overloads keep their Java implementation, which typically calls the
abstract method and so the script. `IconProvider` declares `getIcon(object, @ScriptHidden flavor)`
and the default `getIcon(object)`, so its script receives the object:

```xml
<dynamic-icon icon-provider="object -> $object.get(`my.module:MyType#icon`)"/>
```

An interface with two abstract methods of the same name cannot be implemented by a script, unless
`@Name` annotations give them different property names.

### Argument conversion

An argument is passed to the script as the script value of its Java value (`ScriptConversions`). A
parameter annotated `@ScriptArgumentConversion(MyConverter.class)` first converts the Java value
with that `ScriptArgumentConverter` (`Object toScript(Object javaValue)`), e.g. to hand the script
the business object out of a technical wrapper. It is the counterpart of the
[result conversion](#result-conversion) and holds for the declarations overriding the method,
unless they annotate another converter. Each value of a variable arity parameter is converted
separately.

```java
public interface MyRowFilter {
	boolean accept(@ScriptArgumentConversion(RowObject.class) MyRow row);
}
```

### Methods a script does not implement

A default method annotated `@ScriptHidden` is no property of the script implementation: it cannot
be configured, a configuration editor does not show it, and its Java implementation always runs.
This also holds for the declarations overriding it in sub interfaces. Since a script could never
implement an abstract method annotated `@ScriptHidden`, an interface with such a method cannot be
implemented by a script; a script configured for it is a configuration error naming the interface
and the method.

```java
public interface MyProvider {
	Object getValue(Object model);

	@ScriptHidden
	default void attach(LayoutComponent component) {
		// Called by the framework only.
	}
}
```

## Scripts with an environment

A function that is evaluated in the context of a configuration receives that context as an argument
of its own: the environment. Its parameter is annotated `@ScriptEnvironment` with the
`EnvironmentBinding` that names the values of the environment. The functions of the React view
layer are of this kind, their environment are the values of the inputs the configuration declares
(`InputValues`, `InputEnvironment`):

```java
public interface ItemFunction {
	Object apply(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object item);
}
```

A TL-Script implementing such a method is no function of its arguments. It is an expression using
its values as variables it does not declare (`ImplicitVariables`):

- first the values of the environment. Their number and names depend on the configuration holding
  the script (`EnvironmentBinding.environmentNames`), e.g. the names of the channels in
  `inputs="selection as ticket, filter"`,
- then the other arguments of the method, each named like its parameter. The binding may rename
  them (`EnvironmentBinding.parameterNames`); in the view layer the `@Supplies` annotations of the
  property name them, and an attribute such as `row-as` of the element renames one.

```xml
<derived-channel name="title" inputs="selection as ticket" expr="$ticket.get(`my.module:Ticket#name`)"/>

<table inputs="model" rows="$model.get(`my.module:Project#tickets`)" row-class="$row.get(`my.module:Ticket#state`)"/>
```

A script declaring a parameter (`x -> ...`) would evaluate to a function instead of a value and is a
configuration error naming the variables the script sees. So is a script using a variable that is
neither one of them nor defined by the script itself. Both are reported when the function is
instantiated. A script editor offers the variables (`ScriptContextVariablesResolver`), and a new
script starts as the expression `null`.

A Java implementation receives the environment as it is and reads the values it needs:

```java
public class TicketTitle implements InputFunction {
	@Override
	public Object compute(InputValues inputs) {
		return ((TLObject) inputs.get("ticket")).tValueByName("name");
	}
}
```

A static method takes the environment as its first parameter and is referenced in place of the
script (`expr="my.app.Tickets#title"`):

```java
public static Object title(InputValues inputs) {
	return ((TLObject) inputs.get("ticket")).tValueByName("name");
}
```

The names of the variables come from the configuration containing the script, so the script
configuration knows its container (`ScriptImplementation.Config` is a `ConfigPart`). A script
configuration is therefore the value of one property only; to use the same script in two places,
copy the configuration.

## Value methods

A method without parameters that returns a plain value is a property taking the value in the
format of its type. Such a method may declare the format and the editor of its value with the
annotations of a configuration property (`@Format`, `@InstanceFormat`, `@Options`, `@Label`, …):
the property then has the type the format produces, is serialized with it in XML and JSON, and a
configuration editor offers the declared options. If the configured value is not of the return type
of the method, a `@ScriptConversion` annotation of the method converts it once, when the
implementation is created.

```java
public interface MyTypeProvider {
	Object getObject(Object model);

	/** Configured as comma separated type names, e.g. `my.module:A, my.module:B`. */
	@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
	@ScriptConversion(MyResolvedTypes.class)
	@Options(fun = AllClasses.class, mapping = TLModelPartRef.PartMapping.class)
	Set<TLClass> getTypes();
}
```

```xml
<provider types="my.module:A, my.module:B" get-object="model -> $model"/>
```

## Result conversion

The result of a script is converted to the return type of the implemented method
(`ScriptConversions`): numbers, booleans, strings, `ResKey`, `ThemeImage`, enumerations, lists, sets
and arrays; any other type must match. A method annotated `@ScriptConversion(MyConverter.class)`
converts the result with that `ValueConverter` instead, which also receives a `null` result. The
engine uses this for the label of a `LabelProvider` (`ToLabel`: any value becomes its label,
`null` the empty label), the tooltip of a `TooltipProvider` (`ToTooltipHtml`), the color of a
`ValueColorProvider` (`ToValueColor`), the text of a tile preview (`ToFragment`) and the icon
of an `IconProvider` (`ToIcon`: an icon, image data or the encoded form of an icon; any other value
is no icon), the fragment of an `HTMLFragmentProvider` (`ToFragment`) and the results listed under
[form and model annotations](#form-and-model-annotations).

An `HTMLFragmentProvider`, e.g. an additional header of a table column, is implemented by a script
that receives the model (the style is not passed). A fragment the script creates with an HTML
template is used as it is, every other value is displayed with the renderer of its type, `null`
displays nothing:

```xml
<additionalHeaders>
	<additionalHeader create-fragment="model -> {{{<b>{$model.size()}</b>}}}"/>
</additionalHeaders>
```

### Function results

If a method returns an interface with exactly one abstract method that can itself be implemented by
a script, and the script evaluates to a function, the function becomes an implementation of that
interface. The script therefore declares the parameters of both methods, the ones of the returned
function last:

```java
public interface MyOrderProvider {
	Comparator<Object> getOrder(Object model);
}
```

```xml
<order get-order="model -> x -> y -> $x.get($model) - $y.get($model)"/>
```

The inner method is bound like a directly implemented one: arguments in Java order without the
`@ScriptHidden` parameters, argument and result conversions of its declaration, and the access
checks described below. The function value is a closure: it keeps the values of the outer
parameters (`$model`) of the call that produced it, so each call of `getOrder` returns an
independent implementation. A result that is no function is converted as usual, e.g. a `Comparator`
object the script obtained elsewhere is returned as it is. A method annotated `@ScriptConversion`
converts its result with that converter only.

## Form and model annotations

The checks and selectors of the model annotations are implemented by a script directly:

| Interface | Script receives | Result (converter) |
|---|---|---|
| `ConstraintCheck` (`<constraints>`) | object, attribute | `ToConstraintMessage`: `null` or `true` is no failure, a `ResKey` the message, a text a message of that text, every other value a generic failure; objects in the message the user may not discover are masked |
| `ModeSelector` (`<dynamic-visibility>`, `dynamicVisibility` of a form group) | object, attribute, edit mode | `ToFormVisibility`: `null` the default mode, `true` editable, `false` hidden, a text the name of a mode in any case (`"read-only"`), every other value is an error listing the modes |
| `CssClassProvider` (`<css-class dynamic-css-class>`) | object, attribute, value | `ToCssClass`: `null` or an empty text no class, a list all of its members joined by a space, every other value its text |
| `InstanceResolver` (`<instance-resolver>`) | `build-id`: object; `resolve`: context, kind, identifier | `build-id`: `ToGlobalId`, `null` is the empty identifier |
| `Accessor` (`accessor` of a table column) | `get-value`: object, property; `set-value`: object, property, value | the value as it is |
| `SecurityObjectProvider` | model, identifier of the command group | a `BoundObject` or `null` |
| `ExecutabilityCheck`, `ExecutabilityRule` | model | `ToExecutableState`: `null` or `true` executable, `false` hidden, a `ResKey` or text disabled with that reason |

A constraint reads the checked value itself. In a form, the object is the form's overlay, so the
script sees the entered value; `type="warning"` makes the failure a warning:

```xml
<constraints>
	<constraint type="warning">
		<check><![CDATA[object -> attribute ->
	$object.get($attribute).length() > 20 ? #("Consider a shorter text."@en, "Besser ein kürzerer Text."@de) : null]]></check>
	</constraint>
</constraints>

<dynamic-visibility mode-selector="object -> $object.get(`my.module:MyType#locked`) ? 'read-only' : 'default'"/>

<css-class dynamic-css-class="object -> attribute -> value -> $value > 100 ? 'my-warning' : null"/>

<instance-resolver>
	<impl build-id="object -> $object.get(`my.module:MyType#code`)"
		resolve="context -> kind -> id -> all(`my.module:MyType`).filter(x -> $x.get(`my.module:MyType#code`) == $id).singleElement()"/>
</instance-resolver>

<column name="count" accessor="row -> $row.get(`my.module:MyType#parts`).size()"/>
```

The script of a `ConstraintCheck` and of a `SecurityObjectProvider` always runs
[without access checks](#access-checks). The attributes a constraint or a mode selector reads are
its dependencies: the default implementation of `traceDependencies` evaluates the script in a
`TracingScope`, which reports every attribute read, also those made by Java functions the script
calls, and answers them from the values entered in the form. An `Accessor` without `set-value`
rejects an update. The types a `SecurityObjectProvider` may return are given as value of
`get-possible-security-object-types` (comma separated type names, by default every object type).

A property with a format of its own does not take a script as its value; where it is a list, such
as the `executability` of a command, the script is an entry of the list beside the names of the
format:

```xml
<executability>
	<rule is-executable="model -> $model.get(`my.module:MyType#open`)"/>
</executability>
```

## Access checks

A script is evaluated on behalf of the current user: it reaches only objects the user may discover
and attribute values the user may read, and objects the user must not discover are removed from its
result (see [the Discover right](doc:access-discover-spec)).

The option `without-security` of the script configuration switches this off for all scripts of one
implementation: nothing is checked and the result is not filtered. It is meant for a script that
checks access itself or computes a value that is not sensitive. The text form consists of the script
alone and cannot carry the option, so such a script is configured in element form:

```xml
<modelBuilder without-security="true">
	<get-model>model -> component -> all(`my.module:MyType`)</get-model>
	<supports-model>model -> component -> true</supports-model>
</modelBuilder>

<function without-security="true" expression="x -> $x.get(`my.module:MyType#name`)"/>
```

A method whose contract requires its script to see all objects is annotated
`@ScriptWithoutSecurity`: a script implementing it always runs without access checks, whatever the
option says. The option decides for the other methods of the interface only; switching it off does
not switch the access checks of such a method on. The annotation holds for the declarations
overriding the method.

The scripts that represent an object are annotated this way: the label (`LabelProvider#getLabel`),
the icon (`IconProvider#getIcon`) and the color (`ValueColorProvider#colorOf`). A user holding only
the Discover right on an object must still see its label, and a secured script reading a value the
user may not read would abort the display instead (see
[a denied read in TL-Script](doc:access-configuration#a-denied-read-in-tl-script)).

```java
public interface MySecurityObjectProvider {
	@ScriptWithoutSecurity
	Object getSecurityObject(Object model);
}
```

A function a script returns as the [result of a method](#function-results) runs in the access
context of that script. If the single method of the returned interface is annotated
`@ScriptWithoutSecurity`, the script producing the function runs without access checks, too.

### Error messages

If a script without security checks fails, its error message contains no arguments and no variables, since the user may not be allowed to see them: it names the expression and the reason, and objects the user must not discover are masked. The complete error is in the log of the application. This holds for each way out of such a script, for example also for `try(..., msg -> $msg)` in a script of the user that calls a privileged function. A text that a script passes to `throw()` is shown as it is.

### Intermediate results

A method that computes a step of a larger operation - a value the caller navigates through, sends
to another system or passes on to the script that called it - is annotated
`@ScriptIntermediateResult` (`com.top_logic.basic.config.script`). A script implementing it is
evaluated on behalf of the current user like every other script: it reaches only objects the user
may discover, and reading an attribute the user must not read is denied. Only its result is not
filtered, so an object the caller computes with is not dropped because the user may not discover
it. Securing the value the operation finally delivers is the job of the caller, e.g. of the script
during whose evaluation the method is called.

```java
public interface Computation {
	@ScriptIntermediateResult
	Object compute(Object... arguments);
}
```

The annotation holds for the declarations overriding the method, and for a function the script
returns as the [result of the method](#function-results). The option `without-security` and
`@ScriptWithoutSecurity` take precedence: such a script is neither checked nor filtered. The
functions of an OpenAPI client method (`ComputedValue.Config.Computation`, `CallFunction`,
`ResponseHandlerByExpression.Config.PostProcessing`) are of this kind: the external API is called
during the evaluation of the script calling the client function.

A configuration editor offers the option as a checkbox of the *TL-Script* implementation. A method
of the implemented interface cannot be named like the option: an interface with a method
`withoutSecurity` (or a method named `without-security` by `@Name`) cannot be implemented by a
script.

## Interfaces without script implementation

An interface whose methods take or return values a script cannot work with is annotated
`@NoScriptImplementation` (`com.top_logic.basic.config.script`). A property whose values implement
the annotated interface, or a sub interface of it, accepts no script: it is configured with a Java
implementation only (an implementation class or, for an interface with exactly one abstract method,
[a static method](#a-static-method-as-implementation)), and a configuration editor does not offer
*TL-Script* for it. The command
of a component (`CommandHandler`), a `ControlProvider`, the commands and actions of a view
(`ViewCommand`, `ViewAction`), the option `Generator` of an attribute, the `CellClassProvider` of a
table column and `TLObject` are such interfaces.

```java
@NoScriptImplementation
public interface MyRenderer {
	void render(DisplayContext context, TagWriter out, Object value) throws IOException;
}
```

A script configured for such a property is a configuration error naming the property and the
interface: *Property 'renderer' accepts no script, only an implementation class or a static method:
the interface 'my.module.MyRenderer' cannot be implemented by a script*.

For an interface that cannot be annotated, such as one of a third-party library, the annotation is
placed on the configuration property instead and excludes scripts for that property only:

```java
@NoScriptImplementation
PolymorphicConfiguration<? extends Serializer<V>> getValueSerializer();
```

The error then names the property alone: *Property 'value-serializer' accepts no script, only an
implementation class*. The XML and the JSON form of a configuration report both errors alike. The
words *or a static method* are part of the message, if the interface has exactly one abstract
method.

## Java for work of one place, not a script function

A property that takes a script takes Java just as well: an implementation class, or a static method
(see [below](#a-static-method-as-implementation)). Work that only one place of an application
calls - the work of a command, the body of a job, the executability check of a button, a filter of
one table - is written in Java at that place: a `ViewAction` as `<action class="...">`, a `JobBody`
as `<start-job><body class="..."/>`, a `ViewExecutabilityRule` in `<executability>`, or a static
method as value of the property. A TL-Script function (a method of a `TLScriptFunctions` subclass)
is for a general operation that several views and scripts use. A function that exists only so that
one script can call into Java is a detour: it appears in the function list and the autocompletion
of every script editor, its name has to be unique across all modules, and the place that uses it
does not show what it does.

## A static method as implementation

A property of type `PolymorphicConfiguration<? extends F>` (a single value, an entry of a list, or an
`@InstanceFormat` instance) whose interface `F` has exactly one abstract method also takes a static
Java method as its value (`MethodReference` in `com.top_logic.basic.config.script`). Use it for a
function that is easier to write, test and debug in Java than in TL-Script, but is too small for an
implementation class of its own: several functions of an application live as static methods in one
class.

```java
public class Tickets {
	public static boolean isDone(Object ticket) {
		return ((TLObject) ticket).tValueByName("state") == done();
	}
}
```

The method is referenced by the qualified name of its class and its name, separated by `#`, as
attribute, as element content, or in element form with the property `method` (the only form for an
entry of a list):

```xml
<table selectionFilter="my.app.Tickets#isDone"/>

<table>
	<selectionFilter method="my.app.Tickets#isDone"/>
</table>
```

Such a text is neither a class name nor a TL-Script, so the three kinds of values do not collide. A
reference is written back as attribute where the property is written as attribute, and as element
with the property `method` for an entry of a list. The JSON form of a configuration takes the same reference as string, or as object
`{"method": "my.app.Tickets#isDone"}`.

The mechanism does not depend on TL-Script. It also applies to a property annotated
`@NoScriptImplementation` and in an application without the module `tl-model-search`. It does not
apply to a `ScriptFunction0` to `ScriptFunction4` property, whose value is a script configuration of
its own type.

**Matching.** The referenced method is the only method with the given name of the given class that

- is `public` and `static`, in a `public` class,
- has as many parameters as the method of `F` (the values of a variable arity parameter are passed
  as one array),
- accepts each argument: the parameter type of `F` is assignable to the parameter type of the static
  method,
- returns a result of `F`: its return type is assignable to the return type of the method of `F`. A
  method of `F` without result is implemented by a static method with any result or without one.

The types of `F` are resolved with the type arguments of the property: for a
`PolymorphicConfiguration<Function<String, Integer>>`, the static method takes a `String` (or a
super type of it) and returns an `Integer` (or `int`). All types are compared by their erasure, a
primitive type and its wrapper type fit each other, a primitive type is not widened. Overloaded
methods are told apart by these rules; a method declaring generic types of its own is compared by
their bounds.

A function evaluated in an [environment](#scripts-with-an-environment) needs nothing special: the
environment is the first argument, e.g. `static Object value(InputValues inputs, Object row)` for an
`ItemFunction`.

The instance is a proxy of `F` that calls the static method. An exception of the static method
reaches the caller unchanged. A `default` method of `F` keeps its Java body. Two instances
referencing the same method for the same interface are equal.

**Errors.** A reference given as attribute or element content is resolved when the configuration is
read, a reference in element form when the configuration is instantiated; both are configuration
errors naming the location, never errors of the first call:

- *The class 'my.app.Ticket' of the method reference 'my.app.Ticket#isDone' does not exist.*
- *The class my.app.Tickets has no method 'isDon'. Expected is a public static method with the
  signature: static boolean isDon(java.lang.Object)*
- *No method 'isDone' of the class my.app.Tickets is a public static method of a public class that
  matches the expected signature: static boolean isDone(java.lang.Object). Methods with this name:
  public static boolean isDone(my.app.Ticket)* - the methods of that name are listed with their
  modifiers, so a missing `static` or `public` shows.
- *The method reference 'my.app.Tickets#isDone' is ambiguous: ...* with the candidates, if several
  methods match (e.g. `isDone(Object)` and `isDone(TLObject)` for an argument of type `TLObject`).
- *'my.app.Tickets#' is no reference to a static method.* for a missing method name, and in element
  form for a missing `#`.
- *The property 'builder' accepts no reference to a static method* for an interface with several
  abstract methods.

A configuration editor offers the option *Java method* besides the implementation classes and
*TL-Script*, with a field for the reference; an invalid reference is reported at that field with the
messages above.
