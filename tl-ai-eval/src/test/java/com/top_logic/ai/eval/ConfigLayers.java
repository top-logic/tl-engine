/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;

/**
 * The service configurations a test puts on top of the configuration of the test application, until
 * it {@link #clear() removes} them.
 *
 * <p>
 * A service reads its configuration at its start, so the caller restarts what it changed.
 * </p>
 */
final class ConfigLayers {

	private final List<BinaryData> _layers = new ArrayList<>();

	/**
	 * Replaces the layers of this object by one with the given <code>config</code> elements of
	 * services.
	 */
	void replace(String services) throws Exception {
		remove();
		Path file = Files.createTempFile("eval-layer", ".config.xml");
		Files.writeString(file, """
			<?xml version="1.0" encoding="utf-8" ?>
			<application config:interface="com.top_logic.basic.config.ApplicationConfig$Config"
				xmlns:config="http://www.top-logic.com/ns/config/6.0"
			>
				<services>
			""" + services + """
				</services>
			</application>
			""", StandardCharsets.UTF_8);
		file.toFile().deleteOnExit();
		BinaryData layer = BinaryDataFactory.createBinaryDataWithName(file.toFile(), file.getFileName().toString());
		XMLProperties.Module.INSTANCE.config().getTypedConfigs().add(layer);
		_layers.add(layer);
		reload();
	}

	/** Restores the configuration without the layers. */
	void clear() throws Exception {
		if (_layers.isEmpty()) {
			return;
		}
		remove();
		reload();
	}

	private void remove() {
		XMLProperties.Module.INSTANCE.config().getTypedConfigs().removeAll(_layers);
		_layers.clear();
	}

	private static void reload() throws Exception {
		if (!ApplicationConfig.getInstance().reload()) {
			throw new AssertionError("The configuration does not reload.");
		}
	}

}
