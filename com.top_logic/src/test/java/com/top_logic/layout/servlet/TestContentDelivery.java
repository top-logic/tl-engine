/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.servlet;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

import jakarta.servlet.http.HttpServletResponse;

import junit.framework.TestCase;

import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.form.control.DeliverContentHandler;

/**
 * Test of {@link ContentDelivery} and of {@link DeliverContentHandler} sending its content with it.
 */
public class TestContentDelivery extends TestCase {

	private static final byte[] CONTENT = { 1, 2, 3 };

	private static final String CONNECTION_LOST = "Connection reset by peer";

	/**
	 * Way of sending a content to a response.
	 */
	public interface Delivery {
		/** Sends the given content to the given response. */
		void send(HttpServletResponse response, BinaryDataSource data) throws Exception;
	}

	/**
	 * A content sent completely completes the response.
	 */
	public void testCompleteContent() throws Exception {
		RecordingResponse recorder = new RecordingResponse();

		ContentDelivery.sendContent(recorder.response(), BinaryDataFactory.createBinaryData(CONTENT));

		assertTrue(Arrays.equals(CONTENT, recorder.body()));
		assertTrue(recorder.isCompleted());
	}

	/**
	 * A content that fails on the way does not complete the response.
	 */
	public void testFailingContent() throws Exception {
		checkFailingContent(ContentDelivery::sendContent);
	}

	/**
	 * A client that has gone is reported as it is, so that it is not logged as an error.
	 */
	public void testClientGone() {
		IOException clientGone = new IOException(CONNECTION_LOST);
		RecordingResponse recorder = new RecordingResponse();
		recorder.failWith(clientGone);
		try {
			ContentDelivery.sendContent(recorder.response(), BinaryDataFactory.createBinaryData(CONTENT));
		} catch (IOException ex) {
			assertSame(clientGone, ex);
			return;
		}
		fail("Failure expected.");
	}

	/**
	 * {@link DeliverContentHandler} announces the size of the content only if it is known.
	 */
	public void testHandlerContentLength() throws Exception {
		assertEquals("3", contentLength(3));
		assertEquals("0", contentLength(0));
		assertEquals("5000000000", contentLength(5000000000L));
		assertNull(contentLength(-1));
	}

	private static String contentLength(long size) throws IOException {
		RecordingResponse recorder = new RecordingResponse();
		DeliverContentHandler.deliverContent(context(recorder.response()), new TestingSource(size, null, false));
		assertTrue(recorder.isCompleted());
		return recorder.header(RecordingResponse.CONTENT_LENGTH);
	}

	/**
	 * {@link DeliverContentHandler} does not complete the response of a failing content.
	 */
	public void testHandlerFailingContent() throws Exception {
		checkFailingContent((response, data) -> DeliverContentHandler.deliverContent(context(response), data));
	}

	/**
	 * Context of a request answered with the given response.
	 */
	public static DisplayContext context(HttpServletResponse response) {
		return new DummyDisplayContext() {
			@Override
			public HttpServletResponse asResponse() {
				return response;
			}
		};
	}

	/**
	 * Checks that a content that fails on the way does not complete the response - not even if the
	 * source closes its stream before it fails - and that the failure reaches the servlet container.
	 */
	public static void checkFailingContent(Delivery delivery) throws Exception {
		for (boolean closing : new boolean[] { false, true }) {
			checkFailure(delivery, new IOException(CONNECTION_LOST), closing);
			checkFailure(delivery, new IllegalStateException("Broken export."), closing);
		}
	}

	private static void checkFailure(Delivery delivery, Exception failure, boolean closing) throws Exception {
		RecordingResponse recorder = new RecordingResponse();
		try {
			delivery.send(recorder.response(), new TestingSource(-1, failure, closing));
		} catch (RuntimeException ex) {
			assertSame(failure, failure instanceof IOException ? ex.getCause() : ex);
			assertTrue(Arrays.equals(CONTENT, recorder.body()));
			assertFalse("A truncated response must not be completed.", recorder.isCompleted());
			return;
		}
		fail("The failure must reach the servlet container.");
	}

	/**
	 * Source writing {@link TestContentDelivery#CONTENT} before it fails.
	 */
	private static class TestingSource implements BinaryDataSource {

		private final long _size;

		private final Exception _failure;

		private final boolean _closing;

		/**
		 * Creates a {@link TestingSource}.
		 *
		 * @param size
		 *        The announced size.
		 * @param failure
		 *        What the source fails with, {@code null} to deliver the content successfully.
		 * @param closing
		 *        Whether the source closes the stream before it fails.
		 */
		TestingSource(long size, Exception failure, boolean closing) {
			_size = size;
			_failure = failure;
			_closing = closing;
		}

		@Override
		public String getName() {
			return "test.bin";
		}

		@Override
		public long getSize() {
			return _size;
		}

		@Override
		public String getContentType() {
			return CONTENT_TYPE_OCTET_STREAM;
		}

		@Override
		public void deliverTo(OutputStream out) throws IOException {
			out.write(CONTENT);
			if (_closing) {
				out.close();
			}
			if (_failure instanceof IOException) {
				throw (IOException) _failure;
			}
			if (_failure != null) {
				throw (RuntimeException) _failure;
			}
		}
	}

}
