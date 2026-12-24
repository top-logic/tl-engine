/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.io.binary;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.ServletContext;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.io.binary.StreamIOConverter;
import com.top_logic.basic.listener.Listener;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContextManager;

/**
 * Test case for {@link StreamIOConverter}.
 */
@SuppressWarnings("javadoc")
public class TestStreamIOConverter extends TestCase {

	private static final long TIMEOUT_SECONDS = 30;

	/**
	 * Upper limit for ending a producer whose reader is gone, well below the second a writer waits in
	 * a full pipe before it checks the state of the pipe again.
	 */
	private static final long MAX_CLOSE_MILLIS = 500;

	private static final String CONTENT = "Produced content";

	/**
	 * Starts the producer task only after the calling interaction is already invalid and removed
	 * from its thread, as it happens when the request is answered before the producer thread
	 * starts.
	 */
	public void testProduceAfterInteractionInvalidated() throws Exception {
		ThreadContextManager manager = ThreadContextManager.getManager();
		SubSessionContext subSession = manager.newSubSessionContext();
		ServletContext servletContext = dummyServletContext();

		// Occupy all scheduler threads, so that the producer task stays queued.
		SchedulerService scheduler = SchedulerService.getInstance();
		int poolSize = scheduler.getConfig().getCorePoolSize();
		CountDownLatch blockersRunning = new CountDownLatch(poolSize);
		CountDownLatch releaseBlockers = new CountDownLatch(1);
		try {
			for (int n = 0; n < poolSize; n++) {
				scheduler.execute(() -> {
					blockersRunning.countDown();
					try {
						releaseBlockers.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
					} catch (InterruptedException ex) {
						Thread.currentThread().interrupt();
					}
				});
			}
			assertTrue("Scheduler threads not occupied.", blockersRunning.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

			InteractionContext interaction =
				ThreadContextManager.setupInteractionContext(subSession, servletContext, null, null);
			RecordingSource source = new RecordingSource();
			InputStream in;
			try {
				in = StreamIOConverter.convert(source);
			} finally {
				interaction.invalidate();
				manager.removeInteraction();
			}
			assertNull(ThreadContextManager.getInteraction());

			releaseBlockers.countDown();
			source.release();
			checkProducedInContext(in, source, interaction, subSession, servletContext);
		} finally {
			releaseBlockers.countDown();
		}
	}

	private static void checkProducedInContext(InputStream in, RecordingSource source, InteractionContext interaction,
			SubSessionContext subSession, ServletContext servletContext) throws IOException {
		String result = StreamUtilities.readAllFromStream(in, StandardCharsets.UTF_8.name());

		source.assertNoProblem();
		assertEquals(CONTENT, result);
		assertTrue(source._hadInteraction);
		assertNotSame(interaction, source._interaction);
		assertSame(subSession, source._subSession);
		assertSame(servletContext, source._servletContext);
		assertNull(source._request);
		assertNull(source._response);
	}

	/**
	 * Produces data when the caller has no interaction at all.
	 */
	public void testProduceWithoutInteraction() throws Exception {
		assertNull(ThreadContextManager.getInteraction());

		RecordingSource source = new RecordingSource();
		InputStream in = StreamIOConverter.convert(source);
		source.release();
		String result = StreamUtilities.readAllFromStream(in, StandardCharsets.UTF_8.name());

		source.assertNoProblem();
		assertEquals(CONTENT, result);
		assertFalse(source._hadInteraction);
		assertNull(source._subSession);
	}

	/**
	 * An {@link IOException} of the producer reaches the reader after the content produced so far.
	 */
	public void testProducerIOException() throws Exception {
		checkFailureReachesReader(new IOException("Disk failure."));
	}

	/**
	 * A {@link RuntimeException} of the producer reaches the reader.
	 */
	public void testProducerRuntimeException() throws Exception {
		checkFailureReachesReader(new IllegalStateException("Broken export."));
	}

	/**
	 * An {@link Error} of the producer reaches the reader.
	 */
	public void testProducerError() throws Exception {
		checkFailureReachesReader(new AssertionError("Impossible export."));
	}

	private static void checkFailureReachesReader(Throwable failure) throws IOException {
		checkFailureReachesReader(failure, "", false);
		checkFailureReachesReader(failure, CONTENT, false);
		checkFailureReachesReader(failure, CONTENT, true);
	}

	/**
	 * @param content
	 *        What the source writes before it fails.
	 * @param closing
	 *        Whether the source closes the stream before it fails, as a source does that writes
	 *        within a try-with-resources statement.
	 */
	private static void checkFailureReachesReader(Throwable failure, String content, boolean closing)
			throws IOException {
		BinaryData data = StreamIOConverter.toData(new CallbackSource(out -> {
			out.write(content.getBytes(StandardCharsets.UTF_8));
			if (closing) {
				out.close();
			}
			throw failure;
		}));

		try (InputStream in = data.getStream()) {
			assertEquals(content, new String(in.readNBytes(content.length()), StandardCharsets.UTF_8));
			assertFailure(failure, in::read);
			// Reading on does not turn the failure into a regular end.
			assertFailure(failure, () -> in.read(new byte[16], 0, 16));
		}
		try (InputStream in = data.getStream()) {
			assertFailure(failure, in::readAllBytes);
		}
	}

	private static void assertFailure(Throwable expected, Callable<?> access) {
		try {
			access.call();
		} catch (Exception ex) {
			assertEquals(IOException.class, ex.getClass());
			assertSame(expected, ex.getCause());
			return;
		}
		fail("Reading the content of a failed source ended regularly.");
	}

	/**
	 * A reader closing the stream early ends the producer, without reporting an error.
	 */
	public void testReaderClosesEarly() throws Exception {
		try (ConverterLog log = new ConverterLog()) {
			InputStream in = StreamIOConverter.convert(new CallbackSource(out -> {
				// Much more than fits into the pipe.
				for (int n = 0; n < 1024; n++) {
					out.write(new byte[1024]);
				}
			}));
			assertEquals(0, in.read());
			in.close();

			LogEntry entry = log.next();
			assertEquals(entry.getMessage(), Level.DEBUG, entry.getPriority());
		}
	}

	/**
	 * Closing the stream wakes a producer that waits for free space in the pipe.
	 */
	public void testCloseWakesBlockedProducer() throws Exception {
		// A single round could succeed by chance, if the wait period of the producer ends just after
		// closing.
		for (int round = 0; round < 3; round++) {
			checkCloseWakesBlockedProducer();
		}
	}

	private static void checkCloseWakesBlockedProducer() throws Exception {
		AtomicReference<Thread> producer = new AtomicReference<>();
		CountDownLatch done = new CountDownLatch(1);
		InputStream in = StreamIOConverter.convert(new CallbackSource(out -> {
			producer.set(Thread.currentThread());
			try {
				// Much more than fits into the pipe.
				out.write(new byte[1024 * 1024]);
			} finally {
				done.countDown();
			}
		}));
		long start;
		try {
			assertEquals(16, in.readNBytes(16).length);
			awaitTimedWaiting(producer.get());
		} finally {
			start = System.nanoTime();
			in.close();
		}

		assertTrue("Producer did not end.", done.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
		assertTrue("Producer ended only " + elapsedMillis + " ms after closing the stream.",
			elapsedMillis < MAX_CLOSE_MILLIS);
	}

	/**
	 * Waits until the given producer thread is blocked in the full pipe.
	 */
	private static void awaitTimedWaiting(Thread producer) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
		while (producer.getState() != Thread.State.TIMED_WAITING) {
			assertTrue("Producer is not blocked: " + producer.getState(), System.nanoTime() - deadline < 0);
			Thread.sleep(1);
		}
	}

	/**
	 * A failure is reported in the log, even if nobody reads up to it.
	 */
	public void testFailureIsLogged() throws Exception {
		CountDownLatch closed = new CountDownLatch(1);
		IllegalStateException failure = new IllegalStateException("Broken export.");
		try (ConverterLog log = new ConverterLog()) {
			InputStream in = StreamIOConverter.convert(new CallbackSource(out -> {
				closed.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
				throw failure;
			}));
			in.close();
			closed.countDown();

			LogEntry entry = log.next();
			assertEquals(Level.ERROR, entry.getPriority());
			assertSame(failure, entry.getException().get());
		}
	}

	private static ServletContext dummyServletContext() {
		return (ServletContext) Proxy.newProxyInstance(TestStreamIOConverter.class.getClassLoader(),
			new Class<?>[] { ServletContext.class }, (proxy, method, args) -> {
				switch (method.getName()) {
					case "hashCode":
						return System.identityHashCode(proxy);
					case "equals":
						return proxy == args[0];
					case "toString":
						return "DummyServletContext";
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	/**
	 * {@link BinaryDataSource} waiting for {@link #release()} before recording the context of the
	 * producing thread and writing {@link TestStreamIOConverter#CONTENT}.
	 */
	private static class RecordingSource implements BinaryDataSource {

		private final CountDownLatch _released = new CountDownLatch(1);

		volatile boolean _hadInteraction;

		volatile InteractionContext _interaction;

		volatile SubSessionContext _subSession;

		volatile ServletContext _servletContext;

		volatile Object _request;

		volatile Object _response;

		volatile Throwable _problem;

		void release() {
			_released.countDown();
		}

		void assertNoProblem() {
			if (_problem != null) {
				throw new AssertionError("Producer failed.", _problem);
			}
		}

		@Override
		public String getName() {
			return "test.txt";
		}

		@Override
		public long getSize() {
			return -1;
		}

		@Override
		public String getContentType() {
			return "text/plain";
		}

		@Override
		public void deliverTo(OutputStream out) throws IOException {
			try {
				if (!_released.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
					throw new AssertionError("Producer was not released.");
				}
				InteractionContext interaction = ThreadContextManager.getInteraction();
				_hadInteraction = interaction != null;
				_interaction = interaction;
				_subSession = ThreadContextManager.getSubSession();
				if (interaction != null) {
					_servletContext = interaction.asServletContext();
					_request = interaction.asRequest();
					_response = interaction.asResponse();
				}
				out.write(CONTENT.getBytes(StandardCharsets.UTF_8));
			} catch (Throwable ex) {
				_problem = ex;
				if (ex instanceof IOException) {
					throw (IOException) ex;
				}
				throw new IOException(ex);
			}
		}
	}

	/**
	 * Records what the {@link StreamIOConverter} logs.
	 */
	private static class ConverterLog implements Listener<LogEntry>, AutoCloseable {

		private final BlockingQueue<LogEntry> _entries = new LinkedBlockingQueue<>();

		ConverterLog() {
			Logger.getListenerRegistry().register(this);
		}

		@Override
		public void notify(LogEntry entry) {
			if (entry.getCaller() == StreamIOConverter.class) {
				_entries.add(entry);
			}
		}

		/**
		 * The next entry, waiting until the producer wrote it.
		 */
		LogEntry next() throws InterruptedException {
			LogEntry result = _entries.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			assertNotNull("The producer did not log anything.", result);
			return result;
		}

		@Override
		public void close() {
			Logger.getListenerRegistry().unregister(this);
		}
	}

	/**
	 * Algorithm producing the content of a {@link CallbackSource}.
	 */
	private interface Producer {
		void produce(OutputStream out) throws Throwable;
	}

	/**
	 * {@link BinaryDataSource} delivering what a {@link Producer} writes.
	 */
	private static class CallbackSource implements BinaryDataSource {

		private final Producer _producer;

		CallbackSource(Producer producer) {
			_producer = producer;
		}

		@Override
		public String getName() {
			return "test.txt";
		}

		@Override
		public long getSize() {
			return -1;
		}

		@Override
		public String getContentType() {
			return "text/plain";
		}

		@Override
		public void deliverTo(OutputStream out) throws IOException {
			try {
				_producer.produce(out);
			} catch (IOException | RuntimeException | Error ex) {
				throw ex;
			} catch (Throwable ex) {
				throw new AssertionError(ex);
			}
		}
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestStreamIOConverter.class,
			SchedulerService.Module.INSTANCE, ThreadContextManager.Module.INSTANCE));
	}
}
