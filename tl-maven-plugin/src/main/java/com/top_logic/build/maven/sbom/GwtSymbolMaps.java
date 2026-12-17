/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reader of the symbol maps the GWT compiler writes for each script it creates.
 *
 * <p>
 * A symbol map has a line with comma-separated fields for each type, method and field of the program,
 * naming the source file it comes from.
 * </p>
 */
class GwtSymbolMaps {

	/** Folder with the symbol maps within the directory of a GWT module. */
	static final String FOLDER = "symbolMaps";

	/** Suffix of the name of a symbol map. */
	static final String SUFFIX = ".symbolMap";

	private static final String COMMENT = "#";

	private static final String SEPARATOR = ",";

	private static final int FIELDS = 7;

	/** Position of the source file, its path in the class path. */
	private static final int SOURCE = 4;

	/** Position of the number of the script fragment containing the code. */
	private static final int FRAGMENT = 6;

	/** {@link #FRAGMENT} of a symbol without code, e.g. of a type that is only declared. */
	private static final String NO_FRAGMENT = "-1";

	/**
	 * All symbol maps in the given directory.
	 *
	 * @param deployDirectory
	 *        The directory the GWT compiler writes files to that are not for the browser.
	 */
	static List<Path> find(Path deployDirectory) throws IOException {
		if (!Files.isDirectory(deployDirectory)) {
			return List.of();
		}
		try (Stream<Path> files = Files.walk(deployDirectory)) {
			return files
				.filter(file -> file.getFileName().toString().endsWith(SUFFIX))
				.filter(file -> file.getParent().endsWith(FOLDER))
				.sorted()
				.collect(Collectors.toList());
		}
	}

	/**
	 * The paths of the source files whose code is part of the scripts.
	 */
	static SortedSet<String> readSources(List<Path> symbolMaps) throws IOException {
		SortedSet<String> result = new TreeSet<>();
		for (Path symbolMap : symbolMaps) {
			for (String line : Files.readAllLines(symbolMap, StandardCharsets.UTF_8)) {
				if (line.isEmpty() || line.startsWith(COMMENT)) {
					continue;
				}
				String[] fields = line.split(SEPARATOR, -1);
				if (fields.length != FIELDS) {
					throw new IOException("Unexpected line in '" + symbolMap + "': " + line);
				}
				if (!NO_FRAGMENT.equals(fields[FRAGMENT])) {
					result.add(fields[SOURCE]);
				}
			}
		}
		return result;
	}

}
