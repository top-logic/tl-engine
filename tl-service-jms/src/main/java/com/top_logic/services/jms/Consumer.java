/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.services.jms;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import jakarta.jms.BytesMessage;
import jakarta.jms.Destination;
import jakarta.jms.JMSConsumer;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.MapMessage;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import jakarta.jms.Topic;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.thread.ThreadContext;

/**
 * Base class for a JMS Consumer (fetches messages from a queue).
 * 
 * @author <a href="mailto:simon.haneke@top-logic.com">Simon Haneke</a>
 */
public abstract class Consumer<C extends Consumer.Config<?>> extends AbstractConfiguredInstance<C>
		implements Closeable {

	/** Message property with the content type of a binary message. */
	static final String CONTENT_TYPE_PROPERTY = "ContentType";

	/** Message property with the file name of a binary message. */
	static final String FILE_NAME_PROPERTY = "FileName";

	private JMSConsumer _consumer;

	private final String _name;

	private volatile boolean _closed = false;

	/** The callers of {@link #receiveNext()} waiting for a message. */
	private final List<CompletableFuture<Object>> _waiting = new ArrayList<>();

	/**
	 * Configuration options for {@link Consumer}.
	 */
	public interface Config<I extends Consumer<?>> extends ClientConfig<I> {
		/**
		 * Implemented / extended by each unique consumer type.
		 * 
		 * @see com.top_logic.services.jms.ConsumerByExpression
		 */
	}

	/**
	 * Constructor for a consumer that sets the config.
	 * 
	 * @param config
	 *        The config for the connection to the queue
	 */
	public Consumer(InstantiationContext instContext, C config) {
		super(instContext, config);
		_name = config.getName();
	}

	/**
	 * Creates a {@link JMSConsumer} on an existing {@link JMSContext} containing the connection to
	 * a message queue system.
	 * 
	 * @param client
	 *        The Object establishing the connection and holding the {@link JMSContext}.
	 */
	public void setup(JMSClient client) {
		Config.Type type = getConfig().getType();
		String destName = getConfig().getDestName();
		Destination destination = client.createDestination(type, destName);
		if (type == Config.Type.TOPIC) {
			_consumer = client.getContext().createSharedDurableConsumer((Topic) destination, destName);
		} else {
			_consumer = client.getContext().createConsumer(destination);
		}
	}

	/**
	 * Fetches a message from the given queue.
	 * 
	 * <p>
	 * Runs until the consumer is {@link #close() closed}, which ends a blocked receive.
	 * </p>
	 */
	public void receive() {
		while (!_closed) {
			try {
				Message message = _consumer.receive();
				if (message == null) {
					// The consumer has been closed.
					return;
				}
				try {
					ThreadContext.inSystemContext(Consumer.class, () -> processMessage(message));
				} finally {
					deliver(message);
				}
			} catch (Throwable ex) {
				if (_closed) {
					return;
				}
				Logger.error(I18NConstants.ERROR_RECEIVING_MSG__NAME.fill(_name) + " " + ex.getMessage(), ex, this);
				if (ex instanceof InterruptedException) {
					Logger.info("Stopping consumer " + _name + ".", Consumer.class);
					close();
					return;
				}
			}
		}
	}

	/**
	 * Waits for the next message this consumer receives.
	 *
	 * <p>
	 * The message is received by the thread executing {@link #receive()}, a session of a message queue
	 * system must not be used in several threads. It is {@link #processMessage(Message) processed} like
	 * every other message before it is delivered here.
	 * </p>
	 *
	 * @return The {@link #getContent(Message) content} of the message, <code>null</code> if this consumer
	 *         is closed before a message arrives.
	 * @throws JMSException
	 *         If the content of the message cannot be read.
	 * @throws InterruptedException
	 *         If the current thread is interrupted while waiting.
	 */
	public Object receiveNext() throws JMSException, InterruptedException {
		CompletableFuture<Object> next = new CompletableFuture<>();
		synchronized (_waiting) {
			if (_closed) {
				return null;
			}
			_waiting.add(next);
		}
		try {
			return next.get();
		} catch (ExecutionException ex) {
			if (ex.getCause() instanceof JMSException problem) {
				throw problem;
			}
			throw new IllegalStateException("Receiving a message from '" + _name + "' failed.", ex.getCause());
		} finally {
			synchronized (_waiting) {
				_waiting.remove(next);
			}
		}
	}

	/** Whether a caller of {@link #receiveNext()} waits for a message. */
	final boolean isAwaited() {
		synchronized (_waiting) {
			return !_waiting.isEmpty();
		}
	}

	private void deliver(Message message) {
		List<CompletableFuture<Object>> receivers = takeWaiting();
		if (receivers.isEmpty()) {
			return;
		}
		try {
			Object content = getContent(message);
			receivers.forEach(receiver -> receiver.complete(content));
		} catch (JMSException | RuntimeException ex) {
			receivers.forEach(receiver -> receiver.completeExceptionally(ex));
		}
	}

	private List<CompletableFuture<Object>> takeWaiting() {
		synchronized (_waiting) {
			List<CompletableFuture<Object>> result = new ArrayList<>(_waiting);
			_waiting.clear();
			return result;
		}
	}

	/**
	 * The content of the given message as value for a TL-Script function.
	 *
	 * @return A string for a {@link TextMessage}, binary data for a {@link BytesMessage}, a {@link Map} for
	 *         a {@link MapMessage}, <code>null</code> for any other message.
	 */
	protected static Object getContent(Message message) throws JMSException {
		if (message instanceof TextMessage text) {
			return text.getText();
		}
		if (message instanceof BytesMessage bytes) {
			// The content may have been read before.
			bytes.reset();
			return BinaryDataFactory.createBinaryData(bytes.getBody(byte[].class),
				bytes.getStringProperty(CONTENT_TYPE_PROPERTY), bytes.getStringProperty(FILE_NAME_PROPERTY));
		}
		if (message instanceof MapMessage entries) {
			Map<String, Object> result = new HashMap<>();
			Enumeration<?> names = entries.getMapNames();
			while (names.hasMoreElements()) {
				String name = (String) names.nextElement();
				result.put(name, entries.getObject(name));
			}
			return result;
		}
		return null;
	}

	/**
	 * Processes the received Message.
	 * 
	 * @param message
	 *        The message to be processed
	 */
	public abstract void processMessage(Message message);

	@Override
	public void close() {
		_closed = true;
		takeWaiting().forEach(receiver -> receiver.complete(null));
		_consumer.close();
	}
}
