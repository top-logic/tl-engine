/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.ai.core.tools.model.I18NConstants;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.DiscoverScenario;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.script.ChangeDataTool;
import com.top_logic.ai.core.tools.script.QueryTool;
import com.top_logic.ai.core.tools.text.TextEditTool;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.FailedTransactionException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.ErrorReporting;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests what {@link ChangeDataTool} and {@link ObjectEditTool} do with the handlers of the model: They
 * are called before the change is checked, the answer names what they changed, and nothing they know
 * reaches the answer if the run may not see it.
 */
public class TestModelReactions extends BasicTestCase {

	private static final String MODULE = "test.reactions:";

	private static final String AREA = MODULE + "Area";

	private static final String TAG = MODULE + "Tag";

	private static final String PAPER = MODULE + "Paper";

	private static final String CASE = MODULE + "Case";

	private static final String SECRET = MODULE + "Secret";

	/** Its label is its title, which may be empty. */
	private static final String NOTE = MODULE + "Note";

	/** Its label is its title, which is mandatory. */
	private static final String MEMO = MODULE + "Memo";

	/** The name of the object that the run may not see. */
	private static final String SECRET_NAME = "confidential-merger";

	private ChangeDataTool _script;

	private ObjectEditTool _objects;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_script = new ChangeDataTool();
		_objects = new ObjectEditTool();
	}

	@Override
	protected void tearDown() throws Exception {
		_script.close();
		super.tearDown();
	}

	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(PersonManager.getManager().getRoot(),
			() -> {
				super.runTest();
				return null;
			});
	}

	/** A handler repairs what the change alone would break: the change is made with each tool. */
	public void testAChangeThatAHandlerCompletesIsMade() {
		TLObject from = newObject(AREA, "name", "from");
		TLObject to = newObject(AREA, "name", "to");

		TLObject first = paperWithTag(from);
		String script = resolve(first) + ".set(`" + PAPER + "#area`, " + resolve(to) + ")";
		String dry = answer(() -> _script.changeData(script, true, all()));
		assertContains("nothing was saved", dry);
		assertContains("tags", dry);
		assertContains("moves", dry);
		assertEquals(from, first.tValueByName("area"));
		assertEquals(1, tags(first).size());

		String changed = answer(() -> _script.changeData(script, false, all()));
		assertContains("tags", changed);
		assertMoved(first, to);

		TLObject second = paperWithTag(from);
		String updated = answer(() -> _objects.updateObject(id(second), values("area", id(to)), all()));
		assertContains("Rules of the application also made these changes:", updated);
		assertContains("tags", updated);
		assertContains("moves", updated);
		assertMoved(second, to);
	}

	/** A mandatory attribute that a handler sets does not have to be given. */
	public void testAHandlerSetsAMandatoryAttributeOfANewObject() {
		int before = instances(PAPER).size();

		String created =
			answer(() -> _objects.createObject(PAPER, values("name", "new"), null, null, all()));

		assertContains("Created 1 object", created);
		assertContains("\"number\"", created);
		assertEquals(before + 1, instances(PAPER).size());

		String script = "new(`" + PAPER + "`)..set(`" + PAPER + "#name`, 'scripted')";
		assertContains("created 1 object", answer(() -> _script.changeData(script, true, all())));
		assertContains("created 1 object", answer(() -> _script.changeData(script, false, all())));
		assertEquals(before + 2, instances(PAPER).size());
	}

	/** Two calls in one step: the handler is called once for each of the two changes. */
	public void testTheHandlerIsCalledOnceForEachChange() {
		TLObject one = newObject(AREA, "name", "one");
		TLObject two = newObject(AREA, "name", "two");
		TLObject paper = paperWithTag(one);

		inTurn(() -> {
			_objects.updateObject(id(paper), values("area", id(two)), all());
			return _objects.updateObject(id(paper), values("area", null), all());
		});

		assertEquals("moved;moved;", paper.tValueByName("moves"));
	}

	/** A rule that is violated after the handlers refuses the change, and nothing is saved. */
	public void testAViolationIsRefusedWithEachTool() {
		TLObject area = newObject(AREA, "name", "here");
		TLObject foreign = newObject(TAG, "name", "foreign", "area", newObject(AREA, "name", "there"));
		TLObject paper = paperWithTag(area);
		int papers = instances(PAPER).size();
		String message = Resources.getInstance().getString(I18NConstants.TAG_OF_ANOTHER_AREA);
		String script = resolve(paper) + ".set(`" + PAPER + "#tags`, [" + resolve(foreign) + "])";

		assertRefused(message, () -> _script.changeData(script, false, all()));
		assertRefused(message,
			() -> _objects.updateObject(id(paper), values("tags", List.of(id(foreign))), all()));
		assertRefused(message, () -> _objects.createObject(PAPER,
			values("name", "new", "area", id(area), "tags", List.of(id(foreign))), null, null, all()));
		String dry = answer(() -> _script.changeData(script, true, all()));
		assertContains(message, dry);
		assertContains("rules would refuse", dry);

		assertFalse(tags(paper).contains(foreign));
		assertEquals(1, tags(paper).size());
		assertEquals(papers, instances(PAPER).size());
	}

	/** The message of a failed handler contains the values it worked with, no answer does. */
	public void testAFailedHandlerDisclosesNothing() {
		for (String answer : answersOf("fail")) {
			assertContains(
				Resources.getInstance().getString(com.top_logic.ai.core.tools.I18NConstants.ERROR_REACTION_FAILED),
				answer);
		}
	}

	/** A handler that a deletion calls fails while the script or the tool is still writing. */
	public void testAFailedHandlerOfADeletionDisclosesNothing() {
		TLObject secret = hidden();
		ToolContext context = restricted();
		TLObject kept = newObject(CASE, "name", "kept", "step", "fail in deletion");
		String script = resolve(kept) + ".delete()";

		for (String answer : List.of(
			answer(() -> _script.changeData(script, true, context)),
			answer(() -> _script.changeData(script, false, context)),
			answer(() -> _objects.deleteObject(id(kept), context)))) {
			assertContains(
				Resources.getInstance().getString(com.top_logic.ai.core.tools.I18NConstants.ERROR_REACTION_FAILED),
				answer);
			assertFalse(answer, answer.contains(SECRET_NAME));
			assertFalse(answer, answer.contains(id(secret)));
		}
		assertTrue(kept.tValid());
	}

	/**
	 * A tool that fails while it writes says the reason in English, also to a German user. The message of
	 * a cause and the one of an internal error may contain any value and are not passed on.
	 */
	public void testAFailureWhileWritingIsReportedInEnglish() {
		ResKey reason = I18NConstants.STEP_IS_REFUSED;
		String english = Resources.getInstance(Locale.ENGLISH).getString(reason);
		assertFalse(english.equals(Resources.getInstance(Locale.GERMAN).getString(reason)));

		String translated = failureWhileWriting(
			new TopLogicException(reason, new TopLogicException(ResKey.text(SECRET_NAME))));
		assertContains("createObject failed while writing: " + english, translated);
		assertFalse(translated, translated.contains(SECRET_NAME));

		String internal = failureWhileWriting(new IllegalStateException(SECRET_NAME));
		assertContains("createObject failed while writing: an internal error", internal);
		assertFalse(internal, internal.contains(SECRET_NAME));
	}

	/** What the model reads, for a German user, about a creation that fails after the object was allocated. */
	private String failureWhileWriting(RuntimeException failure) {
		ModelSecurity failing = (ModelSecurity) Proxy.newProxyInstance(TestModelReactions.class.getClassLoader(),
			new Class<?>[] { ModelSecurity.class },
			(proxy, method, arguments) -> {
				if (method.getName().equals("canSetInitial")) {
					throw failure;
				}
				return method.invoke(ModelSecurity.UNCHECKED, arguments);
			});
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(_objects);
		ThreadContext thread = ThreadContext.getThreadContext();
		Locale before = thread.getCurrentLocale();
		thread.setCurrentLocale(Locale.GERMAN);
		try (Transaction turn = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			String arguments = ReadFilter.json(Map.of("type", AREA, "values", Map.of("name", "A")));
			ToolResultMessage result =
				catalog.execute(new ToolCall("1", "createObject", arguments), DiscoverScenario.context(failing));
			String error = ((ToolState.Failed) result.state()).error();
			assertContains(ChangeAnswers.ROLLED_BACK, error);
			return error;
		} finally {
			thread.setCurrentLocale(before);
		}
	}

	/** The text of a handler that refuses the change is written for the user. */
	public void testTheReasonOfARefusingHandlerIsPassedOn() {
		for (String answer : answersOf("refuse")) {
			assertContains(Resources.getInstance().getString(I18NConstants.STEP_IS_REFUSED), answer);
		}
	}

	/** A handler breaks a rule at an object the run may not see: the refusal does not describe it. */
	public void testAViolationAtAHiddenObjectDisclosesNothing() {
		ResKey hidden = com.top_logic.util.model.I18NConstants.ERROR_HIDDEN_RULE_VIOLATED;
		for (String answer : answersOf("break")) {
			assertContains(Resources.getInstance().getString(hidden), answer);
		}
	}

	/** The message of a rule at an attribute that the run may not read is not reported, also if it may read the object. */
	public void testViolationAtHiddenAttributeOfVisibleObject() {
		hidden();
		String violated =
			Resources.getInstance().getString(com.top_logic.util.model.I18NConstants.ERROR_HIDDEN_RULE_VIOLATED);
		ToolContext context = DiscoverScenario.context(withoutAttribute("copy"));
		for (boolean dry : new boolean[] { true, false }) {
			String script = setStep(newObject(CASE), "violate");

			String hidden = answer(() -> _script.changeData(script, dry, context));
			assertContains(violated, hidden);
			assertFalse(hidden, hidden.contains(SECRET_NAME));
			assertFalse(hidden, hidden.contains("forbidden"));

			assertContains(SECRET_NAME, answer(() -> _script.changeData(script, dry, all())));
		}
		TLObject updated = newObject(CASE);
		String hidden = answer(() -> _objects.updateObject(id(updated), values("step", "violate"), context));
		assertContains(violated, hidden);
		assertFalse(hidden, hidden.contains(SECRET_NAME));
	}

	/** The arguments of a call that a handler makes are unknown to the dry run. */
	public void testACallOfAHandlerIsListedByItsName() {
		String dry = answersOf("log").get(0);

		assertContains("Not executed, because this is a dry run:", dry);
		assertContains("  log(...)", dry);
	}

	/** An object a handler creates with a value the run may not see is reported by its type only. */
	public void testAnObjectCreatedByAHandlerIsReportedWithoutItsLabel() {
		for (String answer : answersOf("create")) {
			assertContains("created an object of type '" + SECRET + "' by a rule of the application", answer);
		}
	}

	/** A value that a handler sets at a new object is not shown. */
	public void testAValueAHandlerSetsAtANewObjectIsNotShown() {
		hidden();

		String answer = answer(() -> _objects.createObject(CASE, values("step", "copy"), null, null, restricted()));

		assertContains("changed by a rule of the application", answer);
		assertFalse(answer, answer.contains(SECRET_NAME));
	}

	/**
	 * The answers of all tools to a change that calls the handler of {@link #CASE} with the given step,
	 * none of which contains the {@link #SECRET_NAME} or the identifier of the hidden object: the dry
	 * run, the script, the update and the creation.
	 */
	private List<String> answersOf(String step) {
		TLObject secret = hidden();
		ToolContext context = restricted();
		TLObject dry = newObject(CASE, "name", "dry");
		TLObject changed = newObject(CASE, "name", "changed");
		TLObject updated = newObject(CASE, "name", "updated");

		List<String> result = List.of(
			answer(() -> _script.changeData(setStep(dry, step), true, context)),
			answer(() -> _script.changeData(setStep(changed, step), false, context)),
			answer(() -> _objects.updateObject(id(updated), values("step", step), context)),
			answer(() -> _objects.createObject(CASE, values("step", step), null, null, context)));
		for (String answer : result) {
			assertFalse(answer, answer.contains(SECRET_NAME));
			assertFalse(answer, answer.contains(id(secret)));
		}
		return result;
	}

	private static String setStep(TLObject object, String step) {
		return resolve(object) + ".set(`" + CASE + "#step`, '" + step + "')";
	}

	private TLObject _hidden;

	private TLObject hidden() {
		if (_hidden == null) {
			for (TLObject old : instances(SECRET)) {
				inTurn(() -> {
					old.tDelete();
					return null;
				});
			}
			_hidden = newObject(SECRET, "name", SECRET_NAME);
		}
		return _hidden;
	}

	/** Without a transaction of the caller, each tool stores its change itself, after the handlers. */
	public void testCallsWithoutTransaction() {
		TLObject from = newObject(AREA, "name", "from");
		TLObject to = newObject(AREA, "name", "to");
		TLObject paper = paperWithTag(from);
		int papers = instances(PAPER).size();

		String updated = _objects.updateObject(id(paper), values("area", id(to)), all()).text();
		assertContains("Rules of the application also made these changes:", updated);
		assertMoved(paper, to);
		assertContains("Created 1 object",
			_objects.createObject(PAPER, values("name", "new"), null, null, all()).text());
		assertEquals(papers + 1, instances(PAPER).size());
		assertContains("Replaced 1 occurrence",
			new TextEditTool().editText(id(paper), "name", "paper", "edited", null, all()));
		assertEquals("edited", paper.tValueByName("name"));
		assertContains("Deleted 1 object", _objects.deleteObject(id(paper), all()).text());
		assertEquals(papers, instances(PAPER).size());

		assertNoTransaction();
	}

	/** Without a transaction of the caller, a refused change stores nothing and says why. */
	public void testRefusedCallsWithoutTransaction() {
		TLObject paper = paperWithTag(newObject(AREA, "name", "here"));
		TLObject undeletable = newObject(CASE, "name", "kept", "step", "fail in deletion");
		int cases = instances(CASE).size();
		String failed =
			Resources.getInstance().getString(com.top_logic.ai.core.tools.I18NConstants.ERROR_REACTION_FAILED);

		assertContains("\"attribute\":\"number\"",
			refusal(() -> _objects.updateObject(id(paper), values("number", null), all())).getMessage());
		assertEquals("P-1", paper.tValueByName("number"));
		assertContains(failed,
			refusal(() -> _objects.createObject(CASE, values("step", "fail"), null, null, all())).getMessage());
		assertContains(failed, refusal(() -> _objects.deleteObject(id(undeletable), all())).getMessage());
		assertEquals(cases, instances(CASE).size());

		String edited = new TextEditTool().editText(id(paper), "number", "P-1", "", null, all());
		assertContains("error: ", edited);
		assertContains("\"reasons\":[{", edited);
		assertEquals("P-1", paper.tValueByName("number"));
		assertNoTransaction();
	}

	/**
	 * A caller that commits its transaction although the tool refused the change is told the reason of
	 * the refusal, as a message for the user and not as an internal error.
	 */
	public void testCommitAfterRefusalReportsTheReason() {
		TLObject area = newObject(AREA, "name", "here");
		TLObject foreign = newObject(TAG, "name", "foreign", "area", newObject(AREA, "name", "there"));
		TLObject paper = paperWithTag(area);
		String message = Resources.getInstance().getString(I18NConstants.TAG_OF_ANOTHER_AREA);
		String script = resolve(paper) + ".set(`" + PAPER + "#tags`, [" + resolve(foreign) + "])";

		for (Supplier<ToolResult> call : List.<Supplier<ToolResult>> of(
			() -> _script.changeData(script, false, all()),
			() -> _objects.updateObject(id(paper), values("tags", List.of(id(foreign))), all()),
			() -> _objects.createObject(PAPER,
				values("name", "new", "area", id(area), "tags", List.of(id(foreign))), null, null, all()))) {
			assertReported(message, call);
		}
		assertReported(
			Resources.getInstance().getString(com.top_logic.ai.core.tools.I18NConstants.ERROR_REACTION_FAILED),
			() -> _objects.createObject(CASE, values("step", "fail"), null, null, all()));
	}

	private void assertReported(String message, Supplier<ToolResult> call) {
		try {
			inTurn(() -> refusal(call));
			fail("The commit must fail after a refused change.");
		} catch (FailedTransactionException ex) {
			String reason = ExceptionUtil.reason(ex);
			assertContains(message, reason);
			assertFalse("The answer to the language model is no message for the user: " + reason,
				reason.contains("{"));
			assertFalse("A refusal is no internal error.", ErrorReporting.isInternalError(ex));
		}
	}

	/** An empty mandatory attribute of an existing object is listed, unless the user may not read it. */
	public void testAnEmptyMandatoryAttributeIsListed() {
		String listed = "\"mandatory\":[{\"type\":\"" + PAPER + "\",\"attributes\":[\"number\"]}]";
		TLObject paper = paperWithTag(newObject(AREA, "name", "here"));
		String script = resolve(paper) + ".set(`" + PAPER + "#number`, null)";

		for (ToolContext context : List.of(all(), DiscoverScenario.context(withoutAttribute("number")))) {
			for (String answer : List.of(
				answer(() -> _script.changeData(script, true, context)),
				answer(() -> _script.changeData(script, false, context)))) {
				assertContains("\"attribute\":\"number\"", answer);
				assertEquals(answer, context.modelSecurity().canRead(paper, part(paper, "number")),
					answer.contains(listed));
			}
		}
		assertContains(listed, answer(() -> _objects.updateObject(id(paper), values("number", null), all())));

		// Another rule: nothing is missing.
		TLObject foreign = newObject(TAG, "name", "foreign", "area", newObject(AREA, "name", "there"));
		assertContains("\"mandatory\":[]",
			answer(() -> _objects.updateObject(id(paper), values("tags", List.of(id(foreign))), all())));
	}

	/**
	 * A day is written and read as that day in each time zone of the user, and stored as the application
	 * stores a day. A point in time keeps its time.
	 */
	public void testADayIsReportedAsADay() {
		TLContext context = TLContext.getContext();
		TimeZone before = context.getCurrentTimeZone();
		try {
			for (String zone : List.of("Europe/Berlin", "Pacific/Auckland", "America/Los_Angeles")) {
				context.setCurrentTimeZone(TimeZone.getTimeZone(zone));
				TLObject paper = paperWithTag(newObject(AREA, "name", "here"));

				String answer = answer(() -> _objects.updateObject(id(paper),
					values("due", "2026-12-30", "sentAt", "2026-12-30T09:30:00Z"), all()));
				assertContains("\"due\":{\"from\":null,\"to\":\"2026-12-30\"}", answer);
				assertFalse(answer, answer.contains("\"to\":\"2026-12-30\"}}"));
				Date stored = (Date) paper.tValueByName("due");
				assertEquals("As the reading tools write it.", "2026-12-30", ReadFilter.isoDate(stored));

				assertContains("No change", answer(() -> _objects.updateObject(id(paper),
					values("due", "2026-12-30"), all())));
				String script = resolve(paper) + ".set(`" + PAPER + "#due`, null)";
				assertContains("due 2026-12-30 -> (empty)",
					answer(() -> _script.changeData(script, true, all())).replace("\"", ""));
			}
		} finally {
			context.setCurrentTimeZone(before);
		}
	}

	/** The refusal to empty the attribute that is the label names the object by its stored label. */
	public void testARefusedObjectWithoutLabelIsNamedByItsFormerLabel() {
		TLObject memo = newObject(MEMO, "title", "former title");
		String script = resolve(memo) + ".set(`" + MEMO + "#title`, null)";

		for (String answer : List.of(
			answer(() -> _script.changeData(script, true, all())),
			answer(() -> _script.changeData(script, false, all())),
			answer(() -> _objects.updateObject(id(memo), values("title", null), all())))) {
			assertContains("\"_display\":\"former title\"", answer);
			assertFalse(answer, answer.contains("\"_display\":\"\""));
			String reason = answer.substring(answer.indexOf("\"text\":"));
			assertContains("former title", reason.substring(0, reason.indexOf('}')));
		}
	}

	/** The message of the commit names the object by its stored label, too. */
	public void testTheCommitNamesAnObjectWithoutLabelByItsFormerLabel() {
		TLObject memo = newObject(MEMO, "title", "former title");
		String answer = answer(() -> {
			memo.tUpdateByName("title", null);
			return ToolResult.of("not refused");
		});
		assertContains("former title", answer);
		assertEquals("former title", memo.tValueByName("title"));
	}

	/** An object without label is named by its former label in the report, then by type and identifier. */
	public void testAnObjectWithoutLabelIsNamed() {
		TLObject note = newObject(NOTE, "title", "former title");
		String script = resolve(note) + ".set(`" + NOTE + "#title`, null)";
		String byId = "\"_display\":\"" + NOTE + " " + id(note) + "\"";

		for (boolean dry : new boolean[] { true, false }) {
			assertContains("\"_display\":\"former title\"", answer(() -> _script.changeData(script, dry, all())));
		}

		assertContains(byId, new QueryTool().query(resolve(note), all()));
		assertContains(byId, new InstanceBrowserTool().listInstances(MODULE.replace(":", ""), "Note", null, null, null,
			all()));
		assertContains(byId, answer(() -> _objects.updateObject(id(note), values("text", "changed"), all())));
		String created = answer(() -> _script.changeData("new(`" + NOTE + "`)", false, all()));
		assertContains("\"_display\":\"" + NOTE + " GenericObject:", created);
	}

	/** A former label is not shown to a run that could not see the object with it. */
	public void testAFormerLabelIsShownOnlyToWhoCouldSeeIt() {
		TLObject note = newObject(NOTE, "title", "former title");
		ModelSecurity onlyWithoutTitle = (ModelSecurity) Proxy.newProxyInstance(TestModelReactions.class.getClassLoader(),
			new Class<?>[] { ModelSecurity.class },
			(proxy, method, arguments) -> {
				if (method.getName().equals("canDiscover") && arguments[0] == note) {
					return Boolean.valueOf(note.tValueByName("title") == null);
				}
				return method.getName().equals("canRead") && arguments.length == 2
					? Boolean.FALSE
					: method.invoke(ModelSecurity.UNCHECKED, arguments);
			});

		String answer = answer(() -> inTurn(() -> {
			note.tUpdateByName("title", null);
			return ToolResult.of(ReadFilter.forSecurity(onlyWithoutTitle).markedJson("test", note));
		}));

		assertContains("\"_display\":\"" + NOTE + " " + id(note) + "\"", answer);
		assertFalse(answer, answer.contains("former title"));
	}

	private static TLStructuredTypePart part(TLObject object, String name) {
		return object.tType().getPart(name);
	}

	/** What the calls did is stored: no transaction is open that could take it back. */
	private static void assertNoTransaction() {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			assertFalse(tx.isNested());
		}
	}

	/** The refusal of the given call. */
	private static ChangeRefused refusal(Supplier<ToolResult> call) {
		try {
			throw new AssertionError("Expected a refusal, got: " + call.get().text());
		} catch (ChangeRefused ex) {
			return ex;
		}
	}

	private ToolContext restricted() {
		return DiscoverScenario.context(ModelSecurity.withoutObjects(ModelSecurity.UNCHECKED, Set.of(_hidden)));
	}

	/** All rights except to read the values of the attribute with the given name. */
	private static ModelSecurity withoutAttribute(String attribute) {
		return (ModelSecurity) Proxy.newProxyInstance(TestModelReactions.class.getClassLoader(),
			new Class<?>[] { ModelSecurity.class },
			(proxy, method, arguments) -> method.getName().equals("canRead") && arguments.length == 2
				&& ((TLStructuredTypePart) arguments[1]).getName().equals(attribute)
					? Boolean.FALSE
					: method.invoke(ModelSecurity.UNCHECKED, arguments));
	}

	private static ToolContext all() {
		return DiscoverScenario.context(ModelSecurity.UNCHECKED);
	}

	/**
	 * What the caller is told about the call: its text, or the messages of the whole chain of causes,
	 * since the agent loop passes on one of them. A failed call is rolled back.
	 */
	private static String answer(Supplier<ToolResult> call) {
		try {
			return inTurn(call).text();
		} catch (RuntimeException ex) {
			StringBuilder messages = new StringBuilder(ExceptionUtil.reason(ex));
			for (Throwable cause : ExceptionUtil.getCauseChain(ex)) {
				messages.append('\n').append(cause.getMessage());
			}
			return messages.toString();
		}
	}

	private static void assertRefused(String message, Supplier<ToolResult> call) {
		try {
			fail("Expected a refusal, got: " + inTurn(call).text());
		} catch (ChangeRefused ex) {
			assertContains(message, ex.getMessage());
			assertContains(ChangeAnswers.ROLLED_BACK, ex.getMessage());
		}
	}

	private static <T> T inTurn(Supplier<T> call) {
		try (Transaction turn = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			T result = call.get();
			turn.commit();
			return result;
		}
	}

	private static void assertMoved(TLObject paper, TLObject area) {
		assertEquals(area, paper.tValueByName("area"));
		assertEquals(0, tags(paper).size());
		assertEquals("moved;", paper.tValueByName("moves"));
	}

	private static Collection<?> tags(TLObject paper) {
		return (Collection<?>) paper.tValueByName("tags");
	}

	private static TLObject paperWithTag(TLObject area) {
		TLObject tag = newObject(TAG, "name", "tag", "area", area);
		return newObject(PAPER, "name", "paper", "area", area, "tags", Set.of(tag));
	}

	private static String resolve(TLObject object) {
		return "\"" + id(object) + "\".objectResolveKey()";
	}

	private static String id(TLObject object) {
		return ReadFilter.idOf(object);
	}

	private static List<TLObject> instances(String type) {
		return MetaElementUtil.getAllInstancesOf((TLClass) TLModelUtil.findType(type), TLObject.class);
	}

	private static Map<String, Object> values(Object... namesAndValues) {
		Map<String, Object> result = new LinkedHashMap<>();
		for (int i = 0; i < namesAndValues.length; i += 2) {
			result.put((String) namesAndValues[i], namesAndValues[i + 1]);
		}
		return result;
	}

	private static TLObject newObject(String type, Object... namesAndValues) {
		return inTurn(() -> {
			TLObject result =
				ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(type), null);
			for (int i = 0; i < namesAndValues.length; i += 2) {
				result.tUpdateByName((String) namesAndValues[i], namesAndValues[i + 1]);
			}
			return result;
		});
	}

	/** The knowledge base, the model and real accounts: these tests work on real model objects. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestModelReactions.class), ModelService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE));
	}
}
