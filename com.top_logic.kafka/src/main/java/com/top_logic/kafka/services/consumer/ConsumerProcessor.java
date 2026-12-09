/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.kafka.services.consumer;

import org.apache.kafka.clients.consumer.ConsumerRecords;

import com.top_logic.basic.config.script.NoScriptImplementation;

/**
 * Implementing classes are responsible for processing {@link ConsumerRecords}
 * receive by {@link ConsumerDispatcher}s.
 * 
 * <p>
 * A processor is not implemented by a script directly: it receives the {@link ConsumerRecords} of
 * the Kafka client, which a script cannot work with. A script processing the single messages is
 * configured with {@link com.top_logic.kafka.script.ConsumerProcessorByExpression}.
 * </p>
 * 
 * @author <a href=mailto:wta@top-logic.com>wta</a>
 */
@NoScriptImplementation
public interface ConsumerProcessor<K, V> {
	
	/**
	 * Process the given records.
	 * 
	 * @param records
	 *            the {@link ConsumerRecords} to be processed
	 */
	void process(ConsumerRecords<K, V> records);
}