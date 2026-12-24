/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.kafka.server.starter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map.Entry;
import java.util.Properties;

import org.apache.kafka.common.Uuid;
import org.apache.kafka.common.utils.Time;
import org.apache.kafka.metadata.properties.MetaProperties;
import org.apache.kafka.metadata.properties.MetaPropertiesEnsemble;
import org.apache.kafka.metadata.properties.MetaPropertiesVersion;
import org.apache.kafka.metadata.storage.Formatter;

import com.top_logic.basic.AliasedProperties;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.StringDefault;

import kafka.Kafka;
import kafka.server.KafkaConfig;
import kafka.server.KafkaRaftServer;
import kafka.tools.StorageTool;

/**
 * Service class to start {@link Kafka}.
 * 
 * <p>
 * The server runs in KRaft mode: message broker and controller of the cluster metadata are parts of
 * the same process, no further service is needed.
 * </p>
 * 
 * <p>
 * Kafka requires that its data directories are formatted, i.e. marked with the ID of the cluster they
 * belong to. When the server starts, the configured directories that contain no data yet are
 * formatted. Data of a former run is kept.
 * </p>
 * 
 * @implNote Kafka terminates the Java process, if the controller cannot be started, e.g. because its
 *           port is in use.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class KafkaStarter implements Starter {

	/**
	 * Configuration of the {@link KafkaStarter}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface Config extends ConfigurationItem {

		/**
		 * {@link Kafka} configuration file.
		 */
		@StringDefault("/WEB-INF/conf/kafka/server.properties")
		String getConfigFile();

	}

	private final KafkaConfig _kafkaConfig;

	private KafkaRaftServer _kafka;

	/**
	 * Creates a new {@link KafkaStarter}.
	 */
	public KafkaStarter(InstantiationContext context, Config config) {
		_kafkaConfig = loadConfig(context, config.getConfigFile());
	}

	private static KafkaConfig loadConfig(InstantiationContext context, String configFile) {
		Properties properties = new AliasedProperties();
		try (InputStream configStream = FileManager.getInstance().getStream(configFile)) {
			properties.load(configStream);
		} catch (IOException ex) {
			context.error("Unable to load configuration '" + configFile + "'.", ex);
			return null;
		}
		return new KafkaConfig(properties);
	}

	/**
	 * The configuration used to create {@link Kafka} server.
	 */
	public KafkaConfig getKafkaConfig() {
		return _kafkaConfig;
	}

	@Override
	public void startup() {
		try {
			formatStorage();
		} catch (RuntimeException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new RuntimeException("Unable to format the Kafka data directories.", ex);
		}
		_kafka = new KafkaRaftServer(_kafkaConfig, Time.SYSTEM);
		_kafka.startup();
	}

	/**
	 * Formats the data directories that are not formatted yet.
	 */
	private void formatStorage() throws Exception {
		String metadataDir = _kafkaConfig.metadataLogDir();
		List<String> logDirs = _kafkaConfig.logDirs();
		MetaPropertiesEnsemble storage =
			new MetaPropertiesEnsemble.Loader().addMetadataLogDir(metadataDir).addLogDirs(logDirs).load();
		checkNoLegacyData(storage);
		if (storage.emptyLogDirs().isEmpty()) {
			return;
		}

		ByteArrayOutputStream log = new ByteArrayOutputStream();
		Formatter formatter = new Formatter()
			.setPrintStream(new PrintStream(log, true, StandardCharsets.UTF_8))
			.setClusterId(storage.clusterId().orElseGet(() -> Uuid.randomUuid().toString()))
			.setNodeId(_kafkaConfig.nodeId())
			.setControllerListenerName(_kafkaConfig.controllerListenerNames().get(0))
			.setDirectories(logDirs)
			.addDirectory(metadataDir)
			.setMetadataLogDirectory(metadataDir)
			.setIgnoreFormatted(true);
		if (_kafkaConfig.quorumConfig().voters().isEmpty()) {
			// Without a static list of controllers, the initial one is part of the formatted metadata.
			formatter
				.setHasDynamicQuorum(true)
				.setInitialControllers(StorageTool.createStandaloneDynamicVoters(_kafkaConfig));
		}
		formatter.run();
		Logger.info("Formatted Kafka data directories: " + log.toString(StandardCharsets.UTF_8).trim(),
			KafkaStarter.class);
	}

	/**
	 * Rejects data directories of a server that has stored the metadata of its cluster in ZooKeeper.
	 * 
	 * <p>
	 * Such a directory contains messages without the metadata of their topics. Kafka would accept it, but
	 * not find any topic.
	 * </p>
	 */
	private void checkNoLegacyData(MetaPropertiesEnsemble storage) {
		for (Entry<String, MetaProperties> entry : storage.logDirProps().entrySet()) {
			if (entry.getValue().version() == MetaPropertiesVersion.V0) {
				throw new IllegalStateException("The Kafka data directory '" + entry.getKey()
					+ "' was written by a server using ZooKeeper and cannot be used in KRaft mode."
					+ " Delete it or configure another directory.");
			}
		}
	}

	@Override
	public void shutdown() {
		if (_kafka != null) {
			_kafka.shutdown();
			_kafka = null;
		}
	}

}
