/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.trac;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

import com.sun.net.httpserver.HttpServer;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.tracker.TrackerTestCase;

import com.top_logic.tracker.AttachmentException.Reason;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerService;
import com.top_logic.tracker.trac.TracProviderType;

/**
 * Test of the access to a Trac whose web server answers itself, against a local HTTP server.
 */
@SuppressWarnings("javadoc")
public class TestTracClient extends TrackerTestCase {

	private static final String COMPONENT = "alpha";

	private static final String TICKET = answer("<array><data><value><int>7</int></value><value><int>0</int></value>"
		+ "<value><int>0</int></value><value><struct><member><name>component</name><value><string>" + COMPONENT
		+ "</string></value></member></struct></value></data></array>");

	private final List<String> _requests = new ArrayList<>();

	private IntSupplier _uploadStatus = () -> 200;

	private String _uploadAnswer = "";

	private HttpServer _server;

	private TrackerProvider _provider;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		_server.createContext("/", exchange -> {
			String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			_requests.add(request);
			boolean upload = request.contains("ticket.putAttachment");
			byte[] answer = (upload ? _uploadAnswer : TICKET).getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(upload ? _uploadStatus.getAsInt() : 200, answer.length == 0 ? -1 : answer.length);
			exchange.getResponseBody().write(answer);
			exchange.close();
		});
		_server.start();
		_provider = provider(TracProviderType.NAME, "http://127.0.0.1:" + _server.getAddress().getPort() + "/",
			"user", "the-password");
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		super.tearDown();
	}

	/** Trac has no limit itself, but the web server in front of it may have one. */
	public void testFileTooLarge() {
		_uploadStatus = () -> 413;
		assertAttachmentRefused(Reason.TOO_LARGE, tracker(), 7, file("log.txt", "content"));
	}

	public void testAttachmentNotConfirmed() {
		_uploadStatus = () -> 502;
		assertAttachmentRefused(Reason.NOT_CONFIRMED, tracker(), 7, file("log.txt", "content"));

		_uploadStatus = () -> 200;
		_uploadAnswer = "<html>";
		assertAttachmentRefused(Reason.NOT_CONFIRMED, tracker(), 7, file("log.txt", "content"));
	}

	/** A fault without a meaning of its own. */
	public void testFileRefused() {
		_uploadAnswer = "<?xml version='1.0'?><methodResponse><fault><value><struct>"
			+ "<member><name>faultCode</name><value><int>1</int></value></member>"
			+ "<member><name>faultString</name><value><string>No such type</string></value></member>"
			+ "</struct></value></fault></methodResponse>";
		assertEquals(I18NConstants.ERROR_ATTACHMENT_REFUSED__PLACE_FILE_PROBLEM.fill(COMPONENT, "log.txt",
			"No such type"),
			assertAttachmentRefused(Reason.FILE_REFUSED, tracker(), 7, file("log.txt", "content")).getErrorKey());
	}

	/** A document type of the answer could make the application read a file. */
	public void testDocumentTypeRefused() {
		_uploadAnswer = "<?xml version='1.0'?><!DOCTYPE x [<!ENTITY e SYSTEM 'file:///etc/hostname'>]>"
			+ "<methodResponse><params><param><value><string>&e;</string></value></param></params></methodResponse>";
		assertAttachmentRefused(Reason.NOT_CONFIRMED, tracker(), 7, file("log.txt", "content"));
	}

	/** Trac replaces a file of the same name unless told otherwise. */
	public void testExistingFileIsKept() {
		_uploadAnswer = answer("<string>log.2.txt</string>");
		assertEquals("log.2.txt", tracker().attach(7, file("log.txt", "content")).name());
		assertTrue(_requests.get(1), _requests.get(1).contains("<boolean>0</boolean>"));
	}

	private IssueTracker tracker() {
		return _provider.tracker(COMPONENT);
	}

	private static String answer(String value) {
		return "<?xml version='1.0'?><methodResponse><params><param><value>" + value
			+ "</value></param></params></methodResponse>";
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTracClient.class, TrackerService.Module.INSTANCE));
	}

}
