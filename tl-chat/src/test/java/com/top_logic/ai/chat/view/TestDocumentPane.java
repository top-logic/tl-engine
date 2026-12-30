/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.document.DocumentContent;
import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.chat.view.document.SourceWritableRule;
import com.top_logic.ai.chat.view.document.DocumentViewControl;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * The presentation pane shows a {@link GeneratedDocument} in the document view, and any other object
 * in its form.
 */
public class TestDocumentPane extends BasicTestCase {

	private static Person owner;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("pane-document-owner");
		}
		TLContext.getContext().setPerson(owner);
	}

	/** A document is shown as a document, its conversation as a form. */
	public void testTheDocumentViewIsChosenByTheType() {
		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "Plan");
		// The store writes on its own thread: this thread sees the session only after catching up.
		HistoryUtils.updateSessionRevision();
		GeneratedDocument document;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			document = GeneratedDocument.create(session, "Plan", DocumentKind.markdownClassifier(),
				DocumentContent.text("# Plan\n\n- [ ] start"));
			tx.commit();
		}
		assertEquals("document", shownAs(document));
		assertEquals("form", shownAs(session));
	}

	/**
	 * The edit mode is offered for the text source of a document, not for the script of a file and
	 * not for an object that is no document.
	 */
	public void testOnlyATextSourceIsEdited() {
		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "Edit");
		HistoryUtils.updateSessionRevision();
		GeneratedDocument text;
		GeneratedDocument script;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			text = GeneratedDocument.create(session, "Text", DocumentKind.markdownClassifier(),
				DocumentContent.text("# Text"));
			script = GeneratedDocument.create(session, "Deck", DocumentKind.scriptClassifier(),
				new DocumentContent("pptDeck()",
					BinaryDataFactory.createBinaryData(new byte[] { 1 }, "application/octet-stream", "deck.pptx")));
			tx.commit();
		}
		SourceWritableRule rule = new SourceWritableRule(null, null);
		assertEquals(ExecutableState.EXECUTABLE, rule.isExecutable(text));
		assertEquals(ExecutableState.NOT_EXEC_HIDDEN, rule.isExecutable(script));
		assertEquals(ExecutableState.NOT_EXEC_HIDDEN, rule.isExecutable(session));
	}

	/**
	 * A document leaves the pane when another conversation is opened, and stays while its own is
	 * open.
	 */
	public void testADocumentBelongsToItsConversation() {
		AgentSession own = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "Own");
		AgentSession other = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "Other");
		HistoryUtils.updateSessionRevision();
		GeneratedDocument document;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			document = GeneratedDocument.create(own, "Notes", DocumentKind.markdownClassifier(),
				DocumentContent.text("# Notes"));
			tx.commit();
		}
		assertFalse(ChatConversationControl.isPartOfOtherSession(document, own));
		assertTrue(ChatConversationControl.isPartOfOtherSession(document, other));
		assertTrue("a new chat", ChatConversationControl.isPartOfOtherSession(document, null));
		assertFalse("not a part of a conversation", ChatConversationControl.isPartOfOtherSession(owner, other));
	}

	/**
	 * While the page of a document view is covered, another document builds nothing; its view is built
	 * when the page is displayed again. The document shown before keeps its view.
	 */
	public void testAnotherDocumentWhileCovered() {
		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "Covered");
		HistoryUtils.updateSessionRevision();
		GeneratedDocument first;
		GeneratedDocument second;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			first = GeneratedDocument.create(session, "First", DocumentKind.markdownClassifier(),
				DocumentContent.text("# First"));
			second = GeneratedDocument.create(session, "Second", DocumentKind.markdownClassifier(),
				DocumentContent.text("# Second"));
			tx.commit();
		}
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "documentWindow";
		ViewChannel input = new DefaultViewChannel("document");
		input.set(first);
		DocumentViewControl view = new DocumentViewControl(new DefaultViewContext(
			new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry)), input);
		try {
			view.attach();
			ReactControl content = view.visibleChildren().get(0);

			view.detach();
			view.attach();
			assertSame(content, view.visibleChildren().get(0));

			view.detach();
			input.set(second);
			assertTrue(content.isDisposed());
			assertEquals("Nothing is built while the page is covered.", List.of(), view.visibleChildren());

			view.attach();
			assertEquals(1, view.visibleChildren().size());
			assertTrue(view.visibleChildren().get(0).isAttached());

			view.detach();
			input.set(null);
			view.attach();
			assertEquals(List.of(), view.visibleChildren());
		} finally {
			view.cleanupTree();
		}
	}

	private static Object shownAs(TLObject object) {
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "paneWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPane pane = new PresentationPane(new DefaultViewContext(react), input,
			new ReactControl(react, null, "TLTest"), () -> {
				// Nothing to tell a browser.
			});
		try {
			input.set(object);
			List<Map<String, Object>> steps = pane.state();
			assertEquals("the pane built a step rather than swallowing a failure", 1, steps.size());
			return steps.get(0).get("kind");
		} finally {
			pane.dispose();
		}
	}

	/** The model and what the pane's views are built with. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestDocumentPane.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE));
	}
}
