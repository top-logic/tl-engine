/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import static org.junit.Assert.*;

import org.cyclonedx.model.Component;
import org.junit.Test;

/**
 * Test case for {@link Library}.
 */
public class TestLibrary {

	/** Parts of the same package are separate libraries, qualifiers do not distinguish libraries. */
	@Test
	public void testCoordinates() {
		assertEquals("pkg:npm/editor@1.0", coordinates("pkg:npm/editor@1.0"));
		assertEquals("pkg:npm/editor@1.0#plugins/xml", coordinates("pkg:npm/editor@1.0#plugins/xml"));
		assertEquals("pkg:npm/editor@1.0#plugins/xml", coordinates("pkg:npm/editor@1.0?arch=x86#plugins/xml"));
		assertEquals("pkg:npm/editor@1.0", coordinates("pkg:npm/editor@1.0?arch=x86"));
	}

	private static String coordinates(String purl) {
		Component component = new Component();
		component.setName("editor");
		component.setPurl(purl);
		return Library.ofComponent(component).getCoordinates();
	}

}
