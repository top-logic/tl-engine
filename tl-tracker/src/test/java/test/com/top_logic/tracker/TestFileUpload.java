/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Flow;

import junit.framework.TestCase;

import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.tracker.FileUpload;

/**
 * Test of {@link FileUpload}.
 */
@SuppressWarnings("javadoc")
public class TestFileUpload extends TestCase {

	public void testUpload() {
		String body = body("\u00dcbersicht.txt", "text/plain");
		assertTrue(body, body.contains("name=\"file\"; filename=\"\u00dcbersicht.txt\""));
		assertTrue(body, body.contains("Content-Type: text/plain"));
		assertTrue(body, body.contains("\r\n\r\nContent \u00e4\r\n--"));
	}

	/** A name cannot end its header to add another one. */
	public void testNameIsQuoted() {
		String body = body("a\"\r\nX-Header: b.txt", "text/plain");
		assertFalse(body, body.contains("\nX-Header"));
		assertFalse(body, body.contains("filename=\"a\"\r"));
	}

	/** The characters that have a meaning in the header are written so that they lose it. */
	public void testNameKeepsItsQuotes() {
		String body = body("the \"final\" report.txt", "text/plain");
		assertTrue(body, body.contains("filename=\"the \\\"final\\\" report.txt\"\r\n"));
	}

	/** Only the last part of a path names the file. */
	public void testNameHasNoFolder() {
		for (String name : List.of("C:\\temp\\report.txt", "../../etc/report.txt", "report.txt")) {
			String body = body(name, "text/plain");
			assertTrue(body, body.contains("filename=\"report.txt\"\r\n"));
		}
	}

	/** A line break anywhere in the name or the type adds neither a header nor content. */
	public void testNoHeaderIsAdded() {
		String expected = headers(body("a X-Header: 1.txt", "application/octet-stream"));
		for (String lineBreak : List.of("\r\n", "\n", "\r")) {
			assertEquals(expected.replace("a X", "a" + " ".repeat(lineBreak.length()) + "X"),
				headers(body("a" + lineBreak + "X-Header: 1.txt", "text/plain" + lineBreak + "X-Header: 1")));
		}
	}

	/** The part from its first header up to its content, without the boundary, which is random. */
	private static String headers(String body) {
		return body.substring(body.indexOf("\r\n"), body.indexOf("\r\n\r\n"));
	}

	private static String body(String name, String type) {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("https://tracker.test/"));
		FileUpload.create("file",
			BinaryDataFactory.createBinaryData("Content \u00e4".getBytes(StandardCharsets.UTF_8), type, name))
			.applyTo(builder);
		HttpRequest request = builder.build();

		assertEquals("POST", request.method());
		String contentType = request.headers().firstValue("Content-Type").orElseThrow();
		assertTrue(contentType, contentType.startsWith("multipart/form-data; "));
		String boundary = contentType.replaceFirst(".*boundary=([^;]+).*", "$1");
		byte[] body = content(request.bodyPublisher().orElseThrow());
		assertEquals("The length is known.", body.length, request.bodyPublisher().orElseThrow().contentLength());
		String result = new String(body, StandardCharsets.UTF_8);
		assertTrue(result, result.startsWith("--" + boundary + "\r\n"));
		return result;
	}

	private static byte[] content(HttpRequest.BodyPublisher publisher) {
		ByteArrayOutputStream result = new ByteArrayOutputStream();
		publisher.subscribe(new Flow.Subscriber<>() {
			@Override
			public void onSubscribe(Flow.Subscription subscription) {
				subscription.request(Long.MAX_VALUE);
			}

			@Override
			public void onNext(ByteBuffer item) {
				byte[] bytes = new byte[item.remaining()];
				item.get(bytes);
				result.writeBytes(bytes);
			}

			@Override
			public void onError(Throwable throwable) {
				fail(throwable.toString());
			}

			@Override
			public void onComplete() {
				// Nothing to release.
			}
		});
		return result.toByteArray();
	}

}
