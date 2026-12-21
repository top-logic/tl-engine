/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.ConfigurationSchemaConstants;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * Tests {@link ResourceAccess} with the configuration shipped with the engine.
 */
public class TestResourceAccess extends TestCase {

	/**
	 * The folders opened by default.
	 */
	public void testDefaults() {
		ResourceAccess access = ResourceAccess.getInstance();

		assertAccess(access, true, true, "/WEB-INF/data/x.objects.xml");
		assertAccess(access, true, true, "/WEB-INF/data/sub/x.objects.xml");
		assertAccess(access, true, false, "/images/x.svg");
		assertAccess(access, false, false, "/WEB-INF/conf/x.xml");
		assertAccess(access, false, false, "/WEB-INF/web.xml");
		assertAccess(access, false, false, "/x.xml");
	}

	/**
	 * Another spelling of an accessible path is accessible, and the canonical path is the one to
	 * access.
	 */
	public void testSpellingOfAccessiblePath() {
		for (String path : List.of(
			"WEB-INF/data/x.xml",
			"//WEB-INF//data///x.xml",
			"/WEB-INF/./data/./x.xml",
			"/WEB-INF/conf/../data/x.xml",
			"\\WEB-INF\\data\\x.xml",
			"/WEB-INF/data/x.xml/")) {

			assertAccess(ResourceAccess.getInstance(), true, true, path);
			assertEquals(path, "/WEB-INF/data/x.xml", ResourceAccess.normalize(path));
		}
	}

	/**
	 * A path starting with an accessible folder but leading out of it is not accessible.
	 */
	public void testLeavingFolder() {
		for (String path : List.of(
			"/WEB-INF/data/../conf/x.xml",
			"/WEB-INF/data/sub/../../conf/x.xml",
			"/WEB-INF/data/./..//conf/x.xml",
			"/WEB-INF/data\\..\\conf\\x.xml",
			"/WEB-INF/data/..\\conf/x.xml",
			"/WEB-INF/data/%2e%2e/conf/x.xml",
			"/WEB-INF/data/..%2fconf/x.xml",
			"/WEB-INF/data/%252e%252e/conf/x.xml",
			"/images/../WEB-INF/conf/x.xml")) {

			assertAccess(ResourceAccess.getInstance(), false, false, path);
		}
	}

	/**
	 * A folder covers whole path segments: neither a sibling with a common name prefix nor the
	 * folder itself is accessible.
	 */
	public void testSegmentBoundary() {
		for (String path : List.of(
			"/WEB-INF/data-secret/x",
			"/WEB-INF/data.xml",
			"/WEB-INF/data",
			"/WEB-INF/data/",
			"/WEB-INF/data/sub/..",
			"/other/WEB-INF/data/x.xml")) {

			assertAccess(ResourceAccess.getInstance(), false, false, path);
		}
	}

	/**
	 * Paths that do not name a resource of the web application.
	 */
	public void testInvalidPaths() {
		List<String> paths = new ArrayList<>(List.of(
			"",
			" ",
			"..",
			"/../WEB-INF/data/x.xml",
			"/WEB-INF/data/../../../WEB-INF/data/x.xml",
			"/WEB-INF/data/x.xml\0.svg"));
		paths.add(null);
		for (String path : paths) {
			assertAccess(ResourceAccess.getInstance(), false, false, path);
			assertNull(path, ResourceAccess.normalize(path));
		}

		assertAccess(ResourceAccess.getInstance(), false, false, FileManager.markDirect("/WEB-INF/data/x.xml"));
	}

	/**
	 * An application extends the lists of the engine, also with a folder written without slashes at
	 * its ends.
	 */
	public void testApplicationExtendsDefaults() throws ConfigurationException {
		ResourceAccess access = new ResourceAccess(overlay(
			"<writable><folder path='templates'/></writable>"));

		assertAccess(access, true, true, "/WEB-INF/data/x.xml");
		assertAccess(access, true, false, "/images/x.svg");
		assertAccess(access, false, true, "/templates/x.xml");
		assertAccess(access, false, false, "/templates-secret/x.xml");
	}

	/**
	 * An application closes a folder the engine opens.
	 */
	public void testApplicationRemovesDefault() throws ConfigurationException {
		ResourceAccess access = new ResourceAccess(overlay(
			"<writable><folder config:operation='remove' path='/WEB-INF/data/'/></writable>"));

		assertAccess(access, true, false, "/WEB-INF/data/x.xml");
	}

	/**
	 * Without configuration, nothing is accessible.
	 */
	public void testEmptyConfiguration() {
		ResourceAccess access = new ResourceAccess(TypedConfiguration.newConfigItem(ResourceAccess.Config.class));

		assertAccess(access, false, false, "/WEB-INF/data/x.xml");
		assertAccess(access, false, false, "/images/x.svg");
	}

	/**
	 * A folder that names nothing in the web application is an error instead of opening everything.
	 */
	public void testInvalidFolder() throws ConfigurationException {
		for (String folder : List.of("", "/../data/")) {
			ResourceAccess.Config config = overlay("<readable><folder path='" + folder + "'/></readable>");
			try {
				new ResourceAccess(config);
			} catch (IllegalArgumentException ex) {
				continue;
			}
			fail("Accepted folder '" + folder + "'.");
		}
	}

	private static void assertAccess(ResourceAccess access, boolean readable, boolean writable, String path) {
		assertEquals("Readable: " + path, readable, access.isReadable(path));
		assertEquals("Writable: " + path, writable, access.isWritable(path));
	}

	/**
	 * The shipped configuration overlaid with the given contents of a {@link ResourceAccess.Config}.
	 */
	private static ResourceAccess.Config overlay(String contents) throws ConfigurationException {
		String xml = "<access xmlns:config='" + ConfigurationSchemaConstants.CONFIG_NS + "'>" + contents + "</access>";
		ResourceAccess.Config shipped = ApplicationConfig.getInstance().getConfig(ResourceAccess.Config.class);
		return (ResourceAccess.Config) new ConfigurationReader(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap("access",
				TypedConfiguration.getConfigurationDescriptor(ResourceAccess.Config.class)))
			.setBaseConfig(shipped)
			.setSource(CharacterContents.newContent(xml))
			.read();
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestResourceAccess.class);
	}

}
