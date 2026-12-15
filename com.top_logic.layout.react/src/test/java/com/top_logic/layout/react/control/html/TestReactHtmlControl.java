/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.html;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.json.JSON.ParseException;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DataProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests the resources a {@link ReactHtmlControl} serves for its content: elements carrying a
 * {@link ReactHtmlControl#RESOURCE_ATTRIBUTE} get the URL of the data endpoint, which delivers what
 * the {@link ReactHtmlControl.ResourceHandler} gives for the key.
 */
public class TestReactHtmlControl extends TestCase {

	private static final String CONTEXT_PATH = "/app";

	private static final String IMAGE_KEY = "views/shot one.png";

	private static final String FILE_KEY = "views/report.pdf";

	private static final String CONTENT = "<p><img alt=\"Shot\" " + ReactHtmlControl.RESOURCE_ATTRIBUTE + "=\""
		+ IMAGE_KEY + "\"> <a " + ReactHtmlControl.RESOURCE_ATTRIBUTE + "=\"" + FILE_KEY
		+ "\" target=\"_blank\">report</a></p>";

	private static final BinaryData IMAGE =
		BinaryDataFactory.createBinaryData("image".getBytes(StandardCharsets.UTF_8), "image/png", "shot one.png");

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext(CONTEXT_PATH, "window 1", new SSEUpdateQueue(),
			new ReactWindowRegistry("test"));
	}

	/**
	 * An element referring to a resource gets the URL under which the control serves it, in every
	 * display mode.
	 */
	public void testResourceGetsADataUrl() throws IOException {
		ReactHtmlControl inline = create(ReactHtmlControl.DISPLAY_INLINE);
		inline.setResourceHandler(key -> IMAGE_KEY.equals(key) ? IMAGE : null);
		inline.setHtml(CONTENT);

		String html = (String) state(inline).get(ReactHtmlControl.HTML);
		String imageUrl = inline.resourceUrl(IMAGE_KEY);
		assertEquals(DataProvider.dataUrl(_context, inline.getID(), IMAGE_KEY), imageUrl);
		assertTrue(imageUrl, imageUrl.startsWith(CONTEXT_PATH + DataProvider.DATA_PATH));
		assertTrue(imageUrl, imageUrl.endsWith("&" + DataProvider.KEY_PARAM + "=views%2Fshot+one.png"));
		assertTrue(html, html.contains("src=\"" + imageUrl.replace("&", "&amp;") + "\""));
		assertTrue(html, html.contains("href=\"" + inline.resourceUrl(FILE_KEY).replace("&", "&amp;") + "\""));

		ReactHtmlControl document = create(ReactHtmlControl.DISPLAY_DOCUMENT);
		document.setResourceHandler(key -> null);
		document.setHtml("<!DOCTYPE html><html><head></head><body>" + CONTENT + "</body></html>");
		String served = read(document.getDownloadData(null));
		assertTrue("Still a complete document: " + served,
			served.toLowerCase(Locale.ROOT).startsWith("<!doctype html><html>"));
		assertTrue(served, served.contains("src=\"" + document.resourceUrl(IMAGE_KEY).replace("&", "&amp;") + "\""));
	}

	/**
	 * The data endpoint delivers the document for no key and the handler's resource for a key.
	 */
	public void testServesDocumentAndResources() throws IOException {
		ReactHtmlControl control = create(ReactHtmlControl.DISPLAY_DOCUMENT);
		control.setResourceHandler(key -> IMAGE_KEY.equals(key) ? IMAGE : null);
		control.setHtml(CONTENT);

		assertSame(IMAGE, control.getDownloadData(IMAGE_KEY));
		assertNull("Unknown to the handler.", control.getDownloadData(FILE_KEY));
		assertNull("Unknown to the handler.", control.getDownloadData("other"));
		assertTrue(read(control.getDownloadData(null)).contains("<p>"));
	}

	/**
	 * Without a handler, the content is shown as it stands and no resource is served.
	 */
	public void testWithoutHandler() throws IOException {
		ReactHtmlControl control = create(ReactHtmlControl.DISPLAY_INLINE);
		control.setHtml(CONTENT);

		assertEquals(CONTENT, state(control).get(ReactHtmlControl.HTML));
		assertEquals(CONTENT, read(control.getDownloadData(null)));
		assertNull(control.getDownloadData(IMAGE_KEY));
	}

	/**
	 * A handler set after the content gives the content's resources their URLs.
	 */
	public void testHandlerSetLater() {
		ReactHtmlControl control = create(ReactHtmlControl.DISPLAY_INLINE);
		control.setHtml(CONTENT);
		control.setResourceHandler(key -> IMAGE);

		String html = (String) state(control).get(ReactHtmlControl.HTML);
		assertTrue(html, html.contains("src=\"" + control.resourceUrl(IMAGE_KEY).replace("&", "&amp;") + "\""));
	}

	private ReactHtmlControl create(String display) {
		return new ReactHtmlControl(_context, display, false, null, 800, 1130);
	}

	private static String read(BinaryData data) throws IOException {
		assertNotNull(data);
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		data.deliverTo(buffer);
		return buffer.toString(StandardCharsets.UTF_8);
	}

	private static Map<?, ?> state(ReactHtmlControl control) {
		String json = control.stateAsJSON();
		try {
			return (Map<?, ?>) JSON.fromString(json);
		} catch (ParseException ex) {
			throw new RuntimeException("Not a state object: " + json, ex);
		}
	}

	/** Suite providing the thread context the control publishes its state in. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactHtmlControl.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
