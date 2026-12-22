/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.core.workspace;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Reference to a configuration file in a {@link ModuleLayoutConstants#META_CONF_NAME} file.
 *
 * <p>
 * Each line of the file is one entry. Empty lines and lines starting with <code>#</code> are
 * ignored. An entry is the name of a configuration file, optionally followed by a condition:
 * </p>
 *
 * <pre>
 * my-module.conf.config.xml
 * my-module-extension.config.xml if-exists other-module.conf.config.xml
 * </pre>
 *
 * <p>
 * An entry with the condition {@value #IF_EXISTS} is loaded only, if the application has a
 * configuration file with the name given after the keyword. That way, a module can contribute
 * configuration for another module it does not depend on. Both names are relative to
 * {@link ModuleLayoutConstants#CONF_PATH}. The condition only requires the other file to exist, it
 * does not depend on whether and when that file is loaded.
 * </p>
 *
 * @param configName
 *        Name of the configuration file to load.
 * @param requiredConfig
 *        Name of the configuration file that must exist for {@link #configName()} to be loaded, or
 *        <code>null</code> if {@link #configName()} is loaded unconditionally.
 */
public record MetaConfEntry(String configName, String requiredConfig) {

	/**
	 * Keyword separating the name of a configuration file from the name of the configuration file
	 * that must exist for loading it.
	 */
	public static final String IF_EXISTS = "if-exists";

	private static final String COMMENT_PREFIX = "#";

	/**
	 * Reads all entries of a {@link ModuleLayoutConstants#META_CONF_NAME} file.
	 *
	 * @param in
	 *        The contents of the file. The stream is closed.
	 * @return The entries in the order of the file.
	 * @throws IOException
	 *         If reading fails, or a line is not a valid entry.
	 */
	public static List<MetaConfEntry> readAll(InputStream in) throws IOException {
		List<MetaConfEntry> result = new ArrayList<>();
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII))) {
			String line;
			int lineNumber = 0;
			while ((line = reader.readLine()) != null) {
				lineNumber++;

				String entry = line.trim();
				if (entry.isEmpty() || entry.startsWith(COMMENT_PREFIX)) {
					continue;
				}
				try {
					result.add(parse(entry));
				} catch (IllegalArgumentException ex) {
					throw new IOException("Line " + lineNumber + ": " + ex.getMessage(), ex);
				}
			}
		}
		return result;
	}

	/**
	 * Parses a single entry.
	 *
	 * @param entry
	 *        The text of the entry, neither empty nor a comment.
	 * @throws IllegalArgumentException
	 *         If the given text is not a valid entry.
	 */
	public static MetaConfEntry parse(String entry) {
		String[] parts = entry.trim().split("\\s+");
		if (parts.length == 1 && !parts[0].isEmpty()) {
			return new MetaConfEntry(parts[0], null);
		}
		if (parts.length == 3 && parts[1].equals(IF_EXISTS)) {
			return new MetaConfEntry(parts[0], parts[2]);
		}
		throw new IllegalArgumentException("Invalid configuration reference '" + entry
			+ "', expected '<file>' or '<file> " + IF_EXISTS + " <other-file>'.");
	}

	/**
	 * The text of this entry as accepted by {@link #parse(String)}.
	 */
	@Override
	public String toString() {
		return requiredConfig == null ? configName : configName + " " + IF_EXISTS + " " + requiredConfig;
	}

}
