/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import static com.top_logic.basic.config.constraint.impl.I18NConstants.*;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Stream;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.PermissionDecision;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.UsageAttribution;
import com.top_logic.ai.core.execution.UsageLedger;
import com.top_logic.ai.core.execution.UsageLedger.Purpose;
import com.top_logic.ai.core.execution.UsageSelection;
import com.top_logic.ai.core.memory.ByteBasedTokenEstimator;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.memory.TruncatingStrategy;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.security.RunAuthorization;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.core.tools.interaction.DelegationTool;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.config.constraint.check.ConstraintFailure;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigPropertyOptions;
import com.top_logic.layout.configedit.ConfigValidation;
import com.top_logic.layout.configedit.PolymorphicOptions;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.values.Value;
import com.top_logic.util.model.ModelService;

/**
 * What the configured {@link UsageLimit}s refuse and stop, against the records of the
 * {@link UsageLedger}.
 */
public class TestUsageLimits extends BasicTestCase {

	private static final String PROVIDER = "test-provider";

	private static final long HOUR = 3600_000L;

	/** What one turn of {@link #loop(String)} consumes. */
	private static final int TOKENS_PER_TURN = 100;

	private static final ToolSchema LOOK = new ToolSchema("look", "Looks.", "{\"type\":\"object\"}");

	/** Makes the names of accounts, agents and models unique, since the tests share the records. */
	private static int _names;

	/** The agent and the model of the current test, which no other test uses. */
	private String _agent;

	private String _model;

	/** */
	public static Test suite() {
		Test test = new TestSuite(TestUsageLimits.class);
		test = ServiceTestSetup.createSetup(test,
			TimeZones.Module.INSTANCE,
			ModelService.Module.INSTANCE,
			AgentExecutionStore.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		RunLimits.resetForTest();
		_agent = "agent-" + (++_names);
		_model = "model-" + _names;
	}

	@Override
	protected void tearDown() throws Exception {
		RunLimits.resetForTest();
		super.tearDown();
	}

	/** A day and a month begin at midnight of the system time zone, and rolling hours anywhere. */
	public void testTheWindows() {
		executeInSystemTimeZone(TimeZone.getTimeZone("Europe/Berlin"), () -> {
			Date beforeMidnight = berlin(2026, 3, 31, 23, 59);
			assertEquals(berlin(2026, 3, 31, 0, 0), UsageWindow.DAY.since(beforeMidnight, 0));
			assertEquals(berlin(2026, 3, 1, 0, 0), UsageWindow.MONTH.since(beforeMidnight, 0));

			Date midnight = berlin(2026, 4, 1, 0, 0);
			assertEquals(midnight, UsageWindow.DAY.since(midnight, 0));
			assertEquals(midnight, UsageWindow.MONTH.since(midnight, 0));
			assertEquals("A day in UTC is another one: 23:30 UTC of the day before.",
				midnight, UsageWindow.DAY.since(berlin(2026, 4, 1, 1, 30), 0));

			assertEquals("The month has the day on which the clocks change.",
				31 * 24 * HOUR - HOUR, midnight.getTime() - berlin(2026, 3, 1, 0, 0).getTime());
			assertEquals(new Date(midnight.getTime() - 5 * HOUR), UsageWindow.ROLLING.since(midnight, 5));
			return null;
		});
	}

	/** Each account has the ceiling for itself. */
	public void testPerAccount() throws Exception {
		Person spent = freshAccount();
		Person other = freshAccount();
		book(spent, _agent, _model, 1000, 0);
		try (var config = limits("<usage-limit per='account' window='day' tokens='1000'/>")) {
			assertRefused(spent, Set.of(), I18NConstants.OWN_LIMIT_SPENT__SCOPE_WINDOW.fill("", ""));
			admit(other).close();
			assertNotNull("The pre-check says so, too.", RunLimits.budgetRefusal(spent));
			assertNull(RunLimits.budgetRefusal(other));
		}
	}

	/** The holders of a role have the ceiling each, and nobody else has it. */
	public void testARoleFilter() throws Exception {
		Person holder = freshAccount();
		book(holder, _agent, _model, 10, 12);
		try (var rates = euro(0.5);
				var config = limits("<usage-limit per='account' role='analyst' window='month' money='5'/>")) {
			ResKey reason = assertRefused(holder, Set.of("analyst"),
				I18NConstants.OWN_MONEY_LIMIT_SPENT__SCOPE_WINDOW_SPENT_LIMIT.fill("", "", "", ""));
			assertEquals("The user reads what they spent.", new Money(6, "EUR").format(locale(holder)),
				reason.arguments()[2]);
			admit(holder, Set.of("other")).close();
			admit(freshAccount(), Set.of("analyst")).close();
		}
	}

	/** An agent that everybody uses has one ceiling, and no other agent is affected. */
	public void testAnAgentFilter() throws Exception {
		book(freshAccount(), _agent, _model, 10, 150);
		book(freshAccount(), _agent, _model, 10, 60);
		Person account = freshAccount();
		try (var rates = euro(0.5);
				var config = limits("<usage-limit agent='" + _agent + "' window='month' money='100'/>");
				var admission = admit(account)) {
			assertFalse("The agent is not known when the run is admitted.", admission.allowance().isLimited());

			ResKey reason = refusal(admission, _agent, _model);
			assertSameKey(I18NConstants.SHARED_LIMIT_SPENT__SCOPE_WINDOW.fill("", ""), reason);
			assertSame(I18NConstants.SCOPE_AGENT, reason.arguments()[0]);
			assertNull(refusal(admission, "other-agent", _model));
		}
	}

	/** One model per account. */
	public void testAModelFilterPerAccount() throws Exception {
		Person spent = freshAccount();
		book(spent, _agent, _model, 1000, 0);
		book(spent, _agent, "other-" + _model, 5000, 0);
		String limit = "<usage-limit per='account' model='" + _model + "' window='day' tokens='1000'/>";
		try (var config = limits(limit); var admission = admit(spent); var other = admit(freshAccount())) {
			ResKey reason = refusal(admission, _agent, _model);
			assertSameKey(I18NConstants.OWN_LIMIT_SPENT__SCOPE_WINDOW.fill("", ""), reason);
			assertNull("A limit on another model does not matter.", refusal(admission, _agent, "other-" + _model));
			assertNull(refusal(other, _agent, _model));
		}
	}

	/** Each agent, and each combination of agent and model, has the ceiling for itself. */
	public void testPerAgentAndModel() throws Exception {
		book(freshAccount(), _agent, _model, 600, 0);
		book(freshAccount(), _agent, "other-" + _model, 600, 0);
		try (var config = limits("<usage-limit per='agent' window='day' tokens='1000'/>");
				var admission = admit(freshAccount())) {
			assertNotNull("Both models count for the agent.", refusal(admission, _agent, _model));
			assertNull(refusal(admission, "fresh-" + _agent, _model));
		}
		try (var config = limits("<usage-limit per='agent,model' window='day' tokens='600'/>");
				var admission = admit(freshAccount())) {
			assertNotNull(refusal(admission, _agent, _model));
			assertNull("The model has a ceiling with each agent.", refusal(admission, "fresh-" + _agent, _model));
		}
		try (var config = limits("<usage-limit per='model' window='day' tokens='601'/>");
				var admission = admit(freshAccount())) {
			assertNull(refusal(admission, _agent, _model));
		}
	}

	/** A limit without anything else is one for the installation, also for a run of nobody. */
	public void testTheInstallation() throws Exception {
		book(freshAccount(), _agent, _model, 1000, 0);
		long spent = ledger().spent(UsageSelection.ALL, UsageWindow.MONTH.since(new Date(), 0)).tokens();
		try (var config = limits("<usage-limit window='month' tokens='" + spent + "'/>")) {
			ResKey reason = assertRefused(freshAccount(), Set.of(),
				I18NConstants.SHARED_LIMIT_SPENT__SCOPE_WINDOW.fill("", ""));
			assertSame(I18NConstants.SCOPE_ALL, reason.arguments()[0]);
			assertSame(I18NConstants.WINDOW_MONTH, reason.arguments()[1]);
			try {
				RunLimits.admit(ToolContext.unrestricted());
				fail("A run without an account spends from the installation, too.");
			} catch (RunLimitExceededException expected) {
				assertSameKey(I18NConstants.SHARED_LIMIT_SPENT__SCOPE_WINDOW.fill("", ""), expected.reason());
			}
		}
		try (var config = limits("<usage-limit window='month' tokens='" + (spent + 40) + "'/>")) {
			assertEquals(40, admit(freshAccount()).allowance().tokenHeadroom());
		}
	}

	/** Every ceiling applies, and the tightest one is what is left. */
	public void testTheTightestLimitWins() throws Exception {
		Person account = freshAccount();
		book(account, _agent, _model, 700, 2);
		RunLimitsConfig config = UsageLimitFixture.config(
			"<usage-limit per='account' window='day' tokens='1000'/>",
			"<usage-limit per='account' window='month' tokens='2000' money='3'/>");
		config.update(config.descriptor().getProperty(BudgetConfig.TOKEN_BUDGET), Long.valueOf(1500));
		try (var rates = euro(0.5); var override = RunLimitSettings.override(config); var admission = admit(account)) {
			BudgetAllowance allowance = admission.allowance();
			assertEquals(300, allowance.tokenHeadroom());
			assertEquals(2.0, allowance.moneyBudget().headroom(), 1e-9);

			allowance.record(attribution(account, _agent, _model), new TokenUsage(299, 0, 0, 0, 0), null);
			assertNull(allowance.spent(_agent, PROVIDER, _model));
			allowance.record(attribution(account, _agent, _model), new TokenUsage(1, 0, 0, 0, 0), null);
			LimitUsage spent = allowance.spent(_agent, PROVIDER, _model);
			assertTrue(spent.describe(), spent.describe().contains("window=\"day\" tokens=\"1000\""));
			assertTrue(spent.describe(), spent.describe().contains("1000 of 1000 tokens"));
			assertTrue("The log says for whom.", spent.describe().contains(account.getName()));
		}
	}

	/** Without a rate the ceiling on money is not checked, and the one on tokens is. */
	public void testWithoutARateMoneyIsNotChecked() throws Exception {
		Person account = freshAccount();
		book(account, _agent, _model, 1000, 100);
		try (var rates = CostConversion.override("EUR", day -> OptionalDouble.empty())) {
			try (var config = limits("<usage-limit per='account' window='day' money='1'/>");
					var admission = admit(account)) {
				assertFalse(admission.allowance().isLimited());
				assertFalse("The run start told the log already.", CostConversion.warnNoRate("a probe of the test"));
			}
			try (var config = limits("<usage-limit per='account' window='day' money='1' tokens='1000'/>")) {
				assertRefused(account, Set.of(), I18NConstants.OWN_LIMIT_SPENT__SCOPE_WINDOW.fill("", ""));
			}
		}
	}

	/** A run stops between turns when a limit on its model runs out, with the notice of the limit. */
	public void testARunStopsAtALimitOnItsModel() throws Exception {
		Person account = freshAccount();
		book(freshAccount(), _agent, _model, 50, 0);
		try (var config = limits("<usage-limit model='" + _model + "' window='day' tokens='250'/>")) {
			AgentResult result = run(account, _agent, _model, false);
			assertEquals(StopReason.BUDGET_EXHAUSTED, result.stopReason());
			assertEquals("50 were spent before, 100 with each turn.", 2, result.turnsUsed());
			assertSameKey(I18NConstants.RUN_STOPPED_SHARED_LIMIT_SPENT__SCOPE_WINDOW.fill("", ""),
				result.limitNotice());

			AgentResult other = run(account, _agent, "other-" + _model, false);
			assertEquals("A limit on another model does not stop the run.", StopReason.MAX_TURNS, other.stopReason());

			try {
				run(account, _agent, _model, false);
				fail("The run recorded what it spent, so the next one is refused before its first request.");
			} catch (RunLimitExceededException expected) {
				assertSameKey(I18NConstants.SHARED_LIMIT_SPENT__SCOPE_WINDOW.fill("", ""), expected.reason());
			}
		}
	}

	/** The loop with a memory, which the chat runs, stops the same way. */
	public void testTheMemoryBackedLoopStopsToo() throws Exception {
		try (var config = limits("<usage-limit agent='" + _agent + "' per='account' window='day' tokens='200'/>")) {
			AgentResult result = run(freshAccount(), _agent, _model, true);
			assertEquals(StopReason.BUDGET_EXHAUSTED, result.stopReason());
			assertEquals(2, result.turnsUsed());
			assertSameKey(I18NConstants.RUN_STOPPED_OWN_LIMIT_SPENT__SCOPE_WINDOW.fill("", ""), result.limitNotice());
		}
	}

	/** The budget of the account keeps its own notice, which the caller words. */
	public void testTheAccountBudgetHasNoLimitNotice() throws Exception {
		RunLimitsConfig config = RunLimitSettings.newConfig();
		config.update(config.descriptor().getProperty(BudgetConfig.TOKEN_BUDGET), Long.valueOf(100));
		try (var override = RunLimitSettings.override(config)) {
			AgentResult result = run(freshAccount(), _agent, _model, false);
			assertEquals(StopReason.BUDGET_EXHAUSTED, result.stopReason());
			assertNull(result.limitNotice());
		}
	}

	/** What a sub-agent spends is taken from its own limit, which stops it and not its parent. */
	public void testASubAgentHasItsOwnLimit() throws Exception {
		Person account = freshAccount();
		String child = "child-" + _agent;
		try (var config = limits("<usage-limit agent='" + child + "' window='day' tokens='200'/>");
				var admission = admit(account)) {
			ToolContext parent = context(account, Set.of()).withBudgetAllowance(admission.allowance());
			parent.executionHandle().setAgentName(_agent);
			DelegationTool tool = new DelegationTool("delegate_to_child", "Child.", child, _agent,
				(name, security) -> loop("child-" + _model));

			tool.execute(java.util.Map.of("task", "Work."), parent);
			assertEquals("The child stopped after two turns.", 200,
				ledger().spent(new UsageSelection(null, child, null, null), null).tokens());
			assertNotNull(admission.allowance().spentLimit(child, PROVIDER, _model));
			assertNull("The parent goes on.", admission.allowance().spent(_agent, PROVIDER, _model));

			String refused = tool.execute(java.util.Map.of("task", "Work."), parent).text();
			assertTrue(refused, refused.contains(RunLimitExceededException.FOR_AGENTS));
			assertFalse("The model is not told whose usage it was.", refused.contains(account.getName()));
		}
	}

	/**
	 * A limit that applies for the first time in the middle of a run counts what was spent meanwhile,
	 * and the request that made it apply once.
	 */
	public void testALimitThatBeginsToApplyReadsTheCurrentUsage() throws Exception {
		Person account = freshAccount();
		try (var config = limits("<usage-limit model='" + _model + "' window='day' tokens='300'/>");
				var admission = admit(account)) {
			BudgetAllowance allowance = admission.allowance();
			allowance.record(attribution(account, _agent, "other-" + _model), new TokenUsage(500, 0, 0, 0, 0), null);
			book(freshAccount(), _agent, _model, 100, 0);

			TokenUsage usage = new TokenUsage(150, 0, 0, 0, 0);
			allowance.record(attribution(account, _agent, _model), usage, null);
			UsageLedger.record(attribution(account, _agent, _model), usage, null);
			assertNull("100 and 150 of 300.", allowance.spent(_agent, PROVIDER, _model));
			allowance.record(attribution(account, _agent, _model), new TokenUsage(50, 0, 0, 0, 0), null);
			assertNotNull(allowance.spent(_agent, PROVIDER, _model));
		}
	}

	/** Without a limit and a budget the ledger is not asked, and nothing bounds the run. */
	public void testNothingConfigured() {
		assertSame(BudgetAllowance.UNLIMITED, admit(freshAccount()).allowance());
	}

	/** What is checked before the editor saves a limit is reported at the property to change. */
	public void testTheConstraints() throws Exception {
		assertProblem(AbstractUsageLimit.Config.TOKENS, I18NConstants.ERROR_LIMIT_WITHOUT_CEILING,
			"<usage-limit per='account' window='day'/>");
		assertProblem(AbstractUsageLimit.Config.TOKENS, POSITIVE_VALUE_EXPECTED,
			"<usage-limit window='day' tokens='0'/>");
		assertProblem(AbstractUsageLimit.Config.MONEY, POSITIVE_VALUE_EXPECTED,
			"<usage-limit window='day' tokens='10' money='-1'/>");
		assertProblem(ScopedUsageLimit.Config.PER, I18NConstants.ERROR_ROLE_NOT_PER_ACCOUNT,
			"<usage-limit role='analyst' window='day' tokens='10'/>");
		assertProblem(ScopedUsageLimit.Config.PER, I18NConstants.ERROR_ROLE_NOT_PER_ACCOUNT,
			"<usage-limit role='analyst' per='agent,model' window='day' tokens='10'/>");
		assertProblem(ScopedUsageLimit.Config.HOURS, I18NConstants.ERROR_HOURS_NOT_POSITIVE,
			"<usage-limit window='rolling' hours='0' tokens='10'/>");
		assertProblem(AbstractUsageLimit.Config.TOKENS, I18NConstants.ERROR_LIMIT_WITHOUT_CEILING,
			"<limit class='" + OfficeLimit.class.getName() + "'/>");
	}

	/** A role budget without a figure says nothing, and the user reads how to exempt the role. */
	public void testAnEmptyRoleBudget() throws Exception {
		RunLimitsConfig config = RunLimitSettings.newConfig();
		BudgetConfig.RoleBudget role = TypedConfiguration.newConfigItem(BudgetConfig.RoleBudget.class);
		role.update(role.descriptor().getProperty(NamedConfigMandatory.NAME_ATTRIBUTE), "tl.admin");
		config.getRoleBudgets().put("tl.admin", role);
		List<ConstraintFailure> failures = failures(config);
		assertEquals(1, failures.size());
		assertEquals(BudgetConfig.RoleBudget.TOKENS, failures.get(0).getContextProperty().getPropertyName());
		assertSame(I18NConstants.ERROR_ROLE_BUDGET_WITHOUT_FIGURE, failures.get(0).getConstraintName());

		role.update(role.descriptor().getProperty(BudgetConfig.RoleBudget.TOKENS), Long.valueOf(0));
		assertEquals(List.of(), failures(config));
	}

	/** Valid limits have no problem, and the service starts with them. */
	public void testValidLimits() throws Exception {
		String[] valid = {
			"<usage-limit tokens='10'/>",
			"<usage-limit window='rolling' tokens='10'/>",
			"<usage-limit window='rolling' hours='5' money='0.5'/>",
			"<usage-limit per='account,model' role='analyst' window='month' tokens='10' money='5'/>",
			"<limit class='" + OfficeLimit.class.getName() + "' tokens='10'/>",
		};
		assertEquals(List.of(), problems(valid));
		try (var config = limits(valid)) {
			assertEquals(valid.length, RunLimitSettings.limits().size());
		}
	}

	/** The start of the service checks the constraints, too, and what only the created limit can tell. */
	public void testInvalidLimitsStopTheStart() throws Exception {
		assertInvalid("<usage-limit per='account' window='day'/>", I18NConstants.ERROR_LIMIT_WITHOUT_CEILING);
		assertInvalid("<usage-limit window='day' tokens='0'/>", POSITIVE_VALUE_EXPECTED);
		assertInvalid("<usage-limit role='analyst' window='day' tokens='10'/>",
			I18NConstants.ERROR_ROLE_NOT_PER_ACCOUNT);
		assertInvalid("<usage-limit window='rolling' hours='-1' tokens='10'/>",
			I18NConstants.ERROR_HOURS_NOT_POSITIVE);
		assertInvalid("<limit class='" + NoCeilingLimit.class.getName() + "' tokens='10'/>", "has no ceiling");
	}

	/** Hours left over from a rolling window do not count for a day, and do not prevent the start. */
	public void testHoursOfACalendarWindow() throws Exception {
		RunLimitsConfig config =
			UsageLimitFixture.config("<usage-limit window='rolling' hours='5' tokens='10'/>");
		ScopedUsageLimit.Config limit = (ScopedUsageLimit.Config) config.getLimits().get(0);
		limit.update(limit.descriptor().getProperty(ScopedUsageLimit.Config.WINDOW), UsageWindow.DAY);

		assertEquals("Nothing to say about a field that is not shown.", List.of(), failures(config));
		try (var override = RunLimitSettings.override(config)) {
			Date now = new Date();
			assertEquals(UsageWindow.DAY.since(now, 0), RunLimitSettings.limits().get(0).since(now));
		}
	}

	/** The hours are shown for a rolling window only, and follow the choice of the window. */
	public void testTheHoursAreShownForARollingWindow() {
		PropertyDescriptor limits =
			TypedConfiguration.getConfigurationDescriptor(BudgetConfig.class).getProperty(BudgetConfig.LIMITS);
		ScopedUsageLimit.Config limit = (ScopedUsageLimit.Config) PolymorphicOptions
			.compute(RunLimitSettings.newConfig(), limits).create(ScopedUsageLimit.class);
		Value<FieldMode> mode =
			ConfigPropertyOptions.modeProvider(limit, property(ScopedUsageLimit.Config.HOURS)).getValue(limit);
		assertEquals("What the field of the window shows.", UsageWindow.ROLLING,
			new ConfigFieldModel(limit, property(ScopedUsageLimit.Config.WINDOW)).getValue());
		assertEquals("The hours of the window shown.", FieldMode.ACTIVE, mode.get());
		assertEquals("A new limit lacks its ceiling only.", List.of(AbstractUsageLimit.Config.TOKENS),
			ConfigValidation.check(limit).violations().stream()
				.map(violation -> violation.property().getPropertyName()).toList());

		limit.update(property(ScopedUsageLimit.Config.WINDOW), UsageWindow.DAY);
		assertEquals(FieldMode.INVISIBLE, mode.get());
		limit.update(property(ScopedUsageLimit.Config.WINDOW), UsageWindow.ROLLING);
		assertEquals(FieldMode.ACTIVE, mode.get());
		limit.update(property(ScopedUsageLimit.Config.WINDOW), UsageWindow.MONTH);
		assertEquals(FieldMode.INVISIBLE, mode.get());
	}

	/** The entry of a limit, which has no title of its own, is headed by the label of its type. */
	public void testTheEntryOfALimitIsNamed() throws Exception {
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(RunLimitSettings.newConfig(),
			TypedConfiguration.getConfigurationDescriptor(BudgetConfig.class).getProperty(BudgetConfig.LIMITS));
		ConfigurationItem limit = choices.create(ScopedUsageLimit.class);
		executeInLocale(Locale.GERMAN, () -> assertEquals("Nutzungslimit", choices.typeLabel(limit)));
	}

	/** What a limit counts separately is chosen from all dimensions, with labels. */
	public void testTheDimensionsAreOffered() {
		ScopedUsageLimit.Config limit = TypedConfiguration.newConfigItem(ScopedUsageLimit.Config.class);
		PropertyDescriptor per = property(ScopedUsageLimit.Config.PER);
		assertEquals("Edited in a field, in spite of the list.", PropertyKind.PLAIN, per.kind());
		assertNotNull("The value is selected.", ConfigPropertyOptions.optionsAnnotation(per));
		assertEquals(List.of(UsageDimension.values()),
			ConfigPropertyOptions.toList(ConfigPropertyOptions.optionProvider(limit, per).get(limit)));

		List<String> labels = Stream.of(UsageDimension.values())
			.map(dimension -> text(Locale.GERMAN, ResKey.forEnum(dimension)))
			.toList();
		assertEquals(List.of("Konto", "Agent", "Modell"), labels);
	}

	/** A script cannot implement a limit, so the list of limits offers none. */
	public void testNoScriptIsOffered() {
		PropertyDescriptor limits =
			TypedConfiguration.getConfigurationDescriptor(BudgetConfig.class).getProperty(BudgetConfig.LIMITS);
		BudgetConfig budget = RunLimitSettings.newConfig();
		List<Object> options = PolymorphicOptions.compute(budget, limits).options();
		assertTrue(options.toString(), options.contains(ScopedUsageLimit.class));
		assertFalse(ScriptImplementations.acceptsScript(limits));
		for (Object option : options) {
			assertTrue(option.toString(), UsageLimit.class.isAssignableFrom((Class<?>) option));
		}
	}

	private static PropertyDescriptor property(String name) {
		return TypedConfiguration.getConfigurationDescriptor(ScopedUsageLimit.Config.class).getProperty(name);
	}

	private static List<ConstraintFailure> failures(RunLimitsConfig config) throws Exception {
		ConstraintChecker checker = new ConstraintChecker();
		checker.check(config);
		return checker.getFailures();
	}

	private static List<String> problems(String... limits) throws Exception {
		return failures(UsageLimitFixture.config(limits)).stream()
			.map(failure -> failure.getContextProperty().getPropertyName() + ": " + failure.getConstraintName())
			.toList();
	}

	private static void assertProblem(String property, ResKey problem, String limit) throws Exception {
		assertEquals(limit, List.of(property + ": " + problem), problems(limit));
	}

	private static void assertInvalid(String limit, ResKey problem) throws Exception {
		assertInvalid(limit, text(ResourcesModule.getLogLocale(), problem));
	}

	private static void assertInvalid(String limit, String message) throws Exception {
		try {
			limits(limit).close();
		} catch (RuntimeException expected) {
			StringBuilder text = new StringBuilder();
			for (Throwable ex = expected; ex != null; ex = ex.getCause()) {
				text.append(ex.getMessage()).append('\n');
			}
			assertTrue(text.toString(), text.toString().contains(message));
			return;
		}
		fail("Must be refused: " + limit);
	}

	/** An application adds a limit with a class of its own. */
	public void testALimitOfAnApplication() throws Exception {
		Person account = freshAccount();
		book(account, "office-" + _agent, _model, 1000, 0);
		String limit = "<limit class='" + OfficeLimit.class.getName() + "' tokens='1000'/>";
		try (var config = limits(limit); var admission = admit(account)) {
			assertNotNull(refusal(admission, "office-" + _agent, _model));
			assertNull(refusal(admission, _agent, _model));
		}
	}

	/** The messages are sentences in both languages, without names and figures of others. */
	public void testTheMessages() throws Exception {
		book(freshAccount(), _agent, "claude", 1000, 0);
		String limit = "<usage-limit agent='" + _agent + "' model='claude' window='rolling' hours='5' tokens='1000'/>";
		try (var config = limits(limit); var admission = admit(freshAccount())) {
			LimitUsage spent = admission.allowance().spentLimit(_agent, PROVIDER, "claude");
			assertEquals("The budget all users share is used up (for: This agent with the model claude; period:"
				+ " The last 5 hours). An administrator can raise it.", text(Locale.ENGLISH, spent.refusal()));
			assertEquals("Die Antwort ist unvollständig: Das gemeinsame Budget aller Benutzer ist aufgebraucht"
				+ " (für: Dieser Agent mit dem Modell claude; Zeitraum: Die letzten 5 Stunden).",
				text(Locale.GERMAN, spent.stopNotice()));
		}
	}

	/** The refusal is logged once, with the limit, the spent amount and the ceiling. */
	public void testTheLogNamesTheLimit() throws Exception {
		Person account = freshAccount();
		book(account, _agent, _model, 1200, 0);
		try (var config = limits("<usage-limit per='account' window='day' tokens='1000'/>")) {
			try {
				admit(account);
				fail("Refused.");
			} catch (RunLimitExceededException expected) {
				assertEquals("Permission to run denied: account '" + account.getName() + "', <usage-limit"
					+ " per=\"account\" window=\"day\" tokens=\"1000\"/> is spent: 1200 of 1000 tokens.",
					expected.getMessage());
			}
		}
	}

	private static String text(Locale locale, ResKey key) {
		return ResourcesModule.getInstance().getBundle(locale).getString(key);
	}

	// ---- helpers ----

	/** Counts the last two days of the agents whose name begins with "office-". */
	public static class OfficeLimit extends AbstractUsageLimit<OfficeLimit.Config> {

		/** Configuration options for {@link OfficeLimit}. */
		public interface Config extends AbstractUsageLimit.Config<OfficeLimit> {
			// Pure sum interface.
		}

		/** Creates an {@link OfficeLimit} from configuration. */
		public OfficeLimit(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public UsageSelection selection(UsageRequest request) {
			String agent = request.agent();
			return agent == null || !agent.startsWith("office-") ? null
				: new UsageSelection(null, agent, null, null);
		}

		@Override
		public Date since(Date now) {
			return new Date(now.getTime() - 48 * HOUR);
		}

		@Override
		public ResKey window() {
			return UsageWindow.ROLLING.label(48);
		}
	}

	/** Names no ceiling, whatever is configured. */
	public static class NoCeilingLimit extends OfficeLimit {

		/** Creates a {@link NoCeilingLimit} from configuration. */
		public NoCeilingLimit(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public long tokens() {
			return 0;
		}
	}

	private static Date berlin(int year, int month, int day, int hour, int minute) {
		return Date.from(LocalDateTime.of(year, month, day, hour, minute).atZone(ZoneId.of("Europe/Berlin")).toInstant());
	}

	private static RunLimitSettings.Overridden limits(String... limits) throws Exception {
		return UsageLimitFixture.limits(limits);
	}

	private static RunLimitSettings.Overridden euro(double rate) {
		return CostConversion.override("EUR", day -> OptionalDouble.of(rate));
	}

	private static Person freshAccount() {
		return TestPerson.createPerson("usage-limits-" + (++_names));
	}

	private static Locale locale(Person account) {
		return com.top_logic.ai.core.agent.environment.RunEnvironment.localeOf(account);
	}

	private static UsageLedger ledger() {
		return AgentExecutionStore.getInstance().usageLedger();
	}

	private static UsageAttribution attribution(Person account, String agent, String model) {
		return new UsageAttribution(account, null, agent, PROVIDER, model, Purpose.ANSWER);
	}

	private static void book(Person account, String agent, String model, int tokens, double usd) {
		UsageLedger.record(attribution(account, agent, model), new TokenUsage(tokens, 0, 0, 0, 0),
			new Money(usd, Money.USD));
	}

	private static RunLimits.Admission admit(Person account) {
		return admit(account, Set.of());
	}

	private static RunLimits.Admission admit(Person account, Set<String> roles) {
		return RunLimits.admit(context(account, roles));
	}

	private static ResKey assertRefused(Person account, Set<String> roles, ResKey expected) {
		try {
			admit(account, roles).close();
		} catch (RunLimitExceededException ex) {
			assertSameKey(expected, ex.reason());
			assertFalse(ex.isTemporary());
			return ex.reason();
		}
		fail("The run must be refused.");
		return null;
	}

	/** Why the loop refuses to start with the given agent and model, or <code>null</code>. */
	private static ResKey refusal(RunLimits.Admission admission, String agent, String model) {
		try {
			admission.allowance().refuseSpentLimit(agent, PROVIDER, model);
			return null;
		} catch (RunLimitExceededException ex) {
			return ex.reason();
		}
	}

	private static void assertSameKey(ResKey expected, ResKey actual) {
		assertNotNull(actual);
		assertEquals(expected.getKey(), actual.getKey());
	}

	private static AgentResult run(Person account, String agent, String model, boolean memory) {
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage(java.util.UUID.randomUUID().toString(), java.time.Instant.now(),
			List.of(new TextContent("Keep going."))));
		ToolContext context = context(account, Set.of());
		context.executionHandle().setAgentName(agent);
		try (RunLimits.Admission admission = RunLimits.admit(context)) {
			ToolContext admitted = context.withBudgetAllowance(admission.allowance());
			if (memory) {
				return new AgentLoop(params(model), provider(), catalog(),
					new ConversationMemory(conversation, new ByteBasedTokenEstimator(), new TruncatingStrategy(4),
						1_000_000, 900_000)).run(admitted, event -> {
							// Not of interest.
						});
			}
			return loop(model).run(conversation, admitted, event -> {
				// Not of interest.
			});
		}
	}

	/** An agent that asks for the same tool in every turn, until something stops it. */
	private static AgentLoop loop(String model) {
		return new AgentLoop(params(model), provider(), catalog());
	}

	private static AgentParams params(String model) {
		return new AgentParams(model, "You are a test assistant.", 4, AgentParams.DEFAULT_MAX_OUTPUT_TOKENS);
	}

	private static ScriptedModel provider() {
		return new ScriptedModel((request, turn) -> Reply.of(new ToolCall("call-" + turn, LOOK.name(), "{}"))
			.withUsage(new TokenUsage(TOKENS_PER_TURN, 0, 0, 0, 0)));
	}

	private static ToolCatalog catalog() {
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(ToolStubs.builder(LOOK.name()).description(LOOK.description()).schema(LOOK).build());
		catalog.freeze();
		return catalog;
	}

	private static ToolContext context(Person principal, Set<String> roles) {
		CancellationToken token = new CancellationToken();
		RunAuthorization authorization = new RunAuthorization(null, null, null, principal, roles);
		SecurityContext security = new SecurityContext() {

			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}

			@Override
			public PermissionDecision checkApproval(Tool tool, ToolCall toolCall) {
				return new PermissionDecision.Allowed();
			}

			@Override
			public RunAuthorization runAuthorization() {
				return authorization;
			}
		};
		return new ToolContext(security, ApprovalCallback.AUTO_APPROVE, new TransactionScope(token), token);
	}

}
