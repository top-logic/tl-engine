---
description: Read before building a user interface for working on processes (tl.bpe.execution:ProcessExecution, tl.bpe.execution:Token) from Java (ProcessExecutions, Decision, GuiEngine, FlowConditions) or TL-Script (bpeTasks, bpeStartEvents, bpeStartEvent, bpeStartEventLabel, bpeModelType, bpeStart, bpeStartTask, bpeOptions, bpeDefaultOption, bpeOptionLabel, bpeErrors, bpeWarnings, bpeFormType, bpeFinishRefusal, bpeFinish) - listing the open tasks of a user, starting a process, choosing how to continue after a task and completing it; also before deciding who may read, edit or delete a process object while a step is active (actorRoles of tl.bpe.bpml:ManualTask, StepRoleRuleContributor, grants for the step roles, secured executeTransition and forceTransition, engine-owned attributes of ProcessExecution and Token).
order: 20
---

# Working on processes

A running process is a `tl.bpe.execution:ProcessExecution`; each of its open steps is an active `tl.bpe.execution:Token` on a node of the workflow. A *task* is a token a user works on (`userRelevant`), the user being an *actor* of the lane the node lies in (`GuiEngine.isActor`: a member of one of the lane's `actorGroups` or a result of its `actorRule`).

`ProcessExecutions` (`com.top_logic.bpe.execution.engine`) offers the operations of a task list and a task screen; the classic execution UI of `tl-bpe-classic` and the TL-Script functions of `BPEFunctions` (`com.top_logic.bpe.execution.script`) build on it.

The label of an execution is given by the `<label>` annotation of `tl.bpe.execution:ProcessExecution`
(*workflow - participant*); the model type of a participant gives its processes a label of their own
with a `<label>` annotation, e.g. a TL-Script label provider naming the data of the process.

## Transactions

As for [workflow definitions](doc:bpe/workflow-definitions#transactions), no operation opens a transaction: a `.view.xml` calls the modifying functions (`bpeStart`, `bpeFinish`) inside a `<with-transaction>`.

## Operations

| Java (`ProcessExecutions`) | TL-Script | Effect |
|---|---|---|
| `tasks(person)` | `bpeTasks(person: currentUser())` | the open tasks of a user, over all running processes |
| `startEvents(person)`, `mayStart(person, event)` | `bpeStartEvents(person: currentUser())` | the manual start events of all released workflows the user may start a process with: the user is an actor of the process or of the lane holding the event |
| `startEvent(workflowName, eventName, person)` | `bpeStartEvent(workflowName, eventName: null)` | the start event of the released workflow of that name (the event name may be omitted for a single manual start event) the user may start a process with; `null` if there is none, so a command starting a process of that workflow is disabled; refused if several match |
| `startEventLabel(event)` | `bpeStartEventLabel(event)` | the name of the event's workflow, followed by the event's name if the workflow has several manual start events: the label of a start event in a choice among all |
| `ExecutionEngine.getModelType(event)` | `bpeModelType(event)` | the type of the execution a start event starts: the participant's `modelType`, `tl.bpe.execution:ProcessExecution` without one |
| `start(event, process, person)` | `bpeStart(event, process: null)` | makes `process` the execution - a transient object of the model type is made persistent with its values, a persistent one not started yet is taken as it is; without `process` a new one is created -, binds it to the process and runs it to its first task; refused if the user may not start it or `process` is not of the model type, see [starting with a creation form](#starting-with-a-creation-form) |
| `startTask(execution)` | `bpeStartTask(execution)` | the single active token of a just started process, `null` if there is none or more than one |
| `decisions(token)`, `decision(token, option)`, `decisionOrFail(token, option)` | `bpeOptions(token)`, `bpeDefaultOption(token)` | the choices for completing a task, see below |
| `Decision.getLabel()` | `bpeOptionLabel(token, option)` | title or name of the option's edge, else the name of its target, else a generic text |
| `Decision.getErrors()` | `bpeErrors(token, option)` | messages of the failing blocking conditions on the option's path |
| `Decision.getWarnings()` | `bpeWarnings(token, option)` | messages of the failing warning conditions on the option's path, to be confirmed |
| `Decision.getFormType()` | `bpeFormType(token, option)` | type of additional data entered with the option (edge form type of the last, then the first edge, then of the participant) |
| `finishRefusal(person, token)`, `checkMayFinish(person, token)` | `bpeFinishRefusal(token)` | why the user may not complete the task now (it is no longer open, or the user may not complete it, see [refusals](#refusals)), `null` if the user may: the reason a command completing the task is disabled with |
| `finish(token, option, additional, person)` | `bpeFinish(token, option: null, additional: null)` | walks the option's path, handing `additional` to its operations (see [additional data](#additional-data)); results in the single task of the same process the user is an actor for, `null` otherwise |

`bpeErrors` and `bpeWarnings` result in texts already in the user's language, so a view joins them for a `<confirm>` or `<notify>`: `$warnings.join('\n')`.

## Options

An *option* is a `tl.bpe.bpml:Edge`, the last edge of the path it stands for (`Decision.getLastEdge()`):

- an outgoing edge of the task leading to a task, an end event or an intermediate event;
- an outgoing edge of the task leading to an automatic gateway (`automatic` exclusive gateway, parallel gateway);
- for an outgoing edge leading to an exclusive gateway the user decides at (`GuiEngine.needsDecision`), each outgoing edge of the gateway whose `HIDDEN` conditions hold. The path is the edge into the gateway followed by the chosen edge.

`bpeOptions` orders the options by the `weight` of their edge first, then by label. Options blocked by errors are listed, so the user sees why they are impossible. `bpeDefaultOption` is the only option, or the default flow of the gateway. `bpeFinish` without an option takes the only option and is refused for a task with several.

## Additional data

An option whose `bpeFormType` is not `null` asks the user for additional data: an object of that
type, usually a transient one a creation form has filled (the classic user interface creates it with
`TransientModelFactory`, the React UI with `new(type, transient: true)`). `finish` hands it to the
operations walking the path - the `defaultOperation` of the participant (unless the last flow
`skipStandardOperation`) and the `operation` of each sequence flow -, which get the process
execution, the finished token, the new token and the additional object:

```
process -> finished -> next -> additional -> $process.set(`my:Request#rejection`, $additional.copy(transient: false))
```

The engine stores the object nowhere itself; an operation keeps what the process needs of it. The
form type of a sequence flow is written as `<tl:formType value="my:Rejection"/>` in a BPML file.

## Conditions

The conditions of a sequence flow (`rule` of `tl.bpe.bpml:SequenceFlow`, `SequenceFlowRule` with `ConfigurableCondition`s) are evaluated by `FlowConditions`: a failing `DEFAULT` condition blocks the edge, a failing `HIDDEN` condition hides it from the options, a failing `WARNING` condition asks for a confirmation. An automatic exclusive gateway takes the first outgoing edge whose `DEFAULT` and `HIDDEN` conditions hold, else its default flow.

## Events in the flow

- A timer (`TimerEventDefinition`) at a start event, at the boundary of a task or at an intermediate catch event fires when its delay has elapsed since the process arrived there. The scheduler task `ProcessTimerTask` starts at exactly that time.
- The events at the boundary of a task start whenever the process arrives at the task: by a step of a user, an automatic step, a parallel gateway or `forceTransition`. They end when the process leaves the task. If the process arrives at the task again - also directly from the task itself, or from an event at its boundary - they start anew: a timer counts from the last arrival. An event at the boundary with `cancelActivity` ends the pass of the task it belongs to, not a later or a parallel one.
- An intermediate throw event with a message starts the process its message flow leads to. An intermediate throw event with another definition, or without one, is passed.
- Other events have no trigger: an intermediate catch event or boundary event that is no timer, a message without a message flow, a timer without a delay. A user cannot choose an event without a trigger as next step: the option is blocked by an error. If an automatic step leads there, or if a timer has no delay, only this branch of the process waits, and an error naming the process and the event is logged once.

## Refusals

`start` and `finish` fail with a `TopLogicException` the user can read when the user may not start the process, the task is no longer active, the user may not complete it, the option is not offered (or none is given for a task with several), or errors block the option. A task may be completed by its actors. The first task of a process whose start event has `requireReview` `false` is shown in the start dialog and may also be completed by the user who started the process; with `requireReview`, only its actors complete it.

## Starting with a creation form

A process whose model type has mandatory attributes is started from a creation form: the view
creates a transient object of `bpeModelType(event)`, the form edits it and checks its constraints,
and `bpeStart(event, $draft)` makes it persistent as the execution and starts the process in the
same transaction. An object that is not an instance of the model type, or that is already the
execution of a process, is refused. The persistent object is created without a check of the right
to create an object of the type - whether the user may start the process is decided by the actors
of the start event - and gets the defaults computed in the creating transaction, such as the
`executionNumber`.

## Starting with the first task

A start event whose `requireReview` is `false` merges its first task into the start dialog: the dialog edits the new execution with the form of that task, and completes the task right after the start. A view does the same with the following chain: `bpeStart($event)` in a `<with-transaction>`, then `bpeStartTask($execution)`, the choice among `bpeOptions($task)` (with the confirmation of `bpeWarnings`), and `bpeFinish($task, $option)` in a second transaction. A start event with `requireReview` leaves the first task in the task list of its actors.

## Step security

Which user may change a process object is decided by the model based access configuration, see
[the access configuration](doc:access-configuration): a user may perform an operation on the
object if the user holds a role on it that is granted the operation on its type. A workflow gives
the actors of a step roles on the process object while the step is active; the grants of the
application decide what these roles may do.

### Roles of the actors of a step

The attribute `actorRoles` of a manual task (`tl.bpe.bpml:ManualTask#actorRoles`, roles of
`tl.accounts:Role`) names the roles the actors of the task hold on the process execution - an
object of the participant's model type, `tl.bpe.execution:ProcessExecution` without one - while a
token of the execution is active at the task. The actors are the actors of the lane holding the
task: the members of its `actorGroups` and the accounts and groups its `actorRule` computes for the
execution. When the token moves on, the roles of the step are gone, and the actors of the next step
hold the roles of their step.

In a BPML file the roles are written by name:

```xml
<bpmn:manualTask id="Task_Review" name="Antrag prüfen">
	<bpmn:extensionElements>
		...
		<tl:actorRoles>
			<role name="demo.react.LeaveApprover"/>
		</tl:actorRoles>
	</bpmn:extensionElements>
</bpmn:manualTask>
```

The roles are declared by the application (`InitialRolesManager`), like the roles of its own role
rules.

An actor rule must compute accounts (`tl.accounts:Person`) or groups (`tl.accounts:Group`); any
other result, e.g. a `Contacts:PersonContact`, makes nobody an actor - neither for the task list
nor for the roles of a step. The actor rule gets the process execution; for the start events of the
lane, which are checked before an execution exists, it gets `null` (the demo below lets every
user start a request with `if($request == null, currentUser(), ...)`).

### How the roles are given

`StepRoleRuleContributor` (`com.top_logic.bpe.execution.engine`), registered by `tl-bpe` at the
access manager, delivers an ordinary role rule for each role of each manual task (see
[contributed role rules](doc:access-configuration#contributed-role-rules)): on the process
executions of the task's process, the first step of its path keeps an execution if one of its
active tokens is at the task, the second step leads to the actors of the lane - one rule for the
`actorGroups`, one for the `actorRule`. The roles of an execution are updated when its active
tokens change, and when the data the actor rule reads changes.

The actor rule becomes a step of the rule's path, so a step with `actorRoles` requires a lane whose
actors the role rules can follow: the lane has `actorGroups` or an `actorRule`, and the actor rule
reads no derived attribute (e.g. `tl.bpe.execution:ProcessExecution#createdBy`), whose changes are
not announced. A step violating this gives no roles through the failing path. The constraint
`StepRolesConstraint` on `actorRoles` and on the `actorGroups` and `actorRule` of a lane reports it
as a warning: the workflow editor shows the message at the field, the workflow is stored and
imported as it is, and the server log names the step whenever the rules are built. A lane whose steps give
no roles may use any actor rule; it decides only the task list.

A change of a workflow - an import, an update, an edit in the workflow administration - is
observed by `WorkflowChangeObserver`, which requests the role rules to be loaded again after the
commit. Only rules whose definition changed are recomputed.

### What a role may do

What the actors of a step may do is the grant configuration of the application for the roles of
the step, e.g. `Write` on the process type for the actors of a step editing the process data,
`Delete` for the actors of a step at which a process may be discarded. A grant given to all users
on the process type (or passed on to it with `inherit="true"` from `tl.bpe.execution`) lets every
user change every process at any time, so such an application grants `Read` to all users and the
changing operations to the step roles only.

`tl-bpe` itself protects the state of an execution:

- The attributes the engine maintains are written by the engine only: `activeTokens`, `allTokens`,
  `executionState`, `process` and `collaboration` of `tl.bpe.execution:ProcessExecution`, `node`,
  `finishBy`, `finishDate` and `previous` of `tl.bpe.execution:Token`. Their `Write` is granted to no
  role, so a grant of the application on the process type does not make them writable for a user
  who is not an administrator.
- A token is read and written through its process execution (its access parent). No user creates
  or deletes a token: `Create` and `Delete` are revoked on `tl.bpe.execution:Token`. Deleting a
  process execution takes its tokens with it; it needs `Delete` on the execution only.
- The TL-Script function `executeTransition` checks that the current user may finish the token, as
  `bpeFinish` does (see [refusals](#refusals)). `forceTransition`, which moves a token regardless
  of the workflow, is allowed for an administrator only. A script running without security (as the
  engine's own scripts do) is not checked.

Starting a process is decided by the actors of the start event, not by a `Create` grant (see
[starting with a creation form](#starting-with-a-creation-form)).

### Example: the leave request of the React demo

The workflow "Urlaubsantrag" of `tl-demo-react` (`WEB-INF/workflow/LeaveRequest.bpmn.xml`, process
type `demo.process:LeaveRequest`) has the lanes "Antragsteller" and "Genehmiger". The requester
enters the request with an approver (the attribute `requester` gets the current user as default
and is written by nobody: a `<part>` grants its `Write` to no role); the approver reviews it
("Antrag prüfen") and approves or rejects it; a rejected request is shown to the requester
("Ablehnung ansehen").

| Lane | Actor rule | Step | Role of the step | Grant on `demo.process:LeaveRequest` |
|---|---|---|---|---|
| Antragsteller | ``request -> if($request == null, currentUser(), $request.get(`demo.process:LeaveRequest#requester`))`` | Ablehnung ansehen | `demo.react.LeaveRequester` | `Delete` |
| Genehmiger | ``request -> $request.get(`demo.process:LeaveRequest#approver`)`` | Antrag prüfen | `demo.react.LeaveApprover` | `Write` |

Every user reads every request and may start one (`Read` and `Create` for `demo.react.User` on the
module `demo.process`). While a request is reviewed, only its approver edits it, in the task form
as well as through TL-Script or REST; after the review nobody edits it. The requester of a rejected
request deletes it while the step "Ablehnung ansehen" is active. The demo's grants are in
`WEB-INF/conf/demoReactConf.config.xml`.
