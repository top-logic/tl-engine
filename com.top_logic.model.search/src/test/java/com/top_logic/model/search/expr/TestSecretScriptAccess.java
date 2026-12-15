/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.ThreadContextSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.ConcealedValue;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.util.model.ModelService;

/**
 * Tests that TL-Script reads a <code>tl.core:Secret</code> attribute as a value whose text is
 * {@link ConcealedValue#CONCEALED_TEXT}, never as the stored string.
 */
@SuppressWarnings("javadoc")
public class TestSecretScriptAccess extends AbstractSearchExpressionTest {

	private static final String HOLDER = "testSecretScriptAccess:Holder";

	private static final String SECRET_VALUE = "secret-hash-4711";

	private static final String NAME_VALUE = "plain-name-1234";

	private TLObject newHolder() {
		TLObject holder = newObject(HOLDER, NAME_VALUE);
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			holder.tUpdateByName("secret", new Secret(SECRET_VALUE));
			tx.commit();
		}
		return holder;
	}

	/**
	 * <code>get</code> delivers a {@link Secret}, whose text is
	 * {@link ConcealedValue#CONCEALED_TEXT}.
	 */
	public void testGet() throws Exception {
		Object value = eval("x -> $x.get(`testSecretScriptAccess:Holder#secret`)", newHolder());
		assertTrue("Not a secret: " + value, value instanceof Secret);
		assertEquals(ConcealedValue.CONCEALED_TEXT, value.toString());
	}

	/**
	 * Converting a secret to a string or to JSON in TL-Script delivers
	 * {@link ConcealedValue#CONCEALED_TEXT}, a string attribute its value.
	 */
	public void testText() throws Exception {
		TLObject holder = newHolder();

		assertEquals(ConcealedValue.CONCEALED_TEXT,
			eval("x -> $x.get(`testSecretScriptAccess:Holder#secret`).toString()", holder));
		assertEquals("\"***\"", eval("x -> $x.get(`testSecretScriptAccess:Holder#secret`).toJson()", holder));
		assertEquals("Prefix ***",
			eval("x -> 'Prefix ' + $x.get(`testSecretScriptAccess:Holder#secret`)", holder));

		assertEquals(NAME_VALUE, eval("x -> $x.get(`testSecretScriptAccess:Holder#name`).toString()", holder));
		assertEquals("\"" + NAME_VALUE + "\"",
			eval("x -> $x.get(`testSecretScriptAccess:Holder#name`).toJson()", holder));
	}

	/**
	 * Adds the test model to the application model.
	 */
	private static Test setupModel(Test test) {
		return new ThreadContextSetup(test) {
			@Override
			protected void doSetUp() throws Exception {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase()
					.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
					DynamicModelService.extendModel(new AssertProtocol(), ModelService.getApplicationModel(),
						ModelService.getInstance().getFactory(),
						ClassRelativeBinaryContent.withSuffix(TestSecretScriptAccess.class, "model.xml"));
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
		return KBSetup.getSingleKBTest(TestSecretScriptAccess.class,
			ServiceTestSetup.createStarterFactoryForModules(
				(testCase, suiteName) -> {
					TestSuite suite = new TestSuite(testCase);
					suite.setName(suiteName);
					return setupModel(suite);
				},
				getModules()));
	}

}
