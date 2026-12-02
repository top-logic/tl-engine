/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

import java.util.List;

/**
 * The developer documentation shipped with the modules of the application, a {@link DocTree} read
 * from the class path.
 *
 * <p>
 * An article is a Markdown file below {@value #DOCS_DIR} in the jar (or class output directory) of
 * a module; in the module sources it lives below {@code src/main/java/META-INF/tl-docs/}. The
 * folders of the same path in several modules form one chapter, so a module adds articles to a
 * chapter of another one. When several modules ship a file of the same path, the first one on the
 * class path wins. The format of the files is described at {@link DocTree}.
 * </p>
 */
public final class DevDocs {

	/** Class path directory holding the documentation. */
	public static final String DOCS_DIR = "META-INF/tl-docs";

	private DevDocs() {
		// utility
	}

	/**
	 * The documentation found by the class loader of the application.
	 *
	 * <p>
	 * The tree is read again only when a file of it has changed, see {@link DocTreeCache}.
	 * </p>
	 */
	public static DocTree load() {
		return DocTreeCache.INSTANCE.get(List.of(source(DevDocs.class.getClassLoader())));
	}

	/**
	 * Reads the documentation found by the given class loader.
	 */
	public static DocTree load(ClassLoader loader) {
		return DocTree.load(List.of(source(loader)));
	}

	/**
	 * The source of the documentation found by the given class loader.
	 */
	public static DocSource source(ClassLoader loader) {
		return new ClassPathDocSource(loader, DOCS_DIR);
	}

}
