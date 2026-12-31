/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.issues;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;

import junit.framework.Test;

import com.top_logic.ai.demo.SecDemoPersonaTest;
import com.top_logic.ai.feedback.FeedbackService;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.layout.view.form.TextInputControlProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.annotate.ui.MultiLine;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueComment;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.TrackerService;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the {@link DemoTracker} as the configuration of the demo selects it, on the model
 * <code>demo.issues</code>.
 */
public class TestDemoTracker extends SecDemoPersonaTest {

	/** The configured tracker needs neither a server nor a secret. */
	public void testTheDemoReportsWithoutSetup() {
		ResKey problem = FeedbackService.getInstance().problem();

		assertNull("Nothing is missing: " + problem, problem);
		assertInstanceof(issues(), DemoTracker.class);
		assertEquals(DemoTrackerType.PLACE, issues().name());
		assertTrue(issues().acceptsAttachments());
		assertFalse("The issues are objects of this application.", issues().isExternal());
	}

	/** The connectors of the real trackers are there, so that the variables can select one. */
	public void testRealTrackersCanBeSelected() {
		List<String> types = TrackerService.getInstance().getProviderTypeNames();

		assertTrue(types.toString(),
			types.containsAll(List.of("demo", "gitea", "github", "jira-cloud", "jira-datacenter", "trac")));
	}

	/** Issues get consecutive numbers and are found by the words of title and text. */
	public void testCreateAndFind() {
		Issue first = issues().create("The Zebra page is empty", "Opened the page.", List.of("ui"));
		Issue second = issues().create("Another subject", "Mentions the ZEBRA too.", List.of());

		assertEquals(first.number() + 1, second.number());
		assertEquals(IssueState.OPEN, first.state());
		assertEquals(DemoTracker.AUTHOR, first.author());
		assertTrue(first.webUrl(), first.webUrl().endsWith("/view/issues/issue/" + first.number()));
		assertEquals(first, issues().get(first.number()));
		assertEquals("Newest first.", List.of(second, first), issues().search("zebra", null, 1, 50));
		assertEquals(List.of(second), issues().search("zebra", null, 1, 1));
		assertEquals(List.of(first), issues().search("zebra", null, 2, 1));
		assertEquals(List.of(), issues().search("giraffe", null, 1, 50));
		assertEquals(List.of(first.number()),
			issues().list(null, List.of("ui"), 1, 50).stream().map(Issue::number).toList());

		issues().update(first.number(), new IssueChange(null, null, null, IssueState.CLOSED));

		assertEquals(List.of(second), issues().search("zebra", IssueState.OPEN, 1, 50));
		assertEquals("The Zebra page is empty", issues().get(first.number()).title());
	}

	/** An unknown number is refused, not created. */
	public void testUnknownIssue() {
		for (Runnable access : List.<Runnable> of(
			() -> issues().get(9999),
			() -> issues().comment(9999, "text"),
			() -> issues().attach(9999, BinaryDataFactory.createBinaryData(new byte[1], "image/png", "a.png")))) {
			try {
				access.run();
				fail("There is no such issue.");
			} catch (TopLogicException ex) {
				assertContains("9999", ex.getErrorKey().toString());
			}
		}
	}

	/** Comments and files of the same name are kept in the order they came. */
	public void testCommentsAndAttachments() throws Exception {
		int number = issues().create("With files", "Text.", List.of()).number();
		issues().comment(number, "first");
		issues().comment(number, "second");
		String one = attach(number, "one");
		String two = attach(number, "two");

		List<IssueComment> comments = issues().comments(number);
		assertEquals(List.of("first", "second"), comments.stream().map(IssueComment::body).toList());
		assertFalse(comments.get(0).id() == comments.get(1).id());
		assertEquals("screen.png", one);
		assertEquals("2-screen.png", two);

		HistoryUtils.updateSessionRevision();
		List<TLObject> attachments = List.copyOf(children(object(number), "attachments"));
		assertEquals(2, attachments.size());
		BinaryDataSource file = (BinaryDataSource) attachments.get(1).tValueByName("file");
		assertEquals("2-screen.png", file.toData().getName());
		assertEquals("image/png", file.toData().getContentType());
		assertEquals("two", StreamUtilities.readAllFromStream(file.toData(), "utf-8"));
	}

	/** What is sent to the tracker stays there, like at a server, if the caller rolls back. */
	public void testIndependentOfTheCallersTransaction() {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		int number;
		try (Transaction tx = kb.beginTransaction()) {
			number = issues().create("Filed in a transaction", "Text.", List.of()).number();
		}
		assertEquals("Filed in a transaction", issues().get(number).title());
	}

	/** An account that logged in reads the issues with their parts, and nobody changes them. */
	public void testAccess() {
		int number = issues().create("Access", "Text.", List.of()).number();
		issues().comment(number, "comment");
		attach(number, "file");
		HistoryUtils.updateSessionRevision();
		TLObject issue = object(number);
		ModelAccessRights rights = ModelAccessRights.getInstance();
		Person visitor = PersonManager.getManager().getAnonymous();

		for (TLObject part : List.of(issue, children(issue, "comments").iterator().next(),
			children(issue, "attachments").iterator().next())) {
			assertTrue("Reads " + part, rights.isAllowed(account(BEN), part, SimpleBoundCommandGroup.READ));
			assertFalse("A visitor reads " + part, rights.isAllowed(visitor, part, SimpleBoundCommandGroup.READ));
			for (BoundCommandGroup change : List.of(SimpleBoundCommandGroup.WRITE, SimpleBoundCommandGroup.DELETE)) {
				assertFalse(change + " " + part, rights.isAllowed(account(BEN), part, change));
			}
		}
		assertFalse(rights.isAllowedCreate(account(BEN), (TLClass) TLModelUtil.findType(DemoTracker.ISSUE), (TLObject) null));
	}

	/** What users reported is shown with its invisible characters named, and a title with all its lines. */
	public void testReportedTextsShowTheirInvisibleCharacters() {
		TLClass issue = (TLClass) TLModelUtil.findType(DemoTracker.ISSUE);
		TLClass comment = (TLClass) ((TLStructuredTypePart) issue.getPart("comments")).getType();
		for (TLTypePart part : List.of(issue.getPart("title"), issue.getPart("text"), comment.getPart("text"))) {
			TLInputControl input = part.getAnnotation(TLInputControl.class);
			assertNotNull("No control for " + part, input);
			assertTrue("Marks " + part,
				((TextInputControlProvider.Config) input.getImpl()).getMarkInvisible());
		}
		assertEquals(1, issue.getPart("title").getAnnotation(MultiLine.class).getRows());
	}

	private static IssueTracker issues() {
		return FeedbackService.getInstance().issues();
	}

	private static String attach(int number, String content) {
		return issues().attach(number, BinaryDataFactory.createBinaryData(content.getBytes(StandardCharsets.UTF_8),
			"image/png", "screen.png")).name();
	}

	private static TLObject object(int number) {
		return MetaElementUtil
			.getAllInstancesOf((TLClass) TLModelUtil.findType(DemoTracker.ISSUE), TLObject.class).stream()
			.filter(issue -> Integer.valueOf(number).equals(issue.tValueByName("number")))
			.findFirst().orElseThrow();
	}

	@SuppressWarnings("unchecked")
	private static Collection<TLObject> children(TLObject issue, String reference) {
		return (Collection<TLObject>) issue.tValueByName(reference);
	}

	/** The test suite. */
	public static Test suite() {
		return suite(TestDemoTracker.class, FeedbackService.Module.INSTANCE);
	}

}
