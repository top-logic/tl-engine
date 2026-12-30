/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.ai.core.tools.model.I18NConstants;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.DiscoverScenario;
import com.top_logic.ai.core.tools.script.ChangeDataTool;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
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

	/** The text of a handler that refuses the change is written for the user. */
	public void testTheReasonOfARefusingHandlerIsPassedOn() {
		for (String answer : answersOf("refuse")) {
			assertContains(Resources.getInstance().getString(I18NConstants.STEP_IS_REFUSED), answer);
		}
	}

	/** A handler breaks a rule at an object the run may not see: the refusal does not describe it. */
	public void testAViolationAtAHiddenObjectDisclosesNothing() {
		ResKey hidden = com.top_logic.ai.core.tools.I18NConstants.ERROR_HIDDEN_RULE_VIOLATED;
		for (String answer : answersOf("break")) {
			assertContains(Resources.getInstance().getString(hidden), answer);
		}
	}

	/** The message of a rule at an attribute that the run may not read is not reported, also if it may read the object. */
	public void testViolationAtHiddenAttributeOfVisibleObject() {
		hidden();
		String violated =
			Resources.getInstance().getString(com.top_logic.ai.core.tools.I18NConstants.ERROR_HIDDEN_RULE_VIOLATED);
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
			ServiceTestSetup.createSetup(new TestSuite(TestModelReactions.class), ModelService.Module.INSTANCE));
	}
}
