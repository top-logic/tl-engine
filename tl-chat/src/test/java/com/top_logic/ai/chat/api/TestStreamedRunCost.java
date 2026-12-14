/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.messages.RunCompletedEvent;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.base.services.CurrencySystem;
import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.currency.Currency;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * The stream of a chat shows what a run cost in the system currency, at the rate the engine keeps
 * for US dollars, although its frames are written by a worker without an interaction.
 */
public class TestStreamedRunCost extends BasicTestCase {

	/** Generous enough for the flush cycle of the stream on a loaded machine. */
	private static final long TIMEOUT_SECONDS = 10;

	/** A patch the stream delivered and the thread that did. */
	private record Delivery(String thread, String patch) {
		// Pure data.
	}

	/** The cost on the completion frame of a run is converted. */
	public void testCompletedRunShowsTheSystemCurrency() throws Exception {
		Currency usd = usd();
		commitFactor(usd, 0.5);
		try {
			Map<String, Object> completed = streamed("run_completed",
				new AgentEvent.RunCompleted("run1", 1, Instant.now(), StopReason.COMPLETE, TokenUsage.EMPTY,
					new Money(3, Money.USD)));

			assertEquals("EUR", completed.get(RunCompletedEvent.CURRENCY__PROP));
			assertEquals(1.5, ((Number) completed.get(RunCompletedEvent.TOTAL_COST__PROP)).doubleValue(), 1e-9);
		} finally {
			commitFactor(usd, 1.0);
		}
	}

	/** The data of the first frame of the given name after the given event was sent. */
	private Map<String, Object> streamed(String frameName, AgentEvent event) throws Exception {
		BlockingQueue<Delivery> deliveries = new LinkedBlockingQueue<>();
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		ChatSSEHandler handler = new ChatSSEHandler(new TaskProgressTracker(), null, registry, "w1",
			registry.getOrCreateQueue("w1"), "t1", Locale.ENGLISH) {
			@Override
			void deliver(String patch) {
				deliveries.add(new Delivery(Thread.currentThread().getName(), patch));
			}
		};
		assertTrue(handler.start());
		try {
			handler.onEvent(event);
			while (true) {
				Delivery delivery = deliveries.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
				assertNotNull("No frame '" + frameName + "' was delivered.", delivery);
				Map<String, Object> data = frameData(delivery.patch(), frameName);
				if (data != null) {
					assertTrue("The frame is written by the stream: " + delivery.thread(),
						delivery.thread().startsWith(ChatThreads.STREAM_THREAD_PREFIX));
					return data;
				}
			}
		} finally {
			handler.stop();
			ChatEventHandlerRegistry.unregister(handler);
		}
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> frameData(String patch, String frameName) throws Exception {
		for (Map<String, Object> frame : (List<Map<String, Object>>) ((Map<String, Object>) JSON.fromString(patch))
			.get("frames")) {
			if (frameName.equals(frame.get("event"))) {
				Object data = frame.get("data");
				return (Map<String, Object>) (data instanceof String text ? JSON.fromString(text) : data);
			}
		}
		return null;
	}

	private static Currency usd() {
		Currency usd = Currency.getCurrencyInstance(Money.USD);
		if (usd != null) {
			return usd;
		}
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			Currency created = Currency.createCurrency(Money.USD, 2000);
			created.setBaseUnit(Currency.getSystemCurrency());
			tx.commit();
			return created;
		}
	}

	private static void commitFactor(Currency currency, double factor) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			currency.setConversionFactor(Double.valueOf(factor));
			tx.commit();
		}
	}

	/** A knowledge base, the currency system and the threads of the stream. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestStreamedRunCost.class),
				CurrencySystem.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}

}
