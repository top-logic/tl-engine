---
description: Read before checking access rights in Java or TL-Script code - the ModelAccessRights API (isAllowed, isAllowedCreate, isAllowedInitial, getAllowedRoles, getAccessibleTypes, getAccessScope), the two conditions of creating an object, the objects exempt from checks (transient, not yet committed, deleted), the TL-Script functions canRead, canWrite, canDelete, canCreate, canReadAttribute, canWriteAttribute, canExecute and filterSecurity, secured script evaluation in own code (QueryExecutor.disableSecurity, @UsesSecurity, @Unfiltered, WithSecurityCheck, UpdateSecurityVisitor), and when the database alone answers a secured all(...).filter(...), also with size, sort, subList, sum, average, min, max and groupBy.
order: 23
---

# Checking access in Java and TL-Script

How code asks the model based security whether a user may perform an operation, and how code
executing TL-Script decides whether the script runs on behalf of the user. What the grants and
roles are and where they are configured is described in [the access configuration
article](doc:access-configuration).

## The API: `ModelAccessRights`

`ModelAccessRights.getInstance()` is the single entry point (implemented by the
`SecurityConfigurationService`). Every access path - the UI, TL-Script, the AI tools, REST
endpoints, batch jobs - asks the same definition.

| Method | Answers |
|---|---|
| `isAllowed(person, object, operation)` | may the person perform the operation (built-in or declared by the application) on the object |
| `isAllowed(person, object, attribute, operation)` | may the person perform the operation (typically `Read` or `Write`) on the value of the attribute of the object |
| `isReadAllowed(...)`, `isDiscoverAllowed(...)` | short forms for `Read` and `Discover`; the variants without a person use `TLContext.currentUser()` |
| `isAllowedCreate(person, parent, composition)` and `isAllowedCreate(person, parent, composition, type)` | may the person create an object (of the target type of the composition, or of the given specialization of it) in the composition of the parent, see [Creating objects](#creating-objects) |
| `isAllowedCreate(person, type, context)` | may the person create an object of the type in the context; `null` context: on the security root |
| `isAllowedInitial(person, draft, attribute, operation)` | may the person fill in the attribute of an object that is still to be created (a transient draft, an object created in the current transaction) |
| `getAllowedRoles(type, operation)` | the roles granted the operation on the type, including those holding it through an implying operation; meaningless for a type `isWithoutSecurity` |
| `getAllowedRoles(type, attribute, operation)`, `hasGrant(type, attribute, operation)` | the attribute-level grant in effect on objects of the type, see [Attribute rights](doc:access-configuration#attribute-rights-which-types-a-part-applies-to); without one the result is empty and the decision on the object applies |
| `getAllowedRoles(attribute, operation)`, `hasGrant(attribute, operation)` | the same for the owner of the attribute; `hasGrant` is conservative and is also true when only a specialization of the owner has an attribute-level grant |
| `getAccessScope(person, type, operation, context)` and `getAccessScope(person, type, attribute, operation, context)` | whether the person may perform the operation on `ALL` or on `NONE` of the stored objects of exactly this type; `DIFFERS` when this is not known without looking at the single objects, see [Queries with equal rights on all hits](#queries-with-equal-rights-on-all-hits) |
| `getAccessibleTypes(person, operation)` | the types the person holds the operation on, on the security root; a person bypassing security gets all types, a restricted person none. The objects still need their own check. |

An answer of `getAllowedRoles` combined with `AccessManager.getRoles(person, object)` explains a
decision ("the type grants `Write` to `Editor` and `Manager`, the user holds only `Viewer` on this
object").

### Objects that are not checked

- An object that is no `BoundObject` is not access controlled; the checks answer `true`.
- A **deleted** object is accessible for nobody, not even for a person bypassing security, and
  nobody may create an object in a deleted context.
- An object that is **not yet committed** - created in the current transaction, or transient - is
  not checked: roles (in particular the ones of role rules) are computed at commit time, so an
  object without roles yet would be denied spuriously. Its creation has been checked against a
  committed context instead, which is what makes `new(T)..set(attr, v)` work in one transaction.
  From the next transaction on, the committed object is checked normally.
- A transient object that never becomes persistent (a working copy, the input of a dialog) is not
  part of the persistent model; creating it is not checked either. Turning it into a persistent
  object (a persistent `copy()` of it) is checked like any creation. Its attributes are restricted
  only by attribute-level grants, see `isAllowedInitial`.

## Creating objects

Creating an object in a composition of a parent requires both:

1. **`Create` on the created type, in the parent context**: the person holds a role on the parent
   that is granted `Create` on the type of the new object.
2. **`Write` on the composition attribute of the parent**: the attribute-level check of
   `isAllowed(person, parent, composition, Write)` - an attribute-level grant on the composition
   decides, else the `Write` right on the parent.

Creating a top-level object (no parent) requires condition 1 only, checked on the security root:
the user must hold a role on the security root that is granted `Create` on the type. Roles held on
the root are per type in effect, since each type grants `Create` to its own roles. Finer control
is gained by creating through a composition, where condition 2 adds the right on the container.

Special cases (`isAllowedCreate(person, type, context)`):

- A type `without-security` may be created by everybody.
- A context that is itself not yet committed is not checked; its own creation was.
- A type with an access parent has no `Create` grants of its own: creating it in a context is
  `Write` on the context; creating it without a context is not restricted, since the object is
  inaccessible until it is put into a container, which is a write of the container.

Where the creation checks are applied: the TL-Script function `new(type, context)` checks
condition 1 for a persistent object (not for `transient=true`), a persistent `copy()` checks
`Create` on the copied type, and instantiating a process (`CreateProcessInstance` of the BPE)
checks `Create` on the security root. The view layer checks both conditions for its create
commands, see the section "Creating objects" of the article `view-layer/access-control` of the
module `com.top_logic.layout.view`.

## TL-Script functions

The functions return the outcome of a check as a boolean for the current user. They never fail and
never filter, so a script can branch on a missing right instead of running into the error of a
denied `set` or `delete`:

| Function | Check |
|---|---|
| `canRead($o)`, `canWrite($o)`, `canDelete($o)` | `Read`, `Write`, `Delete` on the object |
| `canReadAttribute($o, $attr)`, `canWriteAttribute($o, $attr)` | `Read`, `Write` on the attribute of the object |
| `canCreate($parent, $composition, $type)` | both creation conditions; `$type` is optional (default: the target type of the composition), `$parent = null` checks a top-level creation |
| `canExecute($o, "Approve")` | an operation given by its command group id; an unknown id is an error |
| `filterSecurity($value)` | removes from the value every object the user may not discover: a single such object becomes `null`, collection elements are dropped, primitive values stay |

A `null` object answers `false`. The functions are never evaluated at compile time, since their
result depends on the user. A further `canXxx` function for another operation needs no code: a
`<method>` registration of `CanAccess$Builder` (object level) or `CanAccessAttribute$Builder`
(attribute level) with another `command-group`, like the registrations of `canRead` in
`modelSearchConf.config.xml` of `com.top_logic.model.search`.

`filterSecurity` is a safety net for values assembled from unsecured sources within a script: the
object sources of a secured script already deliver only discoverable objects, and the final result
of a secured execution is filtered anyway (see below). It must not be applied to an intermediate
result the script still computes with.

The functions only make sense in a secured script; in an unsecured one (a derived attribute, a
constraint, see rule R12 of [the Discover specification](doc:access-discover-spec#r12---secured-and-unsecured-script-kinds))
they still report the rights of the current user. The function `canCall` for privileged
functions is described in [privileged TL-Script functions](doc:access-privileged-scripts).

A function that reads the configuration of the application or has an effect outside of it (e.g.
`appConfig`, `sendMail`) is itself subject to a check in a secured script: the user must hold an
operation on the security root, see [TL-Script functions requiring an
operation](doc:access-script-functions).

## Secured evaluation in own code

A script executed through a `QueryExecutor` runs **secured** by default: reading filters every
object the user may not discover, writing (`set`, `add`, `remove`, `delete`, `new`) checks the
rights and fails with a `TopLogicException`, and the result of `execute(...)` is filtered for
`Discover`. A `SecurityFilterReport` set on the `EvalContext` of the execution records what the
result filter removed (opt-in; without a report nothing is recorded).

- Code that executes a script on behalf of the **system** (an internal computation, a derived
  value, a maintenance job) calls `disableSecurity()` on the executor after compiling it;
  otherwise objects the current user may not read are missing, and a script executed without a
  logged-in user sees nothing. `UpdateSecurityVisitor.disableSecurity(expr)` does the same on a
  compiled `SearchExpression` tree.
- Which engine extension points run unsecured and which secured is listed in rule R12 of [the
  Discover specification](doc:access-discover-spec#r12---secured-and-unsecured-script-kinds). A
  definer's-rights computation (a derived attribute) sees everything; reading its value is
  protected by the right on the derived attribute, so its read grant must match what the value
  discloses (a `salaryBand` derived from `salary` needs a grant at least as restricted as
  `salary`).

A custom TL-Script function (a static method of a `TLScriptFunctions` class) that reads or modifies
the model must take part in this:

- **The result is filtered.** Objects the user must not discover are removed from the result of a
  call in a secured script, unless the method is annotated with `@Unfiltered`. Only annotate a method
  that delivers what the script has passed to it, values that are no business objects, or objects it
  has checked itself.
- **Reads and writes are checked by the method.** A `boolean` parameter annotated with
  `@UsesSecurity` receives whether the script is evaluated with the rights of the user. If it is
  `true`, filter what is read with `SearchExpression.filterSecurity(value)`, check writes with
  `ModelAccessRights` and throw a `TopLogicException` on a denied operation. A method that modifies
  the model without such a check bypasses the model security.
- **No result of one user for another.** Do not annotate a method whose result depends on the user or
  the session with `@SideEffectFree(canEvaluateAtCompileTime = true)`: the compiled script with the
  result of the user who compiled it is also executed by others. A method with a `@UsesSecurity`
  parameter is never evaluated at compile time, unless its `@CallDependent` class decides
  otherwise.
- A function that reads the configuration of the application or has an effect outside of it
  declares the operation its caller must hold with `@RequiresOperation`, see [TL-Script functions
  requiring an operation](doc:access-script-functions#giving-an-own-function-a-required-operation).

Running code with other rights than those of the current user - a system context, a job keeping
the person but bypassing the checks, a job for another person - is listed in step 1 of [the access
check](doc:access-configuration#the-access-check-in-one-sentence).

### Queries with equal rights on all hits

A secured `all(...)` with its filters is answered by the database alone, without checking the single
hits, when `getAccessScope` answers `ALL` for each concrete type: for `Discover` on the type and for
`Read` on each attribute a filter reads. A type with the answer `NONE` is not queried. With the
answer `DIFFERS`, each hit is checked in memory. The result is the same in all cases.

The answer is `ALL` in these cases:

- The security is bypassed (an administrator, the system context), or the type is `without-security`.
- The user has a role granted the operation through a role rule whose only step is a
  `<group-with-name>`, or through an inheritance rule or a role parent whose only step is a
  `<singleton>`.
- The filter requires a single-valued reference to be equal to a certain object
  (`$x.get(#project) == $project`, combined with other conditions by `and`), and the access parent
  (`<target>`), the role parent or the inheritance rule of the type follows exactly this reference.
  The right on that object decides.

Everything else is `DIFFERS`, in particular a role assigned to single objects, a rule navigating over
the data of the object, and a type with a singleton that has rights of its own. The hits are also
checked in memory while the transaction has uncommitted changes, while the security storage is being
rebuilt, on a branch, and when a part of the filter cannot be evaluated by the database exactly like
in a script. The latter holds for the comparison of a large text (a CLOB column) with a value, and for
an attribute whose storage converts the stored value or that a type of the hits overrides by a computed
one. Other texts are compared exactly by the database, regardless of the collation of the column: upper
and lower case, accents and trailing blanks make a difference, and an empty text equals `null`.

A kept script (a `QueryExecutor`, e.g. of a view or of a computed attribute) is compiled again after a
change of the model, so that its queries also find the objects of additional types.

`size()` and `isEmpty()` applied directly to such a query, e.g. ``all(`my.module:MyType`).filter(x -> …).size()``,
let the database count: no object is loaded. The same holds where only the existence of a hit matters:
the query is the condition of an `if`, an operand of `!` or `&&`, an operand of `||` in such a
condition, or is compared with `null` or `[]`. A query held in a variable is evaluated. A type whose specializations are stored in several tables
is counted per table. When the hits must be checked in memory, and for a `union` that queries the same
table twice, the result is built and counted, so the number is that of the visible objects in all cases.

A filter function whose result is such a query, ``all(`my.module:A`).filter(a -> all(`my.module:B`).filter(b -> $b.get(…) == $a))``,
is a condition, too: the inner query is counted for each object the function is applied to.

`firstElement()` and `subList($begin, $end)` with bounds that are not negative, applied directly to a
sorted query, e.g. ``all(`my.module:MyType`).sort(comparator(x -> $x.get(…))).subList(0, 20)``, load only
the requested first objects. This holds when the comparator compares a single attribute of the object that
is a number or a date, also with `desc`, and the user may read this attribute of all hits. Of a type stored in
several tables, the first objects of each table are loaded and merged. Texts, enumerations and objects are
ordered by the language of the user and thus sorted in memory, after all hits are loaded. Objects with an
equal value are in the order of their identifiers (per table) in all these cases, so that pages requested one
after the other neither overlap nor miss an object. Objects without a value are last, also with `desc` in
the function of the comparator. Only `desc(comparator(…))`, the reversed order, puts them first.

`sum`, `average`, `min` and `max` of a number attribute of such a query, e.g.
``all(`my.module:MyType`).get(`my.module:MyType#amount`).sum()`` or ``….map(x -> $x.get(…)).max()``, are
computed by the database, when the user may read the attribute of all hits. The numbers of several tables are
combined, the average from the sums and the numbers of values. Where the database could deliver another
result than the script in memory, all hits are loaded and the script computes it. These are:

- `sum` and `average` of floating point numbers, since the last digits depend on the order of the additions,
- `sum` and `average` of integers whose sum may exceed 2^53, the limit for an exact floating point number,
- `min` and `max` of floating point numbers, if one of them is zero or not a number,
- columns of the types `FLOAT` and `DECIMAL`.

``all(`my.module:MyType`).groupBy(x -> $x.get(…), list -> $list.size())`` lets the database count the hits
with the same value of an attribute, and loads one object of each group. The attribute is an integer, a
truth value, a date, a text the database can compare, an enumeration or a single-valued reference to a
current object. Objects whose target the user must not see are counted in the group `null`, as in memory.
The groups are in the order of their first objects by identifier, per table. The groups are built in memory
for every other key, for a function other than `size` for the value of a group, and for texts on Oracle,
which stores an empty text as `null`.
