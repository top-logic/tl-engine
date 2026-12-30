/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.citation;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.KBTestUtils;
import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.ArchivedPage;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.event.CommitChecker;
import com.top_logic.util.model.ModelService;

/**
 * Tests how the {@link PageArchive} finds and deletes the stored copies.
 */
public class TestPageArchive extends BasicTestCase {

	private static final Instant CUTOFF = Instant.parse("2026-03-01T12:00:00Z");

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		deleteAll();
	}

	@Override
	protected void tearDown() throws Exception {
		deleteAll();
		super.tearDown();
	}

	/** Only the copies read before the limit are deleted, and the others are not even loaded. */
	public void testPurgeLoadsOnlyExpiredPages() throws Exception {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		page("old", CUTOFF.minus(Duration.ofDays(400)));
		page("just-expired", CUTOFF.minusMillis(1));
		List<ObjectKey> kept = List.of(
			page("at-the-limit", CUTOFF),
			page("fresh", CUTOFF.plus(Duration.ofDays(1))),
			page("fresher", CUTOFF.plus(Duration.ofDays(2))));
		KBTestUtils.removeFromCache(kb, kept);

		assertEquals(2, PageArchive.getInstance().purgeOlderThan(CUTOFF));

		assertEquals(List.of(), kept.stream().filter(page -> KBTestUtils.isLoaded(kb, page)).toList());
		HistoryUtils.updateSessionRevision();
		assertTrue(PageArchive.find("old").isEmpty());
		assertTrue(PageArchive.find("just-expired").isEmpty());
		assertTrue(PageArchive.find("at-the-limit").isPresent());
		assertEquals(3, pages().size());
		assertEquals("Nothing is left to delete.", 0, PageArchive.getInstance().purgeOlderThan(CUTOFF));
	}

	/** A copy that cannot be deleted is kept, and the others are deleted nevertheless. */
	public void testAFailureDoesNotStopThePurge() throws Exception {
		ObjectKey refused = page("refused", CUTOFF.minus(Duration.ofDays(2)));
		page("first", CUTOFF.minus(Duration.ofDays(3)));
		page("last", CUTOFF.minus(Duration.ofDays(1)));
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		CommitChecker veto = event -> {
			if (event.getDeletedObjectKeys().contains(refused)) {
				throw new IllegalStateException("Refused by the test.");
			}
		};
		kb.addCommitChecker(veto);
		try {
			assertEquals(2, purgeAsTheScheduler());
		} finally {
			kb.removeCommitChecker(veto);
		}

		assertEquals(List.of("refused"), handles());
	}

	/** A copy that somebody else deleted since the search is skipped. */
	public void testACopyDeletedSinceTheSearch() throws Exception {
		page("first", CUTOFF.minus(Duration.ofDays(2)));
		page("second", CUTOFF.minus(Duration.ofDays(1)));
		ArchivedPage deleted = PageArchive.find("first").get();
		inOtherThread(() -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				PageArchive.find("first").get().tDelete();
				tx.commit();
			}
			return null;
		});
		assertTrue("The search of this thread still finds the copy.", deleted.tValid());

		assertEquals(1, PageArchive.getInstance().purgeOlderThan(CUTOFF));
		HistoryUtils.updateSessionRevision();

		assertEquals(List.of(), handles());
	}

	/** Purges on a thread without a context, as the scheduler does. */
	private static int purgeAsTheScheduler() throws Exception {
		int result = onThreadWithoutContext(() -> PageArchive.getInstance().purgeOlderThan(CUTOFF)).intValue();
		HistoryUtils.updateSessionRevision();
		return result;
	}

	private static <T> T inOtherThread(Callable<T> job) {
		return onThreadWithoutContext(() -> ThreadContext.inSystemContext(TestPageArchive.class, () -> {
			try {
				return job.call();
			} catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		}));
	}

	private static <T> T onThreadWithoutContext(Callable<T> job) {
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			return executor.submit(job).get();
		} catch (InterruptedException | ExecutionException ex) {
			throw new IllegalStateException(ex);
		} finally {
			executor.shutdown();
		}
	}

	private static List<String> handles() {
		return pages().stream().map(ArchivedPage::getHandle).toList();
	}

	/** A copy is looked up by its handle, which has an index. */
	public void testHandleHasAnIndex() throws Exception {
		MOClass table = (MOClass) PersistencyLayer.getKnowledgeBase().getMORepository()
			.getMetaObject(TlAiExecutionFactory.KO_NAME_ARCHIVED_PAGE);
		assertTrue(table.getIndexes().stream().anyMatch(
			index -> ArchivedPage.HANDLE_ATTR.equals(index.getAttributes().get(0).getName())));
	}

	private static ObjectKey page(String handle, Instant fetchedAt) throws Exception {
		ArchivedPage result;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			result = TlAiExecutionFactory.getInstance().createArchivedPage();
			result.setHandle(handle);
			result.setUrl("https://example.com/" + handle);
			result.setTitle(handle);
			result.setFetchedAt(Date.from(fetchedAt));
			result.setContentHash(handle);
			result.setContent(BinaryDataFactory.createBinaryData(handle.getBytes(StandardCharsets.UTF_8),
				"text/markdown", "page.md"));
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		return result.tId();
	}

	private static List<ArchivedPage> pages() {
		return MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getArchivedPageType(), ArchivedPage.class);
	}

	private static void deleteAll() {
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			KBUtils.deleteAll(pages());
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
	}


	/**
	 * The suite, against a knowledge base with the model.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestPageArchive.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				PageArchive.Module.INSTANCE));
	}
}
