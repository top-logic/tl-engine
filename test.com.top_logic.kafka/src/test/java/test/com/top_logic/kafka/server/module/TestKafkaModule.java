/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.kafka.server.module;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.List;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.Environment;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.kafka.server.module.KafkaModule;

import kafka.server.KafkaConfig;

/**
 * Extension of {@link KafkaModule} for tests.
 * 
 * <p>
 * This {@link KafkaModule} removes the currently stored data before startup.
 * </p>
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TestKafkaModule extends KafkaModule {

	/**
	 * System property (or environment variable) selecting the value of the alias
	 * <code>%KAFKA_CONTROLLER_PORT%</code>.
	 */
	private static final String CONTROLLER_PORT_PROPERTY = "kafka_controller_port";

	/**
	 * Creates a new {@link TestKafkaModule}.
	 */
	public TestKafkaModule(InstantiationContext context, Config config) {
		super(context, withControllerPort(config));
	}

	/**
	 * Selects a free port for the controller, if none is given. Only the server itself uses this port,
	 * so that concurrent test runs on the same machine need no agreement about it.
	 */
	private static Config withControllerPort(Config config) {
		if (Environment.getSystemPropertyOrEnvironmentVariable(CONTROLLER_PORT_PROPERTY, null) == null) {
			System.setProperty(CONTROLLER_PORT_PROPERTY, Integer.toString(findFreePort()));
			AliasManager.getInstance().reload();
		}
		return config;
	}

	/**
	 * A local port that is currently not in use.
	 */
	public static int findFreePort() {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	@Override
	protected void startUp() {
		removeKafkaData(getKafkaConfig());
		super.startUp();
	}

	private void removeKafkaData(KafkaConfig kafkaConfig) {
		List<String> logDirs = kafkaConfig.logDirs();
		for (String logDir : logDirs) {
			FileUtilities.deleteR(new File(logDir));
		}
	}

}

