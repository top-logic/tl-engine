/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.io.binary;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;

import jakarta.servlet.ServletContext;

import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.io.ShieldedOutputStream;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContextManager;

/**
 * Utility to provide data written by an algorithm encapsulated in a {@link BinaryDataSource} to an
 * {@link OutputStream} for reading it back through an {@link InputStream}.
 * 
 * @see BinaryDataSource#deliverTo(OutputStream)
 * @see #convert(BinaryDataSource)
 */
public class StreamIOConverter {

	/**
	 * Provides output from the given source as {@link InputStream} by using a separate
	 * {@link Thread} from the {@link SchedulerService}.
	 * 
	 * <p>
	 * If the calling thread has an {@link InteractionContext}, the producer runs in an interaction
	 * of its own with the same {@link SubSessionContext} and {@link ServletContext}, but without
	 * request and response: The calling request may be answered before the producer thread
	 * starts, which makes the request, the response and the calling interaction unusable.
	 * </p>
	 * 
	 * <p>
	 * A source that fails - with any kind of exception - does not end the stream regularly: After
	 * the content produced so far, reading fails with an {@link IOException} that has the failure as
	 * {@link Throwable#getCause() cause}. A reader that is not interested in the rest of the content
	 * {@link InputStream#close() closes} the stream, which makes the source fail with its next write.
	 * A write that is waiting for the reader fails immediately.
	 * </p>
	 */
	public static InputStream convert(BinaryDataSource source) throws IOException {
		InteractionContext interaction = ThreadContextManager.getInteraction();
		SubSessionContext subSession;
		ServletContext servletContext;
		if (interaction != null) {
			subSession = interaction.getSubSessionContext();
			servletContext = interaction.asServletContext();
		} else {
			subSession = null;
			servletContext = null;
		}
		boolean withContext = interaction != null;

		PipedInputStream pipe = new PipedInputStream();
		ReaderEnd in = new ReaderEnd(pipe, source.getName());
		PipedOutputStream out = new PipedOutputStream(pipe);
		SchedulerService.getInstance().execute(() -> produce(withContext, subSession, servletContext, source, out, in));
		return in;
	}

	/**
	 * Produces data that can be read on the {@link InputStream} end.
	 * 
	 * @param withContext
	 *        Whether to run the production in an {@link InteractionContext} with the given
	 *        sub-session and servlet context.
	 * @param in
	 *        The end of the pipe the content is read from, which is informed about a failure.
	 */
	private static void produce(boolean withContext, SubSessionContext subSession, ServletContext servletContext,
			BinaryDataSource source, OutputStream out, ReaderEnd in) {
		boolean contextSetup = false;
		// A source that closes its stream and fails afterwards must not end the content before its
		// failure is known.
		ShieldedOutputStream writer = new ShieldedOutputStream(out);

		try {
			if (withContext) {
				ThreadContextManager.setupInteractionContext(subSession, servletContext, null, null);
				contextSetup = true;
			}

			source.deliverTo(writer);

		} catch (Throwable ex) {
			// Must happen before closing the pipe, since the reader then reaches the end.
			in.setFailure(ex);

			if (writer.hasFailed() && in.isClosed()) {
				Logger.debug("Reader is not interested in further output: " + source, ex, StreamIOConverter.class);
			} else {
				Logger.error("Failed to create output: " + source, ex, StreamIOConverter.class);
			}
		} finally {
			if (contextSetup) {
				try {
					ThreadContextManager.getManager().removeInteraction();
				} catch (Exception ex) {
					Logger.error("Failed to remove thread context interaction", ex, StreamIOConverter.class);
				}
			}

			// Always close the output stream, regardless of any previous exceptions
			try {
				out.close();
			} catch (IOException ex) {
				// Ignore.
			}
		}
	}

	/**
	 * Upgrades the given {@link BinaryDataSource} to a full {@link BinaryData}.
	 */
	public static BinaryData toData(BinaryDataSource source) {
		if (source instanceof BinaryData) {
			return (BinaryData) source;
		}

		return new BinaryDataSourceUpgrade(source) {
			@Override
			public InputStream getStream() throws IOException {
				return StreamIOConverter.convert(this);
			}
		};
	}

	/**
	 * The end of the pipe the content is read from, which reports a failure of the source instead of
	 * the end of the content.
	 */
	private static final class ReaderEnd extends FilterInputStream {

		private final String _name;

		private volatile Throwable _failure;

		private volatile boolean _closed;

		ReaderEnd(InputStream pipe, String name) {
			super(pipe);
			_name = name;
		}

		void setFailure(Throwable failure) {
			_failure = failure;
		}

		/**
		 * Whether the reader has {@link #close() closed} the stream.
		 */
		boolean isClosed() {
			return _closed;
		}

		@Override
		public int read() throws IOException {
			return checkEnd(super.read());
		}

		@Override
		public int read(byte[] b, int off, int len) throws IOException {
			return checkEnd(super.read(b, off, len));
		}

		private int checkEnd(int result) throws IOException {
			if (result < 0) {
				Throwable failure = _failure;
				if (failure != null) {
					throw new IOException("Failed to create output: " + _name, failure);
				}
			}
			return result;
		}

		@Override
		public void close() throws IOException {
			_closed = true;
			try {
				super.close();
			} finally {
				// Closing a pipe does not notify a writer waiting for free space. Without waking it, it
				// detects the closed pipe only after its wait period of one second. The pipe itself is
				// the monitor the writer waits on.
				synchronized (in) {
					in.notifyAll();
				}
			}
		}
	}
}
