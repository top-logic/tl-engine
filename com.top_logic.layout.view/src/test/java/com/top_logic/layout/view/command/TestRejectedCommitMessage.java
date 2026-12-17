/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.List;
import java.util.Locale;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RecordingErrorSink;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.providers.ConstraintCheckByExpression;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.I18NConstants;

/**
 * Tests that a commit rejected by a {@link ConstraintCheckByExpression} tells the user which value
 * was rejected, and why.
 */
@SuppressWarnings({ "javadoc", "deprecation" })
public class TestRejectedCommitMessage extends AbstractModelAccessTest {

	private static final String ENTRY = "TestViewRejectedValue:Entry";

	/** Attribute whose constraint reports a plain text. */
	private static final String TEXT = "text";

	/** Attribute whose constraint reports an internationalized message. */
	private static final String CODE = "code";

	private static final ResKey NO_BLANK =
		ResKey.message(ResKey.internalModel("model.TestViewRejectedValue.noBlank"), "a b");

	/** The tests are about the messages, not about the access rights. */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/** A constraint reporting a plain text. */
	public void testTextMessage() throws Exception {
		for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
			executeInLocale(locale, () -> assertMessages(TEXT, "No blank allowed."));
		}
	}

	/** A constraint reporting a message with translations and an argument. */
	public void testResKeyMessage() throws Exception {
		for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
			executeInLocale(locale, () -> assertMessages(CODE, Resources.getInstance().getString(NO_BLANK)));
		}
	}

	/** The message shown in the window lists the reason below the summary. */
	public void testShownInWindow() throws Exception {
		// The language the sink renders in.
		executeInLocale(Locale.ENGLISH, () -> {
			RecordingErrorSink sink = new RecordingErrorSink();
			CommandErrors.show(sink, reject(newEntry(), CODE));

			Resources resources = Resources.getInstance();
			assertEquals(1, sink.shown().size());
			String shown = sink.shown().get(0);
			assertTrue("Starts with the summary: " + shown,
				shown.startsWith("error: " + resources.getString(I18NConstants.CONSTRAINTS_VIOLATED)));
			assertTrue("Ends with the reason: " + shown, shown.endsWith(resources.getString(NO_BLANK)));
		});
	}

	private void assertMessages(String attribute, String reason) {
		TLObject entry = newEntry();
		TopLogicException failure = reject(entry, attribute);

		Resources resources = Resources.getInstance();
		List<String> messages = CommandErrors.messages(failure).stream().map(resources::getString).toList();

		assertEquals("One summary and one detail: " + messages, 2, messages.size());
		assertEquals(resources.getString(I18NConstants.CONSTRAINTS_VIOLATED), messages.get(0));
		String detail = messages.get(1);
		assertTrue("Names the object: " + detail, detail.contains("first"));
		assertTrue("Names the attribute: " + detail,
			detail.toLowerCase(Locale.ROOT).contains(attribute));
		assertTrue("Gives the reason '" + reason + "': " + detail, detail.endsWith(reason));
	}

	private TopLogicException reject(TLObject entry, String attribute) {
		try (Transaction tx = kb().beginTransaction()) {
			entry.tUpdateByName(attribute, "a b");
			tx.commit();
		} catch (TopLogicException ex) {
			assertNull("The rejected value is not stored.", entry.tValueByName(attribute));
			return ex;
		}
		fail("The constraint must reject the value.");
		return null;
	}

	private TLObject newEntry() {
		TLClass type = (TLClass) TLModelUtil.findType(model(), ENTRY);
		try (Transaction tx = kb().beginTransaction()) {
			TLObject result = DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
			result.tUpdateByName(NAME, "first");
			tx.commit();
			return result;
		}
	}

	/**
	 * The test suite, starting the services compiling the scripts of the model and labelling its
	 * objects.
	 */
	public static Test suite() {
		return suiteWith(TestRejectedCommitMessage.class, ResourcesModule.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
