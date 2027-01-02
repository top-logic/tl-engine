/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.services.jms;

import java.io.StringReader;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import jakarta.jms.BytesMessage;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.JMSConsumer;
import jakarta.jms.JMSContext;
import jakarta.jms.MapMessage;
import jakarta.jms.Message;
import jakarta.jms.Queue;
import jakarta.jms.TextMessage;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.TLModel;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.services.jms.script.I18NConstants;
import com.top_logic.services.jms.script.JMSFunctions;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link JMSFunctions#jmsReceive(Object)} with a message queue system in memory, to which the
 * {@link JMSService} is connected by <code>TestReceiveMessage.config.xml</code>.
 */
@SuppressWarnings("javadoc")
public class TestReceiveMessage extends BasicTestCase {

	/** The messages in the only queue of the message queue system. */
	static final BlockingQueue<Message> QUEUE = new LinkedBlockingQueue<>();

	/** The messages {@link RecordingConsumer} has processed. */
	static final List<Message> PROCESSED = new CopyOnWriteArrayList<>();

	private static final Message CLOSED = message(Message.class, (proxy, method, args) -> null);

	private ExecutorService _caller;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		PROCESSED.clear();
		_caller = Executors.newSingleThreadExecutor();
	}

	@Override
	protected void tearDown() throws Exception {
		_caller.shutdownNow();
		super.tearDown();
	}

	public void testText() throws Exception {
		Message message = message(TextMessage.class, (proxy, method, args) -> "Hello World!");

		assertEquals("Hello World!", receive(message));
		assertEquals("The message is processed by the consumer, too.", 1, PROCESSED.size());
		assertSame(message, PROCESSED.get(0));
	}

	public void testBinary() throws Exception {
		BinaryDataSource content = (BinaryDataSource) receive(message(BytesMessage.class,
			(proxy, method, args) -> switch (method.getName()) {
				case "getBody" -> new byte[] { 1, 2, 3 };
				case "getStringProperty" -> Consumer.FILE_NAME_PROPERTY.equals(args[0]) ? "logo.png" : "image/png";
				default -> null;
			}));

		assertEquals("logo.png", content.getName());
		assertEquals("image/png", content.getContentType());
		assertEquals(3, content.getSize());
	}

	public void testMap() throws Exception {
		assertEquals(Map.of("a", 42), receive(message(MapMessage.class,
			(proxy, method, args) -> switch (method.getName()) {
				case "getMapNames" -> Collections.enumeration(List.of("a"));
				case "getObject" -> 42;
				default -> null;
			})));
	}

	public void testOnlyFirstMessage() throws Exception {
		Future<Object> result = startReceive();
		QUEUE.add(message(TextMessage.class, (proxy, method, args) -> "first"));
		QUEUE.add(message(TextMessage.class, (proxy, method, args) -> "second"));

		assertEquals("first", result.get(30, TimeUnit.SECONDS));
	}

	public void testUnknownConnection() throws Exception {
		try {
			execute("jmsReceive('unknown')");
			fail("There is no such connection.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_NO_SUCH_CONNECTION__NAME_EXPR, ex.getErrorKey().plain());
		}
	}

	private Object receive(Message message) throws Exception {
		Future<Object> result = startReceive();
		QUEUE.add(message);
		return result.get(30, TimeUnit.SECONDS);
	}

	/** Calls the function in another thread and returns when it waits for a message. */
	private Future<Object> startReceive() throws Exception {
		Consumer<?> consumer = JMSService.Module.INSTANCE.getImplementationInstance().getConsumer("queue");
		Future<Object> result = _caller.submit(() -> {
			Object[] value = new Object[1];
			ThreadContext.inSystemContext(TestReceiveMessage.class, () -> {
				value[0] = execute("jmsReceive('queue')");
				return null;
			});
			return value[0];
		});
		while (!consumer.isAwaited()) {
			assertFalse("The function returned without a message.", result.isDone());
			Thread.sleep(5);
		}
		return result;
	}

	static Object execute(String script) throws Exception {
		TLModel model = ModelService.getApplicationModel();
		return QueryExecutor.compile(PersistencyLayer.getKnowledgeBase(), model,
			SearchBuilder.toSearchExpression(model, new SearchExpressionParser(new StringReader(script)).expr()))
			.execute();
	}

	static <T> T message(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
			(proxy, method, args) -> switch (method.getName()) {
				case "equals" -> proxy == args[0];
				case "hashCode" -> System.identityHashCode(proxy);
				case "toString" -> type.getSimpleName();
				default -> handler.invoke(proxy, method, args);
			}));
	}

	/**
	 * {@link JMSClient} of a message queue system in memory.
	 */
	public static class MemoryClient extends JMSClient {

		/**
		 * Creates a {@link MemoryClient} from configuration.
		 */
		public MemoryClient(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		protected ConnectionFactory setupConnectionFactory() {
			JMSConsumer consumer = message(JMSConsumer.class, (proxy, method, args) -> {
				if ("close".equals(method.getName())) {
					QUEUE.add(CLOSED);
					return null;
				}
				Message message = QUEUE.take();
				return message == CLOSED ? null : message;
			});
			JMSContext context = message(JMSContext.class, (proxy, method, args) -> switch (method.getName()) {
				case "createQueue" -> message(Queue.class, (queue, call, values) -> null);
				case "createConsumer" -> consumer;
				default -> null;
			});
			return message(ConnectionFactory.class, (proxy, method, args) -> context);
		}
	}

	/**
	 * {@link Consumer} recording the processed messages in {@link TestReceiveMessage#PROCESSED}.
	 */
	public static class RecordingConsumer extends Consumer<Consumer.Config<?>> {

		/**
		 * Creates a {@link RecordingConsumer} from configuration.
		 */
		public RecordingConsumer(InstantiationContext context, Consumer.Config<?> config) {
			super(context, config);
		}

		@Override
		public void processMessage(Message message) {
			PROCESSED.add(message);
		}
	}

	public static Test suite() {
		Test test = KBSetup.getSingleKBTest(TestReceiveMessage.class, ServiceTestSetup.createStarterFactoryForModules(
			SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE, JMSService.Module.INSTANCE));
		String config = CustomPropertiesDecorator.createFileName(TestReceiveMessage.class,
			TestReceiveMessage.class.getSimpleName() + FileUtilities.XML_FILE_ENDING);
		return TLTestSetup.createTLTestSetup(TestUtils.doNotMerge(new CustomPropertiesSetup(test, config, true)));
	}

}
