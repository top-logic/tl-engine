/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.basic.XMLProperties.XMLPropertiesConfig;
import com.top_logic.basic.core.workspace.MetaConfEntry;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.tooling.ModuleLayoutConstants;

/**
 * Test case for the conditions of {@link MetaConfEntry entries} in the list of configuration files,
 * as evaluated by {@link XMLPropertiesConfig#resolve()}.
 */
@SuppressWarnings("javadoc")
public class TestMetaConfConditions extends TestCase {

	private Path _base;

	private Path _extension;

	private FileManager _before;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_base = Files.createTempDirectory("TestMetaConfConditions-base");
		_extension = Files.createTempDirectory("TestMetaConfConditions-extension");
		_before = FileManager.getInstanceOrNull();
	}

	@Override
	protected void tearDown() throws Exception {
		FileManager.setInstance(_before);
		FileUtilities.deleteR(_extension.toFile());
		FileUtilities.deleteR(_base.toFile());
		super.tearDown();
	}

	/**
	 * The required file is found, although another module contributes it, that is loaded later.
	 */
	public void testConditionMet() throws IOException {
		conf(_base, "base.config.xml");
		conf(_base, "base-extension.config.xml");
		conf(_base, ModuleLayoutConstants.META_CONF_NAME,
			"base.config.xml\nbase-extension.config.xml if-exists extension.config.xml\n");
		conf(_extension, "extension.config.xml");
		conf(_extension, ModuleLayoutConstants.META_CONF_NAME, "extension.config.xml\n");

		assertEquals(List.of("base.config.xml", "base-extension.config.xml", "extension.config.xml"), load());
	}

	/**
	 * Without the required file, the file is skipped, and all others are loaded.
	 */
	public void testConditionNotMet() throws IOException {
		conf(_base, "base.config.xml");
		conf(_base, "base-extension.config.xml");
		conf(_base, "last.config.xml");
		conf(_base, ModuleLayoutConstants.META_CONF_NAME,
			"# Comment\nbase.config.xml\n\n  base-extension.config.xml \t if-exists  extension.config.xml  \r\nlast.config.xml");

		assertEquals(List.of("base.config.xml", "last.config.xml"), load());
	}

	/**
	 * An untyped configuration file with a condition is loaded together with its typed part.
	 */
	public void testConditionOnUntypedConfiguration() throws IOException {
		conf(_base, "base.xml");
		conf(_base, "base.config.xml");
		conf(_base, "required.xml");
		conf(_base, ModuleLayoutConstants.META_CONF_NAME, "base.xml if-exists required.xml");

		assertEquals(List.of("base.config.xml"), load());
	}

	public void testMalformedLines() throws IOException {
		conf(_base, "base.config.xml");
		for (String line : List.of(
			"base.config.xml if-exists",
			"base.config.xml if-missing base.config.xml",
			"base.config.xml base.config.xml",
			"base.config.xml if-exists base.config.xml other.config.xml",
			"base.config.xml IF-EXISTS base.config.xml",
			"base.config.xml # Comment")) {
			conf(_base, ModuleLayoutConstants.META_CONF_NAME, "base.config.xml\n" + line + "\n");

			try {
				load();
			} catch (IOException ex) {
				String message = ex.getMessage();
				assertTrue(message, message.contains("'" + line + "'"));
				assertTrue(message, message.contains("Line 2"));
				assertTrue(message, message.contains(ModuleLayoutConstants.META_CONF_NAME));
				continue;
			}
			fail("Malformed line accepted: " + line);
		}
	}

	/**
	 * The text of an entry can be parsed again, since the application build writes the entries of
	 * all modules to a single file.
	 */
	public void testTextRepresentation() throws IOException {
		String source = "a.xml\nb.config.xml if-exists c.config.xml";
		List<MetaConfEntry> entries =
			MetaConfEntry.readAll(new ByteArrayInputStream(source.getBytes(StandardCharsets.US_ASCII)));

		assertEquals(List.of(new MetaConfEntry("a.xml", null), new MetaConfEntry("b.config.xml", "c.config.xml")),
			entries);
		assertEquals(source, entries.get(0) + "\n" + entries.get(1));
	}

	/**
	 * The names of the typed configuration files loaded from the application consisting of the two
	 * modules.
	 */
	private List<String> load() throws IOException {
		FileManager.setInstance(MultiFileManager.createMultiFileManager(_extension, _base));
		XMLPropertiesConfig config = new XMLPropertiesConfig();
		config.resolve();
		List<String> result = new ArrayList<>();
		for (BinaryContent content : config.getTypedConfigs()) {
			try (InputStream in = content.getStream()) {
				result.add(new String(in.readAllBytes(), StandardCharsets.US_ASCII));
			}
		}
		return result;
	}

	/**
	 * Creates a configuration file with its own name as content.
	 */
	private static void conf(Path module, String name) throws IOException {
		conf(module, name, name);
	}

	private static void conf(Path module, String name, String content) throws IOException {
		Path file = module.resolve(ModuleLayoutConstants.CONF_PATH).resolve(name);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content, StandardCharsets.US_ASCII);
	}

}
