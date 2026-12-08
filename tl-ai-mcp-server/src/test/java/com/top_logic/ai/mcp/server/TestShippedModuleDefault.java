/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * Guards the shipped default of the {@link MCPServerService.Module} switch.
 *
 * <p>
 * The endpoint authenticates its callers since issue #261, so this is no longer a hole being kept
 * shut - it is that <em>publishing</em> an application's model and business data over HTTP is a
 * deployment decision and not a default. An application that wants {@code /mcp/*} switches the module
 * on and configures an authentication for it; see the developer article
 * {@code ai/security/mcp-endpoint}.
 * </p>
 *
 * <p>
 * The switch is the alias {@value #ALIAS}, set by the operator through the environment variable
 * {@value #VARIABLE}. Its default is one word in a configuration file, so nothing else in the build
 * notices when it flips. This test does, by reading the shipped files rather than the booted
 * configuration: the question is what an application inherits when it configures nothing, and a
 * booted {@code ModuleSystem} has already merged every override on the classpath and resolved the
 * alias against the environment of the build.
 * </p>
 */
public class TestShippedModuleDefault extends TestCase {

	/** Directory name of this Maven module, for a working directory above it. */
	private static final String MODULE_NAME = "tl-ai-mcp-server";

	/** Path of the shipped configuration, relative to this module's base directory. */
	private static final String CONFIG_PATH =
		"src/main/webapp/WEB-INF/conf/tl-ai-mcp-server.conf.config.xml";

	/** Path of the shipped alias definitions, relative to this module's base directory. */
	private static final String ALIAS_PATH = "src/main/webapp/WEB-INF/conf/tl-ai-mcp-server.conf.xml";

	/** The alias the module switch is set with. */
	private static final String ALIAS = "%MCP_SERVER_ENABLED%";

	/** The environment variable the operator sets the alias with. */
	private static final String VARIABLE = "tl_mcp_server_enabled";

	/** Matches the module entry and captures its value. */
	private static final Pattern MODULE_ENTRY = Pattern.compile(
		"<module\\s+key=\"com\\.top_logic\\.ai\\.mcp\\.server\\.MCPServerService\\$Module\"\\s+value=\"([^\"]*)\"");

	/** Matches the alias entry and captures its value. */
	private static final Pattern ALIAS_ENTRY =
		Pattern.compile("<entry\\s+name=\"" + Pattern.quote(ALIAS) + "\"\\s+value=\"([^\"]*)\"");

	/**
	 * The MCP server module is switched by the operator's variable, and off when it is not set.
	 */
	public void testTheMcpServerModuleIsOffByDefault() throws IOException {
		File config = shippedFile(CONFIG_PATH);
		Matcher entry = MODULE_ENTRY.matcher(read(config));
		assertTrue("No entry for MCPServerService$Module in " + config
			+ " - the switch must stay declared.", entry.find());
		assertEquals("The module must be switched by the operator setting " + ALIAS + ".",
			ALIAS, entry.group(1));

		File aliases = shippedFile(ALIAS_PATH);
		Matcher alias = ALIAS_ENTRY.matcher(read(aliases));
		assertTrue("No alias " + ALIAS + " in " + aliases + ".", alias.find());
		assertEquals("Serving /mcp/* publishes this application's model and business data over HTTP,"
			+ " which is a deployment decision, so this module must ship switched off unless the"
			+ " operator sets " + VARIABLE + ". Do not flip the default here: an application that"
			+ " always wants the endpoint overrides the module in its own configuration - see the"
			+ " developer article ai/security/mcp-endpoint.",
			"${env:" + VARIABLE + ":false}", alias.group(1));
	}

	/**
	 * A request that arrives while the endpoint is off is told which switch turns it on.
	 *
	 * <p>
	 * The status code is the servlet's business and needs a container to observe; the wording is not,
	 * and it is the part that decides whether a 503 on {@code /mcp/*} is diagnosable at all.
	 * </p>
	 */
	public void testTheOffStateNamesItsSwitch() {
		String message = MCPTransportServlet.SERVICE_DISABLED_MESSAGE;

		assertTrue("The answer must name the variable an operator has to set.",
			message.contains(VARIABLE + "=true"));
		assertTrue("The answer must name the module an administrator has to enable.",
			message.contains("com.top_logic.ai.mcp.server.MCPServerService$Module"));
		assertTrue("The answer must say that off is the default, not an accident.",
			message.contains("off by default"));
		assertTrue("The answer must name the second step, because enabling the module alone still"
			+ " serves nothing.", message.contains("configure an authentication"));
		assertTrue("The answer must point at the page that explains both steps.",
			message.contains("ai/security/mcp-endpoint"));
	}

	private static String read(File file) throws IOException {
		return Files.readString(file.toPath(), StandardCharsets.UTF_8);
	}

	/**
	 * A shipped file of this module, located from the working directory.
	 *
	 * @param path
	 *        The path relative to this module's base directory.
	 * @return An existing file, never <code>null</code>.
	 */
	private static File shippedFile(String path) {
		File base = new File("").getAbsoluteFile();
		while (base != null) {
			File inModule = new File(base, path);
			if (inModule.isFile()) {
				return inModule;
			}

			// Tolerate a working directory above the module, as a reactor build may have.
			File belowReactorRoot = new File(new File(base, MODULE_NAME), path);
			if (belowReactorRoot.isFile()) {
				return belowReactorRoot;
			}

			base = base.getParentFile();
		}
		throw new AssertionError("Cannot locate " + path + " from "
			+ new File("").getAbsolutePath() + ".");
	}
}
