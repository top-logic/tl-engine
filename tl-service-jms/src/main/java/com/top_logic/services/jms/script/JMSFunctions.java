/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.services.jms.script;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.io.IOException;
import java.io.StringWriter;
import java.util.Map;
import java.util.function.Function;

import jakarta.jms.JMSException;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.services.jms.Consumer;
import com.top_logic.services.jms.JMSService;
import com.top_logic.services.jms.Producer;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions exchanging messages over the {@link JMSService}.
 */
@ScriptPrefix("")
public class JMSFunctions extends TLScriptFunctions {

	/**
	 * This function is used to send messages to a queue or a topic. The Java internal <b>JMS API
	 * </b>(Java Message Service / Jakarta Messaging) is used for this purpose, which allows messages
	 * to be sent to a server and retrieved synchronously or asynchronously from the server.
	 *
	 * <p>
	 * In order for a message to be sent, a target configuration must be created in the JMS service.
	 * The queue manager defined in the configuration must be reachable at the specified address in
	 * order to succeed in sending, otherwise an error is issued. IBM MQ, for example, can be used as
	 * the server here. This must have been created and started separately.
	 * </p>
	 *
	 * <p>
	 * All target configurations can be viewed, created, edited and deleted under <b>Administration
	 * &gt; Development &gt; Service Editor &gt; JMS Service </b>, provided the user has the
	 * appropriate permissions.
	 * </p>
	 *
	 * <p>
	 * <b>String message (Topic)</b>
	 * </p>
	 *
	 * <pre>jmsSend("Topic1", "Hello Subscribers!");</pre>
	 *
	 * <p>
	 * <b>New message </b>(in the topic of the queue manager)<b>:</b> <code>Hello Subscribers!</code>
	 * </p>
	 *
	 * <p>
	 * This expression sends the message <code>Hello Subscribers!</code> to the topic set in the
	 * configuration with the name "Topic1".
	 * </p>
	 *
	 * <p>
	 * <b>String Message (Queue)</b>
	 * </p>
	 *
	 * <pre>jmsSend("Queue1", "Hello World!");</pre>
	 *
	 * <p>
	 * <b>New message </b>(in the queue of the queue manager<b>)</b>: <code>Hello world!</code>
	 * </p>
	 *
	 * <p>
	 * This expression sends the message <code>Hello World!</code> to the queue specified in the
	 * configuration with the name "Queue1".
	 * </p>
	 *
	 * <p>
	 * <b>XML Message (Queue)</b>
	 * </p>
	 *
	 * <pre>jmsSend("Queue1", {{{&lt;div&gt;Hello World!&lt;/div&gt;}}});</pre>
	 *
	 * <p>
	 * <b>New message </b>(in the queue of the queue manager).<b>:</b> <code>&lt;div&gt;Hello
	 * World!&lt;/div&gt;</code>
	 * </p>
	 *
	 * <p>
	 * This expression sends the XML expression <code>&lt;div&gt;Hello World!&lt;/div&gt;</code> to
	 * the queue specified in the configuration with the name "Queue1".
	 * </p>
	 *
	 * <p>
	 * <b>Binary data message (queue)</b>
	 * </p>
	 *
	 * <pre>jmsSend("Queue1", binary(
	 *     name: "hello.txt",
	 *     data: "Hello Wörld!",
	 *     contentType: "text/plain",
	 *     encoding: "iso-8859-1"
	 * ));</pre>
	 *
	 * <p>
	 * <b>New message </b>(in the queue of the queue manager).<b>:</b> <code>Binärnachricht</code>
	 * </p>
	 *
	 * <p>
	 * This expression sends the binary data <code>binary(name: "hello.txt", data: "Hello Wörld!",
	 * contentType: "text/plain", encoding: "iso-8859-1")</code> to the queue specified in the
	 * configuration with the name "Queue1".
	 * </p>
	 *
	 * @param connection
	 *        Name of a target configuration in the JMS service. Type: Character string (target
	 *        configuration).
	 * @param message
	 *        message to be sent to a queue or topic. Type: number/string/binary data/XML.
	 */
	@Label("JMS Message sending")
	public static void jmsSend(@Mandatory Object connection, @Mandatory Object message) {
		send(connection(asString(connection), jmsService()::getProducer), message);
	}

	/**
	 * <b>This function exists purely for test purposes and is not intended to be used in production
	 * systems.</b><br/> It can be used to receive a message from a queue or a topic and thus check
	 * the connection and functionality of a message queue system.
	 *
	 * <p>
	 * In order for a message to be received, a target configuration must be created in the JMS
	 * service. The queue manager defined in the configuration must be accessible at the specified
	 * address in order for the message to be received successfully, otherwise an error will be
	 * displayed. IBM MQ, for example, can be used as the server here. This must be created and
	 * started separately.
	 * </p>
	 *
	 * <p>
	 * The function waits for the next message that the target configuration receives. The message is
	 * also processed as set in the target configuration.
	 * </p>
	 *
	 * <p>
	 * <b>Receive message (Topic)</b>
	 * </p>
	 *
	 * <pre>jmsReceive("Topic1")</pre>
	 *
	 * <p>
	 * <b>Output:</b> The next message published on the topic, e.g. <code>Hello Subscribers!</code>
	 * </p>
	 *
	 * <p>
	 * <b>Receive message (Queue)</b>
	 * </p>
	 *
	 * <pre>jmsReceive("Queue1")</pre>
	 *
	 * <p>
	 * <b>Output:</b> The next message in the queue, e.g. <code>Hello World!</code>
	 * </p>
	 *
	 * @param connection
	 *        Name of a target configuration in the JMS service. Type: Character string (target
	 *        configuration).
	 * @return The content of the received message: a string, binary data, or a dictionary with the entries
	 *         of a map message. <code>null</code> for a message of another kind, and if the service is
	 *         stopped before a message arrives.
	 */
	@Label("JMS Message receiving")
	public static Object jmsReceive(@Mandatory Object connection) {
		Consumer<?> consumer = connection(asString(connection), jmsService()::getConsumer);
		try {
			return consumer.receiveNext();
		} catch (JMSException ex) {
			throw new TopLogicException(I18NConstants.ERROR_RECEIVING_FAILED__NAME_EXPR.fill(connection, CALL), ex);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new TopLogicException(I18NConstants.ERROR_RECEIVING_FAILED__NAME_EXPR.fill(connection, CALL), ex);
		}
	}

	private static JMSService jmsService() {
		if (!JMSService.Module.INSTANCE.isActive()) {
			throw new TopLogicException(I18NConstants.ERROR_JMS_SERVICE_NOT_STARTED__EXPR.fill(CALL));
		}
		return JMSService.Module.INSTANCE.getImplementationInstance();
	}

	private static <T> T connection(String name, Function<String, T> connections) {
		T result = connections.apply(name);
		if (result == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_SUCH_CONNECTION__NAME_EXPR.fill(name, CALL));
		}
		return result;
	}

	private static void send(Producer producer, Object rawData) {
		if (rawData instanceof HTMLFragment) {
			StringWriter sw = new StringWriter();
			TagWriter tw = new TagWriter(sw);
			HTMLFragment html = (HTMLFragment) rawData;
			try {
				html.write(DefaultDisplayContext.getDisplayContext(), tw);
			} catch (IOException ex) {
				throw new TopLogicException(I18NConstants.ERROR_WRITING_XML, ex);
			}
			producer.send(sw.toString());
		} else if (rawData instanceof BinaryDataSource) {
			producer.send((BinaryDataSource) rawData);
		} else if (rawData instanceof Map) {
			producer.send((Map<?, ?>) rawData);
		} else {
			producer.send(asString(rawData));
		}
	}

}
