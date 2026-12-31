/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.module.services;

import java.io.File;
import java.lang.reflect.Proxy;

import jakarta.servlet.ServletContext;

import junit.framework.TestCase;

import com.top_logic.basic.module.ModuleException;

/**
 * Test case for {@link ServletContextService}.
 */
@SuppressWarnings("javadoc")
public class TestServletContextService extends TestCase {

	/** The server info of a simulated container marks the application as running in a test. */
	public void testTestContainer() throws ModuleException {
		assertTrue(isTesting("test container"));
	}

	public void testProductiveContainer() throws ModuleException {
		assertFalse(isTesting("Apache Tomcat/11.0.1"));
		assertFalse(isTesting("jetty/12.1.16"));
	}

	/** A minimal context of a test setup may have no server info. */
	public void testNoServerInfo() throws ModuleException {
		assertFalse(isTesting(null));
	}

	private static boolean isTesting(String serverInfo) throws ModuleException {
		return new ServletContextService(servletContext(serverInfo)).isTesting();
	}

	private static ServletContext servletContext(String serverInfo) {
		String root = new File(".").getAbsolutePath();
		return (ServletContext) Proxy.newProxyInstance(TestServletContextService.class.getClassLoader(),
			new Class<?>[] { ServletContext.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getRealPath" -> root;
				case "getServerInfo" -> serverInfo;
				default -> null;
			});
	}

}
