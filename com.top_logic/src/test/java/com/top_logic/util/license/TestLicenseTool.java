/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.license;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;

/**
 * Tests the {@link LicenseTool#edition() edition} a {@link LicenseTool} names.
 */
public class TestLicenseTool extends TestCase {

	/**
	 * A {@link LicenseTool} implementing only the abstract methods, like one compiled before
	 * {@link LicenseTool#getEdition()} existed.
	 */
	private static class ToolWithoutEdition extends LicenseTool {

		@Override
		public void printHeader() {
			// Nothing to log.
		}

		@Override
		public TLLicense getLicense() {
			return null;
		}

		@Override
		public boolean includeFeature(String featureName) {
			return false;
		}

		@Override
		protected String getProductType() {
			return "Test product";
		}

		@Override
		protected ResKey checkLicenseState(TLLicense license) {
			return null;
		}

		@Override
		protected void startup() {
			// Nothing to start.
		}

	}

	/** The open-source version names its edition, without the name of the product. */
	public void testOpenSource() {
		assertEquals("open-source", new OpenSourceLicenseTool().getEdition());
	}

	/** The name of the product stays the one of the metadata. */
	public void testProductType() {
		assertEquals("TopLogic OpenSource - AGPL", new OpenSourceLicenseTool().getProductType());
	}

	/** The static access asks the active tool, which is the open-source one in this build. */
	public void testActiveTool() {
		assertEquals("open-source", LicenseTool.edition());
	}

	/** A tool that does not override the method names no edition. */
	public void testNoEdition() {
		assertNull(new ToolWithoutEdition().getEdition());
	}

	/**
	 * Test suite requiring the {@link TypeIndex}, with which the open-source license is created.
	 */
	public static Test suite() {
		return ModuleTestSetup
			.setupModule(ServiceTestSetup.createSetup(TestLicenseTool.class, TypeIndex.Module.INSTANCE));
	}

}
