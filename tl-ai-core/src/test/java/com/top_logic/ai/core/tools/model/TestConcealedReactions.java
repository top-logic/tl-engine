/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.core.tools.DiscoverScenario;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.script.ChangeDataTool;
import com.top_logic.ai.core.tools.script.QueryTool;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Tests that a later call of the same step cannot access what the handlers of an earlier call did
 * without the rights of the user, see {@link KnowledgeBase#concealReactions()}.
 *
 * <p>
 * The tests run with a real account that may use each {@link #CASE} and has no right on any
 * {@link #SECRET}.
 * </p>
 */
public class TestConcealedReactions extends BasicTestCase {

	private static final String MODULE = "test.reactions";

	private static final String CASE = MODULE + ":Case";

	private static final String SECRET = MODULE + ":Secret";

	private static final String SECRET_NAME = "confidential-merger";

	private static Person _account;

	private ChangeDataTool _script;

	private final ObjectEditTool _objects = new ObjectEditTool();

	private final InstanceBrowserTool _browser = new InstanceBrowserTool();

	private final ViewDocumentTool _documents = new ViewDocumentTool();

	private final QueryTool _query = new QueryTool();

	private ToolContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_account == null) {
			_account = TestPerson.createPerson("concealed-reactions");
		}
		_script = new ChangeDataTool();
		_context = DiscoverScenario.context(ModelSecurity.forAccount(_account));
		TLContextManager.inPersonContext(PersonManager.getManager().getRoot(), () -> {
			try (Transaction tx = kb().beginTransaction()) {
				instances(SECRET).forEach(TLObject::tDelete);
				tx.commit();
			}
			try (Transaction tx = kb().beginTransaction()) {
				newObject(SECRET).tUpdateByName("name", SECRET_NAME);
				tx.commit();
			}
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_script.close();
		super.tearDown();
	}

	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(_account, () -> {
			super.runTest();
			return null;
		});
	}

	/** The object is no result of the tools that read objects. */
	public void testCreatedObjectIsNotRead() {
		afterReaction("create", (reacting, secret) -> {
			assertHidden(answer(() -> _browser.getInstance(List.of(id(secret)), true, _context)), secret);
			assertHidden(answer(() -> _browser.getInstance(List.of(id(reacting)), true, _context)), secret);
			assertHidden(answer(() -> _browser.listInstances(MODULE, "Secret", List.of("name"), null, null, _context)),
				secret);
			assertHidden(answer(() -> _browser.listInstances(MODULE, "Case", List.of("found"), 200, null, _context)),
				secret);
			assertHidden(answer(() -> _query.query("all(`" + SECRET + "`).map(s -> $s.get(`" + SECRET + "#name`))",
				_context)), secret);
			assertHidden(answer(() -> _query.query("all(`" + CASE + "`).map(c -> $c.get(`" + CASE + "#found`))",
				_context)), secret);
			assertHidden(answer(() -> _documents.viewDocument(id(secret), null, _context)), secret);
			assertContains("not found", answer(() -> _documents.viewDocument(id(secret), null, _context)));
		});
	}

	/** The object cannot be changed with its identifier. */
	public void testCreatedObjectIsNotUpdated() {
		afterReaction("create", (reacting, secret) -> {
			assertHidden(answer(() -> _objects.updateObject(id(secret), Map.of("name", "changed"), _context)), secret);
			assertEquals(SECRET_NAME, secret.tValueByName("name"));
		});
	}

	/** The object cannot be deleted with its identifier. */
	public void testCreatedObjectIsNotDeleted() {
		afterReaction("create", (reacting, secret) -> {
			assertHidden(answer(() -> _objects.deleteObject(id(secret), _context)), secret);
			assertTrue(secret.tValid());
		});
	}

	/** A script of the user can neither copy a value of the object, nor find it, nor change it. */
	public void testCreatedObjectInScript() {
		String found = "`" + CASE + "#found`";
		String name = "`" + SECRET + "#name`";
		for (String value : List.of(
			"$case.get(" + found + ").get(" + name + ")",
			"all(`" + SECRET + "`).map(s -> $s.get(" + name + ")).firstElement()",
			"toString($case.get(" + found + "))")) {
			afterReaction("create", (reacting, secret) -> {
				assertHidden(answer(() -> _script.changeData(copy(reacting, value), false, _context)), secret);
				Object copy = reacting.tValueByName("copy");
				assertTrue(String.valueOf(copy), copy == null || !copy.toString().contains(SECRET_NAME));
			});
		}
		afterReaction("create", (reacting, secret) -> {
			assertHidden(answer(() -> _script.changeData(
				"\"" + id(secret) + "\".objectResolveKey().set(" + name + ", 'changed')", false, _context)), secret);
			assertEquals(SECRET_NAME, secret.tValueByName("name"));
		});
	}

	/** A deletion calls its handlers while the script is running. */
	public void testObjectCreatedInTheSameScript() {
		TLObject deleted = inTurn(() -> newObject(CASE, "step", "create in deletion"));
		TLObject kept = inTurn(() -> newObject(CASE, "name", "receiver"));
		String script = "{ case = " + resolve(kept) + "; " + resolve(deleted) + ".delete(); $case.set(`" + CASE
			+ "#copy`, $case.get(`" + CASE + "#found`).get(`" + SECRET + "#name`)) }";

		String answer = answer(() -> inTurn(() -> _script.changeData(script, false, _context)));

		assertContains("created an object of type '" + SECRET + "' by a rule", answer);
		assertFalse(answer, answer.contains(SECRET_NAME));
		assertNotNull(kept.tValueByName("found"));
		assertNull(kept.tValueByName("copy"));
	}

	/** A value that a handler sets at an object of the user is not readable before the commit. */
	public void testValueAtNewObject() {
		inTurn(() -> {
			TLObject created = create(Map.of("step", "copy"));
			assertEquals(SECRET_NAME, created.tValueByName("step"));

			String read = answer(() -> _browser.getInstance(List.of(id(created)), true, _context));
			assertFalse(read, read.contains(SECRET_NAME));
			for (String attribute : List.of("step", "summary")) {
				String copied = answer(() -> _script.changeData(
					copy(created, "$case.get(`" + CASE + "#" + attribute + "`)"), false, _context));
				assertFalse(copied, copied.contains(SECRET_NAME));
				Object copy = created.tValueByName("copy");
				assertTrue(String.valueOf(copy), copy == null || !copy.toString().contains(SECRET_NAME));
			}
			return null;
		}, false);
	}

	/** The value of the user that replaces the one of a handler is readable, the replaced one is not. */
	public void testReplacedValueAtNewObject() {
		for (boolean byScript : new boolean[] { false, true }) {
			inTurn(() -> {
				TLObject created = create(Map.of("step", "copy"));

				String replaced = byScript
					? _script.changeData(resolve(created) + ".set(`" + CASE + "#step`, 'mine')", false, _context).text()
					: _objects.updateObject(id(created), Map.of("step", "mine"), _context).text();

				assertContains("mine", replaced);
				assertFalse(replaced, replaced.contains(SECRET_NAME));
				assertContains("mine", _browser.getInstance(List.of(id(created)), true, _context));
				return null;
			}, false);
		}
	}

	/** A file that a handler sets at an object of the user is not shown before the commit. */
	public void testFileAtNewObject() {
		inTurn(() -> {
			TLObject created = create(Map.of("step", "file"));
			assertNotNull(created.tValueByName("file"));

			String read = answer(() -> _documents.viewDocument(id(created), null, _context));
			assertFalse(read, read.contains(SECRET_NAME));
			return null;
		}, false);
	}

	/** The commit works as usual, and afterwards the roles of the account decide. */
	public void testAfterCommit() {
		TLObject created = inTurn(() -> create(Map.of("step", "copy")));

		assertContains(SECRET_NAME, _browser.getInstance(List.of(id(created)), true, _context));
	}

	/** Without the call that conceals them, the results of the handlers are as accessible as before. */
	public void testOtherTransactionsAreNotAffected() {
		TLObject reacting = inTurn(() -> newObject(CASE));
		inTurn(() -> {
			reacting.tUpdateByName("step", "create");
			kb().runModificationListeners();
			TLObject secret = (TLObject) reacting.tValueByName("found");
			assertTrue(ModelAccessRights.getInstance().isReadAllowed(_account, secret));

			kb().concealReactions();
			assertFalse(ModelAccessRights.getInstance().isReadAllowed(_account, secret));
			assertTrue(ModelAccessRights.getInstance().isReadAllowed(PersonManager.getManager().getRoot(), secret));
			return null;
		}, false);
	}

	/** An object that a function without security checks creates is named by its type only. */
	public void testObjectOfAPrivilegedFunction() {
		TLObject reacting = inTurn(() -> newObject(CASE));
		String script = "testCreateSecret(" + resolve(reacting) + ")";
		for (boolean dry : new boolean[] { true, false }) {
			String answer = answer(() -> inTurn(() -> _script.changeData(script, dry, _context)));

			assertContains("created an object of type '" + SECRET + "' by a rule of the application", answer);
			assertFalse(answer, answer.contains(SECRET_NAME));
		}
	}

	/** The change that a handler makes at an object of an earlier call is named without its value. */
	public void testChangeAtObjectOfAnEarlierCall() {
		inTurn(() -> {
			TLObject created = create(Map.of("name", "early"));

			String scripted =
				_script.changeData(resolve(created) + ".set(`" + CASE + "#step`, 'copy to name')", false, _context).text();
			assertContains("name (changed by a rule of the application)", scripted);
			assertContains("copy to name", scripted);
			assertFalse(scripted, scripted.contains(SECRET_NAME));

			String updated =
				_objects.updateObject(id(created), Map.of("step", "copy to copy"), _context).text();
			assertContains("copy (changed by a rule of the application)", updated);
			assertFalse(updated, updated.contains(SECRET_NAME));

			String deleted = _script.changeData(resolve(created) + ".delete()", false, _context).text();
			assertContains("deleted " + id(created), deleted);
			return null;
		}, false);
	}

	/**
	 * Lets the handler of a stored case react to the given step in one call, then runs the given test
	 * in the same transaction, which is rolled back.
	 */
	private void afterReaction(String step, BiConsumer<TLObject, TLObject> test) {
		TLObject reacting = inTurn(() -> newObject(CASE));
		inTurn(() -> {
			String answer = _objects.updateObject(id(reacting), Map.of("step", step), _context).text();
			assertContains("by a rule of the application", answer);
			test.accept(reacting, (TLObject) reacting.tValueByName("found"));
			return null;
		}, false);
	}

	private static void assertHidden(String answer, TLObject secret) {
		assertFalse(answer, answer.contains(SECRET_NAME));
		// The identifier may be repeated from the call, but not together with a value.
		assertFalse(answer, answer.contains("\"label\":\"" + SECRET_NAME));
		assertNotNull(secret);
	}

	private static String copy(TLObject reacting, String value) {
		return "{ case = " + resolve(reacting) + "; $case.set(`" + CASE + "#copy`, " + value + "); }";
	}

	private static String answer(Supplier<?> call) {
		try {
			Object result = call.get();
			return result instanceof ToolResult tool ? tool.text() : (String) result;
		} catch (RuntimeException ex) {
			StringBuilder messages = new StringBuilder(ExceptionUtil.reason(ex));
			for (Throwable cause : ExceptionUtil.getCauseChain(ex)) {
				messages.append('\n').append(cause.getMessage());
			}
			return messages.toString();
		}
	}

	private static <T> T inTurn(Supplier<T> call) {
		return inTurn(call, true);
	}

	private static <T> T inTurn(Supplier<T> call, boolean commit) {
		try (Transaction turn = kb().beginTransaction()) {
			T result = call.get();
			if (commit) {
				turn.commit();
			}
			return result;
		}
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static String resolve(TLObject object) {
		return "\"" + id(object) + "\".objectResolveKey()";
	}

	private static String id(TLObject object) {
		return ReadFilter.idOf(object);
	}

	/** Creates a case with the tool. */
	private TLObject create(Map<String, Object> values) {
		String answer = _objects.createObject(CASE, values, null, null, _context).text();
		Matcher id = Pattern.compile("GenericObject:\\d+").matcher(answer);
		assertTrue(answer, id.find());
		return TidResolver.resolve(id.group(), ModelSecurity.UNCHECKED);
	}

	private static List<TLObject> instances(String type) {
		return MetaElementUtil.getAllInstancesOf((TLClass) TLModelUtil.findType(type), TLObject.class);
	}

	private static TLObject newObject(String type, Object... namesAndValues) {
		TLObject result =
			ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(type), null);
		for (int i = 0; i < namesAndValues.length; i += 2) {
			result.tUpdateByName((String) namesAndValues[i], namesAndValues[i + 1]);
		}
		return result;
	}

	/** The knowledge base, the model, real accounts and their rights. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestConcealedReactions.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE));
	}
}
