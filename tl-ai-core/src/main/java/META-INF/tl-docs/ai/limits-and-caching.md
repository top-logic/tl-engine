---
description: Read before changing what an agent run may cost or what its requests look like - the run limits (<capacity> on AgentRuntimeService with chat-workers, chat-queue, concurrent-runs-per-account, subagent-workers; the limits of the TL-Script of a tool call, script-time-limit, script-max-elements, script-max-total-elements and script-max-depth on AgentRuntimeService, ScriptLimitScope, EvalCancelScope; <budget> on AgentPolicyService with token-budget, money-budget, budget-window-hours and the <limits> with <usage-limit> per account, agent, model, role, installation, day or month; an own UsageLimit class; RunLimits, BudgetAllowance), before evaluating or billing what the accounts consumed (the usage ledger, tl.ai.execution:UsageRecord, tl_ai_usage_retention_days), cost accounting (RunCosts, CostCalculator, CostConversion), and the three rules that keep the providers' prompt caches hitting (system prompt fixed for a conversation, <turn-context>, stableToolCount).
order: 63
---

# Run limits and prompt caching

## Run limits

The ceilings an administrator may put on what this installation carries and what one account may spend (package `limits/`) are configured in `<capacity>` on `AgentRuntimeService` (*Agent runtime* in the service editor) and in `<budget>` on `AgentPolicyService` (*Agent policy*). **All of them are off by default**: the modules run in applications with a thousand users on hardware they know nothing about, and any figure they picked would refuse work the installation allowed before.

```xml
<config service-class="com.top_logic.ai.core.agent.AgentRuntimeService">
	<instance class="com.top_logic.ai.core.agent.AgentRuntimeService">
		<capacity chat-workers="0" chat-queue="0" concurrent-runs-per-account="0" subagent-workers="0" tool-workers="0"/>
	</instance>
</config>

<config service-class="com.top_logic.ai.core.agent.AgentPolicyService">
	<instance class="com.top_logic.ai.core.agent.AgentPolicyService">
		<budget token-budget="0" money-budget="0" budget-window-hours="24">
			<role-budgets>
				<role-budget name="tl.admin" tokens="0" money="0"/>
			</role-budgets>
			<limits>
				<usage-limit per="account" window="day" tokens="2000000"/>
			</limits>
		</budget>
	</instance>
</config>
```

| Setting | Default | What it does |
|---|---|---|
| `chat-workers` | `0` = no ceiling | how many chat runs execute at the same time |
| `chat-queue` | `0` = a queue of no fixed length | how many sends wait for a free worker once there is a ceiling; `-1` keeps no queue and refuses instead |
| `concurrent-runs-per-account` | `0` = off | how many runs one account may have going, over every entry point; 3-5 is the setting to reach for first in a shared installation |
| `subagent-workers` | `0` = off | how many background subagents run at once over the whole installation |
| `tool-workers` | `0` = no ceiling | how many tool calls of parallel batches run at once over all runs; a call beyond it waits |
| `token-budget` | `0` = unlimited | tokens one account may spend in the window |
| `money-budget` | `0` = unlimited | money one account may spend in the window, in the system currency; checked only while a rate of USD is valid, see [money](#money) |
| `budget-window-hours` | `24` | how far back both budgets count - a rolling window |
| `<role-budget name tokens money>` | none | a budget for the holders of one role, `0` unlimited; an unset attribute says nothing about that budget, and an entry that sets neither is refused |
| `<limits>` | none | further ceilings: for a role, an agent, a model or the whole installation, over hours, a day or a month, see [usage limits](#usage-limits) |

The settings are read through `RunLimitSettings` from the running services, so a changed ceiling takes effect when `AgentRuntimeService` is restarted and a changed budget when `AgentPolicyService` is; with the service not up, every accessor answers the shipped default. The pools (`BoundedWorkerPool`) read their size and queue on every use and build a new pool when they changed; the tasks the previous pool accepted end there.

### Turn them on

Nothing is limited until a figure is set. An application that sets none gets the runs of before: no run is refused for a limit, and no budget is read. An application turns a limit on in its own configuration of the service, for example in `WEB-INF/conf/<app>.conf.config.xml`:

```xml
<config service-class="com.top_logic.ai.core.agent.AgentRuntimeService">
	<instance class="com.top_logic.ai.core.agent.AgentRuntimeService">
		<capacity concurrent-runs-per-account="3"/>
	</instance>
</config>
<config service-class="com.top_logic.ai.core.agent.AgentPolicyService">
	<instance class="com.top_logic.ai.core.agent.AgentPolicyService">
		<budget token-budget="500000"/>
	</instance>
</config>
```

Then the cap and the budget apply to each run of an account: each agent run (the chat, `aiAgentChat`, `aiAgentChatAsync`, a scheduled task, A2A) and each call of `aiChat`. A refused call of `aiAgentChat` or `aiChat` fails in the script with `RunLimitExceededException`. Its message is the line of the log: it names the account, the budget or limit, what was spent and the ceiling.

### See them

With a budget that one call spends, the second call is refused. For example in `tl-ai-demo`, with a language model:

1. Add `<budget token-budget="10"/>` to `AgentPolicyService` in the configuration of the application and start it.
2. As `root`, execute `aiChat("Answer only with the word hello.")` in *Administration > Development > Script console*. The model answers: an admitted call always gets its first turn, and this turn spends more than 10 tokens.
3. Execute the same call again. The script fails with `Permission to run denied: account 'root', the budget of the last 24h is spent: 341 of 10 tokens.` (the figure of the spent tokens depends on the model). The model is not called. `aiAgentChat` with any agent is refused with the same text.
4. The log `top-logic.tl-ai.log` has one INFO line of `RunLimits` for each refusal.

### The chat pool

`ChatRunExecutor` (`tl-chat`) is the pool the chat's runs execute on, a `BoundedWorkerPool`, and the configuration decides which pool it builds. The pool belongs to the service `ChatThreads` (active with `tl-chat`), which also owns the workers writing the conversations' frames to the browser windows and ends them when the application stops; a send or a stream arriving while the service is not running is refused like a send that finds no room:

| `chat-workers` | `chat-queue` | The pool |
|---|---|---|
| `0` | - | a cached pool: a worker per send, an idle one let go after a minute; nothing is refused |
| `n` | `0` | `n` workers, an unbounded queue; the rest wait, nothing is refused |
| `n` | `q > 0` | `n` workers, `q` wait, the next is refused |
| `n` | `-1` | `n` workers, the next is refused |

A ceiling makes a send **wait**, because somebody who asked a question wants the answer late rather than not at all. Only the last two rows refuse: `ChatProcessor.sendMessage` asks `ChatRunExecutor.hasRoom()` before it writes anything down and answers `SendResult.rejected(reason)`, which the `send` command of the chat controls answers with `{"status":"rejected","reason":"..."}`; the React client throws a `RefusedError` and shows the sentence in the composer's notice strip. Between that check and the submit another request can take the last place; `ChatRunExecutor.submit` then throws `NoRoom`, and the refusal is said in the conversation, under the user's message.

**A waiting send is told so.** `ChatProcessor.sendMessage` submits the run with `ChatRunExecutor.submit(task, position, dropped)` (`BoundedWorkerPool.submit(Runnable, IntConsumer, Runnable)`): a send that finds no idle worker gets a `run_waiting` frame (`RunWaitingEvent`: `sessionId`, `position` from 1, `text` worded in the sender's language from `WAITING_FOR_WORKER__POSITION`), the chat shows the text in the composer's notice strip, and the frame is sent again with the new place whenever an earlier waiting run leaves the queue. When the run leaves the queue - it starts, or it is stopped - a frame with position `0` takes the line down, as does the run's `run_started`. The `run_state` frame carries the notice as `waiting`, for a window that connects while the run waits.

**A waiting message is on record.** From the moment it is sent, its turn and its files belong to an `AgentExecution` with the status `WAITING` (`AgentExecutionStore.recordWaitingRun`). The run that starts continues this record: `RUNNING`, with the time of the start as `startedAt`. A run that never starts ends it: `REJECTED` when a limit refuses it, `CANCELLED` when it is stopped, `ERROR` when it fails. When the process ends while the message waits, the next startup closes the record as interrupted, and the message can be answered again; a shutdown of `ChatThreads` alone closes it the same way at once, and starts no waiting run any more.

**A stopped waiting run leaves the queue at once** (`BoundedWorkerPool.withdraw`): its record ends as `CANCELLED` and the chat takes the next message while the other runs go on, the runs behind it move up, and no worker gets it. This holds for the stop button and for every stop that sets the cancel marker (`AgentExecutionStore.requestCancel`: TL-Script, the agent activity, the deletion of the chat), told to this node by `ChangeListener.onCancelRequested`; a marker set on another node is read within about two seconds (`CancelSignalObserver`).

A waiting run is no run at work: neither the per-account cap nor the monitor's figure of running runs counts it.

### The tool pool

A model may ask for several reading tool calls in one answer. `AgentLoop` runs such a batch in parallel (`executeConcurrent`), every call on a thread `agent-tool-worker` of one pool shared by all runs of the node. `tool-workers` bounds that pool; a call beyond the ceiling **waits** in a queue of no fixed length and is never refused, because the run needs every result of its batch. The results are added to the conversation in the order of the batch, however the calls were scheduled, and a call cancelled before it started never runs.

**The pool belongs to `AgentRuntimeService`.** Its shutdown ends the workers; a call arriving during the shutdown gets a tool error. While the service is not running, a batch runs on the calling thread, one call after the other in call order.

**Nested batches run on the caller's thread.** A tool of a parallel batch may itself run an agent loop - a delegation, a subagent it waits for - whose model asks for a parallel batch again. Submitted to the same bounded pool, its calls could wait for workers that are all busy waiting for such calls. So a batch started on a worker of the pool runs its calls one after the other on that worker (`BoundedWorkerPool.submitNested`); the pool marks its own threads, it does not go by the thread name. Without a ceiling the nested batch runs in parallel.

### The per-account cap and the budgets

`RunLimits.admit` in `AgentFactory.runAgent`, the choke point every agent run passes, enforces the per-account cap, both budgets and the [usage limits](#usage-limits). The TL-Script function `aiChat` builds its own loop without an agent and is admitted the same way: it is a run of the account, also when a script calls it inside another run, and it is refused at the limit before the model is called. The run holds a `RunLimits.Admission` and frees its slot when the loop returns. These **refuse** rather than queue: the account is already being served. The chat pre-checks the cap and the budget the same way it pre-checks the pool (`RunLimits.budgetRefusal` from `ChatProcessor.noRoomReason`), so the ordinary case is a 429 with a sentence rather than a run that writes no answer; the pre-check and the run start share one reading of the spend (`RunLimits.SpendReading`, `RunLimits.reuse`).

Neither the cap nor the budgets count a run without a principal (a test context, a boot step) and a **delegated** run: it is part of the run that delegated it. A delegate spends its parent's budget because its `ToolContext` carries the parent's `BudgetAllowance` (`ToolContext.forDelegation`, `forDetachedSubagent`), which keeps delegation from multiplying the budget. The count is in memory, per node, keyed by the account.

**The token budget.** At run start `UsageLedger.spent(selection, since)` sums the [usage records](#the-usage-ledger) of the account within the window - prompt including its cached part, output including reasoning, every request once, whichever agent of the run made it. A record counts in full when its hour overlaps the window. The database does the summing, one row per hour, on the store's writer thread in a fresh interaction, because the calling thread's view is pinned to an older revision; while neither a budget nor a limit is configured, no read happens. `budget - spent` is the run's headroom; nothing left refuses the run (`RunLimitExceededException`). The headroom rides on `ToolContext.budgetAllowance()`; `AgentLoop` records every turn's usage and cost into it and stops with `StopReason.BUDGET_EXHAUSTED` (recorded as `ExecutionStatus.REJECTED`) at the end of the turn that spent it - never inside one, so the history stays whole and an admitted run always gets one turn. Without an `AgentExecutionStore` there is nothing to count: a budget that cannot be read admits the run and logs an error.

**Runs that start together.** Each run sees what was left when it started, and what it spends itself. Several runs of an account, or of a whole installation, that go on at the same time may therefore exceed a budget or limit together. `concurrent-runs-per-account` bounds that.

**Role budgets.** `RunLimitSettings.tokenBudget(heldRoleNames)` and `moneyBudget(heldRoleNames)` take the largest figure among the roles the account holds, a role's `0` being unlimited, and fall back to `token-budget` / `money-budget` for an account holding none of them. A role that sets only `tokens` does not change the money budget of its holders. A role grants headroom and never takes it away.

**Background subagents** queue rather than refuse: a chat's `SubagentJobRegistry` runs at most four at once, and `subagent-workers` bounds them over the installation (`SubagentSlots`). A job beyond either stays `QUEUED`, starts in registration order, and the spawn answer says "queued, position N"; a job cancelled while queued ends `CANCELLED` without running. The turn limit of a run is `max-turns`, see [the agent loop](doc:ai/agent-loop#a-limit-ends-with-an-answer).

### Usage limits

`<limits>` in `<budget>` holds any number of further ceilings. All of them apply, together with the budgets above and independently of each other: the first one that is spent refuses the run or stops it. The element `<usage-limit>` (`ScopedUsageLimit`) is composed of:

| Attribute | Default | What it says |
|---|---|---|
| `per` | empty | what has the ceiling for itself: any combination of `account`, `agent` and `model`, separated by commas; empty means one ceiling for everything the limit applies to |
| `role` | every account | the limit applies to accounts that hold the role on the security root when the run starts; needs `per="account"` |
| `agent`, `model` | every one | the limit applies to requests of this agent, or to this model whichever provider serves it, and sums only those |
| `window` | `rolling` | `rolling` (the last `hours`), `day` or `month` (from midnight, in the system time zone of the application) |
| `hours` | `24` | the length of a rolling window; no effect on a day or a month |
| `tokens`, `money` | no ceiling | the ceilings, money in the system currency; at least one is needed |

```xml
<budget>
	<limits>
		<!-- Each account 2 million tokens a day. -->
		<usage-limit per="account" window="day" tokens="2000000"/>
		<!-- The holders of a role 5 EUR a month each. -->
		<usage-limit per="account" role="guest" window="month" money="5"/>
		<!-- One agent 100 EUR a month, across everybody. -->
		<usage-limit agent="TL_SingleAgent" window="month" money="100"/>
		<!-- An expensive model 1 million tokens a day for each account. -->
		<usage-limit per="account" model="claude-opus-4-5" window="day" tokens="1000000"/>
		<!-- The whole installation 500 EUR a month. -->
		<usage-limit window="month" money="500"/>
	</limits>
</budget>
```

A limit is refused that has no ceiling, a ceiling that is not positive, a rolling window without a positive number of `hours`, or a `role` without `per="account"`. These rules are constraints of the configuration interfaces: the service editor reports a violation at its field and does not save, and an application with a violation in its configuration files does not start. A role without the account is refused because a usage record does not name the roles of its account: the sum over all holders of a role cannot be computed. A limit for a role reads "every holder of this role may spend that much".

**A limit is asked for each request.** `BudgetAllowance` asks every limit with the account, agent and model of the request, so a limit holds wherever they change during a run:

- **The start.** `RunLimits.admit` checks what applies whatever agent and model the run uses, `AgentLoop` the rest before the first request. The chat pre-checks both (`AgentFactory.budgetRefusal`).
- **A delegated sub-agent** spends from the limits on its own agent and model. When nothing is left of one, the sub-agent is not started or stops, the agent that delegated to it is told so, and goes on.
- **Failover** passes over a fallback whose limit is spent. The run ends when no other model is left. A run whose *own* model has a spent limit is refused, and does not fail over.
- **The summary** of a long conversation is not requested from a model whose limit is spent; the conversation is truncated instead.
- **Between two turns** the run stops at a spent limit that applies to its next request. A limit on a model it does not use does not matter.

A limit that applies for the first time during a run reads the recorded usage at that moment. A run without a principal is bound by the limits that do not count per account.

**An own limit.** An application implements `UsageLimit`, usually as subclass of `AbstractUsageLimit`, which brings the configuration of the ceilings. The class says which recorded usage a request counts against (`selection`, `null` for a request the limit does not apply to), since when, and how the window is called. Reading, refusing, stopping and the messages are the framework's.

```java
/** Bounds what the agents of the night jobs consume, each for itself, since midnight. */
public class NightJobLimit extends AbstractUsageLimit<NightJobLimit.Config> {

	@TagName("night-job-limit")
	public interface Config extends AbstractUsageLimit.Config<NightJobLimit> {
		@Mandatory
		String getAgentPrefix();
	}

	@CalledByReflection
	public NightJobLimit(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public UsageSelection selection(UsageRequest request) {
		String agent = request.agent();
		return agent == null || !agent.startsWith(getConfig().getAgentPrefix()) ? null
			: new UsageSelection(null, agent, null, null);
	}

	@Override
	public Date since(Date now) {
		return UsageWindow.DAY.since(now, 0);
	}

	@Override
	public ResKey window() {
		return UsageWindow.DAY.label(0);
	}
}
```

```xml
<limits>
	<night-job-limit agent-prefix="Night_" tokens="5000000"/>
</limits>
```

The agent and the model of a `UsageRequest` are `null` while they are not known. A limit that needs them answers `null` then and is asked again. The selection has to include the request, because what the run spends is taken from it. A sentence of its own comes from overriding `refusal` and `stopNotice`.

### The usage ledger

What the accounts consume is recorded in the objects `tl.ai.execution:UsageRecord`, written by `UsageLedger` for every answered request, also for one whose answer is [cut off](#an-answer-that-is-cut-off). The budgets, the limits and the consumption shown in [the agent activity](doc:ai/recorded-conversations#evaluating-runs) read them, and an application can evaluate them. One record sums the requests of one hour that agree in account, conversation, subject of the conversation, agent, provider, model and purpose:

| Attribute | Content |
|---|---|
| `startOfHour` | the hour |
| `account`, `accountName` | who consumed it; the name stays when the account is deleted |
| `session`, `subject` | the conversation and the object it is about, empty once they are deleted |
| `agent`, `provider`, `model` | who asked, and what answered |
| `purpose` | what the request was for, a classifier of `tl.ai.execution:UsagePurpose`: the answer of an agent, the summary of a long conversation, the title of a chat, the revision of a draft, the judgement of an evaluation |
| `inputTokens`, `outputTokens`, `cacheReadTokens`, `cacheWriteTokens` | the tokens that count against a budget; `thinkingTokens` is a share of `outputTokens` |
| `cost` | in US dollars |

- **Deleting a chat, its runs or its account does not lower what was spent.** The records stay.
- **The records are not versioned.** They have no history, and a change of one is not found in the change log.
- **They are readable for administrators only.** A script that runs with the rights of another account sees none.
- **They are deleted after `usage-retention-days`** of `AgentExecutionStore`, by default 365, set with the environment variable `tl_ai_usage_retention_days`; `0` keeps them forever. A record that a budget or a limit still counts is kept, however short that time is, also for a calendar month and for a limit of an application.
- **In a cluster** two nodes may write a record each for the same hour. Always sum, never expect one record.

#### An answer that is cut off

A run that is stopped, or whose conversation is deleted, ends the answer that is arriving, and a connection can break. The provider charges what it read and wrote until then, but states the final counts with the end of an answer only. `AgentLoop` books such a request with what is known:

- the counts the provider stated before the end (`StreamEvent.UsageReported`): the Anthropic protocol states the prompt with its cached parts at the start;
- otherwise an estimate of the prompt, as for the context display, without a cached part. The cost can be too high then, because the provider charges less for a cached prompt;
- for the output an estimate from the text, the thinking and the tool arguments that arrived. Thinking the provider does not show is not included.

A request the provider had not begun to answer is not booked. The tokens and the cost of the run contain the same figures.

**An upgrade carries the past over.** An application that recorded runs before it had the ledger books them once, with the migration to the version that brings it (`CarryOverUsageProcessor`): each stored run in the hour it started, on the owner of its session, with the purpose `SCRIPT` for a session a script started and `ANSWER` for every other. What was not stored cannot be booked: the runs of conversations deleted before the upgrade, answers that had been regenerated, and the requests for titles and drafts. A run without a recorded cost adds its tokens only, and the hour of a long run is that of its start.

A script sums the tokens and the cost of each account in March 2026, as input of a billing:

```tl-script
{
  from = dateTime(2026, 2, 1);
  to = dateTime(2026, 3, 1);
  all(`tl.ai.execution:UsageRecord`)
    .filter(r -> {
      hour = $r.get(`tl.ai.execution:UsageRecord#startOfHour`);
      $hour >= $from && $hour < $to
    })
    .groupBy(
      r -> $r.get(`tl.ai.execution:UsageRecord#accountName`),
      records -> {
        "tokens": $records.map(r ->
          $r.get(`tl.ai.execution:UsageRecord#inputTokens`)
            + $r.get(`tl.ai.execution:UsageRecord#outputTokens`)
            + $r.get(`tl.ai.execution:UsageRecord#cacheReadTokens`)
            + $r.get(`tl.ai.execution:UsageRecord#cacheWriteTokens`)).sum(),
        "usd": $records.map(r -> $r.get(`tl.ai.execution:UsageRecord#cost`)).sum()
      });
}
```

The months of `dateTime` count from `0`. The result maps the name of each account to its sums; usage nobody is accountable for has an empty name. The function `aiActivityUsage` returns such sums by month, account, agent, provider, model and purpose, in the system currency.

### Money

`AgentLoop` prices every request when it ends, with the model that answered it (a failover moves the run to another price list). `CostCalculator` (package `cost/`) multiplies each kind of token by its own price; prices are US dollars per million tokens:

| Tokens (`TokenUsage`) | Price | Without that price |
|---|---|---|
| `inputTokens` - the prompt without its cached part | input | - |
| `cacheReadTokens` | cache read | input |
| `cacheWriteTokens` | cache write | input |
| `thinkingTokens` - a share of `outputTokens` | reasoning | output |
| the rest of `outputTokens` | output | - |

Some models have further price lists for long prompts, each with its own threshold (`ModelCost.tiers()`). The catalog states them in two forms: `context_over_200k` is a tier above 200 000 prompt tokens, and each entry of `tiers` with `tier.type` `context` is a tier above `tier.size` prompt tokens (an entry of another tier type is ignored; when both forms name the same threshold, the `tiers` entry counts). A request whose prompt - cached part included - exceeds a threshold is charged at the tier with the highest threshold it exceeds, for all of its tokens - the reason the cost is computed per request. A tier without cache prices charges the cached tokens at the tier's input price. Prices come from the models.dev catalog (`ModelsDevFetcher`; shown in the read-only model metadata of `LLMProviderService`) or from a `<model-overrides>` entry of `LLMProviderService` with `input-price`, `output-price`, `cache-read-price`, `cache-write-price` and `reasoning-price`; an entry that sets an input or an output price replaces the catalog prices of that model. A model without a price costs 0, so a local model is free until it gets a price; `RunCosts` writes one INFO line per model without one.

```xml
<model-overrides>
	<model name="qwen3-32b" input-price="0.20" output-price="0.60"/>
</model-overrides>
```

A run records `cost` on its `AgentExecution` **in US dollars**, unconverted. A cost is converted only where it is shown or compared with a ceiling on money: into the engine's system currency (`CurrencySystem`), at the rate of the engine's currency USD for the day the run started (`CostConversion`) - a dated exchange rate valid on that day (`Currency.getConversionFactor(Date)`, entered by a data import or a script, `Currency.saveExchangeRatio`), otherwise the conversion factor of USD (*Administration > System > Currencies*), unless it is the 1 every currency is created with. An amount is converted as amount × factor(own) / factor(target): with the system currency EUR, a factor of 0.92 makes one dollar 0.92 euro. A system currency in US dollars needs no rate.

**Without a rate nobody is blocked**: costs are shown in USD and neither the money budget nor the `money` of a limit is checked; the ceilings on tokens still are. A WARN says so at the start of the application, after the initial data import (startup hook `MoneyBudgetRateCheck`), and, at most once an hour, when a check is skipped; the tile *Tokens* of the agent activity says the same and where to enter the factor (`aiCostWarning()`), and the toolbar of the overview leads there. `UsageLedger` converts the cost of each hour at the rate of its day; usage without a rate for its day leaves the ceiling unchecked. The run that starts counts its own costs at today's rate (`MoneyBudget.usdRate` on its `BudgetAllowance`).

### What an administrator and a user see

The agent activity shows the cost next to the tokens: per run `displayCost` / `displayCurrency` (converted at the rate of the run's day, or USD without one) and the recorded USD cost, per session the cost per currency, the cost of the period on the overview's token tile, the cost over time and by model, agent and account on the page *Consumption*, and a table by month on *Consumption by month*. The sums of a period come from the usage ledger, so they match the budgets; what is shown for a run or a session is what is stored with it. A run cut off by a budget is an ordinary row with `stopReason` `BUDGET_EXHAUSTED` and `status` `REJECTED`. A refused run leaves no row; `RunLimits` and `ChatProcessor` log every refusal at INFO, naming the account and the reason:

```
Permission to run denied: account 'jdoe' already has 3 agent runs in progress, which is this installation's limit.
Permission to run denied: account 'jdoe', the budget of the last 24h is spent: 2145300 of 2000000 tokens.
Permission to run denied: account 'jdoe', agent 'TL_SingleAgent', model 'claude-opus-4-5', <usage-limit per="account" model="claude-opus-4-5" window="day" tokens="1000000"/> is spent: 1000420 of 1000000 tokens.
Chat run refused: all 32 chat workers are busy and the queue of 10 is full.
```

A run that stops at a budget or limit logs the same description with `stops after turn n`. The user reads a sentence of `com.top_logic.ai.core.limits.I18NConstants`: the pool is full, the account is at its cap, the token budget is spent at run start or ran out mid-run, the money budget is spent at run start or ran out mid-run. The token and run sentences do not name the configured figure; the money sentences name the spent amount and the budget, in the account's number format ("Budget used up: €12.40 of €15.00 in the last 24 hours."). After a stopped run the chat asks `RunLimits.budgetStopNotice` which budget ran out. For a usage limit the sentence says what it is for and over which time, and with a ceiling on the user's own money the amounts ("Your budget is used up: €5.10 of €5.00 (for: All agents; period: This month)."). A limit that is not per account says "The budget all users share" and names no amount, so that nobody reads it as their own consumption. The notice of a limit that stopped a run is in `AgentResult.limitNotice()`.

### Boundaries

- **The cap is per node, not per cluster**: `concurrent-runs-per-account` counts what this server carries. The budgets and limits read the records of all nodes.
- **A detached subagent outlives its parent's slot**: the parent run ends and frees its slot while the child works on a pool thread of `SubagentJobRegistry`. It still spends the parent's allowance; what bounds it is the subagent ceiling, not the per-account cap.
- **A queued send holds only a task**: it has started no run and spent no tokens, which is why the default queue needs no length; the user sees the composer busy.
- **A cost is an estimate**: reported tokens times a public price list. Discounts, batch prices and price changes after the catalog snapshot do not show; audio tokens are not priced.

## Script limits

A query the model makes up can read far more than it needs - `all(...)` of a large type, filtered in memory, or a nested `map` over it. Four settings on `AgentRuntimeService` bound the TL-Script that one tool call evaluates (`QueryTool`, `ChangeDataTool`, `PresentTool`, a script tool):

```xml
<config service-class="com.top_logic.ai.core.agent.AgentRuntimeService">
	<instance class="com.top_logic.ai.core.agent.AgentRuntimeService"
		script-time-limit="120"
		script-max-elements="1000000"
		script-max-total-elements="10000000"
		script-max-depth="1000"
	/>
</config>
```

| Setting | Default | What it does |
|---|---|---|
| `script-time-limit` | `120` | seconds the TL-Script of one tool call may run; `0` = no limit |
| `script-max-elements` | `1000000` | elements a collection (or map) may have that the script builds - every collection, not only the result; `0` = no limit |
| `script-max-total-elements` | `10000000` | elements all collections the script builds may have together - catches a nested iteration whose single lists stay small; reading a variable does not count its value again; `0` = no limit |
| `script-max-depth` | `1000` | how deep expressions may nest while they are evaluated - stops an endless recursion before the stack overflows; `0` = no limit |

Unlike the run limits these are on by default: they do not refuse work a user asked for, they stop a script the model wrote, and the model gets the abort as the failure of the tool (`Script evaluation aborted: it ran longer than the limit of 120 s.`) and can ask in another way.

`AgentLoop` opens a `ScriptLimitScope` around every tool call. It binds a `CancelScope` as `EvalCancelScope` - the scope of TL-Script only, not the general `CancelScope.current()` of the thread - that is cancelled when the run is cancelled, when the time limit has passed (a task of the `SchedulerService`), or when a limit for collections or nesting is exceeded. An `EvalContext` takes the `EvalCancelScope` bound when it is created; the evaluation checks it before each expression and checks each collection an expression returns (`EvalContext.enterNested`, `EvalContext.checkResult`), and neither the evaluation nor `try()` of the script catches the abort. The same check makes *Cancel* in the chat stop a running script at once instead of after it.

A job or a scheduled task binds only the general scope: its script runs on after a cancel, and may catch the cancellation with `try()` to return what it got so far (see [jobs](doc:view-layer/commands)). A database query running at the cancel is stopped in both cases, see below.

A database query is cancelled with either scope (`QueryCancellation` in `tl-basic-db`): when the scope is cancelled, the running JDBC statement is cancelled from the thread that cancels the scope, and the query gets the time left until the scope's deadline (`CancelScope.getDeadline()`, set by `ScriptLimitScope` from the time limit) as query timeout. Its failure reaches the caller as the cancellation of the scope, with the same message as an abort between two expressions. Modifications are never cancelled, and neither are the queries of a commit of the knowledge base. `ScriptLimitScope` is a `BoundCancelScope` with a parent trigger and a time limit trigger; how to give other Java code a time limit, see [cancelling work](doc:cancellation).

Boundaries:

- **Cooperative**: the evaluation stops between two expressions, and a database query stops when it is cancelled. One Java function building a huge list in memory runs to its end before the check sees it.
- **Per tool call**: each call gets the full time, also each call of a parallel batch.
- **The nesting limit must stay below the stack**: one level of evaluation takes about 350 bytes of stack. With the JVM's default stack of 1 MB, an endless recursion overflows after roughly 2800 to 4200 levels depending on the shape of the script, so the default of 1000 leaves a margin of about three. An installation that runs with a smaller stack (`-Xss`) lowers `script-max-depth` in proportion - with `-Xss512k` to 500 at most.
- **Only in agent runs**: TL-Script elsewhere (columns, derived attributes, commands, jobs) gets no limits and is not stopped by a cancel.
- **Closures keep the scope they were made in**: a function value made outside the tool call and evaluated in it is not limited by the call; one made in the call and evaluated after it still checks the (closed, no longer cancelling) scope.

## Prompt caching

Every provider caches by prefix, over the rendering **tools → system prompt → messages**; Anthropic and Bedrock need an explicit breakpoint, OpenAI-compatible endpoints match the longest common prefix by themselves. Three rules keep the prefix stable, and a change that breaks one of them is a cost regression nothing else reports:

1. The system prompt is **fixed for a conversation**: composed with the first run, stored at the session and sent unchanged by every later one. See [the prompt is fixed for a conversation](doc:ai/environment#the-prompt-is-fixed-for-a-conversation).
2. Facts that are not stable, and values of the prompt that have changed since, go **into the turn**, as the `<turn-context>` content block of the user message, behind the whole cached prefix.
3. A loaded skill's tools go **behind the stable tool prefix**, appended in load order and never reordered; `ProviderRequest.stableToolCount` carries that boundary. For Claude a load does not change the tools at all: they are in every request from the start, on the Anthropic API and Vertex AI deferred (`ProviderRequest.deferredTools`), on Bedrock as ordinary tools of the stable prefix (see [tool loading](doc:ai/providers#tool-loading)). The API refuses a breakpoint on a deferred tool, and leaves these tools out of the cached prefix. `AnthropicRequestBuilder` puts a `cache_control` on the last stable tool and `BedrockConverseRequestBuilder` a `cachePoint` after it - only while a tool follows behind it, because with nothing behind the boundary the breakpoint on the system block covers the whole array, and a request may carry four breakpoints at most. Whether a breakpoint produces a cache entry is the model's decision: a prefix below the model's minimum cacheable length (512 to 4096 tokens, by model) is not cached, which is no error. See [skills and tool overlays](doc:ai/tools-and-skills#skills-and-tool-overlays).

The same reason makes failover switch a run's model for the rest of the run rather than for one turn ([failover](doc:ai/providers#model-health-and-failover)), and makes the final turn at `max-turns` keep the tool list.
