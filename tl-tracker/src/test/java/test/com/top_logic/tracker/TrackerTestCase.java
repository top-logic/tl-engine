/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import test.com.top_logic.basic.credential.FixedSecretSource;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.listener.Listener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.AttachmentException.Reason;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerService;
import com.top_logic.util.error.TopLogicException;

/**
 * Base class for the tests of a module connecting a kind of issue tracker, run with the
 * {@link TrackerService}.
 *
 * <p>
 * It fails a test whose {@link #provider(String, String, String, String) secrets} appear in the log
 * or in an error.
 * </p>
 */
public abstract class TrackerTestCase extends TestCase {

	private final List<String> _secrets = new ArrayList<>();

	private final List<String> _messages = new ArrayList<>();

	private final Listener<LogEntry> _logListener = entry -> {
		Throwable exception = entry.getException().getElse(null);
		record(entry.getMessage() + (exception == null ? "" : ExceptionUtil.printThrowableToString(exception)));
	};

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		Logger.getListenerRegistry().register(_logListener);
	}

	@Override
	protected void tearDown() throws Exception {
		Logger.getListenerRegistry().unregister(_logListener);
		synchronized (_messages) {
			for (String message : _messages) {
				for (String secret : _secrets) {
					assertFalse("A secret is told.", message.contains(secret));
				}
			}
		}
		super.tearDown();
	}

	private void record(String message) {
		synchronized (_messages) {
			_messages.add(message);
		}
	}

	/**
	 * The provider of a connection of the configured type of the given name.
	 */
	protected final TrackerProvider provider(String type, String url, String user, String secret) {
		return provider(type, url, user, secret, null);
	}

	/**
	 * The provider of a connection of the configured type of the given name with the given client TLS.
	 */
	protected final TrackerProvider provider(String type, String url, String user, String secret, ClientTLS tls) {
		addSecret(secret);
		return TrackerService.getInstance().createProvider(type, url, user, FixedSecretSource.config(secret), tls);
	}

	/**
	 * Adds a text that must not appear in the log or in an error.
	 */
	protected final void addSecret(String secret) {
		_secrets.add(secret);
	}

	/**
	 * Checks that the given call fails with the given error.
	 */
	protected final void assertRefused(ResKey expected, Runnable call) {
		assertEquals(expected, refusal(call).getErrorKey());
	}

	/**
	 * Checks that the given call fails with the message of the given key, whatever its arguments are.
	 *
	 * @param expected
	 *        The {@link ResKey#getKey() name} of the key.
	 */
	protected final void assertRefusedWith(String expected, Runnable call) {
		assertEquals(expected, refusal(call).getErrorKey().plain().getKey());
	}

	/**
	 * Checks that the tracker refuses the given file for the given reason.
	 *
	 * @return The error.
	 */
	protected final AttachmentException assertAttachmentRefused(Reason expected, IssueTracker tracker, int number,
			BinaryData file) {
		AttachmentException error = (AttachmentException) refusal(() -> tracker.attach(number, file));
		assertEquals(expected, error.getReason());
		return error;
	}

	private TopLogicException refusal(Runnable call) {
		try {
			call.run();
		} catch (TopLogicException ex) {
			record(ExceptionUtil.printThrowableToString(ex) + ex.getErrorKey());
			return ex;
		}
		throw new AssertionError("Expected an error.");
	}

	/**
	 * The numbers of the given issues.
	 */
	protected static List<Integer> numbers(List<Issue> issues) {
		return issues.stream().map(issue -> Integer.valueOf(issue.number())).toList();
	}

	/**
	 * A text file.
	 */
	protected static BinaryData file(String name, String content) {
		return BinaryDataFactory.createBinaryData(content.getBytes(StandardCharsets.UTF_8), "text/plain", name);
	}

}
