/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.kafka.script;

import static com.top_logic.basic.shared.collection.factory.CollectionFactoryShared.*;
import static com.top_logic.model.search.expr.SearchExpression.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeader;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.kafka.serialization.GenericSerializer;
import com.top_logic.kafka.services.producer.KafkaProducerService;
import com.top_logic.kafka.services.producer.TLKafkaProducer;
import com.top_logic.model.search.expr.IsEmpty;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions exchanging messages over Kafka.
 */
@ScriptPrefix("")
public class KafkaFunctions extends TLScriptFunctions {

	/** Time to wait for the acknowledgement of a message in milliseconds. */
	private static final long DEFAULT_TIMEOUT = 10_000;

	/**
	 * Sends a message via an Apache Kafka server. The message is passed to the named producer, which
	 * sends it according to its configuration.
	 *
	 * <p>
	 * <b>Configuration of the producer</b>
	 * </p>
	 *
	 * <p>
	 * Producers are defined in the application configuration. They can be viewed and edited in the
	 * Service Editor under "Kafka Producer Service". The Service Editor is located in the
	 * "Administration &gt; Development &gt; Service Editor" view.
	 * </p>
	 *
	 * <p>
	 * The message content (<code>message</code>) and the key (<code>key</code>) must be able to be
	 * processed by the serializers for content and key stored in the producer. To send
	 * JSON-formatted messages, it is advisable to use the generic serializer.
	 * </p>
	 *
	 * <p>
	 * <b>Receiving messages</b>
	 * </p>
	 *
	 * <p>
	 * To receive messages from an Apache Kafka server, a "receiver" with a "message processor" must
	 * be configured in the "Kafka Receiver Service". The "TL script message processor" is available
	 * for the in-app configuration. This is configured with a TL script that is called as soon as a
	 * message is received.
	 * </p>
	 *
	 * <p>
	 * <b>Sending a string message to the default topic of the producer</b>
	 * </p>
	 *
	 * <pre>kafkaSend(producer: "your-producer", message: "Hello World");</pre>
	 *
	 * <p>
	 * <b>Sending a JSON message to a special topic</b>
	 * </p>
	 *
	 * <p>
	 * For sending JSON messages, the "generic serializer" must be configured at the producer.
	 * </p>
	 *
	 * <pre>kafkaSend(
	 *     producer: "your-producer",
	 *     topic: "your-topic"
	 *
	 *     message: {
	 *         "question": "Hello World! How are you?",
	 *         "priority": 42
	 *     },
	 *     key: {
	 *         "channel": "irrelevant questions",
	 *         "some-key": "some-value"
	 *     }
	 *     headers: {
	 *         "key-1": "value-1",
	 *         "key-2": "value-2",
	 *         "key-3": "value-3"
	 *     },
	 *
	 *     timeout: 10000,
	 *     partition: 0
	 * )</pre>
	 *
	 * <p>
	 * The communication using Apache Kafka is asynchronous.
	 * </p>
	 *
	 * @param producer
	 *        Name of the Kafka producer. Type: Character string.
	 * @param message
	 *        The message to be sent. The value must be able to be processed by the producer's serializer.
	 * @param key
	 *        The key for the message. The value must be able to be processed by the producer's serializer.
	 *        See the Apache Kafka documentation for details.
	 * @param headers
	 *        A set of key/value pairs. If only a list (no dictionary) is passed, the values of the list are
	 *        used as header keys, each of which has no value. Type: Dictionary, list.
	 * @param topic
	 *        The topic on the Kafka server to which the message is to be sent. Default: The default topic
	 *        of the producer.
	 * @param timeout
	 *        Time in milliseconds before sending is considered to have failed. Type: Integer. Default: 10
	 *        seconds.
	 * @param partition
	 *        Partition of the topic from which the message is to be processed, see Apache Kafka
	 *        documentation. Type: Integer.
	 */
	@Label("Send Kafka message")
	public static void kafkaSend(@Mandatory Object producer, @Mandatory Object message, Object key, Object headers,
			String topic, Object timeout, Object partition) {
		if (!KafkaProducerService.Module.INSTANCE.isActive()) {
			throw new TopLogicException(I18NConstants.ERROR_KAFKA_SERVICE_NOT_STARTED);
		}
		TLKafkaProducer<Object, Object> kafkaProducer = getProducer(asString(producer));
		List<Header> kafkaHeaders = asHeaders(headers);
		long timeoutMillis = asLong(CALL, timeout, DEFAULT_TIMEOUT);
		Integer kafkaPartition = partition == null ? null : Integer.valueOf(asInt(CALL, partition));
		send(kafkaProducer, timeoutMillis, new ProducerRecord<>(asString(topic, kafkaProducer.getTopic()),
			kafkaPartition, key, message, kafkaHeaders));
	}

	private static void send(TLKafkaProducer<Object, Object> producer, long timeout, ProducerRecord<Object, Object> record) {
		try {
			producer.send(record).get(timeout, TimeUnit.MILLISECONDS);
		} catch (InterruptedException | ExecutionException | TimeoutException exception) {
			if (exception instanceof InterruptedException) {
				Thread.currentThread().interrupt();
			}
			throw new RuntimeException("Failed to send message to Kafka.", exception);
		}
	}

	@SuppressWarnings("unchecked")
	private static TLKafkaProducer<Object, Object> getProducer(String producerName) {
		/* That cast is unsafe, but unavoidable. */
		return (TLKafkaProducer<Object, Object>) KafkaProducerService.getInstance().getProducer(producerName);
	}

	private static List<Header> asHeaders(Object untypedHeaders) {
		List<Header> result = list();
		for (Object untypedHeader : asCollection(untypedHeaders)) {
			RecordHeader header = asHeader(untypedHeader);
			if (header != null) {
				result.add(header);
			}
		}
		return result;
	}

	private static RecordHeader asHeader(Object untypedHeader) {
		Object key;
		Object value = null;
		if (untypedHeader instanceof Collection<?> collection) {
			// A key-value pair.
			if (collection.isEmpty()) {
				return null;
			}

			Iterator<?> it = collection.iterator();
			key = it.next();

			if (it.hasNext()) {
				// There is a value.
				value = it.next();
			}
			if (it.hasNext()) {
				// There is more than one value.
				ArrayList<Object> list = new ArrayList<>();
				list.add(value);
				while (it.hasNext()) {
					list.add(it.next());
				}

				value = list;
			}
		} else if (untypedHeader instanceof Map.Entry<?, ?> entry) {
			// A "canonical" key-value pair.
			key = entry.getKey();
			value = entry.getValue();
		} else {
			// Only a key.
			key = untypedHeader;
		}

		if (IsEmpty.compute(key)) {
			return null;
		}

		return new RecordHeader(asString(key), GenericSerializer.doSerialize(value, StandardCharsets.UTF_8));
	}

}
