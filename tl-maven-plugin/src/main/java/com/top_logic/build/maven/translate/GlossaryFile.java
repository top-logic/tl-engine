/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.translate;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;

import org.apache.maven.plugin.MojoExecutionException;

/**
 * Access to a glossary file in tab-separated values format, one entry per line with the source
 * term and its translation.
 */
public final class GlossaryFile {

	/** The file name extension of a glossary file. */
	public static final String EXTENSION = ".tsv";

	private GlossaryFile() {
		// Utility class.
	}

	/**
	 * Whether the given glossary specification names a glossary file instead of a glossary
	 * maintained at DeepL.
	 */
	public static boolean isFile(String glossarySpec) {
		return glossarySpec.endsWith(EXTENSION);
	}

	/**
	 * The name of the given glossary file without its extension, e.g. <code>tl-en-de</code> for
	 * <code>tl-en-de.tsv</code>.
	 */
	public static String baseName(File file) {
		String fileName = file.getName();
		int separatorIndex = fileName.lastIndexOf('.');
		return separatorIndex < 0 ? fileName : fileName.substring(0, separatorIndex);
	}

	/**
	 * Reads the contents of the given glossary file.
	 *
	 * @throws MojoExecutionException
	 *         If the file does not exist or cannot be read. The message names the path of the file.
	 */
	public static String read(File file, Charset charset) throws MojoExecutionException {
		if (!file.isFile()) {
			throw new MojoExecutionException("Glossary file does not exist: " + file.getAbsolutePath());
		}
		try {
			return Files.readString(file.toPath(), charset);
		} catch (IOException ex) {
			throw new MojoExecutionException("Cannot read glossary file: " + file.getAbsolutePath(), ex);
		}
	}

}
