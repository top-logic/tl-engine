/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.io.IOException;
import java.util.List;

import junit.framework.TestCase;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.layout.react.servlet.FakeAsyncRequest;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.layout.react.servlet.SSEServlet.StreamEndListener;
import com.top_logic.layout.servlet.AsyncRequestListener;

/**
 * Tests that a failed asynchronous request is completed by its {@link AsyncRequestListener}, and
 * that only a failure other than the loss of the connection is logged as an error.
 */
public class TestAsyncRequestListener extends TestCase {

	private static final String REQUEST = "Test request";

	private AssertNoErrorLogListener _log;

	private SSEUpdateQueue _queue;

	private FakeAsyncRequest _request;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_request = new FakeAsyncRequest();
		_log = new AssertNoErrorLogListener();
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		_queue.shutdown();
		super.tearDown();
	}

	/**
	 * A stream whose client closed the connection is completed and dropped by its queue without an
	 * error in the log, and the client can connect again.
	 */
	public void testLostConnectionEndsStreamSilently() throws Exception {
		connectStream();

		_request.fail(new IOException("Broken pipe"));

		assertCompleted();
		_log.assertNoErrorLogged("The client closed the connection.");
		assertClientGone();

		assertTrue(_queue.setConnection(new FakeAsyncRequest().context()));
		assertTrue("The client is back.", _queue.hasClient(System.currentTimeMillis()));
	}

	/**
	 * A stream that fails for another reason is completed and dropped as well, and its failure is
	 * logged as an error.
	 */
	public void testOtherFailureOfStreamIsLogged() throws Exception {
		connectStream();
		RuntimeException failure = new RuntimeException("Test failure");

		_request.fail(failure);

		assertCompleted();
		assertClientGone();
		assertLogged(failure);
	}

	/**
	 * A failure the container gives no reason for is logged as an error.
	 */
	public void testFailureWithoutReasonIsLogged() throws Exception {
		listen();

		_request.fail(null);

		assertCompleted();
		assertEquals(1, _log.getAndClearLogEntries().size());
	}

	/**
	 * The failure of a request that is already completed is no error.
	 */
	public void testCompletedRequest() throws Exception {
		listen();
		_request.context().complete();

		_request.fail(new IOException("Connection reset by peer"));

		_log.assertNoErrorLogged("The request was completed before.");
	}

	/**
	 * A request is completed and its failure logged, although releasing what is bound to it fails.
	 */
	public void testFailingReleaseDoesNotKeepRequestOpen() throws Exception {
		RuntimeException releaseFailure = new RuntimeException("Release failure");
		RuntimeException failure = new RuntimeException("Test failure");
		_request.context().addListener(new AsyncRequestListener(_request.context(), REQUEST) {
			@Override
			protected void requestEnded() {
				throw releaseFailure;
			}
		});

		_request.fail(failure);

		assertCompleted();
		assertLogged(releaseFailure, failure);
	}

	private void connectStream() {
		assertTrue(_queue.setConnection(_request.context()));
		_request.context().addListener(new StreamEndListener(_queue, _request.context()));
	}

	private void listen() {
		_request.context().addListener(new AsyncRequestListener(_request.context(), REQUEST));
	}

	private void assertCompleted() throws InterruptedException {
		assertTrue("The request must be completed by its listener.", _request.done(0));
	}

	private void assertClientGone() {
		long now = System.currentTimeMillis();
		assertFalse(_queue.hasClient(now));
		assertTrue(_queue.clientGoneSince(now) > 0);
	}

	private void assertLogged(Throwable... failures) {
		List<Throwable> logged =
			_log.getAndClearLogEntries().stream().map(LogEntry::getException).map(ex -> ex.get()).toList();
		assertEquals(List.of(failures), logged);
	}

}
