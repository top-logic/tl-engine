/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import com.top_logic.ai.chat.view.AbstractChatFilesTest;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.limits.CapacityConfig;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.core.limits.RunLimits;
import com.top_logic.ai.core.limits.RunLimitsConfig;
import com.top_logic.ai.core.agent.TopLogicSecurityContext;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;

/**
 * A message is not lost when there is no capacity for its run: without a worker nothing is sent and
 * nothing changes, and a message whose waiting run is refused when it wants to start is on record with
 * its files and the refusal.
 */
public class TestRefusedRunKeepsTheMessage extends AbstractChatFilesTest {

	/** Without a worker and a place in the queue, the message, its files and the conversation stay. */
	public void testNoWorker() throws Exception {
		attachCsv("1.csv");
		send("Look");
		attachCsv("2.csv");
		List<Turn> turns = List.copyOf(turns());
		List<String> before = storedIds();
		CountDownLatch release = new CountDownLatch(1);
		RunLimitsConfig noQueue = limits(0);
		noQueue.update(noQueue.descriptor().getProperty(CapacityConfig.CHAT_QUEUE),
			Integer.valueOf(RunLimitSettings.NO_QUEUE));
		try (RunLimitSettings.Overridden oneWorker = RunLimitSettings.override(noQueue)) {
			ChatRunExecutor.resetForTest();
			ChatRunExecutor.submit(() -> await(release));

			assertStatus(ChatControl.STATUS_REJECTED,
				command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Next")));
			assertStatus(ChatControl.STATUS_REJECTED, command(ChatControl.CMD_EDIT_SEND, Map.of(
				ChatControl.ARG_TEXT, "Other", ChatControl.ARG_FROM_TURN, Integer.valueOf(0),
				ChatControl.ARG_KEEP_FILES, List.of())));
			assertStatus(ChatControl.STATUS_REJECTED, command(ChatControl.CMD_REGENERATE, Map.of()));
		} finally {
			release.countDown();
			ChatRunExecutor.resetForTest();
		}

		assertEquals(turns, turns());
		assertEquals(before, storedIds());
		assertEquals(List.of("2.csv"), attached());
		assertFalse(runtime().isBusy());
	}

	/** The account reaches its limit of runs while its message waits. */
	public void testRefusedStart() throws Exception {
		CountDownLatch release = new CountDownLatch(1);
		try (RunLimitSettings.Overridden oneWorker = RunLimitSettings.override(limits(0))) {
			ChatRunExecutor.resetForTest();
			ChatRunExecutor.submit(() -> await(release));
			attachCsv("1.csv");
			assertStatus(ChatControl.STATUS_PROCESSING,
				command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Look")));

			ToolContext other = new ToolContext(TopLogicSecurityContext.forRun(_anna, false),
				ApprovalCallback.AUTO_APPROVE, TransactionScope.NOOP);
			try (RunLimitSettings.Overridden oneRun = RunLimitSettings.override(limits(1));
					RunLimits.Admission running = RunLimits.admit(other)) {
				release.countDown();
				awaitIdle();
			}
		} finally {
			release.countDown();
			ChatRunExecutor.resetForTest();
		}
		assertEquals("The model was not asked.", 0, _requests.size());

		String refusal = answer();
		reload();
		assertEquals(1, turns().size());
		assertEquals(refusal, answer());
		assertEquals(List.of("1.csv"), stored());
		assertEquals(storedIds(), filesOf(0).stream().map(Part.FilePart::fileId).toList());

		run(ChatControl.CMD_REGENERATE, Map.of());
		assertEquals(1, _requests.size());
		assertEquals(List.of("1.csv"), stored());
	}

	/** The text the only turn answers. */
	private String answer() {
		return ((Part.TextPart) turns().get(0).assistantParts().get(0)).text();
	}

	private static RunLimitsConfig limits(int runsPerAccount) {
		RunLimitsConfig config = RunLimitSettings.newConfig();
		config.update(config.descriptor().getProperty(CapacityConfig.CHAT_WORKERS), Integer.valueOf(1));
		config.update(config.descriptor().getProperty(CapacityConfig.CONCURRENT_RUNS_PER_ACCOUNT),
			Integer.valueOf(runsPerAccount));
		return config;
	}

	private static void await(CountDownLatch latch) {
		try {
			assertTrue(latch.await(60, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	/** The suite, on the services a chat request and its run pass through. */
	public static Test suite() {
		return suite(TestRefusedRunKeepsTheMessage.class);
	}
}
