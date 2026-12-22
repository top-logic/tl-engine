/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.upload;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AllToolNamesGenerator;
import com.top_logic.ai.core.security.AllToolNames;
import com.top_logic.ai.core.security.ToolNameResources;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;

/**
 * The upload of files while {@link MCPServerService} is switched off, as it is by default.
 */
public class TestUploadWithoutServer extends TestCase {

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		assertFalse("Precondition: the MCP server does not run.", MCPServerService.Module.INSTANCE.isActive());
		assertNull(MCPServerService.getInstance());
	}

	/** Every request is told that the upload is not available, whatever its address and method. */
	public void testServletAnswersUnavailable() throws Exception {
		Server jetty = new Server();
		ServerConnector connector = new ServerConnector(jetty);
		connector.setHost(InetAddress.getLoopbackAddress().getHostAddress());
		connector.setPort(0);
		jetty.addConnector(connector);
		ServletContextHandler context = new ServletContextHandler("/app");
		context.addServlet(FileUploadServlet.class, FileUploads.ENDPOINT + "/*");
		jetty.setHandler(context);
		jetty.start();
		try {
			String endpoint =
				"http://" + connector.getHost() + ":" + connector.getLocalPort() + "/app" + FileUploads.ENDPOINT;
			for (String address : List.of(endpoint, endpoint + "/" + FileUploads.SECRET_PREFIX + "unknown")) {
				for (String method : List.of(FileUploadServlet.PUT, FileUploadServlet.POST, "GET")) {
					HttpResponse<String> response = HttpClient.newHttpClient().send(
						HttpRequest.newBuilder(URI.create(address))
							.method(method, BodyPublishers.ofString("content"))
							.build(),
						HttpResponse.BodyHandlers.ofString());
					assertEquals(method + " " + address, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
						response.statusCode());
					assertFalse("The answer gives a reason.", response.body().isBlank());
					assertFalse("The answer does not repeat the address.",
						response.body().contains(FileUploads.SECRET_PREFIX));
				}
			}
		} finally {
			jetty.stop();
		}
	}

	/** A tool access policy can name the tool before the server is switched on. */
	public void testPolicyOffersTheTool() {
		assertTrue(new AllToolNames().apply().contains(FileUploadTool.PREPARE_UPLOAD));

		Tool tool = ToolRegistryService.getInstance().getEndpointTools().get(FileUploadTool.PREPARE_UPLOAD);
		assertEquals(ToolGroups.DATA_WRITE, tool.group());
		ToolNameResources resources = new ToolNameResources();
		assertEquals(FileUploadTool.PREPARE_UPLOAD, resources.getLabel(FileUploadTool.PREPARE_UPLOAD));
		assertNotNull("The option explains the tool.", resources.getTooltip(FileUploadTool.PREPARE_UPLOAD));
	}

	/** The agents of the application neither have the tool nor are offered it in the agent editor. */
	public void testAgentsAreNotOfferedTheTool() {
		assertNull(ToolRegistryService.getInstance().getTool(FileUploadTool.PREPARE_UPLOAD));
		assertFalse(ToolRegistryService.getInstance().getTools().stream().map(Tool::name)
			.collect(Collectors.toSet()).contains(FileUploadTool.PREPARE_UPLOAD));

		AllToolNamesGenerator generator = new AllToolNamesGenerator(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			TypedConfiguration.newConfigItem(AllToolNamesGenerator.Config.class));
		List<?> offered = generator.generateList(null);
		assertFalse("Precondition: the agent editor offers tools.", offered.isEmpty());
		assertFalse(offered.contains(FileUploadTool.PREPARE_UPLOAD));
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.withThreadContext(
			ServiceTestSetup.createSetup(new TestSuite(TestUploadWithoutServer.class),
				ToolRegistryService.Module.INSTANCE)));
	}

}
