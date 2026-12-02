/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

import java.io.IOException;
import java.util.Map;

import com.top_logic.basic.io.binary.BinaryData;

/**
 * The files below a root folder a {@link DocTree} is built from.
 *
 * <p>
 * A source may combine several places, e.g. the jars of an application or the overlaid fragments of
 * a web application. It lists each path once, with the file that wins where several places have a
 * file of the same path.
 * </p>
 *
 * <p>
 * A {@link DocSource} serves as key of a {@link DocTreeCache}, so it implements
 * {@link Object#equals(Object)} by the places it reads.
 * </p>
 *
 * @see ClassPathDocSource
 * @see FileManagerDocSource
 */
public interface DocSource {

	/**
	 * All files below the root, by their {@link DocFile#path() path} relative to the root.
	 */
	Map<String, DocFile> files() throws IOException;

	/**
	 * The content of the file with the given path.
	 *
	 * @param path
	 *        A path relative to the root, as listed by {@link #files()}.
	 * @return The content, {@code null} if there is no such file.
	 */
	BinaryData getData(String path);

	/**
	 * A value that changes when a file below the root is added, removed or changed.
	 *
	 * <p>
	 * Computing it is much cheaper than reading the files, e.g. from the paths, sizes and
	 * modification times of the files.
	 * </p>
	 */
	long fingerprint() throws IOException;

}
