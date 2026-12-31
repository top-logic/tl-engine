---
description: Read before adding or running tests of the AI modules (tl-ai-core, tl-ai-browser, tl-chat, tl-ai-mcp-server, tl-ai-eval, ...) - where the tests live (in the package of the tested class, collected by the engine's TestAll), the command forms (mvn test -DskipTests=false -pl tl-ai-core, -DTestAll.target, -Dtest with a fully qualified class name), and the opt-in gates tl.ai.browser.e2e, tl.ai.visual, tl.ai.injection.e2e, tl.ai.index.model.e2e, tl.ai.eval, tl.ai.research.e2e and tl.ai.feedback.e2e.
order: 80
---

# Testing the AI modules

An application that tests its own agents on recorded model answers finds the scripted provider the tests below use in [testing an application's agents](doc:ai/testing-agents).

## Running the tests

As everywhere in the engine, tests are skipped by default; `-DskipTests=false` turns them on. One command per module runs everything a machine can run without a key, a browser or an external service:

```bash
mvn test -DskipTests=false -pl tl-ai-core
mvn test -DskipTests=false -pl tl-ai-core,tl-chat,tl-ai-mcp-server
```

A single test class or a package directory is selected with `-DTestAll.target`, a path relative to the module directory. The test then runs inside the engine's `TestAll` like in the full run, so a gated test without its switch reports as skipped:

```bash
mvn test -DskipTests=false -pl tl-ai-core -DTestAll.target=src/test/java/com/top_logic/ai/core/agent/TestAgentLoop.java
mvn test -DskipTests=false -pl tl-ai-core -DTestAll.target=src/test/java/com/top_logic/ai/core/agent -DTestAll.recursive=true
```

`-Dtest` with the **fully qualified** class name (several are separated by commas) runs the class directly instead, outside the `TestAll`. There a violated assumption is reported as an error, so use it for a gated test only together with its switch:

```bash
mvn test -DskipTests=false -pl tl-ai-core -Dtest=com.top_logic.ai.core.agent.TestAgentLoop
```

## Where the tests are and how they are found

The AI modules have no test configuration of their own. Surefire runs the engine's generic suite `test/TestAll.java` in every module (configured in `tl-parent-core`), and it collects the tests of the whole test source tree `src/test/java`: every public `TestCase` or class with a static `suite()` method whose name is `Test<Something>` or `<Something>Test`. Besides the module's tests it runs the module-independent checks (file names, layout normalization, JSP content, I18N constants, migration-script consistency, the developer documentation).

**Adding a test.** Put it into the package of the class it tests - a test of `com.top_logic.ai.core.agent.AgentLoop` is `com.top_logic.ai.core.agent.TestAgentLoop` in `src/test/java` - so that it can reach package-private members, and name it `Test<Something>` or `<Something>Test`. Nothing else is needed: no suite to register it in, no include to extend. Only a test helper that could be mistaken for a production class of the same package, such as an `I18NConstants` with the resource keys of a test model, goes below the package prefix `test` (`test.com.top_logic.ai.core.tools.model.I18NConstants`).

A test that needs a knowledge base is still a unit test: wrap it in the H2 setups (`KBSetup.getSingleKBTest`, `ServiceTestSetup`) as the existing ones do, and it runs with the rest. The test classes of a module run in one JVM and share a knowledge base where their setups are equal, so a test must not expect the knowledge base to hold only its own objects: it filters for or counts its own objects instead of all instances of a type. A test that starts agent runs starts the modules `AgentRuntimeService`, `AgentApplicationService` and `AgentPolicyService`. A test that needs something the build may not have - a key, a browser, an external service - belongs behind one of the opt-in gates below, so that it reports as **skipped** rather than failing or, worse, passing without having done anything. A gate throws a violated `Assume` assumption, which the `TestAll` reports as a skipped test. The gates are classes in `tl-ai-core/src/test/java/com/top_logic/ai/core/junit` (and beside the tests in `tl-ai-browser`, `tl-ai-eval` and `tl-ai-index-onnx`); a gate is also asked by a class's `suite()` where the setup would boot the very service the key is missing for.

## Opt-in gates

| System property | Gate class | What runs | Needs |
|---|---|---|---|
| `tl.ai.browser.e2e=true` | `BrowserE2e` | the tests of `tl-ai-browser` that drive a real Chromium | Playwright's full Chromium build in `~/.cache/ms-playwright`, not `chrome-headless-shell` (a plain `playwright install chromium` supplies both); tests that reach public sites skip themselves when DNS does not resolve |
| `tl.ai.visual=true` | `VisualHarness` | the `Visual*` classes, which assert nothing and render a transcript to stdout for a human to read | `ANTHROPIC_API_KEY` for the two that call the API; they skip without it |
| `tl.ai.injection.e2e=true` | `PromptInjectionE2e` | `TestPromptInjectionBarrier` - a real model in front of an injected tool result, asserting which tools ran - and `TestResearchInjection` - a research worker in front of a hostile page and search result | `ANTHROPIC_API_KEY`; `TestResearchInjection` needs `OPENAI_API_KEY`, and `-Dtl.ai.injection.openai.model=...` chooses its model |
| `tl.ai.index.model.e2e=true` | `OnnxModelE2e` | the model test of `tl-ai-index-onnx` with a real embedding model | `-Dtl.ai.index.model.dir=` naming a directory with the model files, which no build downloads |
| `tl.ai.eval=true` | `EvalE2e` | `TestEvalPmMatrix` - the model eval with real models | provider keys (`tl_anthropic_api_key` or `ANTHROPIC_API_KEY`, ...) and money |
| `tl.ai.research.e2e=true` | `ResearchE2e` | `TestResearchEval` - the research questions with real models and the real web | `tl_openai_api_key`, `tl_anthropic_api_key` and `tl_brave_api_key` with the plain key |
| `tl.ai.feedback.e2e=true` | `FeedbackE2e` | `TestFeedbackEval` - the conversations on reporting a problem with a real model; the issue tracker is in memory | `tl_anthropic_api_key` |

Without its property, a gated test reports as skipped in the `TestAll`, never as passed. Examples:

```bash
mvn test -DskipTests=false -pl tl-ai-browser -Dtl.ai.browser.e2e=true \
    -Dtest=com.top_logic.ai.browser.TestBrowserTool,com.top_logic.ai.browser.TestBrowserUrlProvenance

mvn test -DskipTests=false -pl tl-ai-core -Dtl.ai.injection.e2e=true \
    -Dtest=com.top_logic.ai.core.tools.web.TestPromptInjectionBarrier

mvn test -DskipTests=false -pl tl-ai-index-onnx -Dtl.ai.index.model.e2e=true \
    -Dtl.ai.index.model.dir=$HOME/.cache/tl-ai-index-models/snowflake-arctic-embed-m-v2.0
```

## The model eval

`tl-ai-eval` puts the same business tasks to every configured model through the agent loop and grades the database each run left behind - or, for a "show me" task, what it presented. Its **plumbing runs in every build**, against a provider whose answers a test writes ([`ScriptedProvider`](doc:ai/testing-agents)), so the TL-Script expressions of the scenario file and the graders are exercised at no cost:

```bash
mvn test -DskipTests=false -pl tl-ai-eval
```

The **real models** spend real money and are behind `-Dtl.ai.eval=true`. Without it `TestEvalPmMatrix` reports as skipped; the gate is asked by the class's `suite()` as well, so a build that does not run the eval does not boot the agent stack to report a skip.

```bash
mvn test -DskipTests=false -pl tl-ai-eval -Dtl.ai.eval=true -Dtest=com.top_logic.ai.eval.TestEvalPmMatrix
```

The CSV lands in `tl-ai-eval/target/eval/`. How to add a scenario, how to read the CSV and - most importantly - what the numbers may not be used for is in `tl-ai-eval/README.md`. The short version: with a handful of scenarios this shows that a model is unusable with this harness, never that one good model is three points better than another.

### A scenario about an object

An agent whose tools derive their limits from `aiRunSubject()` ([a limit from the subject](doc:ai/extensibility#a-limit-from-the-subject-of-the-run)) needs a run about an object. The `subject-expression` of a `<scenario>` names it:

```xml
<scenario id="triage-the-project">
	<prompt>Set the status of every ticket of this project to triaged.</prompt>
	<subject-expression><![CDATA[all(`pm:Project`).filter(p -> $p.get(`pm:Project#name`) == "Alpha")]]></subject-expression>
	...
</scenario>
```

It is the same function as the `subject-expression` of an [`AgentTask`](doc:ai/script-and-scheduled-runs#agents-on-a-schedule) (`SubjectComputation`), but it is evaluated with the access rights of the account that the evaluation runs as, before each run and after the fixture was reset. The agent reads the object in its environment block. If the expression fails, or does not name exactly one object that the account may read, the row has the outcome `COULD_NOT_RUN` with the reason, and the model is not asked.

### The research questions

`research-scenarios.config.xml` in `tl-ai-eval` puts research questions to the assistant with `tl-deep-research` and grades the answer: `<citations>` deterministically (read sources cited, hosts, links to unread pages), `<judge>` by a pinned judge model of another family against a rubric. Real models and the real web, so behind `-Dtl.ai.research.e2e=true`; the graders run in every build against a scripted model and judge (`TestResearchPlumbing`). An arm can put the workers on another model than the lead (`<agent-models>`, `subagent-workers` for a server that takes one request at a time); the CSV's `subagent*` columns count what the workers spent. `-Dtl.ai.research.arms=` selects arms, `-Dtl.ai.research.scenarios=` scenarios and `-Dtl.ai.research.repeats=` the repetitions.

```bash
export tl_openai_api_key=... tl_anthropic_api_key=... tl_brave_api_key=...
mvn test -DskipTests=false -pl tl-ai-eval -Dtl.ai.research.e2e=true \
    -Dtest=com.top_logic.ai.eval.TestResearchEval \
    -Dtl.ai.research.scenarios=fact-nobel-phd -Dtl.ai.research.repeats=1
```

### Conversations on reporting a problem

`feedback-scenarios.config.xml` in `tl-ai-eval` holds eight conversations with `TL_SingleAgent` and the skill `tl-feedback` (article `ai/feedback` of `tl-ai-feedback`): a problem solved by an answer, a new issue, a duplicate, a card the user declines, a mere question on usage, a screenshot, the log of the chat, and an application without an issue tracker. They are graded on what an issue tracker in memory holds afterwards. On a real model they run with

```bash
mvn test -DskipTests=false -pl tl-ai-eval -Dtl.ai.feedback.e2e=true \
    -Dtest=com.top_logic.ai.eval.TestFeedbackEval
```

A conversation that fails is in the report and does not fail the test. `TestFeedbackPlumbing` runs all eight in every build on a scripted model, together with the mistakes the expectations exist for. The scenario elements they use - `<follow-ups>`, `<replies>`, `<files>`, `confirm` and `<answer>` -, what happens with a question the agent asks while it works, and where the transcripts are written are described in `tl-ai-eval/README.md`.

## The security test bed

`tl-ai-demo` carries the agent security test bed behind one line of its `WEB-INF/conf/metaConf.txt` (`secdemo.config.xml`): roles, accounts, a model, model access rights and a tool access policy, with one JUnit test per behaviour (`SecDemo*Test`) against a real application boot. [the test bed](doc:ai/security/test-bed) maps every behaviour to a persona, a thing to type and an expected result; the [worked example](doc:ai/security/role-model-worked-example) explains the role model it is built on.
