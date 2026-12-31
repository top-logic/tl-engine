---
description: Read before writing Java code that is to stop when it takes too long or when the user cancels it - running work with a time limit (BoundCancelScope.withTimeLimit), CancelScope with deadline and limits, CancelTrigger for an own cancel condition, the scope of the TL-Script evaluation (EvalCancelScope), how a running database query is cancelled with the scope (QueryCancellation), and how the run of a scheduled task ends that was asked to stop (TaskImpl.endIfStopped).
order: 60
---

# Cancelling work and time limits

Long-running work in TopLogic stops through a `CancelScope` (`com.top_logic.basic.thread`). Cancelling a scope never interrupts a thread at an arbitrary point - an interrupt during a read of the H2 database file would close that file for the whole application. Instead, the work stops where it can stop cleanly:

- code that checks the scope: `checkCancelled()`, `CancelScope.sleep(...)`, waits run with `interruptibly(...)`,
- the TL-Script evaluation, before each expression, if the scope is bound as `EvalCancelScope`,
- a running database query: the database layer cancels the JDBC statement (see [database queries](doc:cancellation#database-queries)).

## Running work with a time limit

```java
try (BoundCancelScope limit = BoundCancelScope.withTimeLimit(Duration.ofSeconds(120))) {
	try (ResultSet rows = statement.executeQuery(connection, args)) {
		while (rows.next()) {
			...
		}
	}
} catch (AbortExecutionException ex) {
	// The time limit has passed, or the enclosing work was cancelled.
	// ex.getMessage() is the reason, ex.getCause() e.g. the SQLException of the driver.
}
```

`withTimeLimit` opens a new scope and binds it as general scope of the thread (`CancelScope.current()`) until the block ends. The scope is cancelled

- when the time has passed - a task of the `SchedulerService`; without a running scheduler there is no time limit,
- when the scope bound before is cancelled, e.g. the scope of a job or a scheduled task the code runs in.

Read the result of a query inside the block: the query stays cancellable until its `ResultSet` is closed. A knowledge base search in the block is covered as well, it runs on the same statements.

## Cancel conditions

A `CancelScope` is cancelled by `cancel(reason)`; the first reason becomes the message of the `AbortExecutionException`. What calls `cancel` is a `CancelTrigger`: a condition that watches something outside the work and cancels the scope when it is met. `BoundCancelScope.open(scope, binder, triggers)` starts the triggers, binds the scope and stops both again in `close()`:

```java
CancelScope scope = new CancelScope();
List<CancelTrigger> triggers = List.of(
	CancelTrigger.parent(CancelScope.current(), "Aborted: the enclosing work was cancelled."),
	CancelTrigger.timeLimit(Duration.ofMinutes(5), "Import aborted: it ran longer than 5 minutes."),
	scope -> MyLoadMonitor.onOverload(() -> scope.cancel("Import aborted: the system is overloaded.")));
try (BoundCancelScope bound = BoundCancelScope.open(scope, CancelScope::bind, triggers)) {
	...
}
```

- `CancelTrigger.parent(...)` cancels when another scope is cancelled.
- `CancelTrigger.timeLimit(...)` (`TimeLimitTrigger`) cancels when the time has passed and sets the end of the time as deadline of the scope (see below).
- An own trigger implements `start(scope)` and returns the handle that stops watching. After that handle is closed, it must no longer cancel the scope.

Limits the work checks at its own check points are properties of the scope, not triggers: `setMaxElements` / `setMaxTotalElements` for the collections the work reports to `checkElements(...)`, `setMaxDepth` for the nesting it reports to `enterNested()`. The TL-Script evaluation reports both.

## General scope and scope of the TL-Script evaluation

The binder decides who sees the scope:

- `CancelScope::bind` binds the general scope of the thread. Blocking code and database queries see it. The TL-Script evaluation does not stop at it between two expressions: a script, e.g. of a job, sees the cancellation only as the failure of a cancelled query or wait, and may catch it with `try()` to return what it got so far.
- `EvalCancelScope::bind` binds the scope of the TL-Script evaluation only. The evaluation stops before the next expression and neither the evaluation nor `try()` catches it; HTTP requests and other waits of the surrounding code are not limited. Database queries see this scope, too. An agent tool call runs in such a scope (`ScriptLimitScope` in `tl-ai-core`).

## Scheduled tasks

A stop request for a task (`Task.signalStop()`) cancels the scope of its run (`getCancelScope()`), which is the general scope of the thread that runs the task. How the run ends is decided from both, the stop request and what the work threw:

- The work returns, or throws the cancellation of the scope (an `AbortExecutionException` or a `CancellationException`, also as a cause): the result is `CANCELED`.
- The work throws anything else: the result is `ERROR` with that exception, also if the task was asked to stop.
- The work throws a cancellation, but nobody asked the task to stop (e.g. a time limit of its own): the result is `ERROR`.

A stop request that arrives while the task is being started keeps its work from running. Stopping a composite task stops the child that is running or being started, and the remaining children are not started. A composite task that is not `stoppable` completes its children.

`TaskImpl.runWithResultProtocol(...)` and with it `StateHandlingTask` do this. A task that catches the failures of its work to report them itself calls `endIfStopped(ex)` first:

```java
} catch (RuntimeException ex) {
	if (endIfStopped(ex)) {
		return;
	}
	getLog().taskEnded(ResultType.ERROR, I18NConstants.IMPORT_FAILED, ex);
}
```

## Database queries

A query executed through a `CompiledStatement` (`com.top_logic.basic.db.sql`) in a bound scope - general or of the TL-Script evaluation - is cancellable (`QueryCancellation`):

- If a scope is cancelled already, the query is not executed.
- The time left until the earliest deadline of the scopes (`CancelScope.getDeadline()`) becomes the query timeout, so that the database stops the query even if the cancellation does not reach it.
- When a scope is cancelled, the running statement is cancelled with `Statement.cancel()` from the thread that cancels the scope.
- The failure of the query in a cancelled scope is thrown as the cancellation of the scope, with the reason as message and the `SQLException` as cause.

Modifications are never cancelled. The commit of the knowledge base suppresses the cancellation of its queries (`QueryCancellation.suppress()`), so that a commit never fails midway; work of the same kind that must not stop midway does the same.
