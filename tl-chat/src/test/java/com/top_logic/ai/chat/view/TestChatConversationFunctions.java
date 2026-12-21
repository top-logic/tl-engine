/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.Collection;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.chat.view.ChatConversationElement.Config;
import com.top_logic.ai.chat.view.ChatConversationElement.Functions;
import com.top_logic.ai.chat.view.ChatConversationElement.Mention;
import com.top_logic.ai.chat.view.ChatConversationElement.Selection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.layout.LabelProvider;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the functions of a {@code <chat-conversation>}: {@link Config#getWritable() writable},
 * {@link Config#getSubjectFactory() subject-factory}, the {@link Selection#getLabel() label} of the
 * selection and the {@link Mention#getRows() rows}, {@link Mention#getLabel() label} and
 * {@link Mention#getText() text} of a mention - reading them in the forms the views write, writing
 * them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestChatConversationFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "chat-conversation";

	private static final String WRITABLE_SCRIPT =
		"session -> subject -> $session == null or $subject.get(`tl.accounts:Person#name`) == \"root\"";

	private static final String FACTORY_SCRIPT =
		"text -> attachments -> ifElse($attachments.size() == 1, $text, null)";

	private static final String SELECTION_LABEL_SCRIPT = "e -> \"Account \" + $e.get(`tl.accounts:Person#name`)";

	private static final String ROWS_SCRIPT = "all(`tl.accounts:Person`)";

	private static final String MENTION_LABEL_SCRIPT = "o -> $o.label()";

	private static final String MENTION_TEXT_SCRIPT = "o -> $o.label() + \" (\" + $o.type().label() + \")\"";

	/**
	 * {@link Config.Writable} configured by its class name.
	 */
	public static class NeverWritable implements Config.Writable {
		@Override
		public boolean writable(TLObject session, TLObject subject) {
			return false;
		}
	}

	/**
	 * {@link Config.SubjectFactory} configured by its class name.
	 */
	public static class RootFactory implements Config.SubjectFactory {
		@Override
		public Object create(String text, List<BinaryData> attachments) {
			return root();
		}
	}

	/**
	 * {@link Mention.Rows} configured by its class name.
	 */
	public static class RootRows implements Mention.Rows {
		@Override
		public Collection<?> rows() {
			return List.of(root());
		}
	}

	/**
	 * {@link LabelProvider} configured by its class name.
	 */
	public static class Fixed implements LabelProvider {
		@Override
		public String getLabel(Object object) {
			return "fixed";
		}
	}

	/**
	 * Class that does not implement a function interface.
	 */
	public static class NoFunction {
		// Not a function.
	}

	/**
	 * The attribute form of {@code writable}, as {@code TestChatReadAccess} writes it: a function of
	 * the session and its subject.
	 */
	public void testWritable() throws ConfigurationException {
		Config.Writable writable =
			instance(readConversation(attribute(Config.WRITABLE, WRITABLE_SCRIPT), "").getWritable());
		assertTrue("A new conversation.", writable.writable(null, null));
		assertTrue(writable.writable(root(), root()));
		assertFalse("A session without subject.", writable.writable(root(), null));
		assertFalse(instance(readConversation(attribute(Config.WRITABLE, "s -> subject -> false"), "").getWritable())
			.writable(root(), root()));
	}

	/**
	 * A function of the session alone gets the subject as a further argument, which it ignores.
	 */
	public void testWritableOfTheSessionAlone() throws ConfigurationException {
		Config.Writable writable =
			instance(readConversation(attribute(Config.WRITABLE, "s -> $s != null"), "").getWritable());
		assertTrue(writable.writable(root(), root()));
		assertFalse(writable.writable(null, root()));
	}

	public void testSubjectFactory() throws ConfigurationException {
		Config.SubjectFactory factory =
			instance(readConversation(attribute(Config.SUBJECT_FACTORY, FACTORY_SCRIPT), "").getSubjectFactory());
		BinaryData file = BinaryDataFactory.createBinaryData(new byte[] { 1 }, "application/pdf", "a.pdf");
		assertEquals("Task", factory.create("Task", List.of(file)));
		assertNull(factory.create("Task", List.of()));
	}

	/** The element form of the shipped views. */
	public void testSelectionLabel() throws ConfigurationException {
		Config config = readConversation("", selection(SELECTION_LABEL_SCRIPT));
		assertEquals("Account root", instance(config.getSelection().getLabel()).getLabel(root()));
		assertNull(instance(readConversation("", "<selection channel='picked'/>").getSelection().getLabel()));
	}

	/** The element form of the {@code <mention>} of {@code tl-ai-demo}'s chat page. */
	public void testMention() throws ConfigurationException {
		Mention mention = readConversation("", mention(true)).getMention();
		assertTrue(instance(mention.getRows()).rows().contains(root()));
		String label = instance(mention.getLabel()).getLabel(root());
		assertFalse(label.isEmpty());
		assertTrue(instance(mention.getText()).getLabel(root()).startsWith(label + " ("));
	}

	public void testFunctionsOfTheElement() throws ConfigurationException {
		Config config = readConversation(attribute(Config.WRITABLE, WRITABLE_SCRIPT),
			selection(SELECTION_LABEL_SCRIPT) + mention(true));
		Functions functions = Functions.instantiate(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		assertTrue(functions.writable().writable(root(), root()));
		assertNull(functions.subjectFactory());
		assertEquals("Account root", functions.selectionLabel().getLabel(root()));
		assertTrue(functions.mentionRows().rows().contains(root()));
		assertNotNull(functions.mentionLabel());
		assertNotNull(functions.mentionText());

		Functions none = Functions.instantiate(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			readConversation("", ""));
		assertNull(none.writable());
		assertNull(none.selectionLabel());
		assertNull(none.mentionRows());
		assertNull(none.mentionLabel());
		assertNull(none.mentionText());
	}

	public void testMentionWithoutLabelAndText() throws ConfigurationException {
		Mention mention = readConversation("", mention(false)).getMention();
		assertNotNull(instance(mention.getRows()));
		assertNull(instance(mention.getLabel()));
		assertNull(instance(mention.getText()));
	}

	public void testRoundTrip() throws Exception {
		Config config = readConversation(
			attribute(Config.WRITABLE, WRITABLE_SCRIPT) + attribute(Config.SUBJECT_FACTORY, FACTORY_SCRIPT)
				+ attribute(Config.SUBJECT_TYPE, "tl.accounts:Person"),
			selection(SELECTION_LABEL_SCRIPT) + mention(true));
		String xml = toXML(TAG, Config.class, config);
		for (String script : List.of(WRITABLE_SCRIPT, FACTORY_SCRIPT, SELECTION_LABEL_SCRIPT, ROWS_SCRIPT,
			MENTION_LABEL_SCRIPT, MENTION_TEXT_SCRIPT)) {
			assertContainsScript(xml, script);
		}
		assertEquals(config, read(TAG, Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		Config config = readConversation(
			attribute(Config.WRITABLE, NeverWritable.class.getName())
				+ attribute(Config.SUBJECT_FACTORY, RootFactory.class.getName())
				+ attribute(Config.SUBJECT_TYPE, "tl.accounts:Person"),
			"<selection channel='picked' label='" + Fixed.class.getName() + "'/>"
				+ "<mention rows='" + RootRows.class.getName() + "' label='" + Fixed.class.getName()
				+ "' text='" + Fixed.class.getName() + "'/>");
		Config copy = read(TAG, Config.class, toXML(TAG, Config.class, config));
		for (Config c : List.of(config, copy)) {
			assertFalse(instance(c.getWritable()).writable(root(), root()));
			assertEquals(root(), instance(c.getSubjectFactory()).create("x", List.of()));
			assertEquals("fixed", instance(c.getSelection().getLabel()).getLabel(root()));
			assertEquals(List.of(root()), instance(c.getMention().getRows()).rows());
			assertEquals("fixed", instance(c.getMention().getLabel()).getLabel(root()));
			assertEquals("fixed", instance(c.getMention().getText()).getLabel(root()));
		}
	}

	public void testNonImplementingClass() {
		String className = NoFunction.class.getName();
		try {
			readConversation(attribute(Config.WRITABLE, className), "");
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readConversation("", "<mention><rows>all(</rows></mention>");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static Config readConversation(String attributes, String content) throws ConfigurationException {
		return read(TAG, Config.class, "<" + TAG + attribute(Config.INPUT, "chatSession") + attributes + ">" + content + "</" + TAG + ">");
	}

	private static String selection(String label) {
		return "<selection channel='picked' name='Picked'>" + element(Selection.LABEL, label) + "</selection>";
	}

	private static String mention(boolean withLabelAndText) {
		return "<mention observed-types='tl.accounts:Person'>" + element(Mention.ROWS, ROWS_SCRIPT)
			+ (withLabelAndText
				? element(Mention.LABEL, MENTION_LABEL_SCRIPT) + element(Mention.TEXT, MENTION_TEXT_SCRIPT)
				: "")
			+ "</mention>";
	}

	private static String element(String name, String script) {
		return "<" + name + "><![CDATA[" + script + "]]></" + name + ">";
	}

	/**
	 * The {@link Test} suite of this test case.
	 *
	 * <p>
	 * The functions do not depend on the database, so the default one is enough; the inherited
	 * suite would repeat the test for every configured database.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestChatConversationFunctions.class, getModules()));
	}

}
