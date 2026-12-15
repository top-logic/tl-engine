/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import org.xhtmlrenderer.pdf.ITextOutputDevice;
import org.xhtmlrenderer.simple.extend.XhtmlNamespaceHandler;
import org.xml.sax.InputSource;

import com.sun.net.httpserver.HttpServer;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Test of the argument {@code offline} of {@link PdfFile}: the server fetches nothing the HTML
 * refers to by a URL.
 */
public class TestPdfFileOffline extends AbstractSearchExpressionTest {

	/** A PNG of one pixel. */
	private static final String PIXEL =
		"iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

	private HttpServer _server;

	private final List<String> _requests = Collections.synchronizedList(new ArrayList<>());

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		_server.createContext("/", exchange -> {
			_requests.add(exchange.getRequestURI().toString());
			byte[] body = exchange.getRequestURI().getPath().endsWith(".css")
				? "body{color:red}".getBytes(StandardCharsets.UTF_8)
				: Base64.getDecoder().decode(PIXEL);
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		super.tearDown();
	}

	public void testOfflineFetchesNothing() throws Exception {
		BinaryData pdf = render(true);

		assertPdf(pdf);
		assertEquals("Requests of the renderer.", List.of(), _requests);
	}

	public void testOfflineKeepsTheRenderersOwnStylesheet() throws Exception {
		PdfFile.OfflineUserAgent agent = new PdfFile.OfflineUserAgent(new ITextOutputDevice(1f), 1);
		String own = new XhtmlNamespaceHandler().getDefaultStylesheet().orElseThrow().getUri();

		assertTrue("The default stylesheet lays out head, lists and tables.", opens(agent, own));
		assertFalse(opens(agent, "http://127.0.0.1:" + _server.getAddress().getPort() + "/style.css"));
		assertEquals(List.of(), _requests);
	}

	private static boolean opens(PdfFile.OfflineUserAgent agent, String uri) throws IOException {
		InputSource source = agent.getCSSResource(uri).getResourceInputSource();
		if (source == null || source.getByteStream() == null) {
			return false;
		}
		source.getByteStream().close();
		return true;
	}

	public void testOnlineFetchesResources() throws Exception {
		// Shows that the test server observes the renderer's requests.
		assertPdf(render(false));
		assertFalse(_requests.isEmpty());
	}

	private BinaryData render(boolean offline) throws ConfigurationException {
		String base = "http://127.0.0.1:" + _server.getAddress().getPort();
		String html = "<html><head><link rel=\"stylesheet\" href=\"" + base + "/style.css\"/>"
			+ "<style>p{background-image:url('" + base + "/background.png')}</style></head><body>"
			+ "<p>Text</p><img src=\"" + base + "/image.png\"/><img src=\"" + base + "/drawing.svg\"/>"
			+ "<img src=\"data:image/png;base64," + PIXEL + "\"/>"
			+ "<img src=\"data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(svg(base)) + "\"/>"
			+ "</body></html>";
		Expr expr = ExprFormat.INSTANCE.getValue("pdf",
			"html -> offline -> pdfFile($html, \"test.pdf\", offline: $offline)");
		return (BinaryData) QueryExecutor.compile(expr).execute(html, offline);
	}

	private static byte[] svg(String base) {
		return ("<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" "
			+ "viewBox=\"0 0 10 10\"><image href=\"" + base + "/in-svg.png\" width=\"10\" height=\"10\"/>"
			+ "<image xlink:href=\"" + base + "/in-svg-xlink.png\" width=\"10\" height=\"10\"/></svg>")
				.getBytes(StandardCharsets.UTF_8);
	}

	private static void assertPdf(BinaryData pdf) throws IOException {
		assertNotNull(pdf);
		try (InputStream in = pdf.getStream()) {
			assertEquals("%PDF", new String(in.readNBytes(4), StandardCharsets.ISO_8859_1));
		}
	}

	/**
	 * The suite with the services TL-Script needs.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestPdfFileOffline.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules()));
	}

}
