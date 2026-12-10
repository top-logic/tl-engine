/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage.mappings;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.model.util.TLModelTest;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.security.util.Password;
import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.ConcealedValue;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.searching.FullTexts;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.instance.exporter.XMLInstanceExporter;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test for {@link SecretMapping} and the datatype <code>tl.core:Secret</code>.
 *
 * <p>
 * The class <code>Holder</code> of <code>TestSecretMapping.model.xml</code> has a
 * <code>tl.core:Secret</code>, a <code>tl.core:Password</code> and a <code>tl.core:String</code>
 * attribute. Each test stores a distinct text in each of them and checks that the secret and the
 * password show up nowhere, while the string shows up unchanged.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestSecretMapping extends TLModelTest {

	private static final String HOLDER = "testSecretMapping:Holder";

	private static final String SECRET_ATTR = "secret";

	private static final String PASSWORD_ATTR = "password";

	private static final String PLAIN_ATTR = "plain";

	private static final String SECRET_VALUE = "secret-hash-4711";

	private static final String CRYPTED_PASSWORD_VALUE = "crypted-password-0815";

	private static final String PLAIN_VALUE = "plain-text-1234";

	private Revision _preSetUpRevision;

	@Override
	protected TLModel setUpModel() {
		return ModelService.getApplicationModel();
	}

	@Override
	protected TLFactory setUpFactory() {
		return ModelService.getInstance().getFactory();
	}

	@Override
	protected void tearDownModel() {
		// Model changes are reverted in tearDown().
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_preSetUpRevision = HistoryUtils.getSessionRevision();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			extendModel(ClassRelativeBinaryContent.withSuffix(TestSecretMapping.class, "model.xml"));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		KBUtils.revert(kb(), _preSetUpRevision);
		super.tearDown();
	}

	/**
	 * A stored secret reads back as a {@link Secret} holding the same string, which is stored as it
	 * is.
	 */
	public void testRoundTrip() {
		TLObject holder = newHolder();

		Object value = holder.tValueByName(SECRET_ATTR);
		assertTrue("Not a secret: " + value, value instanceof Secret);
		assertEquals(SECRET_VALUE, ((Secret) value).getValue());
		assertEquals(new Secret(SECRET_VALUE), value);
		assertEquals(SECRET_VALUE, holder.tHandle().getAttributeValue(SECRET_ATTR));
	}

	/**
	 * A secret that is removed reads back as no value.
	 */
	public void testClear() {
		TLObject holder = newHolder();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			holder.tUpdateByName(SECRET_ATTR, null);
			tx.commit();
		}
		assertNull(holder.tValueByName(SECRET_ATTR));
	}

	/**
	 * A plain string is no value of a secret attribute.
	 */
	public void testStringRejected() {
		TLObject holder = newHolder();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			holder.tUpdateByName(SECRET_ATTR, SECRET_VALUE);
			fail("A string was accepted as secret.");
		} catch (RuntimeException ex) {
			// Expected.
		}
	}

	/**
	 * The text form and the label of a secret and of a password are
	 * {@link ConcealedValue#CONCEALED_TEXT}, a string is its label.
	 */
	public void testLabel() {
		TLObject holder = newHolder();

		Object secret = holder.tValueByName(SECRET_ATTR);
		assertEquals(ConcealedValue.CONCEALED_TEXT, secret.toString());
		assertEquals(ConcealedValue.CONCEALED_TEXT, MetaLabelProvider.INSTANCE.getLabel(secret));

		Object password = holder.tValueByName(PASSWORD_ATTR);
		assertEquals(ConcealedValue.CONCEALED_TEXT, password.toString());
		assertEquals(ConcealedValue.CONCEALED_TEXT, MetaLabelProvider.INSTANCE.getLabel(password));

		assertEquals(PLAIN_VALUE, MetaLabelProvider.INSTANCE.getLabel(holder.tValueByName(PLAIN_ATTR)));
	}

	/**
	 * In JSON, a secret and a password are {@link ConcealedValue#CONCEALED_TEXT}, a string is its
	 * value.
	 */
	public void testJson() {
		TLObject holder = newHolder();

		assertEquals("\"***\"", JSON.toString(holder.tValueByName(SECRET_ATTR)));
		assertEquals("\"***\"", JSON.toString(holder.tValueByName(PASSWORD_ATTR)));
		assertEquals("\"" + PLAIN_VALUE + "\"", JSON.toString(holder.tValueByName(PLAIN_ATTR)));
	}

	/**
	 * Neither the secret nor the password is part of the full text, the string is.
	 */
	public void testFullText() {
		TLObject holder = newHolder();

		String fullText = FullTexts.getFullText(holder);
		assertFalse(fullText, fullText.contains(SECRET_VALUE));
		assertFalse(fullText, fullText.contains(CRYPTED_PASSWORD_VALUE));
		assertTrue(fullText, fullText.contains(PLAIN_VALUE));
	}

	/**
	 * The instance export contains neither the stored secret nor the stored password, but the
	 * string.
	 */
	public void testInstanceExport() throws IOException {
		TLObject holder = newHolder();

		XMLInstanceExporter exporter = new XMLInstanceExporter();
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		exporter.exportInstances(List.of(holder)).deliverTo(buffer);
		String export = buffer.toString(StandardCharsets.UTF_8);

		assertFalse(export, export.contains(SECRET_VALUE));
		assertFalse(export, export.contains(CRYPTED_PASSWORD_VALUE));
		assertTrue(export, export.contains(PLAIN_VALUE));
	}

	private TLObject newHolder() {
		TLClass type = (TLClass) TLModelUtil.findType(HOLDER);
		TLObject holder;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			holder = getFactory().createObject(type);
			holder.tUpdateByName(SECRET_ATTR, new Secret(SECRET_VALUE));
			holder.tUpdateByName(PASSWORD_ATTR, new Password(CRYPTED_PASSWORD_VALUE));
			holder.tUpdateByName(PLAIN_ATTR, PLAIN_VALUE);
			tx.commit();
		}
		return holder;
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	public static Test suite() {
		Test modelTest = ServiceTestSetup.createSetup(TestSecretMapping.class, ModelService.Module.INSTANCE);
		Test kbTest = KBSetup.getSingleKBTest(modelTest);
		return TestUtils.doNotMerge(kbTest);
	}

}
