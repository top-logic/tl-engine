---
description: Read before configuring or declaring a configuration property that is implemented by a TL-Script - a property of type PolymorphicConfiguration of an interface (a filter, a LabelProvider, a ModelBuilder) or a ScriptFunction0 to ScriptFunction4 given a script instead of an implementation class - the text form and the element form of such a script, how its result is converted (@ScriptConversion), and how to evaluate it without access checks (without-security).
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

## Syntax

An interface with exactly one abstract method takes the script as the value of the property, as
attribute or as element content. A value that is a qualified class name still names a Java
implementation.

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
(a boolean, a string, an enumeration) takes the value instead of a script.

```xml
<modelBuilder>
	<get-model>model -> component -> all(`my.module:MyType`)</get-model>
	<supports-model>model -> component -> true</supports-model>
</modelBuilder>

<modelBuilder get-model="model -> component -> all(`my.module:MyType`)" supports-model="model -> component -> true"/>
```

A script function has the single property `expression` in element form.

## Result conversion

The result of a script is converted to the return type of the implemented method
(`ScriptConversions`): numbers, booleans, strings, `ResKey`, `ThemeImage`, enumerations, lists, sets
and arrays; any other type must match. A method annotated `@ScriptConversion(MyConverter.class)`
converts the result with that `ValueConverter` instead, which also receives a `null` result. The
engine uses this for the label of a `LabelProvider` (`ToLabel`: any value becomes its label,
`null` the empty label), the tooltip of a `TooltipProvider` (`ToTooltipHtml`), the color of a
`ValueColorProvider` (`ToValueColor`) and the text of a tile preview (`ToLabelFragment`).

## Access checks

A script is evaluated on behalf of the current user: it reaches only objects the user may discover
and attribute values the user may read, and objects the user must not discover are removed from its
result (see [the Discover right](doc:access-discover-spec)).

The option `without-security` of the script configuration switches this off for all scripts of one
implementation: nothing is checked and the result is not filtered. It is meant for a script that
checks access itself or computes a value that is not sensitive, such as a label, which a user
holding only the Discover right on an object must still see. The text form consists of the script
alone and cannot carry the option, so such a script is configured in element form:

```xml
<label>
	<label-provider without-security="true" get-label="object -> $object.get(`my.module:MyType#name`)"/>
</label>

<modelBuilder without-security="true">
	<get-model>model -> component -> all(`my.module:MyType`)</get-model>
	<supports-model>model -> component -> true</supports-model>
</modelBuilder>

<function without-security="true" expression="x -> $x.get(`my.module:MyType#name`)"/>
```

A configuration editor offers the option as a checkbox of the *TL-Script* implementation. A method
of the implemented interface cannot be named like the option: an interface with a method
`withoutSecurity` (or a method named `without-security` by `@Name`) cannot be implemented by a
script.
