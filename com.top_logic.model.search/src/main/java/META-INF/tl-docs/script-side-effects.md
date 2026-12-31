---
description: Read before implementing a TL-Script function (TLScriptFunctions, ScriptFunction) that writes data, sends a mail or calls another system, before executing a script or a change on trial (DryRun), or when a function is refused by a tool that only reads - how a function declares its effect (@SideEffectFree, @Effect, SideEffect, @CallDependent, ScriptFunction.getSideEffect), how the effect of a whole script and of configured functions is determined (SideEffects, ConfiguredTLScriptFunctions.getSideEffect), and what a dry run does not execute, records and returns.
order: 50
---

# Side effects of TL-Script functions and the dry run

A TL-Script function may do more than compute its result. Its `SideEffect` tells what:

| `SideEffect` | Meaning | Examples |
|---|---|---|
| `NONE` | Nothing that lasts | `size()`, `mathRandom()`, `throw()` |
| `DATABASE` | Rolling back the current transaction takes back everything | `set()`, `new()`, `nextId()`, `revertChanges()`, `instanceImport()` |
| `OUTSIDE` | Something stays after a rollback | `info()`, `log()`, `storeInSession()`, `translate()`, sending a mail or a message, calling another system |

A call that only reads from another system counts as `OUTSIDE`, too: the system can observe it.

## Declaring the effect of a function

**A static Java method** (`TLScriptFunctions`) is annotated:

```java
/** Reads only, the compiler may re-order and drop calls. */
@SideEffectFree
public static String format(String value) { ... }

/** Everything is written in the current transaction, also by the services it calls. */
@Effect(SideEffect.DATABASE)
public static TLObject release(TLObject definition) { ... }

/** Leaves nothing behind, but each call has a different result. */
@Effect(SideEffect.NONE)
public static double random() { ... }

/** Without an annotation: has an effect outside the database. */
public static void send(String message) { ... }
```

`@SideEffectFree` and `@Effect` exclude each other.

If only some calls of a function are free of side effects, annotate the method with `@SideEffectFree` and with `@CallDependent`, naming a class of `CallProperties`. It decides about each call from the expressions of its arguments (`isSideEffectFree(arguments)`). A call it refuses counts as `OUTSIDE`.

**A `ScriptFunction`** describes a function that is no Java method, e.g. one a service defines from its configuration. It overrides `isSideEffectFree(arguments)`, whose default is `false`. A function that is not free of side effects counts as `OUTSIDE`, unless it also overrides `getSideEffect(arguments)`:

```java
@Override
public SideEffect getSideEffect(SearchExpression[] arguments) {
	return SideEffect.DATABASE;
}
```

Declare `DATABASE` only if it holds for everything the function calls. When in doubt, leave the function without a declaration.

**A configured function** declares nothing. Its effect is the strongest one of the functions in its body, also through further configured functions (`ConfiguredTLScriptFunctions.getSideEffect(name)`).

## The effect of a whole script

`SideEffects` looks at every part of a compiled script:

- `SideEffects.firstEffect(expression)` names the first function with an effect, `null` for a script that only reads.
- `SideEffects.outsideKnowledgeBase(expression)` names a function with an effect outside the database. If it is reached through a configured function, the text names both: `sendMail (through the configured function notifyOwner)`.

## The dry run

A `DryRun` is a state of the executing thread. While one is bound, a function with the effect `OUTSIDE` is not executed. The call is recorded instead, and its result is `null`. All other functions are executed, so the caller opens a transaction and rolls it back:

```java
DryRun dryRun = new DryRun();
try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(dryRun);
		Transaction tx = kb.beginTransaction(commitMessage)) {
	executor.execute(object);
	kb.runModificationListeners();
	// Inspect the changes. Without a commit, closing the transaction rolls it back.
}
List<SkippedCall> skipped = dryRun.getSkippedCalls();
```

- The arguments of a skipped call are evaluated, including the functions called in them.
- A configured function is executed. Each call in its body is decided on its own.
- The same holds for scripts executed by the change, such as the handlers of the model.
- A script goes on with `null` as the result of a skipped call. If its evaluation fails afterwards, the error names the skipped functions.
- A recorded call contains its arguments only if they were computed with the rights of the user. For a call in a script without security checks, for example in a privileged function, and for each call in a handler of the model, `SkippedCall.hasArguments()` is `false`, since the values may be ones the user must not see.
- Work registered for the time after the commit is not executed, because nothing is committed.

Java code that acts outside the database and may be called in a dry run asks for it:

```java
DryRun dryRun = DryRun.current();
if (dryRun != null) {
	dryRun.skip("notifyWarehouse");
	return;
}
```

The `MailSenderService` asks itself: a mail sent from Java in a dry run is recorded as `sendMail` without its recipients and its text, and reported as sent to the caller.

Pass arguments to `skip()` only if the user who started the dry run may see them.

A thread started by the code does not know the dry run. Ask before starting it, or carry the bindings over with a `BindingSnapshot`.
