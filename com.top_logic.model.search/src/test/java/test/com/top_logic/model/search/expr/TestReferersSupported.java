/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.ThreadContextSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.kbbased.I18NConstants;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.search.expr.config.operations.ModelFunctions;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of the TL-Script function {@link ModelFunctions#referersSupported(Object)} and of the failure of
 * <code>referers()</code> for a reference that cannot be navigated backwards.
 */
@SuppressWarnings("javadoc")
public class TestReferersSupported extends AbstractSearchExpressionTest {

	private static final String REFERERS_SUPPORTED = "referersSupported";

	private static final String MODULE = "TestReferersSupported";

	private static final String ITEM = MODULE + ":Item";

	private static final String TARGET = MODULE + ":Target";

	private static final String PLAIN = "plain";

	private static final String MULTI = "multi";

	private static final String COMPUTED = "computed";

	private static final String FALLBACK = "fallback";

	private static final String FALLBACK_STORAGE = "fallbackStorage";

	private static final String FALLBACK_COMPUTED = "fallbackComputed";

	private static final String BACKWARDS = "items";

	/**
	 * The example script of the function's help page: replaces <code>$old</code> by
	 * <code>$new</code> in all single-valued references to the target type.
	 */
	private static final String REPLACE = """
		old -> new -> all(`tl.model:TLReference`)
		    .filter(r -> $r.get(`tl.model:TLReference#type`) == `TestReferersSupported:Target`)
		    .filter(r -> !$r.get(`tl.model:TLReference#multiple`))
		    .filter(r -> $r.%s())
		    .foreach(r -> $old.referers($r).foreach(u -> $u.set($r, $new)))
		""".formatted(REFERERS_SUPPORTED);

	public void testSupported() throws Exception {
		assertSupported(true, ITEM, PLAIN);
		assertSupported(true, ITEM, MULTI);
		assertSupported(true, TARGET, BACKWARDS);
		assertSupported(true, ITEM, FALLBACK);
		assertSupported(false, ITEM, COMPUTED);
		assertSupported(false, ITEM, FALLBACK_COMPUTED);
	}

	public void testNull() throws Exception {
		assertEquals(Boolean.FALSE, eval(REFERERS_SUPPORTED + "(null)"));
	}

	public void testNotAReference() throws Exception {
		try {
			eval(REFERERS_SUPPORTED + "(`" + ITEM + "#name`)");
			fail("A property is not a reference.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.model.search.expr.I18NConstants.ERROR_NOT_A_REFERENCE__EXPR_VALUE,
				ex.getErrorKey().plain());
		}
	}

	public void testReplace() throws Exception {
		TLObject oldTarget = newObject(TARGET, "old");
		TLObject newTarget = newObject(TARGET, "new");
		TLObject other = newObject(TARGET, "other");

		TLObject plain = newObject(ITEM, "plain");
		TLObject multi = newObject(ITEM, "multi");
		TLObject explicit = newObject(ITEM, "explicit");
		TLObject untouched = newObject(ITEM, "untouched");
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			plain.tUpdateByName(PLAIN, oldTarget);
			multi.tUpdateByName(MULTI, Set.of(oldTarget, other));
			explicit.tUpdateByName(PLAIN, other);
			explicit.tUpdateByName(FALLBACK_STORAGE, oldTarget);
			untouched.tUpdateByName(PLAIN, other);
			tx.commit();
		}

		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			execute(search(REPLACE), oldTarget, newTarget);
			tx.commit();
		}

		assertEquals(newTarget, plain.tValueByName(PLAIN));
		assertEquals("The computed reference follows the replaced value.", newTarget,
			plain.tValueByName(COMPUTED));
		assertEquals("The fallback reference inherits the replaced value.", newTarget,
			plain.tValueByName(FALLBACK));
		assertEquals("A multiple reference is not touched by the example.", Set.of(oldTarget, other),
			Set.copyOf((Collection<?>) multi.tValueByName(MULTI)));
		assertEquals(other, explicit.tValueByName(PLAIN));
		assertEquals("The explicit value of the fallback reference is replaced.", newTarget,
			explicit.tValueByName(FALLBACK));
		assertEquals(other, untouched.tValueByName(PLAIN));
		assertEquals(other, untouched.tValueByName(FALLBACK));
		assertEquals(Set.of(), oldTarget.tReferers(reference(ITEM, PLAIN)));
		assertEquals(Set.of(), oldTarget.tReferers(reference(ITEM, FALLBACK)));
	}

	public void testReferersFailure() throws Exception {
		TLObject target = newObject(TARGET, "target");
		try {
			eval("t -> $t.referers(`" + ITEM + "#" + COMPUTED + "`)", target);
			fail("A computed reference cannot be navigated backwards.");
		} catch (TopLogicException ex) {
			TopLogicException failure = findNoReferers(ex);
			assertNotNull("Unexpected failure: " + ex, failure);
			String message = Resources.getInstance(Locale.ENGLISH).getString(failure.getErrorKey());
			assertTrue("The message names the check in advance: " + message,
				message.contains(REFERERS_SUPPORTED));
		}
	}

	private static TopLogicException findNoReferers(Throwable ex) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			if (cause instanceof TopLogicException tlEx) {
				ResKey key = tlEx.getErrorKey();
				if (key != null && key.plain() == I18NConstants.ERROR_NO_REFERERS_AVAILABLE__REFERENCE) {
					return tlEx;
				}
			}
		}
		return null;
	}

	private void assertSupported(boolean expected, String type, String name) throws Exception {
		TLReference reference = reference(type, name);
		assertEquals(TLModelUtil.qualifiedName(reference), expected, reference.supportsReferers());
		assertEquals(TLModelUtil.qualifiedName(reference), Boolean.valueOf(expected),
			eval("r -> $r." + REFERERS_SUPPORTED + "()", reference));
	}

	private static TLReference reference(String type, String name) {
		return (TLReference) TLModelUtil.findPart(type + "#" + name);
	}

	/**
	 * Adds the test model to the application model.
	 */
	static Test setupModel(Test test) {
		return setupModel(test, TestReferersSupported.class);
	}

	/**
	 * Adds the model that is stored next to the given test class to the application model.
	 */
	static Test setupModel(Test test, Class<?> testClass) {
		return new ThreadContextSetup(test) {
			@Override
			protected void doSetUp() throws Exception {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase()
					.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
					DynamicModelService.extendModel(new AssertProtocol(), ModelService.getApplicationModel(),
						ModelService.getInstance().getFactory(),
						ClassRelativeBinaryContent.withSuffix(testClass, "model.xml"));
					tx.commit();
				}
			}

			@Override
			protected void doTearDown() throws Exception {
				// The model stays in the knowledge base of the test.
			}
		};
	}

	public static Test suite() {
		return KBSetup.getKBTest(TestReferersSupported.class,
			ServiceTestSetup.createStarterFactoryForModules(
				(testCase, suiteName) -> {
					TestSuite suite = new TestSuite(testCase);
					suite.setName(suiteName);
					return setupModel(suite);
				},
				getModules()));
	}
}
