/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Compares the TL-Script functions of this module with their recorded properties, see
 * {@link ScriptFunctionInventory}.
 *
 * <p>
 * A difference changes the behavior of existing scripts, or what a script may do without an access
 * check.
 * </p>
 *
 * <p>
 * A test of an application extends this class. The resource with the name of the subclass records
 * the functions the application adds and those it overrides.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestScriptFunctionInventory extends AbstractSearchExpressionTest {

	/** A link to a function or to a page of the help. */
	private static final Pattern LINK = Pattern.compile("href=\"\\?page=(\\w+)");

	public void testFunctions() throws Exception {
		SortedMap<String, String> recorded = new TreeMap<>();
		if (getClass() != TestScriptFunctionInventory.class) {
			recorded.putAll(ScriptFunctionInventory.read(TestScriptFunctionInventory.class));
		}
		ScriptFunctionInventory inventory = new ScriptFunctionInventory();
		inventory.record(recorded);

		recorded.putAll(ScriptFunctionInventory.read(getClass()));
		List<String> problems = inventory.compare(recorded);
		assertTrue(String.join("\n", problems), problems.isEmpty());
	}

	/**
	 * Every function implemented in Java and each of its parameters is described in English and German,
	 * and every link in a description leads to a function or to a page of the help.
	 */
	public void testDocumentation() throws IOException {
		List<String> problems = new ArrayList<>();
		SearchBuilder<?> functions = SearchBuilder.getInstance();
		for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
			Set<String> pages = helpPages(locale);
			for (String name : functions.getMethodNames()) {
				if (name.startsWith(ScriptFunctionInventory.TEST_PREFIX)
					|| !(functions.getFunction(name) instanceof TLScriptMethod function)) {
					continue;
				}
				for (ResKey key : function.descriptionKeys()) {
					String text = ResKeyUtil.translateWithoutFallback(locale, key);
					if (StringServices.isEmpty(text)) {
						problems.add(name + ": no text " + key + " in " + locale);
						continue;
					}
					Matcher link = LINK.matcher(text);
					while (link.find()) {
						String page = link.group(1);
						if (functions.getFunction(page) == null && !pages.contains(page)) {
							problems.add(name + ": broken link to '" + page + "' in " + locale);
						}
					}
				}
			}
		}
		assertTrue(String.join("\n", problems), problems.isEmpty());
	}

	/** The names of the pages of the online documentation. */
	private static Set<String> helpPages(Locale locale) throws IOException {
		Set<String> result = new HashSet<>();
		for (Path webapp : FileManager.getInstance().getPaths()) {
			Path root = webapp.resolve("doc/" + locale.getLanguage());
			if (Files.exists(root)) {
				try (Stream<Path> files = Files.walk(root)) {
					files.filter(file -> file.getFileName().toString().equals("page.properties"))
						.forEach(file -> result.add(file.getParent().getFileName().toString()));
				}
			}
		}
		return result;
	}

	public static Test suite() {
		return suite(TestScriptFunctionInventory.class);
	}

}
