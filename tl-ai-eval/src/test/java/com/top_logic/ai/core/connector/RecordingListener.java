/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.connector;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;

/**
 * A test connector: what a {@link ConnectorRun} told it, in order, for the test thread to wait on.
 */
public class RecordingListener implements ConnectorRun.Listener {

	/** How long a test waits for the next call. */
	static final long WAIT_SECONDS = 60;

	/**
	 * The end of a request.
	 *
	 * @param requestId
	 *        The id of the request.
	 * @param state
	 *        How it ended.
	 * @param resolution
	 *        The stored answer, or <code>null</code>.
	 */
	public record Ended(String requestId, InteractionState state, String resolution) {
		// Plain data.
	}

	private final List<Object> _calls = new ArrayList<>();

	private final LinkedBlockingQueue<ConnectorRun.WaitingRequest> _waiting = new LinkedBlockingQueue<>();

	private final LinkedBlockingQueue<Ended> _ended = new LinkedBlockingQueue<>();

	private final StringBuilder _text = new StringBuilder();

	private final CompletableFuture<ConnectorRun.Outcome> _outcome = new CompletableFuture<>();

	@Override
	public synchronized void text(String piece) {
		_text.append(piece);
		_calls.add("text");
	}

	@Override
	public void requestWaiting(ConnectorRun.WaitingRequest request) {
		synchronized (this) {
			_calls.add(request);
		}
		_waiting.add(request);
	}

	@Override
	public void requestEnded(String requestId, InteractionState state, String resolution) {
		Ended ended = new Ended(requestId, state, resolution);
		synchronized (this) {
			_calls.add(ended);
		}
		_ended.add(ended);
	}

	@Override
	public void ended(ConnectorRun.Outcome outcome) {
		synchronized (this) {
			_calls.add(outcome);
		}
		_outcome.complete(outcome);
	}

	/** The next request the run announced. */
	public ConnectorRun.WaitingRequest nextWaiting() throws InterruptedException {
		ConnectorRun.WaitingRequest request = _waiting.poll(WAIT_SECONDS, TimeUnit.SECONDS);
		if (request == null) {
			throw new AssertionError("The run announced no request. Calls so far: " + calls());
		}
		return request;
	}

	/** The next end of a request. */
	public Ended nextEnded() throws InterruptedException {
		Ended ended = _ended.poll(WAIT_SECONDS, TimeUnit.SECONDS);
		if (ended == null) {
			throw new AssertionError("No request ended. Calls so far: " + calls());
		}
		return ended;
	}

	/** The end of the run. */
	public ConnectorRun.Outcome outcome() throws Exception {
		return _outcome.get(WAIT_SECONDS, TimeUnit.SECONDS);
	}

	/** The text pieces so far, joined. */
	public synchronized String text() {
		return _text.toString();
	}

	/** Every call so far, in order: {@code "text"}, the announced requests, their ends, the outcome. */
	public synchronized List<Object> calls() {
		return new ArrayList<>(_calls);
	}
}
