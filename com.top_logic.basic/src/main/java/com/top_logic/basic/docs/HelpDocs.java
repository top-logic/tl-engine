/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;

/**
 * The online help of the application for its users, a {@link DocTree} read from the web
 * application.
 *
 * <p>
 * The help of a language is the folder {@value #HELP_DIR}{@code /<language>/} of the web
 * application, e.g. {@code /WEB-INF/help/de/} for German. It is read through the
 * {@link FileManager}, so an application replaces a page of a module it uses by a file of the same
 * path. A user reads the help in the user's language; each page, chapter introduction and image
 * missing in that language is taken from the default language of the application. The format of
 * the files is described at {@link DocTree}; images are files next to the pages.
 * </p>
 */
public final class HelpDocs {

	/** Web application folder holding a folder of the help per language. */
	public static final String HELP_DIR = "/WEB-INF/help";

	private static final char SEPARATOR = '/';

	private HelpDocs() {
		// utility
	}

	/**
	 * The help in the language of the current user, falling back to the default language of the
	 * application.
	 *
	 * <p>
	 * The tree is read again only when a file of it has changed, see {@link DocTreeCache}.
	 * </p>
	 */
	public static DocTree load() {
		return load(FileManager.getInstance(),
			languages(ThreadContext.getLocale(), ResourcesModule.getInstance().getDefaultLocale()));
	}

	/**
	 * The help in the given languages, read through the given {@link FileManager}.
	 *
	 * <p>
	 * The tree is read again only when a file of it has changed, see {@link DocTreeCache}.
	 * </p>
	 *
	 * @param fileManager
	 *        The {@link FileManager} to read the files with.
	 * @param languages
	 *        The languages in order of preference, see {@link #languages(Locale...)}.
	 */
	public static DocTree load(FileManager fileManager, List<String> languages) {
		return DocTreeCache.INSTANCE.get(sources(fileManager, languages));
	}

	/**
	 * The sources of the help in the given languages.
	 *
	 * @param fileManager
	 *        The {@link FileManager} to read the files with.
	 * @param languages
	 *        The languages in order of preference, see {@link #languages(Locale...)}.
	 * @return The folder of each language, in the order of the languages.
	 */
	public static List<DocSource> sources(FileManager fileManager, List<String> languages) {
		List<DocSource> result = new ArrayList<>(languages.size());
		for (String language : languages) {
			result.add(new FileManagerDocSource(fileManager, HELP_DIR + SEPARATOR + language));
		}
		return result;
	}

	/**
	 * The languages of the help folders to read for the given locales.
	 *
	 * @param locales
	 *        The locales in order of preference, e.g. the locale of the user before the default
	 *        locale of the application; {@code null} entries are skipped.
	 * @return The language of each locale, each one once, in order of preference.
	 */
	public static List<String> languages(Locale... locales) {
		Set<String> result = new LinkedHashSet<>();
		for (Locale locale : locales) {
			if (locale != null && !locale.getLanguage().isEmpty()) {
				result.add(locale.getLanguage());
			}
		}
		return List.copyOf(result);
	}

	/**
	 * Whether the given tree contains no chapter and no article, e.g. the help of an application
	 * without help pages.
	 */
	public static boolean isEmpty(DocTree tree) {
		DocNode root = tree.getRoot();
		return root.getText() == null && root.getChildren().isEmpty();
	}

}
